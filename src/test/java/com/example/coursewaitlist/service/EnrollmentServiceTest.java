package com.example.coursewaitlist.service;

import com.example.coursewaitlist.exception.ErrorCode;
import com.example.coursewaitlist.exception.InvalidLearnerIdException;
import com.example.coursewaitlist.exception.NotRegisteredException;
import com.example.coursewaitlist.exception.PrerequisiteNotMetException;
import com.example.coursewaitlist.model.CourseOffering;
import com.example.coursewaitlist.model.DropResult;
import com.example.coursewaitlist.model.EnrollmentResult;
import com.example.coursewaitlist.model.OfferingSummary;
import com.example.coursewaitlist.model.Registration;
import com.example.coursewaitlist.repository.InMemoryLearnerEligibilityRepository;
import com.example.coursewaitlist.repository.InMemoryOfferingRepository;
import com.example.coursewaitlist.repository.LearnerEligibilityRepository;
import com.example.coursewaitlist.repository.OfferingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static com.example.coursewaitlist.model.RegistrationStatus.ENROLLED;
import static com.example.coursewaitlist.model.RegistrationStatus.WAITLISTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Tests the service's wiring and locking only: the right collaborators are called with the right
 * arguments, exceptions surface unchanged, and the lock is held for exactly the right span. The
 * enrollment rules are covered by CourseOfferingTest, and contention scenarios belong to the
 * concurrency tests; nothing here duplicates either.
 */
class EnrollmentServiceTest {

    private static final long TIMEOUT_SECONDS = 10;

    private OfferingRepository offerings;
    private LearnerEligibilityRepository eligibility;
    private EnrollmentService service;

    @BeforeEach
    void setUp() {
        offerings = mock(OfferingRepository.class);
        eligibility = mock(LearnerEligibilityRepository.class);
        service = new EnrollmentService(offerings, eligibility);
    }

    /** A real offering returned by the mocked repository. */
    private CourseOffering offeringOf(int capacity) {
        CourseOffering offering = new CourseOffering("CS-1", capacity, "JAVA-101");
        when(offerings.find()).thenReturn(offering);
        return offering;
    }

    private void everyoneIsEligible() {
        when(eligibility.isEligible(anyString())).thenReturn(true);
    }

    // ======================================================================================
    // Construction
    // ======================================================================================

    @Test
    void rejectsANullOfferingRepositoryNamingTheParameter() {
        assertThatThrownBy(() -> new EnrollmentService(null, eligibility))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("offerings");
    }

