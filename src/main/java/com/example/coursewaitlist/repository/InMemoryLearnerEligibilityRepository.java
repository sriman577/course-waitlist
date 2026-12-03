package com.example.coursewaitlist.repository;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory {@link LearnerEligibilityRepository}. State is lost on restart.
 *
 * <p>The backing map is individually thread-safe, but callers still use this class under the
 * service lock (see the interface), so no synchronization of its own is added here. Entries are
 * kept even when revoked (stored as {@code false}); the map grows only with the number of distinct
 * ids ever recorded.
 */
public final class InMemoryLearnerEligibilityRepository implements LearnerEligibilityRepository {

    private final Map<String, Boolean> completed = new ConcurrentHashMap<>();

    @Override
    public boolean isEligible(String learnerId) {
        Objects.requireNonNull(learnerId, "learnerId");
        return completed.getOrDefault(learnerId, Boolean.FALSE);
    }

    @Override
    public void setCompleted(String learnerId, boolean completed) {
        Objects.requireNonNull(learnerId, "learnerId");
        this.completed.put(learnerId, completed);
    }
}
