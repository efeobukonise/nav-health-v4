package com.nav.health;

import java.util.*;

/** Facility types, search distances, the default starting location and distance maths. */
public final class Geo {
    private Geo() {}

    /** Where the app starts before the user picks a place: Yaba, Lagos. */
    public static final double DEFAULT_LAT = 6.5095, DEFAULT_LON = 3.3711;
    public static final String DEFAULT_LABEL = "Yaba, Lagos, Nigeria";
    public static final String DEFAULT_COUNTRY = "NG";

    public static final List<String> TYPES = List.of(
            "Hospital", "Teaching hospital", "Children's", "Maternity", "Mental health", "Orthopaedic",
            "Infectious disease", "Specialist", "Clinic", "Doctor", "Dentist", "Pharmacy", "Laboratory",
            "Primary health centre");


    /** Search radius options in kilometres. */
    public static final List<Integer> RADII_KM = List.of(2, 5, 10, 20);

    public static boolean validLatLon(double lat, double lon) {
        return !Double.isNaN(lat) && !Double.isNaN(lon) && lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180;
    }

    /** Straight-line (great-circle) distance in kilometres, using the haversine formula. */
    public static double km(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371, dLat = Math.toRadians(lat2 - lat1), dLon = Math.toRadians(lon2 - lon1);
        double h = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.pow(Math.sin(dLon / 2), 2);
        return 2 * r * Math.asin(Math.sqrt(h));
    }
}