    @Test
    void rejectsANullEligibilityRepositoryNamingTheParameter() {
        assertThatThrownBy(() -> new EnrollmentService(offerings, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("eligibility");
    }

    // ======================================================================================
    @Nested
    class Enrolling {

        @Test
        void enrollsIntoAFreeSeatConsultingEligibilityOnce() {
            offeringOf(2);
            everyoneIsEligible();

            EnrollmentResult result = service.enroll("A");

            assertThat(result.created()).isTrue();
            assertThat(result.registration()).isEqualTo(new Registration("A", ENROLLED, null));
            verify(eligibility).isEligible("A");
            verifyNoMoreInteractions(eligibility);
        }

        @Test
        void waitlistsWhenTheOfferingIsFull() {
            offeringOf(1);
            everyoneIsEligible();
            service.enroll("A");

            EnrollmentResult result = service.enroll("B");

            assertThat(result.created()).isTrue();
            assertThat(result.registration()).isEqualTo(new Registration("B", WAITLISTED, 1));
        }

        @Test
        void aDuplicateReturnsTheCurrentRegistrationWithoutConsultingEligibilityAgain() {
            offeringOf(1);
            everyoneIsEligible();
            service.enroll("A");

            EnrollmentResult again = service.enroll("A");

            assertThat(again.created()).isFalse();
            assertThat(again.registration()).isEqualTo(new Registration("A", ENROLLED, null));
            verify(eligibility, times(1)).isEligible("A");
        }

        @Test
        void anIneligibleLearnerIsRejectedAndNothingChanges() {
            offeringOf(2);
            when(eligibility.isEligible("A")).thenReturn(false);

            assertThatThrownBy(() -> service.enroll("A"))
                    .isInstanceOfSatisfying(PrerequisiteNotMetException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PREREQUISITE_NOT_MET));

            assertThat(service.getSummary().enrolled()).isZero();
            assertThat(service.getSummary().waitlisted()).isZero();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", " A", "A ", "A B", "é"})
        void anInvalidIdIsRejectedWithoutConsultingEligibility(String bad) {
            offeringOf(2);

            assertThatThrownBy(() -> service.enroll(bad)).isExactlyInstanceOf(InvalidLearnerIdException.class);

            verifyNoInteractions(eligibility);
        }

        @Test
        void aNullIdIsRejectedWithoutConsultingEligibility() {
            offeringOf(2);

            assertThatThrownBy(() -> service.enroll(null)).isExactlyInstanceOf(InvalidLearnerIdException.class);

            verifyNoInteractions(eligibility);
        }
    }

    // ======================================================================================
    @Nested
    class Dropping {

        @Test
        void dropPromotesTheHeadAndConsultsEligibilityOnlyForThatCandidate() {
            offeringOf(1);
            everyoneIsEligible();
            service.enroll("A");
            service.enroll("B");
            clearInvocations(eligibility);

            DropResult result = service.drop("A");

            assertThat(result.dropped()).isEqualTo(ENROLLED);
            assertThat(result.promotedLearnerId()).isEqualTo("B");
            assertThat(result.removedIneligible()).isEmpty();
            verify(eligibility).isEligible("B");
            verifyNoMoreInteractions(eligibility);
        }

        @Test
        void promotionUsesTheEligibilitySourcesCurrentAnswerForEachCandidate() {
            offeringOf(1);
            everyoneIsEligible();
            service.enroll("A");
            service.enroll("B");
            service.enroll("C");
            when(eligibility.isEligible("B")).thenReturn(false);   // B lost eligibility while waiting

            DropResult result = service.drop("A");

            assertThat(result.removedIneligible()).containsExactly("B");
            assertThat(result.promotedLearnerId()).isEqualTo("C");
        }

        @Test
        void droppingAWaitlistedLearnerPromotesNobodyAndConsultsNoEligibility() {
            offeringOf(1);
            everyoneIsEligible();
            service.enroll("A");
            service.enroll("B");
            clearInvocations(eligibility);

            DropResult result = service.drop("B");

            assertThat(result.dropped()).isEqualTo(WAITLISTED);
            assertThat(result.promotedLearnerId()).isNull();
            assertThat(service.getRegistration("A").status()).isEqualTo(ENROLLED);
            verifyNoInteractions(eligibility);
        }

        @Test
        void droppingAnUnregisteredLearnerFailsAndChangesNothing() {
            offeringOf(1);
            everyoneIsEligible();
            service.enroll("A");
            OfferingSummary before = service.getSummary();

            assertThatThrownBy(() -> service.drop("Z"))
                    .isInstanceOfSatisfying(NotRegisteredException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_REGISTERED));

            assertThat(service.getSummary()).isEqualTo(before);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", " A", "A B", "é"})
        void anInvalidIdIsRejectedAsInvalidWithoutConsultingEligibility(String bad) {
            offeringOf(1);

            assertThatThrownBy(() -> service.drop(bad)).isExactlyInstanceOf(InvalidLearnerIdException.class);

            verifyNoInteractions(eligibility);
        }

        @Test
        void aNullIdIsRejectedAsInvalid() {
            offeringOf(1);

            assertThatThrownBy(() -> service.drop(null)).isExactlyInstanceOf(InvalidLearnerIdException.class);

            verifyNoInteractions(eligibility);
        }
    }

    // ======================================================================================
    @Nested
    class SettingPrerequisiteCompletion {

        @Test
        void grantPassesTheExactArgumentsAndNeverTouchesTheOffering() {
            service.setPrerequisiteCompleted("A", true);

            verify(eligibility).setCompleted("A", true);
            verifyNoMoreInteractions(eligibility);
            verifyNoInteractions(offerings);
        }

        @Test
        void revokePassesFalseAndNeverTouchesTheOffering() {
            service.setPrerequisiteCompleted("A", false);

            verify(eligibility).setCompleted("A", false);
            verifyNoMoreInteractions(eligibility);
            verifyNoInteractions(offerings);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", " A", "A ", "A B", "A.B", "é", "​"})
        void anInvalidIdIsRejectedAndNothingIsWrittenOrRead(String bad) {
            assertThatThrownBy(() -> service.setPrerequisiteCompleted(bad, true))
                    .isExactlyInstanceOf(InvalidLearnerIdException.class);

            verifyNoInteractions(eligibility);
            verifyNoInteractions(offerings);
        }

        @Test
        void aNullIdIsRejectedAndNothingIsWrittenOrRead() {
            assertThatThrownBy(() -> service.setPrerequisiteCompleted(null, false))
                    .isExactlyInstanceOf(InvalidLearnerIdException.class);

            verifyNoInteractions(eligibility);
            verifyNoInteractions(offerings);
        }
    }

    // ======================================================================================
    @Nested
    class Reading {

        @Test
        void reportsAnEnrolledLearner() {
            CourseOffering offering = offeringOf(2);
            offering.enroll("A", id -> true);

            assertThat(service.getRegistration("A")).isEqualTo(new Registration("A", ENROLLED, null));
        }

        @Test
        void reportsAWaitlistedLearnerWithTheirPosition() {
            CourseOffering offering = offeringOf(1);
            offering.enroll("A", id -> true);
            offering.enroll("B", id -> true);
            offering.enroll("C", id -> true);

            assertThat(service.getRegistration("C")).isEqualTo(new Registration("C", WAITLISTED, 2));
        }

        @Test
        void anUnregisteredLearnerIsNotRegistered() {
            offeringOf(1);

            assertThatThrownBy(() -> service.getRegistration("Z"))
                    .isInstanceOfSatisfying(NotRegisteredException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_REGISTERED));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " A", "A B", "é"})
        void anInvalidIdIsReportedAsInvalidNeverAsNotRegistered(String bad) {
            offeringOf(1);

            assertThatThrownBy(() -> service.getRegistration(bad))
                    .isExactlyInstanceOf(InvalidLearnerIdException.class);
        }

        @Test
        void aNullIdIsReportedAsInvalidNeverAsNotRegistered() {
            offeringOf(1);

            assertThatThrownBy(() -> service.getRegistration(null))
                    .isExactlyInstanceOf(InvalidLearnerIdException.class);
        }

        @Test
        void summaryReportsTheCounts() {
            CourseOffering offering = offeringOf(2);
            offering.enroll("A", id -> true);
            offering.enroll("B", id -> true);
            offering.enroll("C", id -> true);

            assertThat(service.getSummary()).isEqualTo(new OfferingSummary("CS-1", 2, 2, 1, "JAVA-101"));
        }

        @Test
        void readsNeverConsultEligibility() {
            CourseOffering offering = offeringOf(1);
            offering.enroll("A", id -> true);
            offering.enroll("B", id -> true);

            service.getRegistration("A");
            service.getRegistration("B");
            service.getSummary();

            verifyNoInteractions(eligibility);
        }
    }

    // ======================================================================================
    // Locking. Probes run on a different thread because ReentrantLock is reentrant: a probe on the
    // calling thread would succeed even if the lock had leaked.
    // ======================================================================================

    /** Blocks the first caller at a chosen point until released; every later caller passes. */
    private static final class Gate {
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        private final AtomicBoolean armed = new AtomicBoolean(true);

        void passThrough() {
            if (!armed.compareAndSet(true, false)) {
                return;
            }
            entered.countDown();
            try {
                if (!release.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                    throw new AssertionError("gate was never released");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("interrupted while blocked at the gate", e);
            }
        }
    }

    /** Polls until the thread is parked (waiting for a lock) or has finished. */
    private static void awaitParkedOrFinished(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        while (thread.isAlive() && thread.getState() != Thread.State.WAITING) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("probe thread neither parked nor finished");
            }
            Thread.sleep(1);
        }
    }

