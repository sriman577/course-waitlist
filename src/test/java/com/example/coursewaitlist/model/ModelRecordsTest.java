package com.example.coursewaitlist.model;

import com.example.coursewaitlist.exception.InvalidLearnerIdException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.example.coursewaitlist.model.RegistrationStatus.ENROLLED;
import static com.example.coursewaitlist.model.RegistrationStatus.WAITLISTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelRecordsTest {

    // ======================================================================================
    @Nested
    class RegistrationTests {

        @Test
        void acceptsEnrolledWithoutPosition() {
            Registration r = new Registration("L-1", ENROLLED, null);
            assertThat(r.learnerId()).isEqualTo("L-1");
            assertThat(r.status()).isEqualTo(ENROLLED);
            assertThat(r.position()).isNull();
        }

        @ParameterizedTest
        @ValueSource(ints = {1, 2, 64, Integer.MAX_VALUE})
        void acceptsWaitlistedWithPositiveBoundaryPositions(int position) {
            Registration r = new Registration("L-1", WAITLISTED, position);
            assertThat(r.position()).isEqualTo(position);
        }

        @ParameterizedTest
        @ValueSource(ints = {0, 1, 2, -1})
        void rejectsEnrolledWithAnyPosition(int position) {
            assertThatThrownBy(() -> new Registration("L-1", ENROLLED, position))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @ParameterizedTest
        @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
        void rejectsWaitlistedWithNonPositivePosition(int position) {
            assertThatThrownBy(() -> new Registration("L-1", WAITLISTED, position))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void rejectsWaitlistedWithoutPosition() {
            assertThatThrownBy(() -> new Registration("L-1", WAITLISTED, null))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void rejectsNullStatus() {
            assertThatThrownBy(() -> new Registration("L-1", null, null))
                    .isInstanceOf(NullPointerException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", " L-1", "L-1 ", "L 1", "L.1", "é"})
        void rejectsInvalidLearnerIds(String id) {
            assertThatThrownBy(() -> new Registration(id, ENROLLED, null))
                    .isInstanceOf(InvalidLearnerIdException.class);
        }

        @Test
        void rejectsNullLearnerId() {
            assertThatThrownBy(() -> new Registration(null, ENROLLED, null))
                    .isInstanceOf(InvalidLearnerIdException.class);
        }

        @Test
        void equalComponentsGiveEqualRecordsAndHashCodes() {
            Registration a = new Registration("L-1", WAITLISTED, 3);
            Registration b = new Registration(new String("L-1"), WAITLISTED, Integer.valueOf(3));
            assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);

            Registration e1 = new Registration("L-1", ENROLLED, null);
            Registration e2 = new Registration("L-1", ENROLLED, null);
            assertThat(e1).isEqualTo(e2).hasSameHashCodeAs(e2);
        }

        @Test
        void differingComponentsAreNotEqual() {
            Registration base = new Registration("L-1", WAITLISTED, 3);
            assertThat(base).isNotEqualTo(new Registration("L-2", WAITLISTED, 3));
            assertThat(base).isNotEqualTo(new Registration("L-1", WAITLISTED, 4));
            assertThat(base).isNotEqualTo(new Registration("L-1", ENROLLED, null));
        }
    }

    // ======================================================================================
    @Nested
    class EnrollmentResultTests {

        private final Registration registration = new Registration("L-1", ENROLLED, null);

        @Test
        void exposesComponents() {
            EnrollmentResult r = new EnrollmentResult(registration, true);
            assertThat(r.registration()).isSameAs(registration);
            assertThat(r.created()).isTrue();
        }

        @Test
        void acceptsBothCreatedValues() {
            assertThat(new EnrollmentResult(registration, true).created()).isTrue();
            assertThat(new EnrollmentResult(registration, false).created()).isFalse();
        }

        @Test
        void rejectsNullRegistration() {
            assertThatThrownBy(() -> new EnrollmentResult(null, true))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        void equalityAndHashCode() {
            EnrollmentResult a = new EnrollmentResult(new Registration("L-1", ENROLLED, null), true);
            EnrollmentResult b = new EnrollmentResult(new Registration("L-1", ENROLLED, null), true);
            assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
            assertThat(a).isNotEqualTo(new EnrollmentResult(registration, false));
            assertThat(a).isNotEqualTo(
                    new EnrollmentResult(new Registration("L-2", ENROLLED, null), true));
        }
    }

    // ======================================================================================
    @Nested
    class DropResultTests {

        @Test
        void acceptsEnrolledDropWithPromotionAndRemovals() {
            DropResult r = new DropResult("L-1", ENROLLED, "L-42", List.of("L-17", "L-18"));
            assertThat(r.learnerId()).isEqualTo("L-1");
            assertThat(r.dropped()).isEqualTo(ENROLLED);
            assertThat(r.promotedLearnerId()).isEqualTo("L-42");
            assertThat(r.removedIneligible()).containsExactly("L-17", "L-18");
        }

        @Test
        void acceptsNoPromotionAndEmptyRemovals() {
            DropResult r = new DropResult("L-1", ENROLLED, null, List.of());
            assertThat(r.promotedLearnerId()).isNull();
            assertThat(r.removedIneligible()).isEmpty();
        }

        @Test
        void acceptsWaitlistedDrop() {
            assertThatCode(() -> new DropResult("L-1", WAITLISTED, null, List.of()))
                    .doesNotThrowAnyException();
        }

        @Test
        void preservesRemovedOrder() {
            DropResult r = new DropResult("L-1", ENROLLED, "L-9", List.of("c", "a", "b"));
            assertThat(r.removedIneligible()).containsExactly("c", "a", "b");
        }

        @Test
        void rejectsNullDroppedStatus() {
            assertThatThrownBy(() -> new DropResult("L-1", null, null, List.of()))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        void rejectsNullList() {
            assertThatThrownBy(() -> new DropResult("L-1", ENROLLED, null, null))
                    .isInstanceOf(NullPointerException.class);
        }

        // ---- every learner id goes through LearnerIds ------------------------------------

        @ParameterizedTest
        @ValueSource(strings = {"", " ", " L-1", "L 1", "é"})
        void rejectsInvalidLearnerId(String bad) {
            assertThatThrownBy(() -> new DropResult(bad, ENROLLED, null, List.of()))
                    .isInstanceOf(InvalidLearnerIdException.class);
        }

        @Test
        void rejectsNullLearnerId() {
            assertThatThrownBy(() -> new DropResult(null, ENROLLED, null, List.of()))
                    .isInstanceOf(InvalidLearnerIdException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "L-42 ", "L 42", "é"})
        void rejectsInvalidPromotedLearnerIdWhenPresent(String bad) {
            assertThatThrownBy(() -> new DropResult("L-1", ENROLLED, bad, List.of()))
                    .isInstanceOf(InvalidLearnerIdException.class);
        }

        @Test
        void acceptsNullPromotedLearnerId() {
            assertThatCode(() -> new DropResult("L-1", ENROLLED, null, List.of()))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "L-17 ", "L 17", "é"})
        void rejectsInvalidIdInsideList(String bad) {
            assertThatThrownBy(() -> new DropResult("L-1", ENROLLED, null, List.of("L-16", bad)))
                    .isInstanceOf(InvalidLearnerIdException.class);
        }

        @Test
        void rejectsNullElementAsInvalidLearnerId() {
            List<String> withNull = Arrays.asList("L-16", null);
            assertThatThrownBy(() -> new DropResult("L-1", ENROLLED, null, withNull))
                    .isInstanceOf(InvalidLearnerIdException.class);
        }

        // ---- defensive copying -----------------------------------------------------------

        @Test
        void copiesTheListOnConstruction() {
            List<String> source = new ArrayList<>(List.of("L-17", "L-18"));
            DropResult r = new DropResult("L-1", ENROLLED, "L-42", source);

            source.add("L-99");
            source.set(0, "CHANGED");
            source.remove("L-18");

            assertThat(r.removedIneligible()).containsExactly("L-17", "L-18");
        }

        @Test
        void exposedListIsUnmodifiable() {
            DropResult r = new DropResult("L-1", ENROLLED, "L-42", List.of("L-17"));
            List<String> exposed = r.removedIneligible();

            assertThatThrownBy(() -> exposed.add("L-99")).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> exposed.remove("L-17")).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> exposed.set(0, "X")).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(exposed::clear).isInstanceOf(UnsupportedOperationException.class);
            assertThat(r.removedIneligible()).containsExactly("L-17");
        }

        @Test
        void emptyListIsAlsoUnmodifiable() {
            DropResult r = new DropResult("L-1", WAITLISTED, null, new ArrayList<>());
            assertThatThrownBy(() -> r.removedIneligible().add("L-1"))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        // ---- equality --------------------------------------------------------------------

        @Test
        void equalityAndHashCodeIgnoreTheListImplementation() {
            DropResult a = new DropResult("L-1", ENROLLED, "L-42", new ArrayList<>(List.of("L-17")));
            DropResult b = new DropResult("L-1", ENROLLED, "L-42", List.of("L-17"));
            assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
        }

        @Test
        void equalityIsNullSafeForPromotedLearner() {
            DropResult a = new DropResult("L-1", WAITLISTED, null, List.of());
            DropResult b = new DropResult("L-1", WAITLISTED, null, List.of());
            assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
        }

        @Test
        void differingComponentsAreNotEqual() {
            DropResult base = new DropResult("L-1", ENROLLED, "L-42", List.of("L-17"));
            assertThat(base).isNotEqualTo(new DropResult("L-2", ENROLLED, "L-42", List.of("L-17")));
            assertThat(base).isNotEqualTo(new DropResult("L-1", WAITLISTED, "L-42", List.of("L-17")));
            assertThat(base).isNotEqualTo(new DropResult("L-1", ENROLLED, "L-43", List.of("L-17")));
            assertThat(base).isNotEqualTo(new DropResult("L-1", ENROLLED, null, List.of("L-17")));
            assertThat(base).isNotEqualTo(new DropResult("L-1", ENROLLED, "L-42", List.of("L-18")));
            assertThat(base).isNotEqualTo(new DropResult("L-1", ENROLLED, "L-42", List.of()));
        }
    }

    // ======================================================================================
    @Nested
    class OfferingSummaryTests {

        @Test
        void acceptsValidSummary() {
            OfferingSummary s = new OfferingSummary("CS-1", 30, 12, 4, "JAVA-101");
            assertThat(s.id()).isEqualTo("CS-1");
            assertThat(s.capacity()).isEqualTo(30);
            assertThat(s.enrolled()).isEqualTo(12);
            assertThat(s.waitlisted()).isEqualTo(4);
            assertThat(s.prerequisite()).isEqualTo("JAVA-101");
        }

        @Test
        void acceptsBoundaryValues() {
            assertThatCode(() -> new OfferingSummary("CS-1", 1, 0, 0, "P")).doesNotThrowAnyException();
            assertThatCode(() -> new OfferingSummary("CS-1", 1, 1, 0, "P")).doesNotThrowAnyException();
            assertThatCode(() -> new OfferingSummary("CS-1", 5, 5, 1_000_000, "P")).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
        void rejectsCapacityBelowOne(int capacity) {
            assertThatThrownBy(() -> new OfferingSummary("CS-1", capacity, 0, 0, "P"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void rejectsEnrolledOutsideZeroToCapacity() {
            assertThatThrownBy(() -> new OfferingSummary("CS-1", 5, -1, 0, "P"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new OfferingSummary("CS-1", 5, 6, 0, "P"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void rejectsNegativeWaitlisted() {
            assertThatThrownBy(() -> new OfferingSummary("CS-1", 5, 5, -1, "P"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void rejectsNullIdAndPrerequisite() {
            assertThatThrownBy(() -> new OfferingSummary(null, 5, 0, 0, "P"))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new OfferingSummary("CS-1", 5, 0, 0, null))
                    .isInstanceOf(NullPointerException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "\t", "\n"})
        void rejectsBlankIdAndPrerequisite(String blank) {
            assertThatThrownBy(() -> new OfferingSummary(blank, 5, 0, 0, "P"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new OfferingSummary("CS-1", 5, 0, 0, blank))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void doesNotApplyLearnerIdRulesToOfferingFields() {
            // Offering ids and course codes are not learner ids; dots and spaces are fine here.
            assertThatCode(() -> new OfferingSummary("Intro to Java 2026.1", 5, 0, 0, "JAVA 101.a"))
                    .doesNotThrowAnyException();
        }

        @Test
        void equalityAndHashCode() {
            OfferingSummary a = new OfferingSummary("CS-1", 30, 12, 4, "JAVA-101");
            OfferingSummary b = new OfferingSummary(new String("CS-1"), 30, 12, 4, new String("JAVA-101"));
            assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);

            assertThat(a).isNotEqualTo(new OfferingSummary("CS-2", 30, 12, 4, "JAVA-101"));
            assertThat(a).isNotEqualTo(new OfferingSummary("CS-1", 31, 12, 4, "JAVA-101"));
            assertThat(a).isNotEqualTo(new OfferingSummary("CS-1", 30, 13, 4, "JAVA-101"));
            assertThat(a).isNotEqualTo(new OfferingSummary("CS-1", 30, 12, 5, "JAVA-101"));
            assertThat(a).isNotEqualTo(new OfferingSummary("CS-1", 30, 12, 4, "JAVA-102"));
        }
    }
}
