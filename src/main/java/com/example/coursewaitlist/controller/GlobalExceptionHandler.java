package com.example.coursewaitlist.controller;

import com.example.coursewaitlist.dto.ErrorResponse;
import com.example.coursewaitlist.exception.CourseWaitlistException;
import com.example.coursewaitlist.exception.ErrorCode;
import com.example.coursewaitlist.exception.InvalidLearnerIdException;
import com.example.coursewaitlist.exception.MalformedRequestException;
import com.example.coursewaitlist.exception.NotRegisteredException;
import com.example.coursewaitlist.exception.PrerequisiteNotMetException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Translates failures into {@link ErrorResponse} bodies. This is the only place that maps an
 * {@link ErrorCode} to an HTTP status.
 *
 * <p>Messages for domain failures come from the exceptions themselves, which never contain the
 * rejected input. Malformed JSON and unexpected failures get <b>fixed</b> text: a parser message can
 * quote the offending payload, and an unexpected exception's message can expose internals, so neither
 * is reflected to the client. Spring's own 405 and 415 responses are deliberately left alone.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    static final String MALFORMED_JSON_MESSAGE = "The request body is missing or is not valid JSON";
    static final String INTERNAL_ERROR_MESSAGE = "An unexpected error occurred";

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(InvalidLearnerIdException.class)
    public ResponseEntity<ErrorResponse> invalidLearnerId(InvalidLearnerIdException e) {
        return domain(HttpStatus.BAD_REQUEST, e);
    }

    @ExceptionHandler(MalformedRequestException.class)
    public ResponseEntity<ErrorResponse> malformedRequest(MalformedRequestException e) {
        return domain(HttpStatus.BAD_REQUEST, e);
    }

    @ExceptionHandler(NotRegisteredException.class)
    public ResponseEntity<ErrorResponse> notRegistered(NotRegisteredException e) {
        return domain(HttpStatus.NOT_FOUND, e);
    }

    @ExceptionHandler(PrerequisiteNotMetException.class)
    public ResponseEntity<ErrorResponse> prerequisiteNotMet(PrerequisiteNotMetException e) {
        return domain(HttpStatus.UNPROCESSABLE_ENTITY, e);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> unreadableBody(HttpMessageNotReadableException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ErrorResponse.of(ErrorCode.MALFORMED_REQUEST, MALFORMED_JSON_MESSAGE));
    }

    /**
     * Last resort. The exception is logged with its stack trace for diagnostics, with no request
     * payload, and the client sees only a fixed message.
     *
     * <p>Spring's own HTTP errors (405, 415, 406 and the like) implement {@link
     * org.springframework.web.ErrorResponse} and carry their status. They are rethrown so Spring's
     * default handling answers them exactly as it would without this advice, instead of being turned
     * into a 500 here.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> unexpected(Exception e) throws Exception {
        if (e instanceof org.springframework.web.ErrorResponse) {
            throw e;
        }
        log.error("Unexpected error while handling a request", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR, INTERNAL_ERROR_MESSAGE));
    }

    private static ResponseEntity<ErrorResponse> domain(HttpStatus status, CourseWaitlistException e) {
        return ResponseEntity.status(status).body(ErrorResponse.of(e.getErrorCode(), e.getMessage()));
    }
}
