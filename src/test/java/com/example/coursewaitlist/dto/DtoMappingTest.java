package com.example.coursewaitlist.dto;

import com.example.coursewaitlist.exception.ErrorCode;
import com.example.coursewaitlist.model.DropResult;
import com.example.coursewaitlist.model.OfferingSummary;
import com.example.coursewaitlist.model.Registration;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static com.example.coursewaitlist.model.RegistrationStatus.ENROLLED;
import static com.example.coursewaitlist.model.RegistrationStatus.WAITLISTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Tests the DTO records and their mapping factories. No business rules are repeated here. */
class DtoMappingTest {

    // ---- request DTOs: no validation, so null fields are constructible ------------------------

    @Test
    void enrollRequestHoldsWhateverIdItIsGiven() {
        assertThat(new EnrollRequest("L-1").learnerId()).isEqualTo("L-1");
        assertThat(new EnrollRequest(" not valid ").learnerId()).isEqualTo(" not valid ");
    }

    @Test
    void enrollRequestWithANullIdIsConstructible() {
        assertThatCode(() -> new EnrollRequest(null)).doesNotThrowAnyException();
        assertThat(new EnrollRequest(null).learnerId()).isNull();
    }

    @Test
    void prerequisiteRequestHoldsTrueFalseAndNull() {
        assertThat(new PrerequisiteRequest(true).completed()).isTrue();
        assertThat(new PrerequisiteRequest(false).completed()).isFalse();
        assertThatCode(() -> new PrerequisiteRequest(null)).doesNotThrowAnyException();
        assertThat(new PrerequisiteRequest(null).completed()).isNull();
    }

    @Test
    void requestRecordsHaveValueEquality() {
        assertThat(new EnrollRequest("L-1")).isEqualTo(new EnrollRequest("L-1")).hasSameHashCodeAs(new EnrollRequest("L-1"));
        assertThat(new EnrollRequest("L-1")).isNotEqualTo(new EnrollRequest("L-2"));
        assertThat(new PrerequisiteRequest(true)).isNotEqualTo(new PrerequisiteRequest(false));
        assertThat(new PrerequisiteRequest(null)).isEqualTo(new PrerequisiteRequest(null));
    }

    // ---- RegistrationResponse ------------------------------------------------------------------

    @Test
    void mapsAnEnrolledRegistrationWithANullPosition() {
        RegistrationResponse response = RegistrationResponse.from(new Registration("L-1", ENROLLED, null));

        assertThat(response).isEqualTo(new RegistrationResponse("L-1", ENROLLED, null));
        assertThat(response.position()).isNull();
    }

    @Test
    void mapsAWaitlistedRegistrationWithItsOneBasedPosition() {
        RegistrationResponse response = RegistrationResponse.from(new Registration("L-2", WAITLISTED, 3));

        assertThat(response).isEqualTo(new RegistrationResponse("L-2", WAITLISTED, 3));
        assertThat(response.position()).isEqualTo(3);
    }

    @Test
    void mapsTheFirstQueuePositionAsOne() {
        assertThat(RegistrationResponse.from(new Registration("L-3", WAITLISTED, 1)).position()).isEqualTo(1);
    }

    @Test
    void aDuplicateRegistrationMapsExactlyLikeANewOneBecauseCreatedIsNotInTheResponse() {
        Registration registration = new Registration("L-1", WAITLISTED, 2);

        assertThat(RegistrationResponse.from(registration)).isEqualTo(RegistrationResponse.from(registration));
        assertThat(RegistrationResponse.class.getRecordComponents())
                .extracting(component -> component.getName())
                .containsExactly("learnerId", "status", "position");
    }

    @Test
    void registrationMappingRejectsNull() {
        // The exact message is the parameter name alone. A bare dereference would produce the JVM's
        // longer "Cannot invoke ... because ... is null", so this fails if the explicit check is gone.
        assertThatThrownBy(() -> RegistrationResponse.from(null))
                .isInstanceOf(NullPointerException.class).hasMessage("registration");
    }

