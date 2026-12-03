package com.example.coursewaitlist.controller;

import com.example.coursewaitlist.exception.InvalidLearnerIdException;
import com.example.coursewaitlist.exception.NotRegisteredException;
import com.example.coursewaitlist.exception.PrerequisiteNotMetException;
import com.example.coursewaitlist.model.DropResult;
import com.example.coursewaitlist.model.EnrollmentResult;
import com.example.coursewaitlist.model.Registration;
import com.example.coursewaitlist.service.EnrollmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static com.example.coursewaitlist.model.RegistrationStatus.ENROLLED;
import static com.example.coursewaitlist.model.RegistrationStatus.WAITLISTED;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web-slice tests: only the web layer is loaded, with a mocked {@link EnrollmentService}. They check
 * the HTTP mapping, not the enrollment rules, which are covered elsewhere.
 *
 * <p><b>Encapsulation:</b> because the mock service is the only collaborator available, a controller
 * that declared a dependency on a repository or the aggregate could not start here and these tests
 * would fail. That catches a declared Spring dependency. It does not catch a bypass inside a method
 * body, or a future class outside the controllers using the repositories.
 */
@WebMvcTest(EnrollmentController.class)
class EnrollmentControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    EnrollmentService service;

    private static EnrollmentResult result(Registration registration, boolean created) {
        return new EnrollmentResult(registration, created);
    }

    // ---- POST /enrollments: status mapping -----------------------------------------------------

    @Test
    void aNewlyEnrolledLearnerGets201AndNoPosition() throws Exception {
        when(service.enroll("L-1")).thenReturn(result(new Registration("L-1", ENROLLED, null), true));

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-1\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.learnerId").value("L-1"))
                .andExpect(jsonPath("$.status").value("ENROLLED"))
                .andExpect(jsonPath("$.position").doesNotExist());
    }

    @Test
    void aNewlyWaitlistedLearnerGets202AndTheirPosition() throws Exception {
        when(service.enroll("L-100")).thenReturn(result(new Registration("L-100", WAITLISTED, 3), true));

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-100\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("WAITLISTED"))
                .andExpect(jsonPath("$.position").value(3));
    }

    @Test
    void aDuplicateOfAnEnrolledLearnerGets200() throws Exception {
        when(service.enroll("L-1")).thenReturn(result(new Registration("L-1", ENROLLED, null), false));

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ENROLLED"))
                .andExpect(jsonPath("$.position").doesNotExist());
    }

    @Test
    void aDuplicateOfAWaitlistedLearnerGets200WithTheSamePosition() throws Exception {
        when(service.enroll("L-2")).thenReturn(result(new Registration("L-2", WAITLISTED, 2), false));

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-2\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.position").value(2));
    }

    @Test
    void theResponseNeverCarriesTheCreatedFlag() throws Exception {
        when(service.enroll("L-1")).thenReturn(result(new Registration("L-1", ENROLLED, null), true));

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-1\"}"))
                .andExpect(jsonPath("$.created").doesNotExist());
    }

    @Test
    void enrollPassesTheExactIdFromTheBodyToTheService() throws Exception {
        when(service.enroll(anyString())).thenReturn(result(new Registration("Learner_42-x", ENROLLED, null), true));

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"learnerId\":\"Learner_42-x\"}"));

        verify(service).enroll("Learner_42-x");
        verifyNoMoreInteractions(service);
    }

    // ---- POST /enrollments: errors -------------------------------------------------------------

    @Test
    void anIneligibleLearnerGets422() throws Exception {
        when(service.enroll("L-1")).thenThrow(new PrerequisiteNotMetException("L-1"));

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-1\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PREREQUISITE_NOT_MET"));
    }

    @Test
    void anInvalidIdInTheBodyGets400() throws Exception {
        when(service.enroll(" bad id ")).thenThrow(new InvalidLearnerIdException("the rule"));

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\" bad id \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LEARNER_ID"))
                .andExpect(jsonPath("$.message").value("Invalid learner id: the rule"));
    }

    @Test
    void aNullIdInTheBodyIsPassedOnSoTheDomainRuleJudgesIt() throws Exception {
        when(service.enroll(null)).thenThrow(new InvalidLearnerIdException("the rule"));

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LEARNER_ID"));

        verify(service).enroll(null);
    }

    @Test
    void aMissingIdInTheBodyIsAlsoJudgedByTheDomainRule() throws Exception {
        when(service.enroll(null)).thenThrow(new InvalidLearnerIdException("the rule"));

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LEARNER_ID"));
    }

    @Test
    void malformedJsonGets400AndNeverReachesTheService() throws Exception {
        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        verifyNoInteractions(service);
    }

    @Test
    void aMissingBodyGets400AndNeverReachesTheService() throws Exception {
        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        verifyNoInteractions(service);
    }

    @Test
    void aBodyOfTheWrongShapeGets400() throws Exception {
        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON).content("[1,2,3]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        verifyNoInteractions(service);
    }

    // ---- DELETE /enrollments/{learnerId} -------------------------------------------------------

    @Test
    void dropWithAPromotionReturns200AndTheRemovedLearners() throws Exception {
        when(service.drop("L-001")).thenReturn(new DropResult("L-001", ENROLLED, "L-042", List.of("L-017")));

        mvc.perform(delete("/api/v1/enrollments/L-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.learnerId").value("L-001"))
                .andExpect(jsonPath("$.dropped").value("ENROLLED"))
                .andExpect(jsonPath("$.promotedLearnerId").value("L-042"))
                .andExpect(jsonPath("$.removedIneligible[0]").value("L-017"));
    }

    @Test
    void dropWithNoPromotionWritesANullPromotedLearnerAndAnEmptyList() throws Exception {
        when(service.drop("L-1")).thenReturn(new DropResult("L-1", ENROLLED, null, List.of()));

        mvc.perform(delete("/api/v1/enrollments/L-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.promotedLearnerId").hasJsonPath())
                .andExpect(jsonPath("$.promotedLearnerId").value((Object) null))
                .andExpect(jsonPath("$.removedIneligible").isArray())
                .andExpect(jsonPath("$.removedIneligible").isEmpty());
    }

    @Test
    void droppingAWaitlistedLearnerReturns200WithNobodyPromoted() throws Exception {
        when(service.drop("L-9")).thenReturn(new DropResult("L-9", WAITLISTED, null, List.of()));

        mvc.perform(delete("/api/v1/enrollments/L-9"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dropped").value("WAITLISTED"))
                .andExpect(jsonPath("$.promotedLearnerId").value((Object) null));
    }

    @Test
    void dropPassesTheExactPathIdToTheService() throws Exception {
        when(service.drop("A-b_9")).thenReturn(new DropResult("A-b_9", ENROLLED, null, List.of()));

        mvc.perform(delete("/api/v1/enrollments/A-b_9"));

        verify(service).drop("A-b_9");
        verifyNoMoreInteractions(service);
    }

    @Test
    void droppingAnUnregisteredLearnerGets404() throws Exception {
        when(service.drop("L-9")).thenThrow(new NotRegisteredException("L-9"));

        mvc.perform(delete("/api/v1/enrollments/L-9"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_REGISTERED"))
                .andExpect(jsonPath("$.message").value("Learner L-9 has no registration"));
    }

    @Test
    void anInvalidIdInTheDropPathGets400() throws Exception {
        when(service.drop("bad id")).thenThrow(new InvalidLearnerIdException("the rule"));

        // The URI-template form encodes the id and the server decodes it, so the service sees "bad id".
        mvc.perform(delete("/api/v1/enrollments/{learnerId}", "bad id"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LEARNER_ID"));

        verify(service).drop("bad id");
    }

    // ---- GET /enrollments/{learnerId} ----------------------------------------------------------

    @Test
    void getReportsAnEnrolledLearnerWithoutAPosition() throws Exception {
        when(service.getRegistration("L-1")).thenReturn(new Registration("L-1", ENROLLED, null));

        mvc.perform(get("/api/v1/enrollments/L-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ENROLLED"))
                .andExpect(jsonPath("$.position").doesNotExist());
    }

    @Test
    void getReportsAWaitlistedLearnerWithTheirPosition() throws Exception {
        when(service.getRegistration("L-2")).thenReturn(new Registration("L-2", WAITLISTED, 4));

        mvc.perform(get("/api/v1/enrollments/L-2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITLISTED"))
                .andExpect(jsonPath("$.position").value(4));
    }

    @Test
    void getForAnUnregisteredLearnerGets404() throws Exception {
        when(service.getRegistration("L-9")).thenThrow(new NotRegisteredException("L-9"));

        mvc.perform(get("/api/v1/enrollments/L-9"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_REGISTERED"));
    }

    @Test
    void anInvalidIdInTheGetPathGets400AndNotA404() throws Exception {
        when(service.getRegistration("bad id")).thenThrow(new InvalidLearnerIdException("the rule"));

        mvc.perform(get("/api/v1/enrollments/{learnerId}", "bad id"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_LEARNER_ID"));

        verify(service).getRegistration("bad id");
    }

    @Test
    void getPassesTheExactPathIdToTheService() throws Exception {
        when(service.getRegistration("L-7")).thenReturn(new Registration("L-7", ENROLLED, null));

        mvc.perform(get("/api/v1/enrollments/L-7"));

        verify(service).getRegistration("L-7");
        verifyNoMoreInteractions(service);
    }
}
