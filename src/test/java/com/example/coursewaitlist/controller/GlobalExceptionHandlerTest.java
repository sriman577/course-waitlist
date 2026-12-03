package com.example.coursewaitlist.controller;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.coursewaitlist.exception.InvalidLearnerIdException;
import com.example.coursewaitlist.exception.NotRegisteredException;
import com.example.coursewaitlist.exception.PrerequisiteNotMetException;
import com.example.coursewaitlist.service.EnrollmentService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Exercises the exception-to-HTTP mapping through a real controller with a mocked service. The mapper
 * here is the one Spring Boot auto-configures, so the timestamp test depends on Boot's real JSON
 * configuration and not on a hand-set feature.
 */
@WebMvcTest(EnrollmentController.class)
class GlobalExceptionHandlerTest {

    private static final String SECRET = "do-not-leak-this-internal-detail";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    EnrollmentService service;

    private ListAppender<ILoggingEvent> logs;
    private Logger handlerLogger;

    @BeforeEach
    void captureLogs() {
        handlerLogger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
        logs = new ListAppender<>();
        logs.start();
        handlerLogger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        handlerLogger.detachAppender(logs);
        logs.stop();
    }

    // ---- each mapping --------------------------------------------------------------------------

    @Test
    void invalidLearnerIdMapsTo400() throws Exception {
        when(service.getRegistration("x")).thenThrow(new InvalidLearnerIdException("the rule"));

        mvc.perform(get("/api/v1/enrollments/x"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("INVALID_LEARNER_ID"))
                .andExpect(jsonPath("$.message").value("Invalid learner id: the rule"));
    }

    @Test
    void notRegisteredMapsTo404() throws Exception {
        when(service.getRegistration("L-9")).thenThrow(new NotRegisteredException("L-9"));

        mvc.perform(get("/api/v1/enrollments/L-9"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_REGISTERED"))
                .andExpect(jsonPath("$.message").value("Learner L-9 has no registration"));
    }

    @Test
    void prerequisiteNotMetMapsTo422() throws Exception {
        when(service.enroll("L-1")).thenThrow(new PrerequisiteNotMetException("L-1"));

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-1\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PREREQUISITE_NOT_MET"));
    }

    @Test
    void malformedJsonMapsTo400WithAFixedMessageThatDoesNotQuoteTheBody() throws Exception {
        String leakyBody = "{\"learnerId\":\"" + SECRET + "\", broken";

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON).content(leakyBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(jsonPath("$.message").value(GlobalExceptionHandler.MALFORMED_JSON_MESSAGE))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(SECRET))))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("Unexpected"))))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("JsonParseException"))));
    }

    // ---- the unexpected-failure path -----------------------------------------------------------

    @Test
    void anUnexpectedExceptionMapsTo500WithAFixedBodyAndNoInternalDetail() throws Exception {
        when(service.getSummary()).thenThrow(new IllegalStateException(SECRET));
        when(service.drop("L-1")).thenThrow(new IllegalStateException(SECRET));

        MvcResult result = mvc.perform(delete("/api/v1/enrollments/L-1"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value(GlobalExceptionHandler.INTERNAL_ERROR_MESSAGE))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain(SECRET)
                .doesNotContain("IllegalStateException")
                .doesNotContain("java.lang")
                .doesNotContain("\tat ")
                .doesNotContain("stackTrace")
                .doesNotContain("trace")
                .doesNotContain("L-1");
        assertThat(result.getResponse().getContentType()).startsWith(MediaType.APPLICATION_JSON_VALUE);
    }

    @Test
    void anUnexpectedExceptionIsLoggedAtErrorWithItsStackTraceButNotTheRequestPayload() throws Exception {
        when(service.enroll("L-1")).thenThrow(new IllegalStateException(SECRET));
        String payloadMarker = "payload-marker-should-never-be-logged";

        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"learnerId\":\"L-1\",\"note\":\"" + payloadMarker + "\"}"))
                .andExpect(status().isInternalServerError());

        assertThat(logs.list).hasSize(1);
        ILoggingEvent event = logs.list.get(0);
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getThrowableProxy()).as("the exception is attached for diagnostics").isNotNull();
        assertThat(event.getThrowableProxy().getMessage()).isEqualTo(SECRET);
        assertThat(event.getFormattedMessage()).doesNotContain(payloadMarker).doesNotContain("L-1");
    }

    @Test
    void expectedDomainFailuresAreNotLoggedAsErrors() throws Exception {
        when(service.getRegistration("L-9")).thenThrow(new NotRegisteredException("L-9"));

        mvc.perform(get("/api/v1/enrollments/L-9")).andExpect(status().isNotFound());

        assertThat(logs.list).isEmpty();
    }

    // ---- Spring's own responses are left alone -------------------------------------------------

    @Test
    void anUnsupportedMethodKeepsSpringsDefault405() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/enrollments/L-1"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void anUnsupportedMediaTypeKeepsSpringsDefault415() throws Exception {
        mvc.perform(post("/api/v1/enrollments").contentType(MediaType.TEXT_PLAIN).content("learnerId=L-1"))
                .andExpect(status().isUnsupportedMediaType());
    }

    // ---- timestamp, using the real Boot-configured ObjectMapper ---------------------------------

    @Test
    void theErrorTimestampIsIso8601TextAndNotANumber() throws Exception {
        when(service.getRegistration("L-9")).thenThrow(new NotRegisteredException("L-9"));
        Instant before = Instant.now();

        MvcResult result = mvc.perform(get("/api/v1/enrollments/L-9"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").isString())
                .andReturn();

        Instant after = Instant.now();
        String raw = result.getResponse().getContentAsString();
        assertThat(raw).as("a numeric timestamp would appear without quotes")
                .containsPattern("\"timestamp\":\"[^\"]+\"")
                .doesNotContainPattern("\"timestamp\":\\d");
        String timestamp = com.jayway.jsonpath.JsonPath.read(raw, "$.timestamp");
        Instant parsed = Instant.parse(timestamp);
        assertThat(parsed).isBetween(before, after);
    }

    @Test
    void everyErrorBodyHasExactlyCodeMessageAndTimestamp() throws Exception {
        when(service.getRegistration("L-9")).thenThrow(new NotRegisteredException("L-9"));

        MvcResult result = mvc.perform(get("/api/v1/enrollments/L-9")).andReturn();

        com.fasterxml.jackson.databind.JsonNode node =
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(result.getResponse().getContentAsString());
        java.util.List<String> names = new java.util.ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder("code", "message", "timestamp");
    }
}
