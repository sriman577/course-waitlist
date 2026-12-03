package com.example.coursewaitlist.dto;

import com.example.coursewaitlist.model.OfferingSummary;

import java.util.Objects;

/**
 * The offering's counts as returned by the API. There is one offering, so its id is not part of the
 * response, and no internal collection is exposed.
 *
 * @param capacity     the fixed number of seats
 * @param enrolled     seats taken
 * @param waitlisted   learners queued
 * @param prerequisite the course code a learner must have completed
 */
public record OfferingResponse(int capacity, int enrolled, int waitlisted, String prerequisite) {

    /**
     * @throws NullPointerException if {@code summary} is null
     */
    public static OfferingResponse from(OfferingSummary summary) {
        Objects.requireNonNull(summary, "summary");
        return new OfferingResponse(
                summary.capacity(), summary.enrolled(), summary.waitlisted(), summary.prerequisite());
    }
}
