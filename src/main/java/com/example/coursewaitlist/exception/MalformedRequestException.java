package com.example.coursewaitlist.exception;

/**
 * The request was syntactically understood but its payload has the wrong shape, for example a
 * required field that is null or missing. This is a check on the payload, not a domain rule, and it
 * is raised by the web layer before the service is called.
 *
 * <p>The message is fixed text and never contains request data.
 */
public class MalformedRequestException extends CourseWaitlistException {

    public MalformedRequestException(String message) {
        super(ErrorCode.MALFORMED_REQUEST, message);
    }
}
