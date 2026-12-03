package com.example.coursewaitlist.dto;

/**
 * Echo of a recorded prerequisite flag, returned by the setup/simulation endpoint. It has no domain
 * source, so it is built directly by the controller.
 *
 * @param learnerId the learner the flag was recorded for
 * @param completed the value that was recorded
 */
public record PrerequisiteResponse(String learnerId, boolean completed) {
}
