package com.nav.health.model;

import com.nav.health.Json;

import java.util.*;

/**
 * A patient review of a facility. facilityName is stored too, because facilities from
 * OpenStreetMap are fetched live and aren't kept in the app's own files.
 * authorToken is never sent back to other users.
 */
public record Review(
        String id,
        String facilityId,
        String facilityName,
        int rating,
        List<String> aspects,
        String text,
        String authorToken,
        long createdAt
) implements Json.JsonWritable {

    /** Full form, used when saving to disk. */
    @Override
    public Map<String, Object> toJson() {
        Map<String, Object> m = publicJson(null);
        m.put("authorToken", authorToken);
        return m;
    }

    /** Form sent to the browser: hides the author token, but says whether the viewer wrote it. */
    public Map<String, Object> publicJson(String viewerToken) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("facilityId", facilityId);
        m.put("facilityName", facilityName);
        m.put("rating", rating);
        m.put("aspects", aspects);
        m.put("text", text);
        m.put("createdAt", createdAt);
        m.put("mine", viewerToken != null && !viewerToken.isBlank() && viewerToken.equals(authorToken));
        return m;
    }

    public static Review fromJson(Map<String, Object> m) {
        return new Review(
                Json.str(m, "id", UUID.randomUUID().toString()),
                Json.str(m, "facilityId", ""),
                Json.str(m, "facilityName", ""),
                (int) Json.num(m, "rating", 0),
                Json.strList(m, "aspects"),
                Json.str(m, "text", ""),
                Json.str(m, "authorToken", ""),
                (long) Json.num(m, "createdAt", 0));
    }
}
