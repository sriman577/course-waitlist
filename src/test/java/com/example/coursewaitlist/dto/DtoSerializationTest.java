package com.example.coursewaitlist.dto;

import com.example.coursewaitlist.exception.ErrorCode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static com.example.coursewaitlist.model.RegistrationStatus.ENROLLED;
import static com.example.coursewaitlist.model.RegistrationStatus.WAITLISTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks the JSON shape of each DTO: field names, presence, values and types. It deliberately does
 * not assert property order, and does not pin how unknown request properties are handled, which is
 * an API policy decided with the controllers.
 *
 * <p>The mapper is built with the same {@code Jackson2ObjectMapperBuilder} Spring Boot uses, which
 * registers the JSR-310 module, but the bare builder still writes an {@code Instant} as a number.
 * The application writes ISO-8601 text because Spring Boot turns {@code WRITE_DATES_AS_TIMESTAMPS}
 * off by default (property {@code spring.jackson.serialization.write-dates-as-timestamps}). That one
 * feature is therefore disabled here by hand, so this test can run without starting a Spring
 * context. It mirrors the property rather than reading it from Boot's auto-configuration, which was
 * checked once against the real application context but is not re-checked by this test.
 */
class DtoSerializationTest {

    private final ObjectMapper mapper = Jackson2ObjectMapperBuilder.json()
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    private JsonNode json(Object value) throws JsonProcessingException {
        return mapper.readTree(mapper.writeValueAsString(value));
    }

