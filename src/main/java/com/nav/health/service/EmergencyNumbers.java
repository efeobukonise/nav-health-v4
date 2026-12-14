package com.nav.health.service;

import java.util.*;

/**
 * Medical emergency numbers by country (ISO 3166-1 alpha-2 code).
 * Source: Wikipedia, "List of emergency telephone numbers" (retrieved December 2026).
 * "call" is the number to show first for a medical emergency; "also" lists other numbers that work.
 * Countries not listed get a fallback message instead of a guessed number.
 */
public final class EmergencyNumbers {
    private EmergencyNumbers() {}

    public record Info(String countryCode, String call, String also, String note, boolean known) {
        public Map<String, Object> toJson() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("countryCode", countryCode);
            m.put("call", call);
            m.put("also", also);
            m.put("note", note);
            m.put("known", known);
            return m;
        }
    }

    private static final Map<String, String[]> TABLE = new HashMap<>();

    private static void put(String code, String call, String also) { TABLE.put(code, new String[]{call, also, ""}); }
    private static void put(String code, String call, String also, String note) { TABLE.put(code, new String[]{call, also, note}); }

    static {
        // ---- Africa ----
        put("NG", "112", "");
        put("GH", "193", "112");
        put("KE", "999", "112, 911");
        put("ZA", "10177", "112 from mobile phones");
        put("EG", "123", "112 from mobile phones");
        put("ET", "907", "911");
        put("TZ", "114", "112");
        put("UG", "911", "112");
        put("RW", "912", "112");
        put("CM", "119", "112");
        put("CI", "185", "");
        put("MA", "15", "112 from mobile phones");
        put("DZ", "14", "");
        put("TN", "190", "");
        put("ZM", "992", "112 from mobile phones");
        put("ZW", "994", "112 from mobile phones");
        put("BW", "997", "112 from mobile phones");
        put("AO", "112", "116");
        put("CD", "112", "");
        put("SD", "999", "");
        put("MZ", "117", "");
        put("MW", "998", "");
        put("BJ", "112", "");
        put("TG", "8200", "");
        put("LR", "911", "");
        put("SL", "999", "");
        put("GM", "116", "");
        put("BF", "112", "");
        put("ML", "15", "112");
        put("NE", "15", "");
        put("SO", "999", "");
        put("LY", "193", "");
        // ---- Americas ----
        put("US", "911", "");
        put("CA", "911", "");
        put("MX", "911", "");
        put("BR", "192", "");
        put("AR", "107", "911");
        put("CO", "123", "125");
        put("CL", "131", "");
        put("PE", "106", "911");
        put("JM", "110", "");
        put("TT", "811", "999, 911");
        // ---- Europe ----
        put("GB", "999", "112", "Call 111 for urgent health advice that is not an emergency.");
        put("IE", "112", "999");
        put("FR", "15", "112");
        put("DE", "112", "", "Call 116117 for medical help that is not an emergency.");
        put("ES", "112", "");
        put("IT", "112", "");
        put("PT", "112", "");
        put("NL", "112", "");
        put("BE", "112", "");
        put("CH", "144", "");
        put("AT", "144", "112");
        put("SE", "112", "", "Call 1177 for medical advice that is not an emergency.");
        put("NO", "113", "112");
        put("DK", "112", "");
        put("FI", "112", "");
        put("PL", "999", "112");
        put("GR", "166", "112");
        put("TR", "112", "911");
        put("RU", "103", "112");
        put("UA", "103", "112");
        put("RO", "112", "");
        put("CZ", "155", "112");
        put("HU", "104", "112");
        // ---- Asia and Oceania ----
        put("IN", "108", "112");
        put("PK", "1122", "115, or 112 from mobile phones");
        put("BD", "999", "");
        put("CN", "120", "");
        put("JP", "119", "");
        put("KR", "119", "");
        put("PH", "911", "112 from mobile phones");
        put("ID", "118", "119, 112");
        put("MY", "999", "112 from mobile phones");
        put("SG", "995", "112 or 911 from mobile phones");
        put("TH", "1669", "191, or 112 from mobile phones");
        put("VN", "115", "");
        put("AE", "998", "999");
        put("SA", "997", "911");
        put("QA", "999", "112 from mobile phones");
        put("IL", "101", "112 from mobile phones");
        put("AU", "000", "112 from mobile phones");
        put("NZ", "111", "");
        put("HK", "999", "112 from mobile phones");
        put("LK", "110", "");
        put("NP", "102", "112 from mobile phones");
        put("KW", "112", "");
        put("JO", "911", "112 from mobile phones");
        put("LB", "140", "112");
        put("IR", "115", "");
        put("IQ", "122", "112, 911");
    }

    /** state is the first-level region name (e.g. "Lagos"), used for local extra numbers. */
    public static Info forCountry(String countryCode, String state) {
        String cc = countryCode == null ? "" : countryCode.toUpperCase(Locale.ROOT);
        String[] row = TABLE.get(cc);
        if (row == null) {
            return new Info(cc, "", "",
                    "We don't have the emergency number for this country yet. Check the local number. In many countries, 112 also works from mobile phones.",
                    false);
        }
        String also = row[1];
        String note = row[2];
        if (cc.equals("NG") && state != null && state.toLowerCase(Locale.ROOT).contains("lagos")) {
            also = "767";
            note = "Lagos State emergency lines reach the State emergency centre and ambulance service (LASAMBUS).";
        }
        return new Info(cc, row[0], also, note, true);
    }

    public static int size() { return TABLE.size(); }
}
