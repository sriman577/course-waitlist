package com.example.coursewaitlist.model;

import java.util.Objects;

/**
 * A learner's registration in the offering.
 *
 * @param learnerId a valid learner id (see {@link LearnerIds})
 * @param status    {@code ENROLLED} or {@code WAITLISTED}
 * @param position  null when {@code ENROLLED}; the 1-based queue position when {@code WAITLISTED}
 */
public record Registration(String learnerId, RegistrationStatus status, Integer position) {

    public Registration {
        LearnerIds.requireValid(learnerId);
        Objects.requireNonNull(status, "status");
        switch (status) {
            case ENROLLED -> {
                if (position != null) {
                    throw new IllegalArgumentException("An enrolled registration has no position");
                }
            }
            case WAITLISTED -> {
                if (position == null || position < 1) {
                    throw new IllegalArgumentException(
                            "A waitlisted registration needs a position of at least 1");
                }
            }
        }
    }
}
