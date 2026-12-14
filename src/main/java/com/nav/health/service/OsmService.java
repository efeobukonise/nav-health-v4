package com.nav.health.service;

import com.nav.health.Geo;
import com.nav.health.Json;
import com.nav.health.model.Facility;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;

/**
 * Live data from OpenStreetMap (© OpenStreetMap contributors, ODbL):
 *  - Nominatim turns a place name into coordinates (place search).
 *  - Overpass finds health facilities near a point, plus the country and state that point is in.
 *
 * Both public servers are free but shared, so this class follows their usage policies:
 *  - every request identifies the app with a custom User-Agent (set NAV_CONTACT to your email or site);
 *  - Nominatim: at most 1 request per second for the whole app;
 *  - Overpass: a daily request cap (NAV_OVERPASS_DAILY_LIMIT, default 100);
 *  - results are cached (places for 7 days, nearby searches for 24 hours).
 * For heavier use, point NAV_NOMINATIM_URL / NAV_OVERPASS_URL at your own or a commercial server.
 */
public final class OsmService {

    /** Result of a nearby search. */
    public record Nearby(String countryCode, String countryName, String state, List<Facility> facilities) {}

    /** A place found by name. */
    public record Place(String label, double lat, double lon, String countryCode) {
        public Map<String, Object> toJson() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("label", label);
            m.put("lat", lat);
            m.put("lon", lon);
            m.put("countryCode", countryCode);
            return m;
        }
    }

    /** Thrown when live data can't be fetched; the caller falls back to the app's own facilities. */
    public static final class OsmUnavailable extends RuntimeException {
        public OsmUnavailable(String message) { super(message); }
    }

    private final String nominatimUrl;
    private final String overpassUrl;
    private final String userAgent;
    private final int overpassDailyLimit;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    private final Map<String, CacheEntry<List<Place>>> placeCache = lru(500);
    private final Map<String, CacheEntry<Nearby>> nearbyCache = lru(400);
    private long lastNominatimCall = 0;
    private LocalDate overpassDay = LocalDate.now(ZoneOffset.UTC);
    private int overpassCount = 0;

    private record CacheEntry<T>(T value, long expires) {}

    private static <T> Map<String, CacheEntry<T>> lru(int max) {
        return Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<String, CacheEntry<T>> e) { return size() > max; }
        });
    }

    public OsmService(String nominatimUrl, String overpassUrl, String contact, int overpassDailyLimit) {
        this.nominatimUrl = nominatimUrl.replaceAll("/+$", "");
        this.overpassUrl = overpassUrl;
        this.userAgent = "NavHealth/2.0 (health facility finder; " + (contact == null || contact.isBlank() ? "contact not set" : contact) + ")";
        this.overpassDailyLimit = overpassDailyLimit;
    }

    public static OsmService fromEnv() {
        String n = env("NAV_NOMINATIM_URL", "https://nominatim.openstreetmap.org");
        String o = env("NAV_OVERPASS_URL", "https://overpass-api.de/api/interpreter");
        int limit = Integer.parseInt(env("NAV_OVERPASS_DAILY_LIMIT", "100"));
        return new OsmService(n, o, System.getenv("NAV_CONTACT"), limit);
    }

    private static String env(String k, String def) {
        String v = System.getenv(k);
        return v == null || v.isBlank() ? def : v;
    }

    public boolean contactSet() { return !userAgent.contains("contact not set"); }

    // ======================= place search (Nominatim) =======================

    @SuppressWarnings("unchecked")
    public List<Place> searchPlaces(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        CacheEntry<List<Place>> hit = placeCache.get(q);
        if (hit != null && hit.expires() > System.currentTimeMillis()) return hit.value();

        waitForNominatimSlot();
        String url = nominatimUrl + "/search?format=jsonv2&limit=5&addressdetails=1&q=" + URLEncoder.encode(query.trim(), StandardCharsets.UTF_8);
        String body = get(url);
        List<Place> out = new ArrayList<>();
        Object parsed = Json.parse(body);
        if (parsed instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map)) continue;
                Map<String, Object> m = (Map<String, Object>) o;
                double lat = Double.parseDouble(Json.str(m, "lat", "NaN"));
                double lon = Double.parseDouble(Json.str(m, "lon", "NaN"));
                if (!Geo.validLatLon(lat, lon)) continue;
                String cc = "";
                if (m.get("address") instanceof Map<?, ?> a && a.get("country_code") != null)
                    cc = String.valueOf(a.get("country_code")).toUpperCase(Locale.ROOT);
                out.add(new Place(Json.str(m, "display_name", query), lat, lon, cc));
            }
        }
        placeCache.put(q, new CacheEntry<>(out, System.currentTimeMillis() + Duration.ofDays(7).toMillis()));
        return out;
    }

    /** Nominatim allows 1 request per second for the whole app: wait our turn, but give up after ~5 s. */
    private synchronized void waitForNominatimSlot() {
        long wait = lastNominatimCall + 1100 - System.currentTimeMillis();
        if (wait > 5000) throw new OsmUnavailable("Place search is busy — please try again in a few seconds.");
        if (wait > 0) {
            try { Thread.sleep(wait); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        lastNominatimCall = System.currentTimeMillis();
    }

    // ======================= nearby facilities (Overpass) =======================

    /** Facilities within radiusKm of a point, plus the country and state the point is in. Cached for 24 hours. */
    public Nearby nearby(double lat, double lon, int radiusKm) {
        // Round to ~1 km so nearby users share cached results.
        String key = String.format(Locale.ROOT, "%.2f,%.2f,%d", lat, lon, radiusKm);
        CacheEntry<Nearby> hit = nearbyCache.get(key);
        if (hit != null && hit.expires() > System.currentTimeMillis()) return hit.value();

        countOverpassRequest();
        double clat = Math.round(lat * 100) / 100.0, clon = Math.round(lon * 100) / 100.0;
        int r = radiusKm * 1000;
        String around = String.format(Locale.ROOT, "(around:%d,%.5f,%.5f)", r, clat, clon);
        String q = String.format(Locale.ROOT, """
                [out:json][timeout:25];
                is_in(%.5f,%.5f)->.a;
                area.a["boundary"="administrative"]["admin_level"~"^(2|4)$"];
                out tags;
                (
                  nwr["amenity"~"^(hospital|clinic|doctors|pharmacy|dentist)$"]%s;
                  nwr["healthcare"~"^(hospital|clinic|doctor|centre|pharmacy|laboratory|dentist|birthing_centre|psychotherapist|rehabilitation)$"]%s;
                );
                out center tags 300;
                """, clat, clon, around, around);
        String body = post(overpassUrl, "data=" + URLEncoder.encode(q, StandardCharsets.UTF_8));
        Nearby result = parseOverpass(body);
        nearbyCache.put(key, new CacheEntry<>(result, System.currentTimeMillis() + Duration.ofHours(24).toMillis()));
        return result;
    }

    private synchronized void countOverpassRequest() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (!today.equals(overpassDay)) { overpassDay = today; overpassCount = 0; }
        if (overpassCount >= overpassDailyLimit)
            throw new OsmUnavailable("Today's limit for live map searches has been reached.");
        overpassCount++;
    }

    @SuppressWarnings("unchecked")
    Nearby parseOverpass(String body) {
        Map<String, Object> root = Json.parseObject(body);
        String cc = "", country = "", state = "";
        List<Facility> facilities = new ArrayList<>();
        if (root.get("elements") instanceof List<?> els) {
            for (Object o : els) {
                if (!(o instanceof Map)) continue;
                Map<String, Object> e = (Map<String, Object>) o;
                Map<String, Object> tags = e.get("tags") instanceof Map<?, ?> t ? (Map<String, Object>) t : Map.of();
                String type = Json.str(e, "type", "");
                if (type.equals("area")) {
                    String level = Json.str(tags, "admin_level", "");
                    if (level.equals("2")) {
                        cc = Json.str(tags, "ISO3166-1:alpha2", Json.str(tags, "ISO3166-1", cc));
                        country = Json.str(tags, "name:en", Json.str(tags, "name", country));
                    } else if (level.equals("4") && state.isEmpty()) {
                        state = Json.str(tags, "name:en", Json.str(tags, "name", ""));
                    }
                    continue;
                }
                Facility f = toFacility(type, e, tags);
                if (f != null) facilities.add(f);
            }
        }
        return new Nearby(cc.toUpperCase(Locale.ROOT), country, state, facilities);
    }

    private static Facility toFacility(String osmType, Map<String, Object> e, Map<String, Object> tags) {
        String name = Json.str(tags, "name", Json.str(tags, "name:en", "")).trim();
        if (name.isEmpty()) return null;
        double lat = Json.num(e, "lat", Double.NaN), lon = Json.num(e, "lon", Double.NaN);
        if (Double.isNaN(lat) && e.get("center") instanceof Map<?, ?> c) {
            Object la = c.get("lat"), lo = c.get("lon");
            if (la instanceof Number a && lo instanceof Number b) { lat = a.doubleValue(); lon = b.doubleValue(); }
        }
        if (!Geo.validLatLon(lat, lon)) return null;

        String amenity = Json.str(tags, "amenity", ""), hc = Json.str(tags, "healthcare", "");
        String speciality = Json.str(tags, "healthcare:speciality", "").toLowerCase(Locale.ROOT);
        String type;
        if (amenity.equals("pharmacy") || hc.equals("pharmacy")) type = "Pharmacy";
        else if (amenity.equals("dentist") || hc.equals("dentist")) type = "Dentist";
        else if (hc.equals("laboratory")) type = "Laboratory";
        else if (hc.equals("psychotherapist") || speciality.contains("psychiatry")) type = "Mental health";
        else if (hc.equals("birthing_centre") || speciality.matches(".*(obstetric|gynaecolog|maternity).*") && !amenity.equals("hospital")) type = "Maternity";
        else if (amenity.equals("hospital") || hc.equals("hospital")) type = speciality.equals("paediatrics") ? "Children's" : "Hospital";
        else if (amenity.equals("doctors") || hc.equals("doctor")) type = "Doctor";
        else type = "Clinic";

        String opType = Json.str(tags, "operator:type", "").toLowerCase(Locale.ROOT);
        String ownership = switch (opType) {
            case "government", "public" -> "Public";
            case "private", "business" -> "Private";
            case "religious", "community", "ngo", "charitable", "non_profit" -> "Faith-based / NGO";
            default -> "Not stated";
        };

        List<String> services = new ArrayList<>();
        boolean er = "yes".equals(Json.str(tags, "emergency", ""));
        if (er) services.add("Emergency");
        if (!speciality.isBlank())
            for (String sp : speciality.split(";")) {
                String t = sp.trim().replace('_', ' ');
                if (!t.isEmpty() && services.size() < 10) services.add(Character.toUpperCase(t.charAt(0)) + t.substring(1));
            }

        String street = Json.str(tags, "addr:street", ""), num = Json.str(tags, "addr:housenumber", "");
        String place = Json.str(tags, "addr:suburb", Json.str(tags, "addr:city", ""));
        String location = String.join(", ", List.of((num + " " + street).trim(), place).stream().filter(x -> !x.isBlank()).toList());

        String operator = Json.str(tags, "operator", "");
        return new Facility("osm-" + osmType + "-" + Json.str(e, "id", "0"), name, type, ownership, place, location, lat, lon, er,
                services, operator.isBlank() ? "" : "Operated by " + operator + ".", "osm",
                Json.str(tags, "phone", Json.str(tags, "contact:phone", "")),
                Json.str(tags, "website", Json.str(tags, "contact:website", "")),
                Json.str(tags, "opening_hours", ""), 0);
    }

    // ======================= HTTP =======================

    private String get(String url) {
        return send(HttpRequest.newBuilder(URI.create(url)).GET());
    }

    /** Backup Overpass servers, tried in order if the main one can't be reached. */
    private static final List<String> OVERPASS_BACKUPS = List.of(
            "https://overpass.kumi.systems/api/interpreter",
            "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
            "https://overpass.private.coffee/api/interpreter");

    private String post(String url, String form) {
        List<String> urls = new ArrayList<>(List.of(url));
        if (url.contains("overpass-api.de")) urls.addAll(OVERPASS_BACKUPS);
        OsmUnavailable last = null;
        for (String u : urls) {
            try {
                String body = send(HttpRequest.newBuilder(URI.create(u))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form)));
                if (body.trim().startsWith("{")) return body;
                String start = body.trim();
                throw new OsmUnavailable("Unexpected reply: " + start.substring(0, Math.min(120, start.length())).replaceAll("\\s+", " "));
            } catch (OsmUnavailable e) {
                System.err.println("Overpass server " + u + " failed: " + e.getMessage());
                last = e;
            }
        }
        throw last;
    }

    private String send(HttpRequest.Builder b) {
        try {
            HttpResponse<String> res = http.send(b.timeout(Duration.ofSeconds(35)).header("User-Agent", userAgent)
                    .header("Accept", "application/json").build(), HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 429) throw new OsmUnavailable("The map service is busy — please try again shortly.");
            if (res.statusCode() >= 400) throw new OsmUnavailable("The map service returned an error (" + res.statusCode() + ").");
            return res.body();
        } catch (OsmUnavailable e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OsmUnavailable("Request interrupted.");
        } catch (Exception e) {
            System.err.println("Map service request failed: " + e);
            throw new OsmUnavailable("Couldn't reach the map service.");
        }
    }
}
