package com.example.coursewaitlist.controller;

import com.example.coursewaitlist.dto.DropResponse;
import com.example.coursewaitlist.dto.EnrollRequest;
import com.example.coursewaitlist.dto.RegistrationResponse;
import com.example.coursewaitlist.model.EnrollmentResult;
import com.example.coursewaitlist.model.RegistrationStatus;
import com.example.coursewaitlist.service.EnrollmentService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Enrollment endpoints. A thin mapping layer: it holds no state, takes no locks, validates no ids and
 * makes no decisions beyond choosing an HTTP status. Everything is delegated to
 * {@link EnrollmentService}, its only dependency, and only DTOs cross this boundary.
 */
@RestController
@RequestMapping("/api/v1/enrollments")
public class EnrollmentController {

    private final EnrollmentService service;

    public EnrollmentController(EnrollmentService service) {
        this.service = service;
    }

    /** 201 for a newly enrolled learner, 202 for a newly waitlisted one, 200 for a duplicate request. */
    @PostMapping
    public ResponseEntity<RegistrationResponse> enroll(@RequestBody EnrollRequest request) {
        EnrollmentResult result = service.enroll(request.learnerId());
        HttpStatus status = !result.created()
                ? HttpStatus.OK
                : result.registration().status() == RegistrationStatus.ENROLLED
                        ? HttpStatus.CREATED
                        : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(RegistrationResponse.from(result.registration()));
    }

    @DeleteMapping("/{learnerId}")
    public DropResponse drop(@PathVariable String learnerId) {
        return DropResponse.from(service.drop(learnerId));
    }

    @GetMapping("/{learnerId}")
    public RegistrationResponse get(@PathVariable String learnerId) {
        return RegistrationResponse.from(service.getRegistration(learnerId));
    }
}
