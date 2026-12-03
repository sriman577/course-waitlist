package com.example.coursewaitlist.model;

import java.util.List;
import java.util.Objects;

/**
 * Outcome of a drop request.
 *
 * <p>This type only checks that its own components are well formed. Business rules about how they
 * relate (for example, that dropping a waitlisted learner promotes nobody) belong to
 * the {@code CourseOffering} aggregate, not here.
 *
 * @param learnerId          the learner who dropped
 * @param dropped            the status the learner held before dropping
 * @param promotedLearnerId  the learner promoted into the freed seat, or null if nobody was
 * @param removedIneligible  ineligible learners removed from the queue during promotion; never
 *                           null, unmodifiable, and independent of the list passed in
 */
public record DropResult(
        String learnerId,
        RegistrationStatus dropped,
        String promotedLearnerId,
        List<String> removedIneligible) {

    public DropResult {
        LearnerIds.requireValid(learnerId);
        Objects.requireNonNull(dropped, "dropped");
        if (promotedLearnerId != null) {
            LearnerIds.requireValid(promotedLearnerId);
        }
        Objects.requireNonNull(removedIneligible, "removedIneligible");
        // Validate before copying: List.copyOf would reject a null element with a bare
        // NullPointerException, whereas the id rule reports it as an invalid learner id.
        for (String id : removedIneligible) {
            LearnerIds.requireValid(id);
        }
        removedIneligible = List.copyOf(removedIneligible);
    }
}
