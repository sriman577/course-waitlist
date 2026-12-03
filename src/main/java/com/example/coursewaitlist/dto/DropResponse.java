package com.example.coursewaitlist.dto;

import com.example.coursewaitlist.model.DropResult;
import com.example.coursewaitlist.model.RegistrationStatus;

import java.util.List;
import java.util.Objects;

/**
 * The outcome of a drop as returned by the API.
 *
 * <p>{@code promotedLearnerId} is written as JSON {@code null}, not omitted, when nobody was
 * promoted. {@code removedIneligible} is always an array, empty when nobody was removed.
 *
 * @param learnerId         the learner who dropped
 * @param dropped           the status the learner held before dropping
 * @param promotedLearnerId the learner promoted into the freed seat, or null
 * @param removedIneligible ineligible learners removed from the queue during promotion, in queue
 *                          order; never null and unmodifiable
 */
public record DropResponse(
        String learnerId,
        RegistrationStatus dropped,
        String promotedLearnerId,
        List<String> removedIneligible) {

    public DropResponse {
        removedIneligible = List.copyOf(removedIneligible);
    }

    /**
     * @throws NullPointerException if {@code result} is null
     */
    public static DropResponse from(DropResult result) {
        Objects.requireNonNull(result, "result");
        return new DropResponse(
                result.learnerId(), result.dropped(), result.promotedLearnerId(), result.removedIneligible());
    }
}