    // ---- DropResponse --------------------------------------------------------------------------

    @Test
    void mapsADropWithAPromotionAndRemovals() {
        DropResponse response = DropResponse.from(new DropResult("L-1", ENROLLED, "L-42", List.of("L-17", "L-18")));

        assertThat(response.learnerId()).isEqualTo("L-1");
        assertThat(response.dropped()).isEqualTo(ENROLLED);
        assertThat(response.promotedLearnerId()).isEqualTo("L-42");
        assertThat(response.removedIneligible()).containsExactly("L-17", "L-18");
    }

    @Test
    void mapsADropWithNoPromotionAsANullPromotedLearner() {
        DropResponse response = DropResponse.from(new DropResult("L-1", ENROLLED, null, List.of()));

        assertThat(response.promotedLearnerId()).isNull();
        assertThat(response.removedIneligible()).isEmpty();
    }

    @Test
    void mapsAWaitlistedDropWithNobodyPromotedAndNothingRemoved() {
        DropResponse response = DropResponse.from(new DropResult("L-9", WAITLISTED, null, List.of()));

        assertThat(response.dropped()).isEqualTo(WAITLISTED);
        assertThat(response.promotedLearnerId()).isNull();
        assertThat(response.removedIneligible()).isEmpty();
    }

    @Test
    void mapsAQueueEmptiedByIneligibleLearnersWithNobodyPromoted() {
        DropResponse response = DropResponse.from(new DropResult("L-1", ENROLLED, null, List.of("B", "C", "D")));

        assertThat(response.promotedLearnerId()).isNull();
        assertThat(response.removedIneligible()).containsExactly("B", "C", "D");
    }

    @Test
    void preservesTheOrderOfRemovedLearners() {
        DropResponse response = DropResponse.from(new DropResult("A", ENROLLED, "Z", List.of("c", "a", "b")));

        assertThat(response.removedIneligible()).containsExactly("c", "a", "b");
    }

