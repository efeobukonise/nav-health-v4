package com.nav.health.service;

import java.util.*;

/**
 * Rule-based "Where should I go?" helper. It does not diagnose: it picks the most urgent
 * level of care among the signs the user ticked, and suggests matching facility types.
 */
public final class TriageService {

    public enum Level { EMERGENCY, URGENT, CLINIC, SELF_CARE }

    public record Sign(String key, String label) {}
    public record Group(String title, Level level, List<Sign> signs) {}

    public static final List<Group> GROUPS = List.of(
            new Group("Emergency signs", Level.EMERGENCY, List.of(
                    new Sign("chest", "Chest pain or pressure, especially spreading to arm, jaw or back"),
                    new Sign("breath", "Severe difficulty breathing, lips turning blue, can't speak in full sentences"),
                    new Sign("stroke", "Face drooping, arm weakness, slurred speech — sudden"),
                    new Sign("unconscious", "Fainted and not waking properly, very confused, or a seizure"),
                    new Sign("bleed", "Heavy bleeding that won't stop with pressure"),
                    new Sign("trauma", "Serious injury — road crash, fall from height, deep wound, gunshot, bad burn"),
                    new Sign("preg", "Pregnant with bleeding, severe belly pain, fits, or baby not moving"),
                    new Sign("child", "Child: very drowsy, floppy, fitting, not drinking, or fast/struggling breathing"),
                    new Sign("poison", "Swallowed poison or too much medicine"),
                    new Sign("harm", "Thoughts of ending life or hurting someone, right now"))),
            new Group("See a doctor today", Level.URGENT, List.of(
                    new Sign("fever", "High fever for more than 2 days, or fever with severe headache/stiff neck"),
                    new Sign("vomit", "Repeated vomiting or diarrhoea and can't keep fluids down"),
                    new Sign("pain", "Severe pain that isn't easing (belly, ear, tooth, back)"),
                    new Sign("infant", "Baby under 3 months with any fever"),
                    new Sign("wound", "Wound looks infected — red, hot, swelling, pus"),
                    new Sign("mental", "Feeling unable to cope, very low or very anxious, but safe right now"))),
            new Group("Book an appointment", Level.CLINIC, List.of(
                    new Sign("ongoing", "Symptoms lasting more than 1–2 weeks"),
                    new Sign("chronic", "Check-up for blood pressure, diabetes, or other ongoing condition"),
                    new Sign("antenatal", "Pregnancy check-up / antenatal booking"),
                    new Sign("vaccine", "Vaccination, family planning, or a screening test"),
                    new Sign("referral", "Need a referral letter to a specialist"))),
            new Group("Pharmacy may be enough", Level.SELF_CARE, List.of(
                    new Sign("cold", "Mild cold, cough or sore throat — otherwise well"),
                    new Sign("minor", "Minor cut, mild headache, mild rash or heartburn"),
                    new Sign("refill", "Repeat prescription you already use"))));

    public List<Map<String, Object>> questions() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Group g : GROUPS) {
            List<Map<String, Object>> signs = new ArrayList<>();
            for (Sign s : g.signs()) signs.add(Map.of("key", s.key(), "label", s.label()));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("title", g.title());
            m.put("level", g.level().name());
            m.put("signs", signs);
            out.add(m);
        }
        return out;
    }

    /**
     * Returns the advice for the most urgent level among the ticked sign keys.
     * countryCode and state are where the user is searching, so the right emergency number is shown.
     */
    public Map<String, Object> assess(Collection<String> tickedKeys, String countryCode, String state) {
        EmergencyNumbers.Info em = EmergencyNumbers.forCountry(countryCode, state);
        boolean nigeria = "NG".equalsIgnoreCase(countryCode);
        Set<String> ticked = new HashSet<>(tickedKeys);
        Level level = null;
        for (Group g : GROUPS) {
            for (Sign s : g.signs()) if (ticked.contains(s.key())) { level = g.level(); break; }
            if (level != null) break; // GROUPS are ordered from most to least urgent
        }
        Map<String, Object> m = new LinkedHashMap<>();
        if (level == null) {
            m.put("level", "NONE");
            m.put("title", "Tick what applies");
            m.put("advice", List.of("Or ask the care guide to talk it through with you."));
            m.put("facilityTypes", List.of());
            m.put("emergencyOnly", false);
            return m;
        }
        m.put("level", level.name());
        m.put("emergency", em.toJson());
        switch (level) {
            case EMERGENCY -> {
                m.put("title", "Get emergency help now");
                List<String> advice = new ArrayList<>();
                if (em.known())
                    advice.add("Call " + em.call() + (em.also().isBlank() ? "" : " (also " + em.also() + ")")
                            + " for an ambulance, or go straight to the nearest hospital with a 24-hour emergency unit. Don't wait for a clinic appointment.");
                else
                    advice.add("Call your local emergency number for an ambulance, or go straight to the nearest hospital with a 24-hour emergency unit. "
                            + "In many countries, 112 also works from mobile phones.");
                if (nigeria)
                    advice.add("In Nigeria, a hospital must not refuse emergency treatment for any reason — including inability to pay a deposit or no police report (National Health Act 2014, s.20).");
                advice.add("For thoughts of self-harm, stay with someone you trust and go to emergency care now.");
                m.put("advice", advice);
                m.put("facilityTypes", List.of());
                m.put("emergencyOnly", true);
            }
            case URGENT -> {
                m.put("title", "See a doctor today");
                m.put("advice", List.of(
                        "Go to a general hospital or a clinic that can see you today. If things get worse — breathing trouble, confusion, fits, heavy bleeding — switch to emergency care.",
                        nigeria ? "Bring your ID, any insurance card (Ilera Eko, NHIA or HMO) and the medicines you've taken." : "Bring your ID, any health insurance card and the medicines you've taken."));
                m.put("facilityTypes", List.of("Hospital", "Clinic", "Doctor", "Children's"));
                m.put("emergencyOnly", false);
            }
            case CLINIC -> {
                m.put("title", "Book a routine appointment");
                m.put("advice", List.of(
                        "Start at a primary care clinic, family doctor or general outpatient clinic. They can treat many problems and refer you to a specialist or hospital if needed — specialist clinics often require a referral."));
                m.put("facilityTypes", List.of("Primary health centre", "Clinic", "Doctor", "Hospital", "Maternity"));
                m.put("emergencyOnly", false);
            }
            case SELF_CARE -> {
                m.put("title", "A pharmacist can likely help");
                m.put("advice", List.of(
                        "Ask a registered pharmacist for advice. Tell them your age, if you're pregnant, other medicines you take and any allergies. See a doctor if you're not better in a few days or new symptoms appear."));
                m.put("facilityTypes", List.of("Pharmacy"));
                m.put("emergencyOnly", false);
            }
        }
        return m;
    }
}
