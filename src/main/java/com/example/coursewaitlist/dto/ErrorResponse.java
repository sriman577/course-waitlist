package com.example.coursewaitlist.dto;

import com.example.coursewaitlist.exception.ErrorCode;

import java.time.Instant;

/**
 * The body of every error response.
 *
 * <p>The message is written by the exception types and never contains the rejected input. The
 * timestamp is an {@link Instant}, which Spring Boot's JSON configuration writes as ISO-8601 text.
 *
 * @param code      the stable, machine-readable error code
 * @param message   a human-readable description
 * @param timestamp when the error response was created
 */
public record ErrorResponse(ErrorCode code, String message, Instant timestamp) {

    /** Creates a response stamped with the current time. */
    public static ErrorResponse of(ErrorCode code, String message) {
        return new ErrorResponse(code, message, Instant.now());
    }

    /** Creates a response with an explicit timestamp, for deterministic construction. */
    public static ErrorResponse of(ErrorCode code, String message, Instant timestamp) {
        return new ErrorResponse(code, message, timestamp);
    }
}
