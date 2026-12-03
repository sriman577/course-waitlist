package com.example.coursewaitlist.exception;

/**
 * The supplied learner id does not satisfy the id rule.
 *
 * <p>The rule itself lives in one place only (the model's {@code LearnerIds}), which passes its
 * human-readable description in here. This class never restates it.
 */
public class InvalidLearnerIdException extends CourseWaitlistException {

    private static final int MAX_ECHOED_LENGTH = 32;

    public InvalidLearnerIdException(String rejectedId, String ruleDescription) {
        super(ErrorCode.INVALID_LEARNER_ID,
                "Invalid learner id " + describe(rejectedId) + ": " + ruleDescription);
    }

    /** Renders the rejected value safely: quoted, truncated, with control characters replaced. */
    private static String describe(String id) {
        if (id == null) {
            return "null";
        }
        String shown = id.length() > MAX_ECHOED_LENGTH
                ? id.substring(0, MAX_ECHOED_LENGTH) + "..."
                : id;
        StringBuilder sb = new StringBuilder(shown.length() + 2).append('"');
        for (int i = 0; i < shown.length(); i++) {
            char c = shown.charAt(i);
            sb.append(Character.isISOControl(c) ? '?' : c);
        }
        return sb.append('"').toString();
    }
}
