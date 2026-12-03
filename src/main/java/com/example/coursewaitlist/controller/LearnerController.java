package com.example.coursewaitlist.controller;

import com.example.coursewaitlist.dto.PrerequisiteRequest;
import com.example.coursewaitlist.dto.PrerequisiteResponse;
import com.example.coursewaitlist.exception.MalformedRequestException;
import com.example.coursewaitlist.service.EnrollmentService;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * <b>Setup/simulation only.</b> Records whether a learner has completed the prerequisite, standing in
 * for a real prerequisite source. This is not a learner-management API. Its only dependency is
 * {@link EnrollmentService}.
 */
@RestController
@RequestMapping("/api/v1/learners")
public class LearnerController {

    private final EnrollmentService service;

    public LearnerController(EnrollmentService service) {
        this.service = service;
    }

    /**
     * A missing or null {@code completed} is rejected as {@code MALFORMED_REQUEST} before the service
     * is called: that is a check on the shape of the payload, not an id rule.
     */
    @PutMapping("/{learnerId}/prerequisite")
    public PrerequisiteResponse setPrerequisite(
            @PathVariable String learnerId, @RequestBody PrerequisiteRequest request) {
        Boolean completed = request.completed();
        if (completed == null) {
            throw new MalformedRequestException("The request must include a boolean 'completed' field");
        }
        service.setPrerequisiteCompleted(learnerId, completed);
        return new PrerequisiteResponse(learnerId, completed);
    }
}