    /** Fails unless a different thread can take the service lock and finish within the timeout. */
    private void assertLockIsFree() throws InterruptedException {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicReference<OfferingSummary> result = new AtomicReference<>();
        Thread probe = new Thread(() -> {
            try {
                result.set(service.getSummary());
            } catch (Throwable t) {
                failure.set(t);
            }
        }, "lock-probe");
        probe.start();
        probe.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
        if (probe.isAlive()) {
            probe.interrupt();
            throw new AssertionError("the service lock was not released");
        }
        assertThat(failure.get()).as("probe failure").isNull();
        assertThat(result.get()).isNotNull();
    }

    static Stream<Arguments> operations() {
        return Stream.of(
                Arguments.of("enroll", (Consumer<EnrollmentService>) s -> s.enroll("B"), false),
                Arguments.of("drop", (Consumer<EnrollmentService>) s -> s.drop("A"), false),
                Arguments.of("getRegistration", (Consumer<EnrollmentService>) s -> s.getRegistration("A"), false),
                Arguments.of("getSummary", (Consumer<EnrollmentService>) EnrollmentService::getSummary, false),
                Arguments.of("setPrerequisiteCompleted",
                        (Consumer<EnrollmentService>) s -> s.setPrerequisiteCompleted("B", true), true));
    }

