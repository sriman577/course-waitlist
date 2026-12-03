package com.example.coursewaitlist.controller;

import com.example.coursewaitlist.model.OfferingSummary;
import com.example.coursewaitlist.service.EnrollmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Web-slice tests for the read-only offering endpoint. See EnrollmentControllerTest for the slice's limits. */
@WebMvcTest(OfferingController.class)
class OfferingControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    EnrollmentService service;

    @Test
    void returnsTheFourCountFieldsAndNoOfferingId() throws Exception {
        when(service.getSummary()).thenReturn(new OfferingSummary("CS-1", 30, 30, 4, "JAVA-101"));

        mvc.perform(get("/api/v1/offering"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacity").value(30))
                .andExpect(jsonPath("$.enrolled").value(30))
                .andExpect(jsonPath("$.waitlisted").value(4))
                .andExpect(jsonPath("$.prerequisite").value("JAVA-101"))
                .andExpect(jsonPath("$.id").doesNotExist());

        verify(service).getSummary();
        verifyNoMoreInteractions(service);
    }

    @Test
    void reportsAnEmptyOffering() throws Exception {
        when(service.getSummary()).thenReturn(new OfferingSummary("CS-1", 1, 0, 0, "P"));

        mvc.perform(get("/api/v1/offering"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enrolled").value(0))
                .andExpect(jsonPath("$.waitlisted").value(0));
    }
}