    @Test
    void theRemovedListIsUnmodifiable() {
        DropResponse response = DropResponse.from(new DropResult("A", ENROLLED, "B", List.of("C")));
        List<String> exposed = response.removedIneligible();

        assertThatThrownBy(() -> exposed.add("X")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> exposed.remove("C")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> exposed.set(0, "X")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(exposed::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThat(response.removedIneligible()).containsExactly("C");
    }

    @Test
    void theEmptyRemovedListIsAlsoUnmodifiable() {
        DropResponse response = DropResponse.from(new DropResult("A", WAITLISTED, null, List.of()));

        assertThatThrownBy(() -> response.removedIneligible().add("X"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void theConstructorCopiesTheListSoLaterChangesToTheSourceAreNotVisible() {
        List<String> source = new ArrayList<>(List.of("B", "C"));
        DropResponse response = new DropResponse("A", ENROLLED, "D", source);

        source.add("Z");
        source.set(0, "CHANGED");

        assertThat(response.removedIneligible()).containsExactly("B", "C");
    }

    @Test
    void theConstructorRejectsANullListBecauseTheFieldIsNeverNull() {
        assertThatThrownBy(() -> new DropResponse("A", ENROLLED, null, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void dropMappingRejectsNull() {
        assertThatThrownBy(() -> DropResponse.from(null))
                .isInstanceOf(NullPointerException.class).hasMessage("result");
    }

    @Test
    void dropResponsesHaveValueEqualityIgnoringTheListImplementation() {
        DropResponse a = new DropResponse("A", ENROLLED, "B", new ArrayList<>(List.of("C")));
        DropResponse b = new DropResponse("A", ENROLLED, "B", List.of("C"));

        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
        assertThat(a).isNotEqualTo(new DropResponse("A", ENROLLED, null, List.of("C")));
    }

    // ---- OfferingResponse ----------------------------------------------------------------------

    @Test
    void mapsAnOfferingSummary() {
        OfferingResponse response = OfferingResponse.from(new OfferingSummary("CS-1", 30, 30, 4, "JAVA-101"));

        assertThat(response).isEqualTo(new OfferingResponse(30, 30, 4, "JAVA-101"));
    }

    @Test
    void mapsTheBoundaryCounts() {
        assertThat(OfferingResponse.from(new OfferingSummary("CS-1", 1, 0, 0, "P")))
                .isEqualTo(new OfferingResponse(1, 0, 0, "P"));
        assertThat(OfferingResponse.from(new OfferingSummary("CS-1", 5, 5, 1_000, "P")))
                .isEqualTo(new OfferingResponse(5, 5, 1_000, "P"));
    }

    @Test
    void doesNotCarryTheOfferingId() {
        assertThat(OfferingResponse.class.getRecordComponents())
                .extracting(component -> component.getName())
                .containsExactly("capacity", "enrolled", "waitlisted", "prerequisite");
    }

    @Test
    void offeringMappingRejectsNull() {
        assertThatThrownBy(() -> OfferingResponse.from(null))
                .isInstanceOf(NullPointerException.class).hasMessage("summary");
    }

    // ---- PrerequisiteResponse ------------------------------------------------------------------

    @Test
    void prerequisiteResponseEchoesWhatWasRecorded() {
        assertThat(new PrerequisiteResponse("L-1", true).learnerId()).isEqualTo("L-1");
        assertThat(new PrerequisiteResponse("L-1", true).completed()).isTrue();
        assertThat(new PrerequisiteResponse("L-1", false).completed()).isFalse();
        assertThat(new PrerequisiteResponse("L-1", true)).isEqualTo(new PrerequisiteResponse("L-1", true));
    }

    // ---- ErrorResponse -------------------------------------------------------------------------

    @Test
    void errorResponseKeepsItsCodeMessageAndExplicitTimestamp() {
        Instant when = Instant.parse("2026-12-04T10:15:30.123Z");

        ErrorResponse response = ErrorResponse.of(ErrorCode.NOT_REGISTERED, "Learner L-9 has no registration", when);

        assertThat(response.code()).isEqualTo(ErrorCode.NOT_REGISTERED);
        assertThat(response.message()).isEqualTo("Learner L-9 has no registration");
        assertThat(response.timestamp()).isEqualTo(when);
        assertThat(response).isEqualTo(new ErrorResponse(ErrorCode.NOT_REGISTERED, "Learner L-9 has no registration", when));
    }

    @Test
    void errorResponseWithoutATimestampIsStampedWithTheCurrentTime() {
        Instant before = Instant.now();

        ErrorResponse response = ErrorResponse.of(ErrorCode.INVALID_LEARNER_ID, "bad id");

        Instant after = Instant.now();
        assertThat(response.timestamp()).isNotNull().isBetween(before, after);
        assertThat(Duration.between(response.timestamp(), after)).isLessThan(Duration.ofSeconds(5));
    }

    @Test
    void errorResponseAcceptsEveryErrorCode() {
        for (ErrorCode code : ErrorCode.values()) {
            assertThat(ErrorResponse.of(code, "m").code()).isEqualTo(code);
        }
    }

    // ---- no domain leakage ---------------------------------------------------------------------

    @Test
    void noDtoComponentIsADomainAggregateOrRecord() {
        List<Class<?>> dtos = List.of(EnrollRequest.class, PrerequisiteRequest.class, RegistrationResponse.class,
                DropResponse.class, OfferingResponse.class, PrerequisiteResponse.class, ErrorResponse.class);
        List<Class<?>> forbidden = List.of(com.example.coursewaitlist.model.CourseOffering.class,
                Registration.class, DropResult.class, OfferingSummary.class,
                com.example.coursewaitlist.model.EnrollmentResult.class);

        for (Class<?> dto : dtos) {
            for (var component : dto.getRecordComponents()) {
                assertThat(forbidden).as("%s.%s", dto.getSimpleName(), component.getName())
                        .doesNotContain(component.getType());
            }
        }
    }
}
