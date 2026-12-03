package com.example.coursewaitlist.dto;

import com.example.coursewaitlist.model.Registration;
import com.example.coursewaitlist.model.RegistrationStatus;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Objects;

/**
 * A learner's registration as returned by the API.
 *
 * <p>{@code position} is omitted from the JSON when it is null, which is the case for an
 * {@code ENROLLED} learner. It does not say whether the registration was newly created or a duplicate
 * request: that decides the HTTP status and is the controller's concern.
 *
 * @param learnerId the learner
 * @param status    {@code ENROLLED} or {@code WAITLISTED}
 * @param position  the 1-based queue position when {@code WAITLISTED}; null when {@code ENROLLED}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RegistrationResponse(String learnerId, RegistrationStatus status, Integer position) {

    /**
     * @throws NullPointerException if {@code registration} is null
     */
    public static RegistrationResponse from(Registration registration) {
        Objects.requireNonNull(registration, "registration");
        return new RegistrationResponse(
                registration.learnerId(), registration.status(), registration.position());
    }
}
