package com.nav.health.service;

import com.nav.health.Geo;
import com.nav.health.Json;
import com.nav.health.model.Review;
import com.nav.health.store.ReviewRepository;

import java.util.*;

/** Translation, review summaries and the "Ask the guide" assistant, all built on ClaudeClient. */
public final class AiService {
    private final ClaudeClient claude;
    private final FacilitySearchService search;
    private final ReviewRepository reviews;

    public AiService(ClaudeClient claude, FacilitySearchService search, ReviewRepository reviews) {
        this.claude = claude;
        this.search = search;
        this.reviews = reviews;
    }

    public boolean enabled() { return claude.enabled(); }

    private static String lang(String l) { return Geo.LANGUAGES.contains(l) ? l : "English"; }

    /** kind: "review", "facility" or "guide". explain: add plain-language notes on medical terms. */
    public String translate(String text, String language, String kind, boolean explain) {
        String l = lang(language);
        String what = switch (kind == null ? "" : kind) {
            case "review" -> "a patient review of a health facility";
            case "facility" -> "health facility information";
            default -> "health-care guidance for patients";
        };
        String system = "You are a careful medical translator for patients. You translate " + what + " into " + l + ". "
                + "Keep meaning, tone, numbers, prices and phone numbers exactly. Keep proper names of facilities, streets and areas as written. "
                + "Use everyday words a patient would understand. Return only the translation, with no preamble.";
        if (explain) system += " After the translation, add a line containing only \"—\", then briefly explain in " + l
                + " any medical or hospital terms in the text in plain language (at most 4 bullets starting with \"- \").";
        return claude.complete(system, "<text>\n" + text + "\n</text>", 1500);
    }

