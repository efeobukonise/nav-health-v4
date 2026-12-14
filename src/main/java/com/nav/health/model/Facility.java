package com.nav.health.model;

import com.nav.health.Json;

import java.util.*;

/**
 * A health facility. source is "curated" (built-in starting list), "community" (added by a user)
 * or "osm" (fetched live from OpenStreetMap).
 */
public record Facility(
        String id,
        String name,
        String type,
        String ownership,
        String area,
        String location,
        double lat,
        double lon,
        boolean emergency24h,
        List<String> services,
        String about,
        String source,
        String phone,
        String website,
        String openingHours,
        long createdAt
) implements Json.JsonWritable {

    public boolean communityAdded() { return "community".equals(source); }

    /** Text used for keyword search. */
    public String searchText() {
        return String.join(" ", name, type, area, location, about, String.join(" ", services)).toLowerCase(Locale.ROOT);
    }

    @Override
    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("type", type);
        m.put("ownership", ownership);
        m.put("area", area);
        m.put("location", location);
        m.put("lat", lat);
        m.put("lon", lon);
        m.put("emergency24h", emergency24h);
        m.put("services", services);
        m.put("about", about);
        m.put("source", source);
        m.put("communityAdded", communityAdded());
        m.put("phone", phone);
        m.put("website", website);
        m.put("openingHours", openingHours);
        m.put("createdAt", createdAt);
        return m;
    }

    public static Facility fromJson(Map<String, Object> m) {
        String source = Json.str(m, "source", Json.bool(m, "communityAdded") ? "community" : "curated");
        return new Facility(
                Json.str(m, "id", UUID.randomUUID().toString()),
                Json.str(m, "name", ""),
                Json.str(m, "type", "Clinic"),
                Json.str(m, "ownership", "Private"),
                Json.str(m, "area", ""),
                Json.str(m, "location", ""),
                Json.num(m, "lat", 0),
                Json.num(m, "lon", 0),
                Json.bool(m, "emergency24h"),
                Json.strList(m, "services"),
                Json.str(m, "about", ""),
                source,
                Json.str(m, "phone", ""),
                Json.str(m, "website", ""),
                Json.str(m, "openingHours", ""),
                (long) Json.num(m, "createdAt", 0));
    }
}
