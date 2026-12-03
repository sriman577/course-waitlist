package com.example.coursewaitlist.dto;

/**
 * Body of {@code POST /enrollments}.
 *
 * <p>This record deliberately validates nothing, so {@code new EnrollRequest(null)} is valid. A null,
 * missing or malformed id is judged where every id is judged: by {@code LearnerIds}, inside the
 * aggregate, which reports it as {@code INVALID_LEARNER_ID}. Repeating that rule here would let two
 * copies drift apart.
 *
 * @param learnerId the learner to enroll, exactly as the client sent it
 */
public record EnrollRequest(String learnerId) {
}
