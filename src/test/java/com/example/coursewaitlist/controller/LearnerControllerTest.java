package com.example.coursewaitlist.controller;

import com.example.coursewaitlist.exception.InvalidLearnerIdException;
import com.example.coursewaitlist.service.EnrollmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Web-slice tests for the setup/simulation endpoint. See EnrollmentControllerTest for the slice's limits. */
@WebMvcTest(LearnerController.class)
class LearnerControllerTest {

    private static final String URL = "/api/v1/learners/L-100/prerequisite";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    EnrollmentService service;

    @Test
    void grantingReturns200AndPassesTheExactArgumentsToTheService() throws Exception {
        mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"completed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.learnerId").value("L-100"))
                .andExpect(jsonPath("$.completed").value(true));

        verify(service).setPrerequisiteCompleted("L-100", true);
        verifyNoMoreInteractions(service);
    }

    @Test
    void revokingReturns200AndPassesFalseToTheService() throws Exception {
        mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"completed\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(false));

        verify(service).setPrerequisiteCompleted("L-100", false);
        verifyNoMoreInteractions(service);
    }

    @Test
    void aMissingCompletedFieldGets400AndNeverCallsTheService() throws Exception {
        mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        verifyNoInteractions(service);
    }

    @Test
    void anExplicitNullCompletedGets400AndNeverCallsTheService() throws Exception {
        mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"completed\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        verifyNoInteractions(service);
    }

    @Test
    void aNonBooleanCompletedGets400AndNeverCallsTheService() throws Exception {
        mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"completed\":\"maybe\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        verifyNoInteractions(service);
    }

    @Test
    void malformedJsonGets400AndNeverCallsTheService() throws Exception {
        mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"completed\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        verifyNoInteractions(service);
    }

    @Test
    void aMissingBodyGets400AndNeverCallsTheService() throws Exception {
        mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        verifyNoInteractions(service);
    }

    @Test
    void anInvalidPathIdGets400AsInvalidLearnerIdAndTheResponseNeverEchoesIt() throws Exception {
        doThrow(new InvalidLearnerIdException("the rule")).when(service).setPrerequisiteCompleted("bad id", true);

        // The URI-template form encodes the id and the server decodes it, so the service sees "bad id".
        mvc.perform(put("/api/v1/learners/{learnerId}/prerequisite", "bad id")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"completed\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LEARNER_ID"))
                .andExpect(jsonPath("$.learnerId").doesNotExist());

        verify(service).setPrerequisiteCompleted("bad id", true);
    }

    @Test
    void theResponseIsOnlyBuiltAfterTheServiceAcceptsTheId() throws Exception {
        doThrow(new InvalidLearnerIdException("the rule")).when(service).setPrerequisiteCompleted("L-100", true);

        mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"completed\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.completed").doesNotExist());
    }
}