    enum FailurePoint {
        ENROLL_FIND, DROP_FIND, GET_REGISTRATION_FIND, GET_SUMMARY_FIND,
        ENROLL_ELIGIBILITY, DROP_ELIGIBILITY, SET_PREREQUISITE_ELIGIBILITY
    }

    @Nested
    class Locking {

        @ParameterizedTest(name = "{0}")
        @MethodSource("com.example.coursewaitlist.service.EnrollmentServiceTest#operations")
        void theLockIsHeldWhileTheRepositoryIsCalled(
                String name, Consumer<EnrollmentService> operation, boolean blocksInEligibility)
                throws InterruptedException {
            CourseOffering offering = new CourseOffering("CS-1", 2, "JAVA-101");
            offering.enroll("A", id -> true);
            everyoneIsEligible();
            Gate gate = new Gate();
            if (blocksInEligibility) {
                when(offerings.find()).thenReturn(offering);
                doAnswer(invocation -> {
                    gate.passThrough();
                    return null;
                }).when(eligibility).setCompleted(anyString(), anyBoolean());
            } else {
                when(offerings.find()).thenAnswer(invocation -> {
                    gate.passThrough();
                    return offering;
                });
            }

            AtomicReference<Throwable> operationFailure = new AtomicReference<>();
            AtomicReference<Throwable> probeFailure = new AtomicReference<>();
            CountDownLatch probeStarted = new CountDownLatch(1);
            Thread operationThread = new Thread(() -> {
                try {
                    operation.accept(service);
                } catch (Throwable t) {
                    operationFailure.set(t);
                }
            }, "operation-thread");
            Thread probeThread = new Thread(() -> {
                probeStarted.countDown();
                try {
                    service.getSummary();
                } catch (Throwable t) {
                    probeFailure.set(t);
                }
            }, "probe-thread");

            try {
                operationThread.start();
                assertThat(gate.entered.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                        .as("the operation reached the repository").isTrue();

                probeThread.start();
                assertThat(probeStarted.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
                awaitParkedOrFinished(probeThread);

                // The probe is parked on the lock the blocked operation holds, not finished.
                assertThat(probeThread.isAlive())
                        .as("probe must be blocked while %s is inside the repository call", name).isTrue();
                assertThat(probeThread.getState()).isEqualTo(Thread.State.WAITING);

                gate.release.countDown();
                operationThread.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
                probeThread.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));

                assertThat(operationThread.isAlive()).as("operation finished").isFalse();
                assertThat(probeThread.isAlive()).as("probe finished once the lock was released").isFalse();
                assertThat(operationFailure.get()).as("operation failure").isNull();
                assertThat(probeFailure.get()).as("probe failure").isNull();
            } finally {
                gate.release.countDown();
                operationThread.interrupt();
                probeThread.interrupt();
                operationThread.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
                probeThread.join(TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS));
            }
        }

        @Test
        void aDomainFailureFromEnrollReleasesTheLock() throws InterruptedException {
            offeringOf(1);

            assertThatThrownBy(() -> service.enroll("bad id")).isInstanceOf(InvalidLearnerIdException.class);

            assertLockIsFree();
        }

        @Test
        void anIneligibleLearnerReleasesTheLock() throws InterruptedException {
            offeringOf(1);
            when(eligibility.isEligible("B")).thenReturn(false);

            assertThatThrownBy(() -> service.enroll("B")).isInstanceOf(PrerequisiteNotMetException.class);

            assertLockIsFree();
        }

        @Test
        void droppingAnUnregisteredLearnerReleasesTheLock() throws InterruptedException {
            offeringOf(1);

            assertThatThrownBy(() -> service.drop("Z")).isInstanceOf(NotRegisteredException.class);

            assertLockIsFree();
        }

        @Test
        void lookingUpAnUnregisteredLearnerReleasesTheLock() throws InterruptedException {
            offeringOf(1);

            assertThatThrownBy(() -> service.getRegistration("Z")).isInstanceOf(NotRegisteredException.class);

            assertLockIsFree();
        }

        @Test
        void anInvalidIdFromSetPrerequisiteCompletedReleasesTheLock() throws InterruptedException {
            offeringOf(1);

            assertThatThrownBy(() -> service.setPrerequisiteCompleted("bad id", true))
                    .isInstanceOf(InvalidLearnerIdException.class);

            assertLockIsFree();
        }

