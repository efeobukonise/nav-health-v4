package com.nav.health;

import com.nav.health.model.Facility;
import com.nav.health.service.EmergencyNumbers;
import com.nav.health.service.FacilitySearchService;
import com.nav.health.service.OsmService;
import com.nav.health.store.FacilityRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.Executors;

/**
 * Nav Health — finds health-care facilities near any place in the world.
 * Run it, then open http://localhost:8080 in a browser.
 *
 * Environment variables:
 *   PORT                      port to listen on (default 8080)
 *   NAV_DATA_DIR              folder for facilities.json (default ./data)
 *   NAV_CONTACT               your email or website, sent to OpenStreetMap services (required by their usage policy)
 *   NAV_OVERPASS_DAILY_LIMIT  max live facility searches per day (default 100)
 *   NAV_NOMINATIM_URL / NAV_OVERPASS_URL  use other OpenStreetMap servers
 */
public final class App {
    private final FacilityRepository facilities;
    /** Which website may call the API from a browser. "*" allows any; set NAV_ALLOWED_ORIGIN to your Netlify URL to lock it down. */
    private static final String ALLOWED_ORIGIN = Optional.ofNullable(System.getenv("NAV_ALLOWED_ORIGIN")).filter(v -> !v.isBlank()).orElse("*");
    private final OsmService osm;
    private final FacilitySearchService search;

    public App(Path dataDir, OsmService osm) {
        this.facilities = new FacilityRepository(dataDir);
        this.osm = osm;
        this.search = new FacilitySearchService(osm, facilities);
    }

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(Optional.ofNullable(System.getenv("PORT")).orElse("8080"));
        Path dataDir = Path.of(Optional.ofNullable(System.getenv("NAV_DATA_DIR")).orElse("data"));
        OsmService osm = OsmService.fromEnv();
        App app = new App(dataDir, osm);

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api/", app::handleApi);
        server.createContext("/", App::handleStatic);
        server.setExecutor(Executors.newFixedThreadPool(16));
        server.start();

