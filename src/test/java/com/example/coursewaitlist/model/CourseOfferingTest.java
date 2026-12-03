package com.example.coursewaitlist.model;

import com.example.coursewaitlist.exception.CourseWaitlistException;
import com.example.coursewaitlist.exception.ErrorCode;
import com.example.coursewaitlist.exception.InvalidLearnerIdException;
import com.example.coursewaitlist.exception.NotRegisteredException;
import com.example.coursewaitlist.exception.PrerequisiteNotMetException;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

import static com.example.coursewaitlist.model.RegistrationStatus.ENROLLED;
import static com.example.coursewaitlist.model.RegistrationStatus.WAITLISTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CourseOfferingTest {

    // ======================================================================================
    // Test support
    // ======================================================================================

    /** A mutable, observable eligibility source standing in for the real repository. */
    private static final class Eligibility implements Predicate<String> {
        private final Set<String> eligible = new HashSet<>();
        final List<String> calls = new ArrayList<>();

        Eligibility allow(String... ids) {
            eligible.addAll(Arrays.asList(ids));
            return this;
        }

        Eligibility revoke(String... ids) {
            Arrays.asList(ids).forEach(eligible::remove);
            return this;
        }

        @Override
        public boolean test(String learnerId) {
            calls.add(learnerId);
            return eligible.contains(learnerId);
        }

        void clearCalls() {
            calls.clear();
        }
    }

    private static Eligibility everyone(String... ids) {
        return new Eligibility().allow(ids);
    }

    /** Everything observable about an offering, for before/after comparison. */
    private record Snapshot(OfferingSummary summary, Map<String, Optional<Registration>> registrations) {
    }

    private static Snapshot snapshot(CourseOffering offering, Collection<String> universe) {
        Map<String, Optional<Registration>> map = new LinkedHashMap<>();
        for (String id : universe) {
            map.put(id, offering.registrationOf(id));
        }
        return new Snapshot(offering.summary(), map);
    }

    private static final List<String> UNIVERSE = List.of("A", "B", "C", "D", "E", "F", "G", "H");

    private static CourseOffering offering(int capacity) {
        return new CourseOffering("CS-1", capacity, "JAVA-101");
    }

    /** Fills the offering to capacity with the given learners (all must be eligible). */
    private static void fill(CourseOffering offering, Eligibility e, String... ids) {
        for (String id : ids) {
            offering.enroll(id, e);
        }
    }

    private static Registration enrolled(String id) {
        return new Registration(id, ENROLLED, null);
    }

    private static Registration waitlisted(String id, int position) {
        return new Registration(id, WAITLISTED, position);
    }

    // ======================================================================================
    @Nested
    class Construction {

        @Test
        void startsEmpty() {
            CourseOffering o = new CourseOffering("CS-1", 3, "JAVA-101");
            assertThat(o.summary()).isEqualTo(new OfferingSummary("CS-1", 3, 0, 0, "JAVA-101"));
            assertThat(o.registrationOf("A")).isEmpty();
        }

        @Test
        void acceptsCapacityOfOne() {
            assertThatCode(() -> new CourseOffering("CS-1", 1, "P")).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
        void rejectsCapacityBelowOne(int capacity) {
            assertThatThrownBy(() -> new CourseOffering("CS-1", capacity, "P"))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "\t"})
        void rejectsBlankIdAndPrerequisite(String blank) {
            assertThatThrownBy(() -> new CourseOffering(blank, 1, "P"))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> new CourseOffering("CS-1", 1, blank))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void rejectsNullIdAndPrerequisite() {
            assertThatThrownBy(() -> new CourseOffering(null, 1, "P"))
                    .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new CourseOffering("CS-1", 1, null))
                    .isInstanceOf(NullPointerException.class);
        }

        @Test
        void rejectsNullPredicates() {
            CourseOffering o = offering(1);
            assertThatThrownBy(() -> o.enroll("A", null)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> o.drop("A", null)).isInstanceOf(NullPointerException.class);
        }
    }

    // ======================================================================================
    @Nested
    class Enrolling {

        @Test
        void seatAvailableEnrollsImmediately() {
            CourseOffering o = offering(2);
            EnrollmentResult r = o.enroll("A", everyone("A"));
            assertThat(r.created()).isTrue();
            assertThat(r.registration()).isEqualTo(enrolled("A"));
            assertThat(o.summary().enrolled()).isEqualTo(1);
        }

        @Test
        void fillsToExactlyCapacityThenWaitlistsInArrivalOrder() {
            Eligibility e = everyone("A", "B", "C", "D", "E", "F");
            CourseOffering o = offering(3);
            fill(o, e, "A", "B", "C");

            assertThat(o.enroll("D", e).registration()).isEqualTo(waitlisted("D", 1));
            assertThat(o.enroll("E", e).registration()).isEqualTo(waitlisted("E", 2));
            assertThat(o.enroll("F", e).registration()).isEqualTo(waitlisted("F", 3));
            assertThat(o.summary()).isEqualTo(new OfferingSummary("CS-1", 3, 3, 3, "JAVA-101"));
            assertThat(o.enroll("D", e).created()).isFalse();
        }

        @Test
        void newWaitlistedLearnerIsReportedAsCreated() {
            Eligibility e = everyone("A", "B");
            CourseOffering o = offering(1);
            o.enroll("A", e);
            EnrollmentResult r = o.enroll("B", e);
            assertThat(r.created()).isTrue();
            assertThat(r.registration()).isEqualTo(waitlisted("B", 1));
        }

        @Test
        void ineligibleLearnerIsRejectedOnEntryWhenSeatIsFree() {
            CourseOffering o = offering(2);
            Snapshot before = snapshot(o, UNIVERSE);
            assertThatThrownBy(() -> o.enroll("A", everyone()))
                    .isInstanceOfSatisfying(PrerequisiteNotMetException.class,
                            ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.PREREQUISITE_NOT_MET));
            assertThat(snapshot(o, UNIVERSE)).isEqualTo(before);
        }

        @Test
        void ineligibleLearnerIsRejectedOnEntryWhenOfferingIsFull() {
            Eligibility e = everyone("A");
            CourseOffering o = offering(1);
            o.enroll("A", e);
            Snapshot before = snapshot(o, UNIVERSE);
            assertThatThrownBy(() -> o.enroll("B", e)).isInstanceOf(PrerequisiteNotMetException.class);
            assertThat(snapshot(o, UNIVERSE)).isEqualTo(before);
            assertThat(o.registrationOf("B")).isEmpty();
        }

        @Test
        void duplicateOfEnrolledLearnerChangesNothing() {
            Eligibility e = everyone("A", "B");
            CourseOffering o = offering(1);
            o.enroll("A", e);
            o.enroll("B", e);
            Snapshot before = snapshot(o, UNIVERSE);

            EnrollmentResult r = o.enroll("A", e);

            assertThat(r.created()).isFalse();
            assertThat(r.registration()).isEqualTo(enrolled("A"));
            assertThat(snapshot(o, UNIVERSE)).isEqualTo(before);
        }

        @Test
        void duplicateOfWaitlistedLearnerKeepsPositionAndOrdering() {
            Eligibility e = everyone("A", "B", "C", "D");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C", "D");
            Snapshot before = snapshot(o, UNIVERSE);

            EnrollmentResult r = o.enroll("C", e);

            assertThat(r.created()).isFalse();
            assertThat(r.registration()).isEqualTo(waitlisted("C", 2));
            assertThat(snapshot(o, UNIVERSE)).isEqualTo(before);
            assertThat(o.registrationOf("B")).contains(waitlisted("B", 1));
            assertThat(o.registrationOf("D")).contains(waitlisted("D", 3));
        }

        @Test
        void duplicateDoesNotConsultEligibilityEvenIfRevoked() {
            Eligibility e = everyone("A", "B");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B");
            e.revoke("A", "B");
            e.clearCalls();

            assertThat(o.enroll("A", e).registration()).isEqualTo(enrolled("A"));
            assertThat(o.enroll("B", e).registration()).isEqualTo(waitlisted("B", 1));
            assertThat(e.calls).isEmpty();
        }

        @Test
        void predicateIsCalledExactlyOnceForANewLearner() {
            Eligibility e = everyone("A");
            offering(2).enroll("A", e);
            assertThat(e.calls).containsExactly("A");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", " A", "A ", "A B", "A.B", "é"})
        void invalidIdIsRejectedWithoutConsultingEligibility(String bad) {
            CourseOffering o = offering(2);
            Eligibility e = everyone();
            Snapshot before = snapshot(o, UNIVERSE);
            assertThatThrownBy(() -> o.enroll(bad, e)).isInstanceOf(InvalidLearnerIdException.class);
            assertThat(e.calls).isEmpty();
            assertThat(snapshot(o, UNIVERSE)).isEqualTo(before);
        }

        @Test
        void nullIdIsRejectedWithoutConsultingEligibility() {
            Eligibility e = everyone();
            assertThatThrownBy(() -> offering(2).enroll(null, e))
                    .isInstanceOf(InvalidLearnerIdException.class);
            assertThat(e.calls).isEmpty();
        }

        @Test
        void aThrowingPredicateLeavesStateUnchangedOnEnroll() {
            CourseOffering o = offering(2);
            Snapshot before = snapshot(o, UNIVERSE);
            assertThatThrownBy(() -> o.enroll("A", id -> {
                throw new IllegalStateException("boom");
            })).isInstanceOf(IllegalStateException.class);
            assertThat(snapshot(o, UNIVERSE)).isEqualTo(before);
        }
    }

    // ======================================================================================
    @Nested
    class DroppingAnEnrolledLearner {

        @Test
        void promotesTheHeadOfTheQueue() {
            Eligibility e = everyone("A", "B", "C", "D");
            CourseOffering o = offering(2);
            fill(o, e, "A", "B", "C", "D");   // A,B enrolled; C,D waiting

            DropResult r = o.drop("A", e);

            assertThat(r.learnerId()).isEqualTo("A");
            assertThat(r.dropped()).isEqualTo(ENROLLED);
            assertThat(r.promotedLearnerId()).isEqualTo("C");
            assertThat(r.removedIneligible()).isEmpty();
            assertThat(o.registrationOf("A")).isEmpty();
            assertThat(o.registrationOf("C")).contains(enrolled("C"));
            assertThat(o.registrationOf("D")).contains(waitlisted("D", 1));
            assertThat(o.summary()).isEqualTo(new OfferingSummary("CS-1", 2, 2, 1, "JAVA-101"));
        }

        @Test
        void promotesInStrictArrivalOrderAcrossManyDrops() {
            Eligibility e = everyone("A", "B", "C", "D", "E", "F");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C", "D", "E", "F");

            List<String> promoted = new ArrayList<>();
            for (String dropper : List.of("A", "B", "C", "D", "E")) {
                promoted.add(o.drop(dropper, e).promotedLearnerId());
            }

            assertThat(promoted).containsExactly("B", "C", "D", "E", "F");
            assertThat(o.registrationOf("F")).contains(enrolled("F"));
            assertThat(o.summary().waitlisted()).isZero();
        }

        @Test
        void singleDropPromotesAtMostOneLearner() {
            Eligibility e = everyone("A", "B", "C", "D", "E");
            CourseOffering o = offering(2);
            fill(o, e, "A", "B", "C", "D", "E");

            o.drop("A", e);

            assertThat(o.summary().enrolled()).isEqualTo(2);
            assertThat(o.summary().waitlisted()).isEqualTo(2);
            assertThat(o.registrationOf("C")).contains(enrolled("C"));
            assertThat(o.registrationOf("D")).contains(waitlisted("D", 1));
            assertThat(o.registrationOf("E")).contains(waitlisted("E", 2));
        }

        @Test
        void emptyQueueLeavesTheSeatFreeAndTheNextNewcomerTakesIt() {
            Eligibility e = everyone("A", "B", "C");
            CourseOffering o = offering(2);
            fill(o, e, "A", "B");

            DropResult r = o.drop("A", e);

            assertThat(r.promotedLearnerId()).isNull();
            assertThat(r.removedIneligible()).isEmpty();
            assertThat(o.summary().enrolled()).isEqualTo(1);
            assertThat(o.enroll("C", e).registration()).isEqualTo(enrolled("C"));
        }

        @Test
        void skipsAndReportsAnIneligibleHeadThenPromotesTheNextEligibleLearner() {
            Eligibility e = everyone("A", "B", "C", "D");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C", "D");   // B, C, D waiting
            e.revoke("B");

            DropResult r = o.drop("A", e);

            assertThat(r.removedIneligible()).containsExactly("B");
            assertThat(r.promotedLearnerId()).isEqualTo("C");
            assertThat(o.registrationOf("B")).isEmpty();
            assertThat(o.registrationOf("C")).contains(enrolled("C"));
            assertThat(o.registrationOf("D")).contains(waitlisted("D", 1));
        }

        @Test
        void removesSeveralIneligibleHeadsInQueueOrder() {
            Eligibility e = everyone("A", "B", "C", "D", "E");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C", "D", "E");
            e.revoke("B", "C");

            DropResult r = o.drop("A", e);

            assertThat(r.removedIneligible()).containsExactly("B", "C");
            assertThat(r.promotedLearnerId()).isEqualTo("D");
            assertThat(o.registrationOf("E")).contains(waitlisted("E", 1));
        }

        @Test
        void wholeQueueIneligibleIsEmptiedAndTheSeatStaysFree() {
            Eligibility e = everyone("A", "B", "C", "D");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C", "D");
            e.revoke("B", "C", "D");

            DropResult r = o.drop("A", e);

            assertThat(r.promotedLearnerId()).isNull();
            assertThat(r.removedIneligible()).containsExactly("B", "C", "D");
            assertThat(o.summary()).isEqualTo(new OfferingSummary("CS-1", 1, 0, 0, "JAVA-101"));
            assertThat(o.enroll("A", e).registration()).isEqualTo(enrolled("A"));
        }

        @Test
        void removalIsLazyAndStopsAtThePromotedLearner() {
            Eligibility e = everyone("A", "B", "C", "D", "E");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C", "D", "E");   // queue: B C D E
            e.revoke("B", "D");                    // B and D ineligible; D sits behind the promoted learner
            e.clearCalls();

            DropResult first = o.drop("A", e);

            assertThat(first.removedIneligible()).containsExactly("B");
            assertThat(first.promotedLearnerId()).isEqualTo("C");
            assertThat(e.calls).containsExactly("B", "C");           // D and E were never examined
            assertThat(o.registrationOf("D")).contains(waitlisted("D", 1));   // still queued, still counted
            assertThat(o.registrationOf("E")).contains(waitlisted("E", 2));

            DropResult second = o.drop("C", e);
            assertThat(second.removedIneligible()).containsExactly("D");
            assertThat(second.promotedLearnerId()).isEqualTo("E");
        }

        @Test
        void aWaitlistedLearnerWhoLostEligibilityKeepsTheirPositionUntilReached() {
            Eligibility e = everyone("A", "B", "C", "D");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C", "D");
            e.revoke("C");

            assertThat(o.registrationOf("C")).contains(waitlisted("C", 2));
            assertThat(o.enroll("C", e).registration()).isEqualTo(waitlisted("C", 2));
            assertThat(o.enroll("C", e).created()).isFalse();
            assertThat(o.registrationOf("D")).contains(waitlisted("D", 3));
        }

        @Test
        void enrolledLearnerWhoLosesEligibilityStaysEnrolledAndCanStillDrop() {
            Eligibility e = everyone("A", "B");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B");
            e.revoke("A");

            assertThat(o.registrationOf("A")).contains(enrolled("A"));
            assertThat(o.enroll("A", e).registration()).isEqualTo(enrolled("A"));
            assertThat(o.drop("A", e).promotedLearnerId()).isEqualTo("B");
        }

        @Test
        void predicateIsOnlyCalledForHeadsUpToTheFirstEligibleLearner() {
            Eligibility e = everyone("A", "B", "C");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C");
            e.clearCalls();

            o.drop("A", e);

            assertThat(e.calls).containsExactly("B");
        }

        @Test
        void reDroppingTheSameLearnerFails() {
            Eligibility e = everyone("A", "B");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B");
            o.drop("A", e);
            assertThatThrownBy(() -> o.drop("A", e)).isInstanceOf(NotRegisteredException.class);
        }

        @Test
        void aDroppedLearnerWhoReEnrollsGoesToTheTailOfTheQueue() {
            Eligibility e = everyone("A", "B", "C", "D");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C", "D");   // B, C, D waiting

            o.drop("A", e);                    // B promoted; C, D waiting
            EnrollmentResult r = o.enroll("A", e);

            assertThat(r.created()).isTrue();
            assertThat(r.registration()).isEqualTo(waitlisted("A", 3));
            assertThat(o.registrationOf("C")).contains(waitlisted("C", 1));
            assertThat(o.registrationOf("D")).contains(waitlisted("D", 2));
        }

        @Test
        void aDroppedLearnerWhoReEnrollsIntoAFreeSeatIsEnrolled() {
            Eligibility e = everyone("A");
            CourseOffering o = offering(1);
            o.enroll("A", e);
            o.drop("A", e);
            assertThat(o.enroll("A", e).registration()).isEqualTo(enrolled("A"));
        }

        @Test
        void aThrowingPredicateLeavesStateUnchangedEvenMidWalk() {
            Eligibility e = everyone("A", "B", "C", "D");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C", "D");
            e.revoke("B");                     // B would be removed, then the predicate fails on C
            Snapshot before = snapshot(o, UNIVERSE);

            Predicate<String> failsOnC = id -> {
                if (id.equals("C")) {
                    throw new IllegalStateException("boom");
                }
                return e.test(id);
            };

            assertThatThrownBy(() -> o.drop("A", failsOnC)).isInstanceOf(IllegalStateException.class);
            assertThat(snapshot(o, UNIVERSE)).isEqualTo(before);   // A still enrolled, B still queued
            assertThat(o.registrationOf("A")).contains(enrolled("A"));
            assertThat(o.registrationOf("B")).contains(waitlisted("B", 1));
        }

        @Test
        void resultListIsIndependentOfTheAggregate() {
            Eligibility e = everyone("A", "B", "C");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C");
            e.revoke("B");
            DropResult r = o.drop("A", e);

            assertThatThrownBy(() -> r.removedIneligible().add("Z"))
                    .isInstanceOf(UnsupportedOperationException.class);
            assertThat(o.summary().waitlisted()).isZero();
            assertThat(o.registrationOf("Z")).isEmpty();
        }

        @Test
        void resultNeverNamesTheDropperAsPromotedOrRemoved() {
            Eligibility e = everyone("A", "B", "C");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C");
            e.revoke("B");
            DropResult r = o.drop("A", e);
            assertThat(r.promotedLearnerId()).isNotEqualTo("A");
            assertThat(r.removedIneligible()).doesNotContain("A");
            assertThat(r.removedIneligible()).doesNotContain(r.promotedLearnerId());
        }
    }

    // ======================================================================================
    @Nested
    class DroppingAWaitlistedLearner {

        @Test
        void removesThemAndNobodyIsPromoted() {
            Eligibility e = everyone("A", "B", "C", "D");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C", "D");   // B, C, D waiting
            e.clearCalls();

            DropResult r = o.drop("C", e);

            assertThat(r.dropped()).isEqualTo(WAITLISTED);
            assertThat(r.promotedLearnerId()).isNull();
            assertThat(r.removedIneligible()).isEmpty();
            assertThat(e.calls).isEmpty();                              // eligibility never consulted
            assertThat(o.registrationOf("A")).contains(enrolled("A"));  // A untouched
            assertThat(o.registrationOf("C")).isEmpty();
        }

        @Test
        void learnersBehindMoveUpAndOrderIsPreserved() {
            Eligibility e = everyone("A", "B", "C", "D", "E");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C", "D", "E");   // B C D E waiting

            o.drop("C", e);

            assertThat(o.registrationOf("B")).contains(waitlisted("B", 1));
            assertThat(o.registrationOf("D")).contains(waitlisted("D", 2));
            assertThat(o.registrationOf("E")).contains(waitlisted("E", 3));
            assertThat(o.summary()).isEqualTo(new OfferingSummary("CS-1", 1, 1, 3, "JAVA-101"));
        }

        @Test
        void droppingTheHeadOfTheQueueDoesNotPromoteTheNextLearner() {
            Eligibility e = everyone("A", "B", "C");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C");

            DropResult r = o.drop("B", e);

            assertThat(r.promotedLearnerId()).isNull();
            assertThat(o.registrationOf("C")).contains(waitlisted("C", 1));
            assertThat(o.registrationOf("A")).contains(enrolled("A"));
        }

        @Test
        void aWaitlistedLearnerWhoLostEligibilityCanStillDropNormally() {
            Eligibility e = everyone("A", "B");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B");
            e.revoke("B");
            assertThat(o.drop("B", e).dropped()).isEqualTo(WAITLISTED);
        }
    }

    // ======================================================================================
    @Nested
    class DroppingAnUnregisteredLearner {

        @Test
        void failsWithNotRegisteredAndChangesNothing() {
            Eligibility e = everyone("A", "B", "C");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B");
            Snapshot before = snapshot(o, UNIVERSE);
            e.clearCalls();

            assertThatThrownBy(() -> o.drop("C", e))
                    .isInstanceOfSatisfying(NotRegisteredException.class,
                            ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.NOT_REGISTERED));

            assertThat(snapshot(o, UNIVERSE)).isEqualTo(before);
            assertThat(e.calls).isEmpty();
        }

        @Test
        void failsOnAnEmptyOffering() {
            CourseOffering o = offering(1);
            assertThatThrownBy(() -> o.drop("A", everyone("A"))).isInstanceOf(NotRegisteredException.class);
            assertThat(o.summary().enrolled()).isZero();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", " A", "A ", "A B", "é"})
        void invalidIdIsRejectedAsInvalidNotAsUnregistered(String bad) {
            CourseOffering o = offering(1);
            Eligibility e = everyone();
            Snapshot before = snapshot(o, UNIVERSE);
            assertThatThrownBy(() -> o.drop(bad, e)).isInstanceOf(InvalidLearnerIdException.class);
            assertThat(e.calls).isEmpty();
            assertThat(snapshot(o, UNIVERSE)).isEqualTo(before);
        }

        @Test
        void nullIdIsRejectedAsInvalid() {
            assertThatThrownBy(() -> offering(1).drop(null, everyone()))
                    .isInstanceOf(InvalidLearnerIdException.class);
        }
    }

    // ======================================================================================
    @Nested
    class Lookups {

        @Test
        void registrationOfReportsEnrolledWaitlistedAndAbsent() {
            Eligibility e = everyone("A", "B", "C");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C");
            assertThat(o.registrationOf("A")).contains(enrolled("A"));
            assertThat(o.registrationOf("B")).contains(waitlisted("B", 1));
            assertThat(o.registrationOf("C")).contains(waitlisted("C", 2));
            assertThat(o.registrationOf("D")).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " A", "A B", "é"})
        void registrationOfRejectsInvalidIds(String bad) {
            assertThatThrownBy(() -> offering(1).registrationOf(bad))
                    .isInstanceOf(InvalidLearnerIdException.class);
        }

        @Test
        void registrationOfRejectsNull() {
            assertThatThrownBy(() -> offering(1).registrationOf(null))
                    .isInstanceOf(InvalidLearnerIdException.class);
        }

        @Test
        void lookupsDoNotChangeState() {
            Eligibility e = everyone("A", "B");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B");
            Snapshot before = snapshot(o, UNIVERSE);
            for (int i = 0; i < 3; i++) {
                snapshot(o, UNIVERSE);
            }
            assertThat(snapshot(o, UNIVERSE)).isEqualTo(before);
        }

        @Test
        void summaryTracksTheCounts() {
            Eligibility e = everyone("A", "B", "C");
            CourseOffering o = offering(2);
            assertThat(o.summary()).isEqualTo(new OfferingSummary("CS-1", 2, 0, 0, "JAVA-101"));
            fill(o, e, "A", "B", "C");
            assertThat(o.summary()).isEqualTo(new OfferingSummary("CS-1", 2, 2, 1, "JAVA-101"));
            o.drop("A", e);
            assertThat(o.summary()).isEqualTo(new OfferingSummary("CS-1", 2, 2, 0, "JAVA-101"));
        }
    }

    // ======================================================================================
    @Nested
    class CrossOperationProperties {

        @Test
        void aWaitingLearnersPositionNeverGetsWorseAsOtherLearnersDropAndEnroll() {
            Eligibility e = everyone("A", "B", "C", "D", "E", "F", "G", "H");
            CourseOffering o = offering(2);
            fill(o, e, "A", "B", "C", "D", "E", "F");   // C D E F waiting

            int lastPositionOfF = o.registrationOf("F").orElseThrow().position();
            String[] steps = {"drop A", "enroll G", "drop D", "enroll H", "drop B", "drop E"};
            for (String step : steps) {
                String[] parts = step.split(" ");
                if (parts[0].equals("drop")) {
                    o.drop(parts[1], e);
                } else {
                    o.enroll(parts[1], e);
                }
                Optional<Registration> f = o.registrationOf("F");
                if (f.isPresent() && f.get().status() == WAITLISTED) {
                    assertThat(f.get().position()).isLessThanOrEqualTo(lastPositionOfF);
                    lastPositionOfF = f.get().position();
                }
            }
        }

        @Test
        void aNewcomerNeverJumpsAheadOfWaitingLearnersWhenASeatIsFreedByADrop() {
            Eligibility e = everyone("A", "B", "C", "D");
            CourseOffering o = offering(1);
            fill(o, e, "A", "B", "C");     // C waits behind B
            o.drop("A", e);                // B promoted in the same call
            EnrollmentResult d = o.enroll("D", e);
            assertThat(d.registration()).isEqualTo(waitlisted("D", 2));
            assertThat(o.registrationOf("C")).contains(waitlisted("C", 1));
        }

        @Test
        void aLearnerIsNeverInBothCollections() {
            Eligibility e = everyone(UNIVERSE.toArray(String[]::new));
            CourseOffering o = offering(3);
            for (String id : UNIVERSE) {
                o.enroll(id, e);
            }
            for (String id : List.of("A", "E", "B")) {
                o.drop(id, e);
            }
            long enrolledCount = UNIVERSE.stream()
                    .filter(id -> o.registrationOf(id).map(r -> r.status() == ENROLLED).orElse(false)).count();
            long waitingCount = UNIVERSE.stream()
                    .filter(id -> o.registrationOf(id).map(r -> r.status() == WAITLISTED).orElse(false)).count();
            assertThat(enrolledCount).isEqualTo(o.summary().enrolled());
            assertThat(waitingCount).isEqualTo(o.summary().waitlisted());
            assertThat(enrolledCount + waitingCount).isLessThanOrEqualTo(UNIVERSE.size());
        }
    }

    // ======================================================================================
    // Randomized comparison against an independent reference model
    // ======================================================================================

    /**
     * A deliberately naive model written in a different style from the aggregate: two plain lists,
     * rebuilt from scratch, no sets and no scan-then-apply. If the aggregate and this model agree
     * on every result and every state across thousands of random steps, a bug would have to be
     * present in both.
     */
    private static final class ReferenceModel {
        final int capacity;
        final List<String> seated = new ArrayList<>();
        final List<String> queue = new ArrayList<>();

        ReferenceModel(int capacity) {
            this.capacity = capacity;
        }

        Registration status(String id) {
            if (seated.contains(id)) {
                return enrolled(id);
            }
            int index = queue.indexOf(id);
            return index >= 0 ? waitlisted(id, index + 1) : null;
        }

        /** Returns the expected result, or the expected error code. */
        Object enroll(String id, Set<String> eligible) {
            Registration existing = status(id);
            if (existing != null) {
                return new EnrollmentResult(existing, false);
            }
            if (!eligible.contains(id)) {
                return ErrorCode.PREREQUISITE_NOT_MET;
            }
            if (seated.size() < capacity) {
                seated.add(id);
                return new EnrollmentResult(enrolled(id), true);
            }
            queue.add(id);
            return new EnrollmentResult(waitlisted(id, queue.size()), true);
        }

        Object drop(String id, Set<String> eligible) {
            if (queue.remove(id)) {
                return new DropResult(id, WAITLISTED, null, List.of());
            }
            if (!seated.remove(id)) {
                return ErrorCode.NOT_REGISTERED;
            }
            List<String> removed = new ArrayList<>();
            String promoted = null;
            while (!queue.isEmpty() && promoted == null) {
                String head = queue.remove(0);
                if (eligible.contains(head)) {
                    promoted = head;
                    seated.add(head);
                } else {
                    removed.add(head);
                }
            }
            return new DropResult(id, ENROLLED, promoted, removed);
        }
    }

    private static final List<String> RANDOM_POOL =
            List.of("A", "B", "C", "D", "E", "F", "G", "H", "I", "J");

    @Test
    void agreesWithTheReferenceModelAcrossRandomOperationSequences() {
        Map<String, Integer> coverage = new TreeMap<>();
        for (long seed = 1; seed <= 25; seed++) {
            runRandomScenario(seed, coverage);
        }
        // Guard against a vacuous run: every interesting situation must actually have occurred.
        assertThat(coverage).containsKeys(
                "enroll.new.enrolled", "enroll.new.waitlisted", "enroll.duplicate.enrolled",
                "enroll.duplicate.waitlisted", "enroll.rejected.ineligible", "enroll.rejected.invalid",
                "drop.enrolled.promoted", "drop.enrolled.promoted.withSkips", "drop.enrolled.nobodyWaiting",
                "drop.enrolled.queueEmptiedByIneligible", "drop.waitlisted", "drop.rejected.unregistered",
                "drop.rejected.invalid", "toggle.eligibility");
        coverage.forEach((name, count) -> assertThat(count).as(name).isPositive());
    }

    private void runRandomScenario(long seed, Map<String, Integer> coverage) {
        Random random = new Random(seed);
        int capacity = 1 + random.nextInt(4);
        CourseOffering offering = offering(capacity);
        ReferenceModel model = new ReferenceModel(capacity);
        Set<String> eligible = new HashSet<>();
        for (String id : RANDOM_POOL) {
            if (random.nextInt(4) != 0) {
                eligible.add(id);
            }
        }
        Predicate<String> predicate = eligible::contains;
        List<String> trace = new ArrayList<>();
        Map<String, Integer> lastWaitingPosition = new LinkedHashMap<>();

        for (int step = 0; step < 2_000; step++) {
            int kind = random.nextInt(100);
            String id = RANDOM_POOL.get(random.nextInt(RANDOM_POOL.size()));
            String context = "seed=" + seed + " step=" + step + " capacity=" + capacity
                    + " op=%s id=" + id + " trace=" + trace;

            Snapshot before = snapshot(offering, RANDOM_POOL);
            if (kind < 40) {
                trace.add("enroll " + id);
                Object expected = model.enroll(id, eligible);
                assertAgainst(() -> offering.enroll(id, predicate), expected, context.formatted("enroll"));
                recordEnrollCoverage(coverage, expected);
            } else if (kind < 70) {
                trace.add("drop " + id);
                Object expected = model.drop(id, eligible);
                assertAgainst(() -> offering.drop(id, predicate), expected, context.formatted("drop"));
                recordDropCoverage(coverage, expected);
            } else if (kind < 92) {
                trace.add("toggle " + id);
                if (!eligible.remove(id)) {
                    eligible.add(id);
                }
                coverage.merge("toggle.eligibility", 1, Integer::sum);
            } else if (kind < 96) {
                String bad = id + " ";
                trace.add("enroll-invalid");
                assertThatThrownBy(() -> offering.enroll(bad, predicate))
                        .as(context.formatted("enroll-invalid"))
                        .isInstanceOf(InvalidLearnerIdException.class);
                coverage.merge("enroll.rejected.invalid", 1, Integer::sum);
            } else {
                String bad = " " + id;
                trace.add("drop-invalid");
                assertThatThrownBy(() -> offering.drop(bad, predicate))
                        .as(context.formatted("drop-invalid"))
                        .isInstanceOf(InvalidLearnerIdException.class);
                coverage.merge("drop.rejected.invalid", 1, Integer::sum);
            }

            // A rejected or no-op step must not have changed anything observable.
            String last = trace.get(trace.size() - 1);
            Snapshot after = snapshot(offering, RANDOM_POOL);
            if (last.endsWith("-invalid") || last.startsWith("toggle")) {
                assertThat(after).as(context.formatted("unchanged")).isEqualTo(before);
            }

            // Full state equality with the model, and the structural invariants.
            for (String pooled : RANDOM_POOL) {
                Optional<Registration> actual = offering.registrationOf(pooled);
                Registration expectedStatus = model.status(pooled);
                assertThat(actual.orElse(null)).as(context.formatted("state of " + pooled))
                        .isEqualTo(expectedStatus);
            }
            OfferingSummary summary = offering.summary();
            assertThat(summary.enrolled()).as(context.formatted("enrolled count"))
                    .isEqualTo(model.seated.size()).isLessThanOrEqualTo(capacity);
            assertThat(summary.waitlisted()).as(context.formatted("waitlist count"))
                    .isEqualTo(model.queue.size());
            if (summary.waitlisted() > 0) {
                assertThat(summary.enrolled()).as(context.formatted("idle seat while waiting"))
                        .isEqualTo(capacity);
            }

            // A learner who stays on the waitlist never moves backwards.
            Map<String, Integer> nowWaiting = new LinkedHashMap<>();
            for (String pooled : RANDOM_POOL) {
                offering.registrationOf(pooled)
                        .filter(r -> r.status() == WAITLISTED)
                        .ifPresent(r -> nowWaiting.put(pooled, r.position()));
            }
            nowWaiting.forEach((learner, position) -> {
                Integer previous = lastWaitingPosition.get(learner);
                if (previous != null) {
                    assertThat(position).as(context.formatted("position of " + learner))
                            .isLessThanOrEqualTo(previous);
                }
            });
            lastWaitingPosition.clear();
            lastWaitingPosition.putAll(nowWaiting);
        }
    }

    private static void assertAgainst(java.util.concurrent.Callable<Object> action, Object expected, String context) {
        if (expected instanceof ErrorCode code) {
            Throwable thrown = org.assertj.core.api.Assertions.catchThrowable(action::call);
            assertThat(thrown).as(context).isInstanceOf(CourseWaitlistException.class);
            assertThat(((CourseWaitlistException) thrown).getErrorCode()).as(context).isEqualTo(code);
        } else {
            try {
                assertThat(action.call()).as(context).isEqualTo(expected);
            } catch (Exception e) {
                throw new AssertionError(context + " threw unexpectedly: " + e, e);
            }
        }
    }

    private static void recordEnrollCoverage(Map<String, Integer> coverage, Object expected) {
        if (expected instanceof ErrorCode) {
            coverage.merge("enroll.rejected.ineligible", 1, Integer::sum);
            return;
        }
        EnrollmentResult r = (EnrollmentResult) expected;
        String kind = r.registration().status() == ENROLLED ? "enrolled" : "waitlisted";
        coverage.merge("enroll." + (r.created() ? "new" : "duplicate") + "." + kind, 1, Integer::sum);
    }

    private static void recordDropCoverage(Map<String, Integer> coverage, Object expected) {
        if (expected instanceof ErrorCode) {
            coverage.merge("drop.rejected.unregistered", 1, Integer::sum);
            return;
        }
        DropResult r = (DropResult) expected;
        if (r.dropped() == WAITLISTED) {
            coverage.merge("drop.waitlisted", 1, Integer::sum);
        } else if (r.promotedLearnerId() != null) {
            coverage.merge("drop.enrolled.promoted", 1, Integer::sum);
            if (!r.removedIneligible().isEmpty()) {
                coverage.merge("drop.enrolled.promoted.withSkips", 1, Integer::sum);
            }
        } else if (!r.removedIneligible().isEmpty()) {
            coverage.merge("drop.enrolled.queueEmptiedByIneligible", 1, Integer::sum);
        } else {
            coverage.merge("drop.enrolled.nobodyWaiting", 1, Integer::sum);
        }
    }
}
