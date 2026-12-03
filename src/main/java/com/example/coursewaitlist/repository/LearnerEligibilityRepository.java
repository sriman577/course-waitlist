package com.example.coursewaitlist.repository;

/**
 * A flag store recording whether each learner has completed the offering's prerequisite.
 *
 * <p>This is a setup/simulation input, not learner management: there are no learner entities,
 * profiles, listing or deletion. A learner nobody has recorded anything for is ineligible.
 *
 * <p><b>Callers must supply validated learner ids.</b> This repository only rejects null; the id
 * format is checked once, by {@code LearnerIds}, before an id gets here. It does not re-check it.
 *
 * <p><b>Intended consumer:</b> {@code EnrollmentService} is the sole intended consumer. It calls
 * this repository while holding its lock, so that an eligibility decision and the offering state
 * it applies to are seen as one consistent snapshot. Implementations need not provide that
 * atomicity themselves.
 */
public interface LearnerEligibilityRepository {

    /**
     * @return {@code true} only if the learner's prerequisite was last recorded as completed;
     *         {@code false} for a learner nothing has been recorded for
     * @throws NullPointerException if {@code learnerId} is null
     */
    boolean isEligible(String learnerId);

    /**
     * Records whether the learner has completed the prerequisite. The last write wins, so a later
     * {@code false} overrides an earlier {@code true} and vice versa.
     *
     * @throws NullPointerException if {@code learnerId} is null
     */
    void setCompleted(String learnerId, boolean completed);
}
