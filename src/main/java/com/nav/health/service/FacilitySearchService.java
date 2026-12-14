package com.nav.health.service;

import com.nav.health.Geo;
import com.nav.health.model.Facility;
import com.nav.health.store.FacilityRepository;

import java.util.*;

/**
 * Finds facilities near any point in the world by combining:
 *  1. live OpenStreetMap data (OsmService), and
 *  2. the app's own facilities (built-in Lagos list + community additions).
 * If live data is unavailable, it falls back to the app's own facilities and says so.
 */
public final class FacilitySearchService {
    private final OsmService osm;
    private final FacilityRepository facilities;

    public FacilitySearchService(OsmService osm, FacilityRepository facilities) {
        this.osm = osm;
        this.facilities = facilities;
    }

    /** Everything known about the area around a point, before filtering. */
    public record Area(String countryCode, String countryName, String state, List<Facility> all,
                       boolean live, String notice) {}

    public Area area(double lat, double lon, int radiusKm) {
        List<Facility> own = facilities.near(lat, lon, radiusKm);
        try {
            OsmService.Nearby n = osm.nearby(lat, lon, radiusKm);
            List<Facility> merged = new ArrayList<>(own);
            for (Facility f : n.facilities()) if (!duplicatesOwn(f, own)) merged.add(f);
            return new Area(n.countryCode(), n.countryName(), n.state(), merged, true, "");
        } catch (OsmService.OsmUnavailable e) {
            return new Area("", "", "", own, false,
                    e.getMessage() + " Showing only facilities saved in this app.");
        }
    }

    /** Drop an OpenStreetMap entry if the app already has the same facility (similar name, within 1.5 km). */
    private static boolean duplicatesOwn(Facility f, List<Facility> own) {
        String a = norm(f.name());
        for (Facility o : own) {
            String b = norm(o.name());
            if (a.length() < 4 || b.length() < 4) continue;
            if ((a.contains(b) || b.contains(a) || firstWords(a).equals(firstWords(b)))
                    && Geo.km(f.lat(), f.lon(), o.lat(), o.lon()) < 1.5) return true;
        }
        return false;
    }

    private static String norm(String s) { return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", "").replaceAll("\\s+", " ").trim(); }

    private static String firstWords(String s) {
        String[] w = s.split(" ");
        return w.length >= 3 ? w[0] + " " + w[1] + " " + w[2] : s;
    }

    /** Filter, add distance, and sort by distance. */
    public List<Map<String, Object>> filter(List<Facility> list, double lat, double lon, String query, Set<String> types,
                                            boolean emergencyOnly, String ownership) {
        String[] words = query == null ? new String[0] : query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Facility f : list) {
            if (!types.isEmpty() && !types.contains(f.type())) continue;
            if (emergencyOnly && !f.emergency24h()) continue;
            if (ownership != null && !ownership.isBlank() && !"all".equalsIgnoreCase(ownership)
                    && !f.ownership().equalsIgnoreCase(ownership)) continue;
            String hay = f.searchText();
            boolean ok = true;
            for (String w : words) if (!w.isBlank() && !hay.contains(w)) { ok = false; break; }
            if (!ok) continue;
            Map<String, Object> m = f.toJson();
            m.put("distanceKm", Math.round(Geo.km(lat, lon, f.lat(), f.lon()) * 10) / 10.0);
            out.add(m);
        }
        out.sort(Comparator.comparingDouble(m -> (Double) m.get("distanceKm")));
        return out;
    }
}
