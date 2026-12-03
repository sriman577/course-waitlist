package com.example.coursewaitlist.dto;

/**
 * Body of {@code PUT /learners/{learnerId}/prerequisite}, a setup/simulation operation.
 *
 * <p>{@code completed} is a boxed {@link Boolean} on purpose: a missing or null value must stay
 * detectable. This record does not reject it, so {@code new PrerequisiteRequest(null)} is valid. The
 * controller rejects a null as {@code MALFORMED_REQUEST}, because that is a check on the shape of the
 * payload and not a domain rule.
 *
 * @param completed whether the learner has completed the prerequisite; null if the client omitted it
 */
public record PrerequisiteRequest(Boolean completed) {
}