    /** Translates several reviews in one request. Returns one translation per input, in order. */
    @SuppressWarnings("unchecked")
    public List<String> translateBatch(List<String> texts, String language) {
        String l = lang(language);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < texts.size(); i++) sb.append('[').append(i).append("] ").append(texts.get(i)).append("\n\n");
        String system = "Translate each patient review into " + l + ". Keep meaning, tone and numbers exactly; keep facility and place names as written. "
                + "If a review is already in " + l + ", return it unchanged. Return ONLY a JSON array of strings, one per review, in the same order.";
        String out = claude.complete(system, sb.toString(), 4000).replaceAll("^```(json)?|```$", "").trim();
        int a = out.indexOf('['), b = out.lastIndexOf(']');
        if (a < 0 || b < a) throw new ClaudeClient.AiException(502, "Couldn't read the translations — please try again.");
        Object parsed = Json.parse(out.substring(a, b + 1));
        List<String> res = new ArrayList<>();
        if (parsed instanceof List<?> list) for (Object o : list) res.add(String.valueOf(o));
        while (res.size() < texts.size()) res.add("");
        return res.subList(0, texts.size());
    }

    public String summariseReviews(String facilityId, String language) {
        String facilityName = search.nameOf(facilityId).orElseThrow(() -> new IllegalArgumentException("Unknown facility"));
        List<Review> list = reviews.forFacility(facilityId);
        if (list.isEmpty()) return "There are no reviews to summarise yet.";
        StringBuilder data = new StringBuilder();
        for (Review r : list.subList(0, Math.min(60, list.size()))) {
            data.append("- ").append(r.rating()).append("/5");
            if (!r.aspects().isEmpty()) data.append(" [").append(String.join(", ", r.aspects())).append(']');
            data.append(": ").append(r.text().isBlank() ? "(no text)" : r.text()).append('\n');
        }
        String l = lang(language);
        String system = "You summarise patient reviews of a health facility for someone deciding where to go. Write entirely in " + l + ". "
                + "Give: one sentence overall impression; 2–4 short bullet points (\"- \") on what patients praise and complain about "
                + "(waiting time, staff, cost, cleanliness); one practical tip for a first visit if the reviews suggest one. "
                + "Don't invent facts beyond the reviews. Under 140 words. Plain text.";
        return claude.complete(system, "Facility: " + facilityName + "\n" + list.size() + " reviews (various languages):\n" + data, 800);
    }

    /**
     * The care-guide chat. history: [{role:"user"|"assistant", content:"..."}], ending with the user's question.
     * lat/lon/placeLabel: where the user is searching, so the guide can find nearby facilities and the right emergency number.
     */
    public String ask(List<Map<String, Object>> history, String language, double lat, double lon, String placeLabel, int radiusKm) {
        String l = lang(language);
        FacilitySearchService.Area area = search.area(lat, lon, radiusKm);
        EmergencyNumbers.Info em = EmergencyNumbers.forCountry(area.countryCode(), area.state());
        String emergencyLine = em.known()
                ? "The local medical emergency number is " + em.call() + (em.also().isBlank() ? "" : " (also: " + em.also() + ")") + "."
                : "The local emergency number is not known; tell the user to call their local emergency number (in many countries 112 works from mobile phones).";
        String countryNote = "NG".equals(area.countryCode())
                ? "In Nigeria: insurance includes NHIA, HMOs and state schemes such as Ilera Eko (Lagos, run by LASHMA); under the National Health Act 2014 (s.20) emergency treatment may not be refused."
                : "Insurance schemes, costs and patient rights differ by country; describe them generally unless you are confident about this country, and suggest checking with local health authorities.";

        String system = """
                You are "Nav", a friendly health-care navigation guide. You help people anywhere in the world choose the right level of care, \
                find facilities, prepare for visits, understand how hospitals usually work, costs, insurance, referrals and patient rights.
                Where the user is searching: %s (country code: %s%s).
                %s
                %s
                Rules:
                - Always reply in %s. Keep facility names as written.
                - You don't diagnose or prescribe. Explain options and the right level of care.
                - If anything sounds like an emergency (chest pain, breathing difficulty, stroke signs, seizure, unconsciousness, heavy bleeding, \
                serious injury, pregnancy danger signs, very sick child, poisoning, thoughts of suicide or harming others), say first and clearly \
                to call the emergency number above or go to the nearest 24-hour emergency unit now.
                - To recommend specific places, call the search_facilities tool and only name facilities it returns. Say distances are \
                straight-line and approximate, and suggest calling ahead. Use phone numbers or opening hours only if the tool returns them, \
                and say they come from OpenStreetMap. Never invent phone numbers, prices or opening hours.
                - Be concise: short paragraphs or "- " bullets, under 180 words unless asked for more.""".formatted(
                placeLabel == null || placeLabel.isBlank() ? "unknown place" : placeLabel,
                area.countryCode().isBlank() ? "unknown" : area.countryCode(),
                area.state().isBlank() ? "" : ", region: " + area.state(),
                emergencyLine, countryNote, l);

        List<Map<String, Object>> msgs = new ArrayList<>();
        for (Map<String, Object> m : history) {
            String role = Json.str(m, "role", "");
            String content = Json.str(m, "content", "").trim();
            if ((role.equals("user") || role.equals("assistant")) && !content.isEmpty())
                msgs.add(ClaudeClient.msg(role, content.length() > 4000 ? content.substring(0, 4000) : content));
        }
        if (msgs.size() > 20) msgs = new ArrayList<>(msgs.subList(msgs.size() - 20, msgs.size()));
        while (!msgs.isEmpty() && !"user".equals(msgs.get(0).get("role"))) msgs.remove(0);
        if (msgs.isEmpty() || !"user".equals(msgs.get(msgs.size() - 1).get("role")))
            throw new IllegalArgumentException("The conversation must end with a question.");

        Map<String, Object> props = new LinkedHashMap<>();
        props.put("query", Map.of("type", "string", "description", "Words to match against name, services or location, e.g. 'maternity', 'children'. Optional."));
        props.put("type", Map.of("type", "string", "description", "Optional facility type, one of: " + String.join(", ", Geo.TYPES)));
        props.put("emergency24h", Map.of("type", "boolean", "description", "Only facilities with a 24-hour emergency unit"));
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", props);

        ClaudeClient.Tool tool = new ClaudeClient.Tool("search_facilities",
                "Search health facilities within " + radiusKm + " km of where the user is searching. Returns up to 6 matches sorted by straight-line distance.",
                schema,
                input -> {
                    String type = Json.str(input, "type", "");
                    Set<String> types = type.isBlank() ? Set.of() : Set.of(type);
                    String q = Json.str(input, "query", "");
                    // Match any word, so a short query like "children hospital" still finds results.
                    List<Map<String, Object>> results = new ArrayList<>();
                    Set<Object> seen = new HashSet<>();
                    for (String w : q.isBlank() ? new String[]{""} : q.split("\\s+"))
                        for (Map<String, Object> f : search.filter(area.all(), lat, lon, w, types, Json.bool(input, "emergency24h"), "all"))
                            if (seen.add(f.get("id"))) results.add(f);
                    results.sort(Comparator.comparingDouble(m -> (Double) m.get("distanceKm")));
                    List<Map<String, Object>> slim = new ArrayList<>();
                    for (Map<String, Object> f : results.subList(0, Math.min(6, results.size()))) {
                        Map<String, Object> s2 = new LinkedHashMap<>();
                        for (String k : List.of("name", "type", "ownership", "location", "emergency24h", "services", "distanceKm",
                                "reviewCount", "avgRating", "source", "phone", "openingHours")) {
                            Object v = f.get(k);
                            if (v != null && !"".equals(v)) s2.put(k, v);
                        }
                        slim.add(s2);
                    }
                    Map<String, Object> out = new LinkedHashMap<>();
                    out.put("results", slim);
                    if (!area.live()) out.put("note", "Live map data unavailable; only facilities saved in the app were searched.");
                    return out;
                });
        return claude.chat(system, msgs, List.of(tool), 1200);
    }
}
