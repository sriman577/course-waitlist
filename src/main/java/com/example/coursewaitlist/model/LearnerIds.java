package com.example.coursewaitlist.model;

import com.example.coursewaitlist.exception.InvalidLearnerIdException;

import java.util.regex.Pattern;

/**
 * The single authority on what a valid learner id is. No other class restates the rule.
 *
 * <p>A valid id is 1 to 64 characters, each an ASCII letter, ASCII digit, underscore or hyphen.
 * Ids are never trimmed or normalized: a padded id is invalid, not silently corrected.
 */
public final class LearnerIds {

    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private static final String RULE_DESCRIPTION =
            "must be 1 to 64 characters of ASCII letters, digits, '_' or '-' (no spaces)";

    private LearnerIds() {
    }

    /**
     * Returns {@code id} itself if it is valid.
     *
     * @throws InvalidLearnerIdException if {@code id} is null or violates the rule
     */
    public static String requireValid(String id) {
        // matches() demands the whole input fit the pattern, so a trailing newline is rejected.
        if (id == null || !VALID.matcher(id).matches()) {
            throw new InvalidLearnerIdException(id, RULE_DESCRIPTION);
        }
        return id;
    }
}
