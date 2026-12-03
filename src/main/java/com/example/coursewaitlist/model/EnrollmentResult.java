package com.example.coursewaitlist.model;

import java.util.Objects;

/**
 * Outcome of an enroll request.
 *
 * @param registration the learner's registration after the request
 * @param created      {@code true} for a new registration; {@code false} when the request was an
 *                     idempotent duplicate and nothing changed
 */
public record EnrollmentResult(Registration registration, boolean created) {

    public EnrollmentResult {
        Objects.requireNonNull(registration, "registration");
    }
}
