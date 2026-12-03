package com.example.coursewaitlist.exception;

/** The learner is neither enrolled nor waitlisted. */
public class NotRegisteredException extends CourseWaitlistException {

    public NotRegisteredException(String learnerId) {
        super(ErrorCode.NOT_REGISTERED, "Learner " + learnerId + " has no registration");
    }
}
