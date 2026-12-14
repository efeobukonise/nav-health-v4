package com.nav.health.store;

import com.nav.health.Geo;
import com.nav.health.model.Facility;

import java.nio.file.Path;
import java.util.*;

/**
 * The app's own facilities: a built-in starting list for Lagos, plus facilities added by users anywhere
 * in the world (saved to disk). Live facilities from OpenStreetMap are handled by OsmService.
 * Positions of built-in facilities are approximate; details should be confirmed with each facility.
 */
public final class FacilityRepository {
    private final List<Facility> base = new ArrayList<>();
    private final List<Facility> community;
    private final JsonFileStore<Facility> store;

    public FacilityRepository(Path dataDir) {
        this.store = new JsonFileStore<>(dataDir.resolve("facilities.json"), Facility::fromJson);
        this.community = new ArrayList<>(store.load());
        seed();
    }

    private void add(String id, String name, String type, String own, String area, String loc,
                     double lat, double lon, boolean er, String about, String... services) {
        base.add(new Facility(id, name, type, own, area, loc, lat, lon, er, List.of(services), about, "curated", "", "", "", 0));
    }

    private void seed() {
        add("luth", "Lagos University Teaching Hospital (LUTH)", "Teaching hospital", "Public", "Surulere", "Idi-Araba", 6.5175, 3.3550, true,
                "Federal teaching hospital and major referral centre. Most specialist clinics need a referral letter; emergencies are seen directly.",
                "Emergency", "Specialist clinics", "Surgery", "Maternity", "Paediatrics", "Oncology", "Dialysis", "Laboratory");
        add("lasuth", "Lagos State University Teaching Hospital (LASUTH)", "Teaching hospital", "Public", "Ikeja", "Ikeja", 6.5960, 3.3530, true,
                "Lagos State teaching hospital and referral centre for the mainland. Hosts a LASAMBUS ambulance base.",
                "Emergency", "Specialist clinics", "Surgery", "Maternity", "Paediatrics", "Burns & trauma", "Laboratory");
        add("fmceb", "Federal Medical Centre, Ebute-Metta", "Hospital", "Public", "Ebute-Metta", "Ebute-Metta", 6.4850, 3.3800, true,
                "Federal tertiary hospital serving central Lagos mainland.",
                "Emergency", "General outpatient", "Surgery", "Maternity", "Paediatrics", "Laboratory");
        add("gbagada", "General Hospital Gbagada", "Hospital", "Public", "Gbagada", "Gbagada", 6.5530, 3.3880, true,
                "Lagos State general hospital — a common first stop when you need hospital care on the mainland.",
                "Emergency", "General outpatient", "Maternity", "Paediatrics", "Surgery");
        add("ghlagos", "General Hospital Lagos (Odan)", "Hospital", "Public", "Lagos Island", "Odan, Lagos Island", 6.4560, 3.3920, true,
                "Lagos State general hospital on Lagos Island. Hosts a LASAMBUS ambulance base.",
                "Emergency", "General outpatient", "Surgery", "Laboratory");
        add("massey", "Massey Street Children's Hospital", "Children's", "Public", "Lagos Island", "Massey Street, Lagos Island", 6.4590, 3.3950, true,
                "Lagos State hospital dedicated to children.",
                "Paediatric emergency", "Children's outpatient", "Immunisation");
        add("limh", "Lagos Island Maternity Hospital", "Maternity", "Public", "Lagos Island", "Lagos Island", 6.4520, 3.3975, true,
                "Lagos State maternity hospital.",
                "Antenatal care", "Delivery", "Obstetric emergency", "Newborn care", "Family planning");
        add("fnph", "Federal Neuro-Psychiatric Hospital, Yaba", "Mental health", "Public", "Yaba", "Yaba", 6.5070, 3.3770, true,
                "Federal specialist hospital for mental health and substance use care.",
                "Psychiatric emergency", "Mental health outpatient", "Addiction treatment", "Child & adolescent mental health");
        add("mainland", "Mainland Hospital, Yaba (Infectious Diseases)", "Infectious disease", "Public", "Yaba", "Yaba", 6.5050, 3.3750, false,
                "Lagos State specialist hospital for infectious diseases.",
                "Infectious disease care", "TB services", "Isolation");
        add("nara", "68 Nigerian Army Reference Hospital, Yaba", "Hospital", "Public", "Yaba", "Yaba", 6.5040, 3.3790, true,
                "Military hospital that also treats civilians.",
                "Emergency", "General outpatient", "Surgery", "Laboratory");
        add("igbobi", "National Orthopaedic Hospital, Igbobi", "Orthopaedic", "Public", "Yaba", "Igbobi", 6.5330, 3.3700, true,
                "Federal specialist hospital for bones, joints and injuries.",
                "Bone & fracture emergency", "Orthopaedic surgery", "Physiotherapy", "Prosthetics");
        add("isolo", "General Hospital Isolo", "Hospital", "Public", "Isolo / Oshodi", "Isolo", 6.5340, 3.3240, true,
                "Lagos State general hospital.",
                "Emergency", "General outpatient", "Maternity", "Paediatrics");
        add("alimosho", "General Hospital Alimosho, Igando", "Hospital", "Public", "Alimosho / Igando", "Igando", 6.5520, 3.2440, true,
                "Lagos State general hospital serving Alimosho.",
                "Emergency", "General outpatient", "Maternity", "Paediatrics");
        add("ikorodu", "General Hospital Ikorodu", "Hospital", "Public", "Ikorodu", "Ikorodu", 6.6190, 3.5080, true,
                "Lagos State general hospital. Hosts a LASAMBUS ambulance base.",
                "Emergency", "General outpatient", "Maternity", "Paediatrics");
        add("badagry", "General Hospital Badagry", "Hospital", "Public", "Badagry", "Badagry", 6.4170, 2.8850, true,
                "Lagos State general hospital. Hosts a LASAMBUS ambulance base.",
                "Emergency", "General outpatient", "Maternity");
        add("reddington", "Reddington Hospital", "Hospital", "Private", "Victoria Island", "Victoria Island", 6.4300, 3.4210, true,
                "Private multi-specialty hospital.",
                "Emergency", "Cardiology", "Specialist clinics", "Imaging", "Laboratory");
        add("lagoon", "Lagoon Hospitals, Ikoyi", "Hospital", "Private", "Ikoyi", "Ikoyi", 6.4510, 3.4350, true,
                "Private hospital group; this is its Ikoyi site.",
                "Emergency", "Specialist clinics", "Maternity", "Paediatrics", "Imaging");
        add("evercare", "Evercare Hospital Lekki", "Hospital", "Private", "Lekki", "Lekki Phase 1", 6.4430, 3.4740, true,
                "Private multi-specialty hospital.",
                "Emergency", "ICU", "Cardiology", "Oncology", "Maternity", "Imaging");
        add("stnic", "St. Nicholas Hospital", "Hospital", "Private", "Lagos Island", "Lagos Island", 6.4540, 3.3930, true,
                "Private hospital on Lagos Island.",
                "Emergency", "Kidney care & dialysis", "Surgery", "Specialist clinics");
        add("eko", "Eko Hospital", "Hospital", "Private", "Ikeja", "Ikeja", 6.5850, 3.3620, true,
                "Private hospital in Ikeja.",
                "Emergency", "Specialist clinics", "Surgery", "Maternity");
        add("duchess", "Duchess International Hospital", "Hospital", "Private", "Ikeja", "GRA Ikeja", 6.5780, 3.3530, true,
                "Private multi-specialty hospital.",
                "Emergency", "Specialist clinics", "Surgery", "Imaging", "Maternity");
    }

    public synchronized List<Facility> all() {
        List<Facility> out = new ArrayList<>(base);
        out.addAll(community);
        return out;
    }

    public synchronized Optional<Facility> byId(String id) {
        return all().stream().filter(f -> f.id().equals(id)).findFirst();
    }

    /** Adds a user-submitted facility at the given position (the centre of the user's current search area). */
    public synchronized Facility addCommunity(String name, String type, String ownership, String areaLabel,
                                              String location, double lat, double lon, boolean er, List<String> services) {
        Facility f = new Facility("c-" + UUID.randomUUID().toString().substring(0, 8), name, type, ownership,
                areaLabel, location.isBlank() ? areaLabel : location, lat, lon,
                er, services, "", "community", "", "", "", System.currentTimeMillis());
        community.add(f);
        store.save(community);
        return f;
    }

    /** Built-in and community facilities within radiusKm of a point. */
    public List<Facility> near(double lat, double lon, double radiusKm) {
        List<Facility> out = new ArrayList<>();
        for (Facility f : all()) if (Geo.km(lat, lon, f.lat(), f.lon()) <= radiusKm) out.add(f);
        return out;
    }
}
