package com.example.coursewaitlist.exception;

/**
 * Stable, machine-readable error identifiers. The web layer maps each code to an HTTP status;
 * this enum itself knows nothing about HTTP.
 */
public enum ErrorCode {
    INVALID_LEARNER_ID,
    MALFORMED_REQUEST,
    PREREQUISITE_NOT_MET,
    NOT_REGISTERED,
    INTERNAL_ERROR
}