        @ParameterizedTest
        @EnumSource(FailurePoint.class)
        void anUnexpectedRepositoryFailurePropagatesAsTheSameInstanceAndReleasesTheLock(FailurePoint point)
                throws InterruptedException {
            RuntimeException boom = new IllegalStateException("repository exploded");
            CourseOffering offering = new CourseOffering("CS-1", 1, "JAVA-101");
            offering.enroll("A", id -> true);
            offering.enroll("B", id -> true);   // A enrolled, B waiting

            switch (point) {
                case ENROLL_FIND, DROP_FIND, GET_REGISTRATION_FIND, GET_SUMMARY_FIND ->
                        when(offerings.find()).thenThrow(boom).thenReturn(offering);
                case ENROLL_ELIGIBILITY, DROP_ELIGIBILITY -> {
                    when(offerings.find()).thenReturn(offering);
                    when(eligibility.isEligible(anyString())).thenThrow(boom);
                }
                case SET_PREREQUISITE_ELIGIBILITY -> {
                    when(offerings.find()).thenReturn(offering);
                    doThrow(boom).when(eligibility).setCompleted(anyString(), anyBoolean());
                }
            }

            assertThatThrownBy(() -> {
                switch (point) {
                    case ENROLL_FIND, ENROLL_ELIGIBILITY -> service.enroll("C");
                    case DROP_FIND, DROP_ELIGIBILITY -> service.drop("A");
                    case GET_REGISTRATION_FIND -> service.getRegistration("A");
                    case GET_SUMMARY_FIND -> service.getSummary();
                    case SET_PREREQUISITE_ELIGIBILITY -> service.setPrerequisiteCompleted("C", true);
                }
            }).isSameAs(boom);

            assertLockIsFree();
            assertThat(offering.summary()).as("aggregate untouched by the failed call")
                    .isEqualTo(new OfferingSummary("CS-1", 1, 1, 1, "JAVA-101"));
        }
    }

    // ======================================================================================
    // Real in-memory repositories together, single-threaded
    // ======================================================================================

    @Nested
    class WithRealRepositories {

        private EnrollmentService real;

        @BeforeEach
        void setUpReal() {
            real = new EnrollmentService(
                    new InMemoryOfferingRepository(new CourseOffering("CS-1", 1, "JAVA-101")),
                    new InMemoryLearnerEligibilityRepository());
        }

        @Test
        void aGrantMakesASubsequentEnrollmentSucceed() {
            assertThatThrownBy(() -> real.enroll("A")).isInstanceOf(PrerequisiteNotMetException.class);

            real.setPrerequisiteCompleted("A", true);
            EnrollmentResult result = real.enroll("A");

            assertThat(result.created()).isTrue();
            assertThat(result.registration()).isEqualTo(new Registration("A", ENROLLED, null));
        }

        @Test
        void revokingAnEnrolledLearnerDoesNotRemoveThem() {
            real.setPrerequisiteCompleted("A", true);
            real.enroll("A");

            real.setPrerequisiteCompleted("A", false);

            assertThat(real.getRegistration("A")).isEqualTo(new Registration("A", ENROLLED, null));
            EnrollmentResult again = real.enroll("A");
            assertThat(again.created()).isFalse();
            assertThat(again.registration().status()).isEqualTo(ENROLLED);
            assertThat(real.getSummary().enrolled()).isEqualTo(1);
        }

        @Test
        void aWaitlistedLearnerWhoLostEligibilityIsOnlyRemovedWhenPromotionReachesThem() {
            for (String id : List.of("A", "B", "C")) {
                real.setPrerequisiteCompleted(id, true);
                real.enroll(id);   // A enrolled; B then C waiting
            }

            real.setPrerequisiteCompleted("B", false);

            // Still queued, still counted, until promotion reaches them.
            assertThat(real.getRegistration("B")).isEqualTo(new Registration("B", WAITLISTED, 1));
            assertThat(real.getRegistration("C")).isEqualTo(new Registration("C", WAITLISTED, 2));
            assertThat(real.getSummary().waitlisted()).isEqualTo(2);

            DropResult result = real.drop("A");

            assertThat(result.removedIneligible()).containsExactly("B");
            assertThat(result.promotedLearnerId()).isEqualTo("C");
            assertThatThrownBy(() -> real.getRegistration("B")).isInstanceOf(NotRegisteredException.class);
            assertThat(real.getRegistration("C")).isEqualTo(new Registration("C", ENROLLED, null));
        }
    }
}
