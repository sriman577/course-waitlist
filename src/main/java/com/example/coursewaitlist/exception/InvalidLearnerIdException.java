package com.example.coursewaitlist.exception;

/**
 * The supplied learner id does not satisfy the id rule.
 *
 * <p>The message states the rule but deliberately never echoes the rejected input: caller-supplied
 * text can contain invisible or direction-changing Unicode that is unsafe to reflect into responses
 * and logs. The constructor therefore does not accept the rejected value at all.
 *
 * <p>The rule itself lives in one place only (the model's {@code LearnerIds}), which passes its
 * human-readable description in here. This class never restates it.
 */
public class InvalidLearnerIdException extends CourseWaitlistException {

    public InvalidLearnerIdException(String ruleDescription) {
        super(ErrorCode.INVALID_LEARNER_ID, "Invalid learner id: " + ruleDescription);
    }
}