        System.out.println("Nav Health is running at http://localhost:" + port);
        System.out.println("Data folder: " + dataDir.toAbsolutePath());
        if (!osm.contactSet())
            System.out.println("WARNING: set NAV_CONTACT to your email or website. OpenStreetMap's usage policy requires apps to identify themselves.");
    }

    // ======================= API =======================
    private void handleApi(HttpExchange ex) throws IOException {
        String method = ex.getRequestMethod();
        String path = ex.getRequestURI().getPath();
        Map<String, String> q = query(ex);
        // Allow the page to be hosted elsewhere (e.g. Netlify) and call this server.
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", ALLOWED_ORIGIN);
        ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
        ex.getResponseHeaders().set("Access-Control-Max-Age", "86400");
        try {
            if (method.equals("OPTIONS")) { send(ex, 204, ""); return; }

            if (method.equals("GET") && path.equals("/api/meta")) {
                Map<String, Object> m = new LinkedHashMap<>();
                Map<String, Object> def = new LinkedHashMap<>();
                def.put("label", Geo.DEFAULT_LABEL);
                def.put("lat", Geo.DEFAULT_LAT);
                def.put("lon", Geo.DEFAULT_LON);
                def.put("countryCode", Geo.DEFAULT_COUNTRY);
                m.put("defaultLocation", def);
                m.put("radiiKm", Geo.RADII_KM);
                m.put("types", Geo.TYPES);
                json(ex, 200, m);
                return;
            }

            if (method.equals("GET") && path.equals("/api/places")) {
                String text = q.getOrDefault("q", "").trim();
                if (text.length() < 2 || text.length() > 200) { error(ex, 400, "Type a place name (2–200 characters)."); return; }
                List<Object> out = new ArrayList<>();
                for (OsmService.Place p : osm.searchPlaces(text)) out.add(p.toJson());
                json(ex, 200, out);
                return;
            }

            if (method.equals("GET") && path.equals("/api/facilities")) {
                double lat = parseD(q.get("lat"), Geo.DEFAULT_LAT), lon = parseD(q.get("lon"), Geo.DEFAULT_LON);
                if (!Geo.validLatLon(lat, lon)) { error(ex, 400, "Invalid location."); return; }
                int radius = radius(q.get("radius"));
                Set<String> types = new HashSet<>();
                for (String t : q.getOrDefault("types", "").split(",")) if (!t.isBlank()) types.add(t.trim());
                FacilitySearchService.Area area = search.area(lat, lon, radius);
                Map<String, Object> out = new LinkedHashMap<>();
                Map<String, Object> place = new LinkedHashMap<>();
                place.put("countryCode", area.countryCode());
                place.put("countryName", area.countryName());
                place.put("state", area.state());
                out.put("place", place);
                out.put("emergency", EmergencyNumbers.forCountry(area.countryCode(), area.state()).toJson());
                out.put("live", area.live());
                out.put("notice", area.notice());
                out.put("radiusKm", radius);
                out.put("facilities", search.filter(area.all(), lat, lon, q.get("q"), types,
                        "true".equals(q.get("emergency")), q.getOrDefault("ownership", "all")));
                json(ex, 200, out);
                return;
            }

            if (method.equals("POST") && path.equals("/api/facilities")) {
                Map<String, Object> b = body(ex);
                String name = Json.str(b, "name", "").trim();
                if (name.length() < 3 || name.length() > 120) { error(ex, 400, "Please enter the facility's name (3–120 characters)."); return; }
                double lat = Json.num(b, "lat", Double.NaN), lon = Json.num(b, "lon", Double.NaN);
                if (!Geo.validLatLon(lat, lon)) { error(ex, 400, "Choose a location first."); return; }
                String type = Json.str(b, "type", "Clinic");
                if (!Geo.TYPES.contains(type)) type = "Clinic";
                String own = Json.str(b, "ownership", "Private");
                if (!List.of("Public", "Private", "Faith-based / NGO").contains(own)) own = "Private";
                List<String> svc = Json.strList(b, "services").stream().map(String::trim).filter(s -> !s.isEmpty())
                        .map(s -> s.length() > 60 ? s.substring(0, 60) : s).limit(12).toList();
                String loc = clip(Json.str(b, "location", "").trim(), 160);
                String areaLabel = clip(Json.str(b, "areaLabel", "").trim(), 80);
                Facility f = facilities.addCommunity(name, type, own, areaLabel, loc, lat, lon, Json.bool(b, "emergency24h"), svc);
                json(ex, 201, f.toJson());
                return;
            }

            error(ex, 404, "No such endpoint.");
        } catch (OsmService.OsmUnavailable e) {
            error(ex, 503, e.getMessage());
        } catch (IllegalArgumentException e) {
            error(ex, 400, e.getMessage());
        } catch (Exception e) {
            e.printStackTrace();
            error(ex, 500, "Something went wrong on the server.");
        }
    }

    // ======================= static files =======================
    private static final Map<String, String> MIME = Map.of(
            "html", "text/html; charset=utf-8", "js", "text/javascript; charset=utf-8",
            "css", "text/css; charset=utf-8", "svg", "image/svg+xml", "png", "image/png",
            "ico", "image/x-icon", "json", "application/json");

    private static void handleStatic(HttpExchange ex) throws IOException {
        String path = ex.getRequestURI().getPath();
        if (path.equals("/") || path.isEmpty()) path = "/index.html";
        if (path.contains("..")) { send(ex, 400, "Bad path"); return; }
        try (InputStream in = App.class.getResourceAsStream("/static" + path)) {
            if (in == null) { send(ex, 404, "Not found"); return; }
            byte[] bytes = in.readAllBytes();
            String ext = path.substring(path.lastIndexOf('.') + 1);
            ex.getResponseHeaders().set("Content-Type", MIME.getOrDefault(ext, "application/octet-stream"));
            ex.getResponseHeaders().set("Cache-Control", "no-cache");
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
        }
    }

    // ======================= helpers =======================
    private static double parseD(String s, double def) {
        try { return s == null || s.isBlank() ? def : Double.parseDouble(s); } catch (NumberFormatException e) { return Double.NaN; }
    }

    private static int radius(String s) {
        try { int r = Integer.parseInt(s); return Geo.RADII_KM.contains(r) ? r : 5; } catch (Exception e) { return 5; }
    }

    private static String clip(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }

    private static Map<String, Object> body(HttpExchange ex) throws IOException {
        byte[] raw = ex.getRequestBody().readNBytes(200_000);
        String s = new String(raw, StandardCharsets.UTF_8);
        return s.isBlank() ? new LinkedHashMap<>() : Json.parseObject(s);
    }

    private static Map<String, String> query(HttpExchange ex) {
        Map<String, String> m = new HashMap<>();
        String raw = ex.getRequestURI().getRawQuery();
        if (raw == null) return m;
        for (String part : raw.split("&")) {
            int i = part.indexOf('=');
            if (i < 0) m.put(URLDecoder.decode(part, StandardCharsets.UTF_8), "");
            else m.put(URLDecoder.decode(part.substring(0, i), StandardCharsets.UTF_8),
                    URLDecoder.decode(part.substring(i + 1), StandardCharsets.UTF_8));
        }
        return m;
    }

    private static void json(HttpExchange ex, int status, Object body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        send(ex, status, Json.write(body));
    }

    private static void error(HttpExchange ex, int status, String message) throws IOException {
        json(ex, status, Map.of("error", message == null ? "Error" : message));
    }

    private static void send(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(status, status == 204 ? -1 : bytes.length);
        if (status != 204) try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
        else ex.close();
    }
}
