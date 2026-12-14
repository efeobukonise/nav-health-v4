package com.nav.health.store;

import com.nav.health.model.Review;

import java.nio.file.Path;
import java.util.*;

/** Patient reviews for any facility (built-in, community or OpenStreetMap), saved to data/reviews.json. Starts empty. */
public final class ReviewRepository {
    public static final List<String> ASPECTS = List.of(
            "Short wait", "Long wait", "Kind staff", "Rude staff", "Clean", "Not clean",
            "Clear prices", "Unexpected costs", "Good explanation", "Crowded");

    private final List<Review> reviews;
    private final JsonFileStore<Review> store;

    public ReviewRepository(Path dataDir) {
        this.store = new JsonFileStore<>(dataDir.resolve("reviews.json"), Review::fromJson);
        this.reviews = new ArrayList<>(store.load());
    }

    public synchronized List<Review> forFacility(String facilityId) {
        return reviews.stream()
                .filter(r -> r.facilityId().equals(facilityId))
                .sorted(Comparator.comparingLong(Review::createdAt).reversed())
                .toList();
    }

    public synchronized Review add(String facilityId, String facilityName, int rating, List<String> aspects, String text, String authorToken) {
        List<String> cleanAspects = aspects.stream().filter(ASPECTS::contains).distinct().toList();
        Review r = new Review(UUID.randomUUID().toString(), facilityId, facilityName, rating, cleanAspects,
                text.length() > 1500 ? text.substring(0, 1500) : text, authorToken, System.currentTimeMillis());
        reviews.add(r);
        store.save(reviews);
        return r;
    }

    /** The facility name saved with its most recent review, if any. */
    public synchronized Optional<String> facilityName(String facilityId) {
        return reviews.stream().filter(r -> r.facilityId().equals(facilityId) && !r.facilityName().isBlank())
                .max(Comparator.comparingLong(Review::createdAt)).map(Review::facilityName);
    }

    /** Deletes a review only if the caller wrote it. Returns false if not found or not theirs. */
    public synchronized boolean delete(String id, String authorToken) {
        if (authorToken == null || authorToken.isBlank()) return false;
        boolean removed = reviews.removeIf(r -> r.id().equals(id) && r.authorToken().equals(authorToken));
        if (removed) store.save(reviews);
        return removed;
    }

    /** Average rating and count for a facility, e.g. {reviewCount: 3, avgRating: 4.3}. */
    public synchronized Map<String, Object> stats(String facilityId) {
        int n = 0;
        double sum = 0;
        for (Review r : reviews) if (r.facilityId().equals(facilityId)) { n++; sum += r.rating(); }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("reviewCount", n);
        m.put("avgRating", n == 0 ? null : Math.round(sum / n * 10) / 10.0);
        return m;
    }
}
