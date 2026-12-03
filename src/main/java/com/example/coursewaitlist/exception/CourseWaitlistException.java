package com.example.coursewaitlist.exception;

import java.util.Objects;

/**
 * Base type for expected, request-level failures. Each carries an {@link ErrorCode}.
 *
 * <p>These are business outcomes, detected before any state is mutated. They are unchecked because
 * nothing in the service recovers from them; the web layer translates them. Independent of Spring
 * and HTTP.
 */
public abstract class CourseWaitlistException extends RuntimeException {

    private final ErrorCode errorCode;

    protected CourseWaitlistException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode");
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
