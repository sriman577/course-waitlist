package com.example.coursewaitlist.controller;

import com.example.coursewaitlist.dto.OfferingResponse;
import com.example.coursewaitlist.service.EnrollmentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only view of the offering's counts. Its only dependency is {@link EnrollmentService}. */
@RestController
@RequestMapping("/api/v1/offering")
public class OfferingController {

    private final EnrollmentService service;

    public OfferingController(EnrollmentService service) {
        this.service = service;
    }

    @GetMapping
    public OfferingResponse get() {
        return OfferingResponse.from(service.getSummary());
    }
}
