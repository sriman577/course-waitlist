package com.example.coursewaitlist.exception;

/** The learner has not completed the offering's prerequisite and cannot enroll or join the waitlist. */
public class PrerequisiteNotMetException extends CourseWaitlistException {

    public PrerequisiteNotMetException(String learnerId) {
        super(ErrorCode.PREREQUISITE_NOT_MET,
                "Learner " + learnerId + " has not completed the prerequisite");
    }
}