    private static Set<String> fieldNames(JsonNode node) {
        Set<String> names = new TreeSet<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    // ---- RegistrationResponse ------------------------------------------------------------------

    @Test
    void anEnrolledRegistrationOmitsThePositionKey() throws Exception {
        JsonNode node = json(new RegistrationResponse("L-1", ENROLLED, null));

        assertThat(fieldNames(node)).containsExactlyInAnyOrder("learnerId", "status");
        assertThat(node.has("position")).isFalse();
        assertThat(node.get("learnerId").isTextual()).isTrue();
        assertThat(node.get("learnerId").asText()).isEqualTo("L-1");
        assertThat(node.get("status").isTextual()).isTrue();
        assertThat(node.get("status").asText()).isEqualTo("ENROLLED");
    }

    @Test
    void aWaitlistedRegistrationIncludesItsPositionAsANumber() throws Exception {
        JsonNode node = json(new RegistrationResponse("L-100", WAITLISTED, 3));

        assertThat(fieldNames(node)).containsExactlyInAnyOrder("learnerId", "status", "position");
        assertThat(node.get("status").asText()).isEqualTo("WAITLISTED");
        assertThat(node.get("position").isInt()).isTrue();
        assertThat(node.get("position").asInt()).isEqualTo(3);
    }

    // ---- DropResponse --------------------------------------------------------------------------

    @Test
    void aNullPromotedLearnerIsWrittenAsJsonNullNotOmitted() throws Exception {
        JsonNode node = json(new DropResponse("L-1", ENROLLED, null, List.of()));

        assertThat(fieldNames(node)).containsExactlyInAnyOrder(
                "learnerId", "dropped", "promotedLearnerId", "removedIneligible");
        assertThat(node.has("promotedLearnerId")).isTrue();
        assertThat(node.get("promotedLearnerId").isNull()).isTrue();
    }

    @Test
    void aPromotedLearnerIsWrittenAsAString() throws Exception {
        JsonNode node = json(new DropResponse("L-001", ENROLLED, "L-042", List.of("L-017")));

        assertThat(node.get("learnerId").asText()).isEqualTo("L-001");
        assertThat(node.get("dropped").isTextual()).isTrue();
        assertThat(node.get("dropped").asText()).isEqualTo("ENROLLED");
        assertThat(node.get("promotedLearnerId").isTextual()).isTrue();
        assertThat(node.get("promotedLearnerId").asText()).isEqualTo("L-042");
    }

    @Test
    void anEmptyRemovedListIsAnEmptyArrayNotNullOrOmitted() throws Exception {
        JsonNode node = json(new DropResponse("L-1", WAITLISTED, null, List.of()));

        assertThat(node.has("removedIneligible")).isTrue();
        assertThat(node.get("removedIneligible").isArray()).isTrue();
        assertThat(node.get("removedIneligible")).isEmpty();
        assertThat(node.get("dropped").asText()).isEqualTo("WAITLISTED");
    }

    @Test
    void aPopulatedRemovedListIsAnArrayOfStringsInOrder() throws Exception {
        JsonNode node = json(new DropResponse("A", ENROLLED, "Z", List.of("c", "a", "b")));

        JsonNode removed = node.get("removedIneligible");
        assertThat(removed.isArray()).isTrue();
        assertThat(removed).hasSize(3);
        assertThat(removed.get(0).isTextual()).isTrue();
        assertThat(removed.get(0).asText()).isEqualTo("c");
        assertThat(removed.get(1).asText()).isEqualTo("a");
        assertThat(removed.get(2).asText()).isEqualTo("b");
    }

    // ---- OfferingResponse ----------------------------------------------------------------------

    @Test
    void anOfferingResponseHasExactlyTheFourCountFieldsAndNoId() throws Exception {
        JsonNode node = json(new OfferingResponse(30, 30, 4, "JAVA-101"));

        assertThat(fieldNames(node)).containsExactlyInAnyOrder("capacity", "enrolled", "waitlisted", "prerequisite");
        assertThat(node.has("id")).isFalse();
        assertThat(node.get("capacity").isInt()).isTrue();
        assertThat(node.get("capacity").asInt()).isEqualTo(30);
        assertThat(node.get("enrolled").asInt()).isEqualTo(30);
        assertThat(node.get("waitlisted").asInt()).isEqualTo(4);
        assertThat(node.get("prerequisite").isTextual()).isTrue();
        assertThat(node.get("prerequisite").asText()).isEqualTo("JAVA-101");
    }

    // ---- PrerequisiteResponse ------------------------------------------------------------------

    @Test
    void aPrerequisiteResponseHasABooleanCompletedField() throws Exception {
        JsonNode granted = json(new PrerequisiteResponse("L-100", true));
        JsonNode revoked = json(new PrerequisiteResponse("L-100", false));

        assertThat(fieldNames(granted)).containsExactlyInAnyOrder("learnerId", "completed");
        assertThat(granted.get("learnerId").asText()).isEqualTo("L-100");
        assertThat(granted.get("completed").isBoolean()).isTrue();
        assertThat(granted.get("completed").asBoolean()).isTrue();
        assertThat(revoked.get("completed").isBoolean()).isTrue();
        assertThat(revoked.get("completed").asBoolean()).isFalse();
    }

    // ---- ErrorResponse -------------------------------------------------------------------------

    @Test
    void anErrorResponseHasACodeStringAMessageAndAnIso8601Timestamp() throws Exception {
        Instant when = Instant.parse("2026-12-04T10:15:30.123Z");

        JsonNode node = json(ErrorResponse.of(ErrorCode.NOT_REGISTERED, "Learner L-9 has no registration", when));

        assertThat(fieldNames(node)).containsExactlyInAnyOrder("code", "message", "timestamp");
        assertThat(node.get("code").isTextual()).isTrue();
        assertThat(node.get("code").asText()).isEqualTo("NOT_REGISTERED");
        assertThat(node.get("message").asText()).isEqualTo("Learner L-9 has no registration");
        assertThat(node.get("timestamp").isTextual()).as("the timestamp is text, not a number").isTrue();
        assertThat(node.get("timestamp").asText()).isEqualTo("2026-12-04T10:15:30.123Z");
        assertThat(Instant.from(DateTimeFormatter.ISO_INSTANT.parse(node.get("timestamp").asText())))
                .isEqualTo(when);
    }

    @Test
    void aTimestampFromTheFactoryIsAlsoIso8601Text() throws Exception {
        JsonNode node = json(ErrorResponse.of(ErrorCode.INVALID_LEARNER_ID, "bad id"));

        assertThat(node.get("timestamp").isTextual()).isTrue();
        assertThat(Instant.parse(node.get("timestamp").asText())).isNotNull();
    }

    @Test
    void everyErrorCodeSerializesByItsName() throws Exception {
        for (ErrorCode code : ErrorCode.values()) {
            assertThat(json(ErrorResponse.of(code, "m")).get("code").asText()).isEqualTo(code.name());
        }
    }

    @Test
    void everyRegistrationStatusSerializesByItsName() throws Exception {
        assertThat(json(new RegistrationResponse("A", ENROLLED, null)).get("status").asText()).isEqualTo("ENROLLED");
        assertThat(json(new RegistrationResponse("A", WAITLISTED, 1)).get("status").asText()).isEqualTo("WAITLISTED");
    }

    // ---- request deserialization -----------------------------------------------------------------

    @Test
    void anEnrollRequestBindsItsLearnerId() throws Exception {
        assertThat(mapper.readValue("{\"learnerId\":\"L-100\"}", EnrollRequest.class))
                .isEqualTo(new EnrollRequest("L-100"));
    }

    @Test
    void aMissingLearnerIdBindsToNull() throws Exception {
        assertThat(mapper.readValue("{}", EnrollRequest.class).learnerId()).isNull();
    }

    @Test
    void anExplicitNullLearnerIdBindsToNull() throws Exception {
        assertThat(mapper.readValue("{\"learnerId\":null}", EnrollRequest.class).learnerId()).isNull();
    }

    @Test
    void anInvalidLearnerIdStillBindsBecauseValidationIsNotTheDtosJob() throws Exception {
        assertThat(mapper.readValue("{\"learnerId\":\" bad id \"}", EnrollRequest.class).learnerId())
                .isEqualTo(" bad id ");
    }

    @Test
    void aPrerequisiteRequestBindsTrueAndFalse() throws Exception {
        assertThat(mapper.readValue("{\"completed\":true}", PrerequisiteRequest.class).completed()).isTrue();
        assertThat(mapper.readValue("{\"completed\":false}", PrerequisiteRequest.class).completed()).isFalse();
    }

    @Test
    void aMissingCompletedBindsToNullSoTheControllerCanDetectIt() throws Exception {
        assertThat(mapper.readValue("{}", PrerequisiteRequest.class).completed()).isNull();
    }

    @Test
    void anExplicitNullCompletedBindsToNull() throws Exception {
        assertThat(mapper.readValue("{\"completed\":null}", PrerequisiteRequest.class).completed()).isNull();
    }

    @Test
    void aCompletedValueOfTheWrongTypeFailsToBind() {
        assertThatThrownBy(() -> mapper.readValue("{\"completed\":\"maybe\"}", PrerequisiteRequest.class))
                .isInstanceOf(JsonProcessingException.class);
    }

    @Test
    void malformedJsonFailsToBind() {
        assertThatThrownBy(() -> mapper.readValue("{\"learnerId\":", EnrollRequest.class))
                .isInstanceOf(JsonProcessingException.class);
    }
}
