package com.example.coursewaitlist.model;

import java.util.Objects;

/**
 * A read-only snapshot of the offering's counts.
 *
 * @param id           the offering id (not a learner id, so {@link LearnerIds} does not apply)
 * @param capacity     the fixed number of seats, at least 1
 * @param enrolled     seats taken, from 0 to {@code capacity}
 * @param waitlisted   learners queued, 0 or more
 * @param prerequisite the course code a learner must have completed
 */
public record OfferingSummary(String id, int capacity, int enrolled, int waitlisted, String prerequisite) {

    public OfferingSummary {
        requireText(id, "id");
        requireText(prerequisite, "prerequisite");
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be at least 1");
        }
        if (enrolled < 0 || enrolled > capacity) {
            throw new IllegalArgumentException("enrolled must be between 0 and capacity");
        }
        if (waitlisted < 0) {
            throw new IllegalArgumentException("waitlisted must not be negative");
        }
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
