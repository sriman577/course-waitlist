package com.example.coursewaitlist.service;

import com.example.coursewaitlist.exception.CourseWaitlistException;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.IntStream;

import static com.example.coursewaitlist.model.RegistrationStatus.ENROLLED;
import static com.example.coursewaitlist.model.RegistrationStatus.WAITLISTED;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Concurrency tests for {@link EnrollmentService}, using the real service, the real in-memory
 * repositories and the real {@code CourseOffering} aggregate.
 *
 * <p><b>What these tests can and cannot show.</b> A finite number of trials never proves that a race
 * is impossible. The primary evidence is therefore deterministic: every assertion is a property that
 * must hold under <i>every</i> interleaving (invariants checked through the public API, or
 * "the observed outcome equals the outcome of some serial execution"), so a correct implementation
 * can never fail them whatever the scheduler does. The trials only decide how likely a broken
 * implementation is to be caught, and that likelihood is measured by mutation testing, not assumed.
 *
 * <p><b>Coordination.</b> Workers start together on a {@link CyclicBarrier}; results come back
 * through {@link Future}s; every wait is bounded; the executor is shut down after every test and its
 * threads are verified dead. No test uses a sleep to order events.
 *
 * <p><b>Race amplifier.</b> {@link ProbingEligibility} can yield and spin inside the eligibility
 * lookup, which is exactly where the service makes a decision between "check" and "act". With the
 * lock this only slows things down; without it, it widens the race window. No assertion depends on
 * it. Scenario E3 additionally arms a bounded rendezvous inside the same decorator (see there).
 *
 * <p><b>Order.</b> Thread start order is never assumed to equal lock-acquisition order. Where order
 * matters (FIFO) it is first established from observable results, and where the true order is
 * unknowable the test compares against <i>all</i> serial orders.
 */
@Timeout(value = 240, unit = TimeUnit.SECONDS)
class EnrollmentServiceConcurrencyTest {

    private static final long WAIT_SECONDS = 30;
    private static final long RENDEZVOUS_NANOS = 2_000_000L;
    private static final String[] BAD_IDS = {"", " x", "x y", "é", null};

    // ---- expected results used by the eligibility-race scenarios (derived by hand) -------------
    private static final DropResult PROMOTES_C_AFTER_SKIPPING_B =
            new DropResult("A", ENROLLED, "C", List.of("B"));
    private static final DropResult PROMOTES_B = new DropResult("A", ENROLLED, "B", List.of());
    private static final DropResult SKIPS_B_AND_C = new DropResult("A", ENROLLED, null, List.of("B", "C"));

    private final List<Thread> workers = new CopyOnWriteArrayList<>();
    private final AtomicInteger workerSequence = new AtomicInteger();
    private final ExecutorService pool = Executors.newFixedThreadPool(48, task -> {
        Thread thread = new Thread(task, "conc-worker-" + workerSequence.incrementAndGet());
        thread.setDaemon(true);
        workers.add(thread);
        return thread;
    });

    @AfterEach
    void everyWorkerThreadMustHaveTerminated() throws InterruptedException {
        pool.shutdownNow();
        boolean terminated = pool.awaitTermination(WAIT_SECONDS, TimeUnit.SECONDS);
        for (Thread worker : workers) {
            worker.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
        }
        assertThat(terminated).as("executor terminated").isTrue();
        assertThat(workers).as("worker threads still alive").noneMatch(Thread::isAlive);
    }

    // ======================================================================================
    // A. Capacity safety
    // ======================================================================================

    @Test
    void a1_capacityIsNeverExceededWithManyDistinctLearners() throws Exception {
        List<String> ids = ids("L", 40);
        int trials = 150;
        for (int trial = 0; trial < trials; trial++) {
            Rig rig = new Rig(5, true);
            rig.grant(ids);

            List<Object> results = settleAll(race(forEachId(ids, id -> rig.service.enroll(id))));

            assertThat(results).as("trial %d", trial).allMatch(r -> r instanceof EnrollmentResult);
            List<EnrollmentResult> enrollments = results.stream().map(r -> (EnrollmentResult) r).toList();
            assertThat(enrollments).as("trial %d: every request created a registration", trial)
                    .allMatch(EnrollmentResult::created);
            assertThat(enrollments.stream().filter(r -> r.registration().status() == ENROLLED).count())
                    .as("trial %d: exactly capacity learners enrolled", trial).isEqualTo(5);
            List<Integer> positions = enrollments.stream()
                    .filter(r -> r.registration().status() == WAITLISTED)
                    .map(r -> r.registration().position()).sorted().toList();
            assertThat(positions).as("trial %d: waitlist positions", trial).containsExactlyElementsOf(range(1, 35));
            assertThat(rig.service.getSummary()).isEqualTo(new OfferingSummary("CS-1", 5, 5, 35, "JAVA-101"));
            for (int i = 0; i < ids.size(); i++) {
                assertThat(rig.service.getRegistration(ids.get(i)))
                        .as("trial %d: final state of %s equals what its own request reported", trial, ids.get(i))
                        .isEqualTo(enrollments.get(i).registration());
            }
            assertConsistent(rig.service, 5, ids, "a1 trial " + trial);
        }
        diag("A1: %d trials x 40 threads, capacity 5: always exactly 5 enrolled, positions 1..35, no duplicates", trials);
    }

    @Test
    void a2_ineligibleLearnersAreRejectedAndNeverRegistered() throws Exception {
        List<String> ids = ids("L", 40);
        List<String> ineligible = new ArrayList<>();
        List<String> eligible = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            (i % 5 == 0 ? ineligible : eligible).add(ids.get(i));
        }
        int trials = 100;
        for (int trial = 0; trial < trials; trial++) {
            Rig rig = new Rig(5, true);
            rig.grant(eligible);

            List<Object> results = settleAll(race(forEachId(ids, id -> rig.service.enroll(id))));

            int enrolled = 0;
            List<Integer> positions = new ArrayList<>();
            for (int i = 0; i < ids.size(); i++) {
                Object result = results.get(i);
                if (ineligible.contains(ids.get(i))) {
                    assertThat(result).as("trial %d: %s", trial, ids.get(i))
                            .isEqualTo(new Failure(ErrorCode.PREREQUISITE_NOT_MET));
                    assertNotRegistered(rig.service, ids.get(i));
                } else {
                    assertThat(result).as("trial %d: %s", trial, ids.get(i)).isInstanceOf(EnrollmentResult.class);
                    Registration registration = ((EnrollmentResult) result).registration();
                    if (registration.status() == ENROLLED) {
                        enrolled++;
                    } else {
                        positions.add(registration.position());
                    }
                }
            }
            Collections.sort(positions);
            assertThat(enrolled).as("trial %d", trial).isEqualTo(5);
            assertThat(positions).as("trial %d", trial).containsExactlyElementsOf(range(1, 27));
            assertThat(rig.service.getSummary()).isEqualTo(new OfferingSummary("CS-1", 5, 5, 27, "JAVA-101"));
            assertConsistent(rig.service, 5, ids, "a2 trial " + trial);
        }
        diag("A2: %d trials x 40 threads: the 8 ineligible learners always rejected, never registered", trials);
    }

    // ======================================================================================
    // B. Duplicate enrollment
    // ======================================================================================

    @Test
    void b1_concurrentDuplicatesForAFreeSeatCreateExactlyOneRegistration() throws Exception {
        int trials = 400;
        for (int trial = 0; trial < trials; trial++) {
            Rig rig = new Rig(2, true);
            rig.grant("A");
            rig.eligibility.clearLog();

            List<Object> results = settleAll(race(repeat(16, () -> rig.service.enroll("A"))));

            assertThat(results).as("trial %d", trial).allMatch(r -> r instanceof EnrollmentResult);
            List<EnrollmentResult> enrollments = results.stream().map(r -> (EnrollmentResult) r).toList();
            assertThat(enrollments.stream().filter(EnrollmentResult::created).count())
                    .as("trial %d: exactly one request created the registration", trial).isEqualTo(1);
            assertThat(enrollments).as("trial %d", trial)
                    .allMatch(r -> r.registration().equals(new Registration("A", ENROLLED, null)));
            assertThat(rig.service.getSummary()).isEqualTo(new OfferingSummary("CS-1", 2, 1, 0, "JAVA-101"));
            assertThat(rig.eligibility.log()).as("trial %d: duplicates never consult eligibility", trial)
                    .containsExactly("A");
            assertConsistent(rig.service, 2, List.of("A"), "b1 trial " + trial);
        }
        diag("B1: %d trials x 16 threads: exactly one created=true, 15 duplicates, one eligibility lookup", trials);
    }

    @Test
    void b2_concurrentDuplicatesWhenFullCreateExactlyOneWaitlistEntry() throws Exception {
        int trials = 400;
        for (int trial = 0; trial < trials; trial++) {
            Rig rig = new Rig(1, true);
            rig.grant("A", "B");
            rig.enroll("A");
            rig.eligibility.clearLog();

            List<Object> results = settleAll(race(repeat(16, () -> rig.service.enroll("B"))));

            List<EnrollmentResult> enrollments = results.stream().map(r -> (EnrollmentResult) r).toList();
            assertThat(enrollments.stream().filter(EnrollmentResult::created).count())
                    .as("trial %d", trial).isEqualTo(1);
            assertThat(enrollments).as("trial %d", trial)
                    .allMatch(r -> r.registration().equals(new Registration("B", WAITLISTED, 1)));
            assertThat(rig.service.getSummary()).isEqualTo(new OfferingSummary("CS-1", 1, 1, 1, "JAVA-101"));
            assertThat(rig.eligibility.log()).as("trial %d", trial).containsExactly("B");
            assertConsistent(rig.service, 1, List.of("A", "B"), "b2 trial " + trial);
        }
        diag("B2: %d trials x 16 threads: exactly one waitlist entry, all report position 1", trials);
    }

    // ======================================================================================
    // C. Concurrent drops
    // ======================================================================================

    @Test
    void c1_concurrentDropsOfOneEnrolledLearnerSucceedOnceAndPromoteOnce() throws Exception {
        List<String> universe = List.of("A", "B", "C", "D", "E");
        int trials = 300;
        for (int trial = 0; trial < trials; trial++) {
            Rig rig = new Rig(2, true);
            rig.grant(universe);
            rig.enroll("A", "B", "C", "D", "E");           // A, B enrolled; C, D, E waiting
            rig.eligibility.clearLog();

            List<Object> results = settleAll(race(repeat(12, () -> rig.service.drop("A"))));

            assertThat(results.stream().filter(r -> r instanceof DropResult).toList())
                    .as("trial %d: exactly one drop succeeds", trial)
                    .containsExactly(new DropResult("A", ENROLLED, "C", List.of()));
            assertThat(results.stream().filter(r -> r instanceof Failure).toList())
                    .as("trial %d: the others fail with NOT_REGISTERED", trial)
                    .hasSize(11).allMatch(r -> r.equals(new Failure(ErrorCode.NOT_REGISTERED)));
            assertThat(rig.service.getRegistration("B")).isEqualTo(new Registration("B", ENROLLED, null));
            assertThat(rig.service.getRegistration("C")).isEqualTo(new Registration("C", ENROLLED, null));
            assertThat(rig.service.getRegistration("D")).isEqualTo(new Registration("D", WAITLISTED, 1));
            assertThat(rig.service.getRegistration("E")).isEqualTo(new Registration("E", WAITLISTED, 2));
            assertNotRegistered(rig.service, "A");
            assertThat(rig.eligibility.log()).as("trial %d: promotion happened exactly once", trial)
                    .containsExactly("C");
            assertConsistent(rig.service, 2, universe, "c1 trial " + trial);
        }
        diag("C1: %d trials x 12 threads: one successful drop, 11 NOT_REGISTERED, one promotion", trials);
    }

    @Test
    void c2_concurrentDropsOfOneWaitlistedLearnerSucceedOnceAndPromoteNobody() throws Exception {
        List<String> universe = List.of("A", "B", "C", "D");
        int trials = 300;
        for (int trial = 0; trial < trials; trial++) {
            Rig rig = new Rig(1, true);
            rig.grant(universe);
            rig.enroll("A", "B", "C", "D");                // A enrolled; B, C, D waiting
            rig.eligibility.clearLog();

            List<Object> results = settleAll(race(repeat(12, () -> rig.service.drop("C"))));

            assertThat(results.stream().filter(r -> r instanceof DropResult).toList())
                    .as("trial %d", trial).containsExactly(new DropResult("C", WAITLISTED, null, List.of()));
            assertThat(results.stream().filter(r -> r instanceof Failure).toList())
                    .as("trial %d", trial).hasSize(11)
                    .allMatch(r -> r.equals(new Failure(ErrorCode.NOT_REGISTERED)));
            assertThat(rig.service.getRegistration("A")).isEqualTo(new Registration("A", ENROLLED, null));
            assertThat(rig.service.getRegistration("B")).isEqualTo(new Registration("B", WAITLISTED, 1));
            assertThat(rig.service.getRegistration("D")).isEqualTo(new Registration("D", WAITLISTED, 2));
            assertNotRegistered(rig.service, "C");
            assertThat(rig.eligibility.log()).as("trial %d: nobody promoted", trial).isEmpty();
            assertConsistent(rig.service, 1, universe, "c2 trial " + trial);
        }
        diag("C2: %d trials x 12 threads: one successful drop, 11 NOT_REGISTERED, nobody promoted", trials);
    }

    // ======================================================================================
    // D. Concurrent enrollment and drop: every outcome must equal some serial outcome
    // ======================================================================================

    @Test
    void d1_oneDropRacingTwoEnrollmentsMatchesSomeSerialOrder() throws Exception {
        verifyScenario(scenarioD1(), 400);
    }

    @Test
    void d2_dropsOfEnrolledAndWaitlistedLearnersRacingAnEnrollmentMatchSomeSerialOrder() throws Exception {
        verifyScenario(scenarioD2(), 300);
    }

    @Test
    void d3_enrollThenDropByOneThreadRacingOthersMatchesSomeSerialOrder() throws Exception {
        verifyScenario(scenarioD3(), 300);
    }

    // ======================================================================================
    // E. Eligibility updates racing promotion
    // ======================================================================================

    @Test
    void e1_revokingAWaitlistedLearnerRacingAPromotingDropHasExactlyTwoValidOutcomes() throws Exception {
        Scenario scenario = scenarioE1();
        Set<Observation> observed = verifyScenario(scenario, 500);

        // Stated independently of the checker. Revoke first: the lazy walk skips B and promotes C.
        // Drop first: B is promoted, and the later revoke finds B already enrolled and leaves them.
        assertThat(dropResults(serialOutcomes(scenario), 1, 0))
                .containsExactlyInAnyOrder(PROMOTES_C_AFTER_SKIPPING_B, PROMOTES_B);
        assertThat(dropResults(observed, 1, 0)).isSubsetOf(PROMOTES_C_AFTER_SKIPPING_B, PROMOTES_B);
    }

    @Test
    void e2_grantingAnIneligibleWaitlistedLearnerRacingAPromotingDropHasExactlyTwoValidOutcomes() throws Exception {
        Scenario scenario = scenarioE2();
        Set<Observation> observed = verifyScenario(scenario, 500);

        // Grant first: B is eligible when the walk reaches them. Drop first: B is skipped and removed.
        assertThat(dropResults(serialOutcomes(scenario), 1, 0))
                .containsExactlyInAnyOrder(PROMOTES_C_AFTER_SKIPPING_B, PROMOTES_B);
        assertThat(dropResults(observed, 1, 0)).isSubsetOf(PROMOTES_C_AFTER_SKIPPING_B, PROMOTES_B);
    }

    /**
     * Two eligibility writes (grant B, revoke C) race one promoting drop. B starts ineligible and C
     * eligible, both waiting behind A.
     *
     * <p>Why {@code SKIPS_B_AND_C} (the walk skips B <i>and</i> C, promoting nobody) is impossible
     * while updates and promotion share the service lock: the walk runs entirely inside one critical
     * section, so every flag it reads reflects the same point in the lock order. It can only read B
     * as ineligible if the drop is ordered before "grant B". The thread runs its steps in order, so
     * "revoke C" is ordered after "grant B" and therefore after the drop, and C is still eligible when
     * the walk reaches it: B is skipped and C promoted. Reading C as ineligible instead requires "revoke
     * C" to have run before the drop, hence "grant B" too, so B is read as eligible and promoted.
     * Skipping both would need a write to land <i>in the middle</i> of the walk, which is exactly what
     * running an update outside the lock would permit.
     *
     * <p>To make that mid-walk interleaving likely if the lock were missing, the decorator arms a
     * bounded rendezvous: after the walk reads B, it waits (up to 2 ms) for both writes; and the first
     * write waits (up to 2 ms) for the walk to have read B. With the lock this only costs a few
     * milliseconds because the writes cannot run during the walk. The assertions never depend on it.
     */
    @Test
    void e3_noWriteCanLandInTheMiddleOfAPromotionWalk() throws Exception {
        Scenario scenario = scenarioE3();
        Set<Observation> observed = verifyScenario(scenario, 500);

        assertThat(dropResults(serialOutcomes(scenario), 1, 0))
                .as("the intermediate outcome is not a serial outcome")
                .containsExactlyInAnyOrder(PROMOTES_C_AFTER_SKIPPING_B, PROMOTES_B)
                .doesNotContain(SKIPS_B_AND_C);
        assertThat(dropResults(observed, 1, 0))
                .as("the intermediate outcome was never observed").doesNotContain(SKIPS_B_AND_C);
    }

    @Test
    void e4_revokingEligibilityNeverRemovesAnEnrolledLearner() throws Exception {
        int trials = 40;
        for (int trial = 0; trial < trials; trial++) {
            Rig rig = new Rig(2, true);
            rig.grant("A");
            rig.enroll("A");

            List<Callable<Object>> tasks = new ArrayList<>();
            tasks.add(() -> {
                for (int i = 0; i < 500; i++) {
                    rig.service.setPrerequisiteCompleted("A", i % 2 == 0);
                }
                return "OK";
            });
            for (int t = 0; t < 4; t++) {
                tasks.add(() -> {
                    int violations = 0;
                    for (int i = 0; i < 200; i++) {
                        EnrollmentResult result = rig.service.enroll("A");
                        if (result.created() || result.registration().status() != ENROLLED) {
                            violations++;
                        }
                    }
                    return violations;
                });
            }
            List<Object> results = settleAll(race(tasks));

            assertThat(results.get(0)).as("trial %d: flipper finished", trial).isEqualTo("OK");
            assertThat(results.subList(1, 5)).as("trial %d: no request saw anything but a duplicate", trial)
                    .containsOnly(0);
            assertThat(rig.service.getRegistration("A")).isEqualTo(new Registration("A", ENROLLED, null));
            assertThat(rig.service.getSummary()).isEqualTo(new OfferingSummary("CS-1", 2, 1, 0, "JAVA-101"));
        }
        diag("E4: %d trials: A stayed enrolled while a thread flipped their flag 500x under 4x200 enrolls", trials);
    }

    // ======================================================================================
    // F. FIFO under concurrency
    //    Thread start order is not lock order, so the queue order is first read back from the
    //    results of a concurrent enrollment phase, and only then are promotions compared to it.
    // ======================================================================================

    private record QueueState(List<String> enrolled, List<String> queue) {
    }

    private QueueState enrollConcurrently(Rig rig, List<String> ids, int capacity, String context) throws Exception {
        List<Object> results = settleAll(race(forEachId(ids, id -> rig.service.enroll(id))));
        List<String> enrolled = new ArrayList<>();
        Map<Integer, String> byPosition = new TreeMap<>();
        for (int i = 0; i < ids.size(); i++) {
            assertThat(results.get(i)).as(context).isInstanceOf(EnrollmentResult.class);
            EnrollmentResult result = (EnrollmentResult) results.get(i);
            assertThat(result.created()).as(context).isTrue();
            Registration registration = result.registration();
            if (registration.status() == ENROLLED) {
                enrolled.add(ids.get(i));
            } else {
                assertThat(byPosition.put(registration.position(), ids.get(i)))
                        .as("%s: position %d claimed twice", context, registration.position()).isNull();
            }
        }
        assertThat(enrolled).as(context).hasSize(capacity);
        assertThat(byPosition.keySet()).as(context).containsExactlyElementsOf(range(1, ids.size() - capacity));
        List<String> queue = new ArrayList<>(byPosition.values());
        for (int i = 0; i < queue.size(); i++) {
            assertThat(rig.service.getRegistration(queue.get(i)))
                    .as("%s: the queue read back from results matches the service", context)
                    .isEqualTo(new Registration(queue.get(i), WAITLISTED, i + 1));
        }
        return new QueueState(enrolled, queue);
    }

    @Test
    void f1_sequentialDropsPromoteInTheEstablishedFifoOrder() throws Exception {
        List<String> ids = ids("Q", 24);
        int trials = 60;
        for (int trial = 0; trial < trials; trial++) {
            String context = "f1 trial " + trial;
            Rig rig = new Rig(4, true);
            rig.grant(ids);
            QueueState state = enrollConcurrently(rig, ids, 4, context);

            for (int k = 0; k < 4; k++) {
                DropResult drop = rig.service.drop(state.enrolled().get(k));
                assertThat(drop.promotedLearnerId()).as("%s: promotion %d", context, k)
                        .isEqualTo(state.queue().get(k));
                assertThat(drop.removedIneligible()).isEmpty();
            }
            assertQueuePrefixPromoted(rig, state, 4, context);
            assertConsistent(rig.service, 4, ids, context);
        }
        diag("F1: %d trials: 24 concurrent enrollments at capacity 4, then 4 drops promoted queue[0..3] in order", trials);
    }

    @Test
    void f2_concurrentDropsPromoteExactlyTheQueuePrefixInQueueOrder() throws Exception {
        List<String> ids = ids("Q", 24);
        int trials = 60;
        for (int trial = 0; trial < trials; trial++) {
            String context = "f2 trial " + trial;
            Rig rig = new Rig(4, true);
            rig.grant(ids);
            QueueState state = enrollConcurrently(rig, ids, 4, context);
            rig.eligibility.clearLog();

            List<Object> results = settleAll(race(forEachId(state.enrolled(), id -> rig.service.drop(id))));

            assertThat(results).as(context).allMatch(r -> r instanceof DropResult);
            List<String> promoted = results.stream().map(r -> ((DropResult) r).promotedLearnerId()).toList();
            assertThat(promoted).as("%s: each drop promoted a distinct learner", context)
                    .doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(state.queue().subList(0, 4));
            assertThat(results).as(context).allMatch(r -> ((DropResult) r).removedIneligible().isEmpty());
            // The walk examines the head under the lock, so the lookup log is the queue prefix, in order.
            assertThat(rig.eligibility.log()).as("%s: promotion order", context)
                    .containsExactlyElementsOf(state.queue().subList(0, 4));
            assertQueuePrefixPromoted(rig, state, 4, context);
            assertConsistent(rig.service, 4, ids, context);
        }
        diag("F2: %d trials: 4 concurrent drops promoted exactly queue[0..3], examined in queue order", trials);
    }

    private record Promotion(String promoted, List<String> removed) {
    }

    @Test
    void f3_concurrentDropsSkipRevokedLearnersLazilyAndInFifoOrder() throws Exception {
        List<String> ids = ids("Q", 24);
        int trials = 60;
        for (int trial = 0; trial < trials; trial++) {
            String context = "f3 trial " + trial;
            Rig rig = new Rig(4, true);
            rig.grant(ids);
            QueueState state = enrollConcurrently(rig, ids, 4, context);
            List<String> q = state.queue();
            rig.revoke(q.get(1), q.get(3));
            rig.eligibility.clearLog();

            List<Object> results = settleAll(race(forEachId(state.enrolled(), id -> rig.service.drop(id))));

            assertThat(results).as(context).allMatch(r -> r instanceof DropResult);
            List<Promotion> promotions = results.stream()
                    .map(r -> new Promotion(((DropResult) r).promotedLearnerId(), ((DropResult) r).removedIneligible()))
                    .toList();
            // Which dropper gets which result depends on lock order, but the multiset of results does not.
            assertThat(promotions).as("%s: promotions", context).containsExactlyInAnyOrder(
                    new Promotion(q.get(0), List.of()),
                    new Promotion(q.get(2), List.of(q.get(1))),
                    new Promotion(q.get(4), List.of(q.get(3))),
                    new Promotion(q.get(5), List.of()));
            assertThat(rig.eligibility.log()).as("%s: walk order", context)
                    .containsExactlyElementsOf(q.subList(0, 6));
            assertNotRegistered(rig.service, q.get(1));
            assertNotRegistered(rig.service, q.get(3));
            for (int j = 6; j < q.size(); j++) {
                assertThat(rig.service.getRegistration(q.get(j)))
                        .as("%s: %s keeps its relative place", context, q.get(j))
                        .isEqualTo(new Registration(q.get(j), WAITLISTED, j - 5));
            }
            assertConsistent(rig.service, 4, ids, context);
        }
        diag("F3: %d trials: with queue[1] and queue[3] revoked, 4 concurrent drops promoted q0,q2,q4,q5", trials);
    }

    private static void assertQueuePrefixPromoted(Rig rig, QueueState state, int promotedCount, String context) {
        List<String> queue = state.queue();
        for (int i = 0; i < promotedCount; i++) {
            assertThat(rig.service.getRegistration(queue.get(i))).as("%s: %s", context, queue.get(i))
                    .isEqualTo(new Registration(queue.get(i), ENROLLED, null));
        }
        for (int j = promotedCount; j < queue.size(); j++) {
            assertThat(rig.service.getRegistration(queue.get(j))).as("%s: %s", context, queue.get(j))
                    .isEqualTo(new Registration(queue.get(j), WAITLISTED, j - promotedCount + 1));
        }
    }

    // ======================================================================================
    // G. Snapshots and a mixed workload
    // ======================================================================================

    /**
     * Readers run while writers churn. Each snapshot is judged on its own: a summary against itself,
     * a registration against itself. Separate reads are not compared with one another while writers
     * are active, because they may legitimately observe different serialized states. Cross-record
     * counts are compared only after the writers have finished.
     */
    @Test
    void g1_everySnapshotIsWellFormedWhileWritersChurn() throws Exception {
        List<String> ids = ids("G", 10);
        int trials = 25;
        long readerIterations = 0;
        for (int trial = 0; trial < trials; trial++) {
            Rig rig = new Rig(3, false);
            rig.grant(ids);
            AtomicInteger writersRunning = new AtomicInteger(4);
            List<Callable<Object>> tasks = new ArrayList<>();
            for (int w = 0; w < 4; w++) {
                long seed = trial * 100L + w;
                tasks.add(() -> {
                    try {
                        Random random = new Random(seed);
                        for (int i = 0; i < 400; i++) {
                            churn(rig.service, random, ids);
                        }
                        return "OK";
                    } finally {
                        writersRunning.decrementAndGet();
                    }
                });
            }
            tasks.add(() -> readSnapshots(rig.service, ids, writersRunning));

            List<Object> results = settleAll(race(tasks));

            assertThat(results.subList(0, 4)).as("trial %d: writers", trial).containsOnly("OK");
            readerIterations += ((Number) results.get(4)).longValue();
            assertConsistent(rig.service, 3, ids, "g1 trial " + trial);
        }
        diag("G1: %d trials: 4 writers x 400 ops against 1 reader; %d well-formed snapshots checked", trials, readerIterations);
    }

    private static void churn(EnrollmentService service, Random random, List<String> ids) {
        String id = ids.get(random.nextInt(ids.size()));
        if (random.nextBoolean()) {
            service.enroll(id);   // everyone is eligible here, so no domain error is expected
        } else {
            try {
                service.drop(id);
            } catch (NotRegisteredException expected) {
                // dropping someone not registered is an ordinary outcome of random churn
            }
        }
    }

    private static int readSnapshots(EnrollmentService service, List<String> ids, AtomicInteger writersRunning) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        Random random = new Random(7);
        int iterations = 0;
        while ((writersRunning.get() > 0 || iterations == 0) && System.nanoTime() < deadline) {
            OfferingSummary summary = service.getSummary();
            if (summary.enrolled() > summary.capacity()) {
                throw new AssertionError("torn summary, enrolled exceeds capacity: " + summary);
            }
            if (summary.waitlisted() > 0 && summary.enrolled() != summary.capacity()) {
                throw new AssertionError("torn summary, learners waiting with a free seat: " + summary);
            }
            try {
                Registration registration = service.getRegistration(ids.get(random.nextInt(ids.size())));
                if (registration.status() == ENROLLED && registration.position() != null) {
                    throw new AssertionError("enrolled registration with a position: " + registration);
                }
                if (registration.status() == WAITLISTED
                        && (registration.position() < 1 || registration.position() > ids.size())) {
                    throw new AssertionError("waitlist position out of range: " + registration);
                }
            } catch (NotRegisteredException expected) {
                // not registered at this instant is a valid answer
            }
            iterations++;
        }
        return iterations;
    }

    private static final class Counters {
        final AtomicInteger created = new AtomicInteger();
        final AtomicInteger drops = new AtomicInteger();
        final AtomicInteger removed = new AtomicInteger();
        final Queue<String> problems = new ConcurrentLinkedQueue<>();
    }

    @Test
    void g2_aMixedWorkloadKeepsEveryInvariantAndConservesLearners() throws Exception {
        List<String> pool = ids("M", 12);
        for (long seed = 1; seed <= 5; seed++) {
            Rig rig = new Rig(3, true);
            for (int i = 0; i < pool.size(); i += 2) {
                rig.grant(pool.get(i));
            }
            Counters counters = new Counters();
            List<Callable<Object>> tasks = new ArrayList<>();
            for (int t = 0; t < 6; t++) {
                long threadSeed = seed * 31 + t;
                tasks.add(() -> {
                    Random random = new Random(threadSeed);
                    for (int i = 0; i < 1500; i++) {
                        randomOperation(rig.service, random, pool, counters);
                    }
                    return "OK";
                });
            }

            List<Object> results = settleAll(race(tasks));

            assertThat(results).as("seed %d", seed).containsOnly("OK");
            assertThat(counters.problems).as("seed %d", seed).isEmpty();
            OfferingSummary summary = rig.service.getSummary();
            // Conservation: a new registration adds one, a successful drop removes the dropper and every
            // learner it removed from the queue; promotion only moves a learner between the two sets.
            assertThat(summary.enrolled() + summary.waitlisted())
                    .as("seed %d: registered learners = created - drops - removed", seed)
                    .isEqualTo(counters.created.get() - counters.drops.get() - counters.removed.get());
            assertConsistent(rig.service, 3, pool, "g2 seed " + seed);
            diag("G2 seed %d: 6 threads x 1500 ops: %d created, %d drops, %d removed ineligible, final (%d,%d)",
                    seed, counters.created.get(), counters.drops.get(), counters.removed.get(),
                    summary.enrolled(), summary.waitlisted());
        }
    }

    private static void randomOperation(EnrollmentService service, Random random, List<String> pool, Counters c) {
        String id = pool.get(random.nextInt(pool.size()));
        int roll = random.nextInt(100);
        if (roll < 35) {
            try {
                EnrollmentResult result = service.enroll(id);
                if (result.created()) {
                    c.created.incrementAndGet();
                }
                if (!result.registration().learnerId().equals(id)) {
                    c.problems.add("enroll(" + id + ") answered for " + result.registration().learnerId());
                }
            } catch (PrerequisiteNotMetException expected) {
                // the learner's flag is false at this instant
            }
        } else if (roll < 60) {
            try {
                DropResult result = service.drop(id);
                c.drops.incrementAndGet();
                c.removed.addAndGet(result.removedIneligible().size());
                if (!result.learnerId().equals(id) || id.equals(result.promotedLearnerId())
                        || result.removedIneligible().contains(id)) {
                    c.problems.add("incoherent drop result for " + id + ": " + result);
                }
            } catch (NotRegisteredException expected) {
                // not registered at this instant
            }
        } else if (roll < 70) {
            service.setPrerequisiteCompleted(id, true);
        } else if (roll < 80) {
            service.setPrerequisiteCompleted(id, false);
        } else if (roll < 88) {
            try {
                Registration registration = service.getRegistration(id);
                if (!registration.learnerId().equals(id)) {
                    c.problems.add("getRegistration(" + id + ") answered for " + registration.learnerId());
                }
            } catch (NotRegisteredException expected) {
                // not registered at this instant
            }
        } else if (roll < 92) {
            OfferingSummary summary = service.getSummary();
            if (summary.enrolled() > summary.capacity()
                    || (summary.waitlisted() > 0 && summary.enrolled() != summary.capacity())) {
                c.problems.add("torn summary " + summary);
            }
        } else {
            String bad = BAD_IDS[random.nextInt(BAD_IDS.length)];
            int which = random.nextInt(4);
            try {
                switch (which) {
                    case 0 -> service.enroll(bad);
                    case 1 -> service.drop(bad);
                    case 2 -> service.getRegistration(bad);
                    default -> service.setPrerequisiteCompleted(bad, true);
                }
                c.problems.add("invalid id was accepted by operation " + which);
            } catch (InvalidLearnerIdException expected) {
                // rejected as required; the conservation check would expose any state it changed
            }
        }
    }

    // ======================================================================================
    // H. Self-tests of the serial-outcome checker (deterministic: no threads, no scheduler)
    // ======================================================================================

    @Test
    void h1_theCheckerAcceptsEverySerialOutcomeAndIsNotVacuous() {
        Scenario scenario = scenarioD1();
        Set<Observation> serial = serialOutcomes(scenario);
        List<List<Integer>> orders = interleavings(lengths(scenario));

        assertThat(orders).hasSize(6);
        for (List<Integer> order : orders) {
            assertThat(serial).contains(replay(scenario, order));
        }
        assertThat(serial.size()).as("different orders give different outcomes").isGreaterThan(1);
    }

    @Test
    void h2_theCheckerRejectsTwoCreatedRegistrationsForOneLearner() {
        Scenario scenario = new Scenario("H2", 1, rig -> rig.grant("A"),
                List.of(List.of(Step.enroll("A")), List.of(Step.enroll("A"))), List.of("A"), null);
        Set<Observation> serial = serialOutcomes(scenario);
        Observation any = serial.iterator().next();
        EnrollmentResult created = new EnrollmentResult(new Registration("A", ENROLLED, null), true);
        EnrollmentResult duplicate = new EnrollmentResult(new Registration("A", ENROLLED, null), false);

        assertThat(serial).containsExactlyInAnyOrder(
                new Observation(List.of(List.of(created), List.of(duplicate)), any.state()),
                new Observation(List.of(List.of(duplicate), List.of(created)), any.state()));
        assertThat(serial).doesNotContain(
                new Observation(List.of(List.of(created), List.of(created)), any.state()));
    }

    @Test
    void h3_theCheckerRejectsTwoSuccessfulDropsOfOneLearner() {
        Scenario scenario = new Scenario("H3", 1, rig -> {
            rig.grant("A", "B");
            rig.enroll("A", "B");
        }, List.of(List.of(Step.drop("A")), List.of(Step.drop("A"))), List.of("A", "B"), null);
        Set<Observation> serial = serialOutcomes(scenario);
        Observation any = serial.iterator().next();
        DropResult success = new DropResult("A", ENROLLED, "B", List.of());
        Failure notRegistered = new Failure(ErrorCode.NOT_REGISTERED);

        assertThat(serial).containsExactlyInAnyOrder(
                new Observation(List.of(List.of(success), List.of(notRegistered)), any.state()),
                new Observation(List.of(List.of(notRegistered), List.of(success)), any.state()));
        assertThat(serial).doesNotContain(
                new Observation(List.of(List.of(success), List.of(success)), any.state()));
    }

    @Test
    void h4_theCheckerPreservesEachThreadsProgramOrder() {
        Scenario scenario = scenarioD3();
        Set<Observation> serial = serialOutcomes(scenario);

        assertThat(interleavings(lengths(scenario))).hasSize(12);
        // Thread 0 is [enroll B, drop B]. If its order were ever violated, "drop B" would run first and
        // fail with NOT_REGISTERED in some serial outcome.
        for (Observation observation : serial) {
            assertThat(observation.results().get(0).get(0)).isInstanceOf(EnrollmentResult.class);
            assertThat(observation.results().get(0).get(1)).isInstanceOf(DropResult.class);
        }
    }

    @Test
    void h5_everyReplayStartsFromAFreshRig() {
        Scenario scenario = scenarioD2();
        assertThat(serialOutcomes(scenario)).isEqualTo(serialOutcomes(scenario));

        List<Integer> order = interleavings(lengths(scenario)).get(5);
        assertThat(replay(scenario, order)).isEqualTo(replay(scenario, order));
    }

    @Test
    void h6_theCheckerRejectsThePromotionWalkSkippingBothLearnersInE3() {
        Scenario scenario = scenarioE3();
        Set<Observation> serial = serialOutcomes(scenario);
        Observation legitimate = serial.iterator().next();

        List<List<Object>> forgedResults = new ArrayList<>();
        forgedResults.add(legitimate.results().get(0));
        forgedResults.add(List.of(SKIPS_B_AND_C));
        Observation forged = new Observation(forgedResults, legitimate.state());

        assertThat(serial).doesNotContain(forged);
        assertThat(dropResults(serial, 1, 0)).doesNotContain(SKIPS_B_AND_C);
    }

    // ======================================================================================
    // Scenarios for the serial-outcome checker
    // ======================================================================================

    private static Scenario scenarioD1() {
        return new Scenario("D1", 1, rig -> {
            rig.grant("A", "B", "C", "D");
            rig.enroll("A", "B");                          // A enrolled, B waiting
        }, List.of(List.of(Step.drop("A")), List.of(Step.enroll("C")), List.of(Step.enroll("D"))),
                List.of("A", "B", "C", "D"), null);
    }

    private static Scenario scenarioD2() {
        return new Scenario("D2", 2, rig -> {
            rig.grant("A", "B", "C", "D");
            rig.enroll("A", "B", "C");                     // A, B enrolled, C waiting
        }, List.of(List.of(Step.drop("A")), List.of(Step.drop("B")), List.of(Step.enroll("D")),
                List.of(Step.drop("C"))), List.of("A", "B", "C", "D"), null);
    }

    private static Scenario scenarioD3() {
        return new Scenario("D3", 1, rig -> {
            rig.grant("A", "B", "C");
            rig.enroll("A");
        }, List.of(List.of(Step.enroll("B"), Step.drop("B")), List.of(Step.drop("A")),
                List.of(Step.enroll("C"))), List.of("A", "B", "C"), null);
    }

    private static Scenario scenarioE1() {
        return new Scenario("E1", 1, rig -> {
            rig.grant("A", "B", "C");
            rig.enroll("A", "B", "C");                     // A enrolled; B, C waiting
        }, List.of(List.of(Step.revoke("B")), List.of(Step.drop("A"))), List.of("A", "B", "C"), null);
    }

    private static Scenario scenarioE2() {
        return new Scenario("E2", 1, rig -> {
            rig.grant("A", "B", "C");
            rig.enroll("A", "B", "C");
            rig.revoke("B");                               // B waits, but is now ineligible
        }, List.of(List.of(Step.grant("B")), List.of(Step.drop("A"))), List.of("A", "B", "C"), null);
    }

    private static Scenario scenarioE3() {
        return new Scenario("E3", 1, rig -> {
            rig.grant("A", "B", "C");
            rig.enroll("A", "B", "C");
            rig.revoke("B");                               // B ineligible, C eligible, both waiting
        }, List.of(List.of(Step.grant("B"), Step.revoke("C")), List.of(Step.drop("A"))),
                List.of("A", "B", "C"), rig -> rig.eligibility.armRendezvous("B"));
    }

    // ======================================================================================
    // Serial-outcome checker
    // ======================================================================================

    /** A domain failure, compared by its error code only (not by identity or stack trace). */
    private record Failure(ErrorCode code) {
    }

    private record Unexpected(String type, String message) {
    }

    private record Step(String label, Function<EnrollmentService, Object> action) {

        static Step enroll(String id) {
            return new Step("enroll " + id, service -> service.enroll(id));
        }

        static Step drop(String id) {
            return new Step("drop " + id, service -> service.drop(id));
        }

        static Step grant(String id) {
            return new Step("grant " + id, service -> {
                service.setPrerequisiteCompleted(id, true);
                return "OK";
            });
        }

        static Step revoke(String id) {
            return new Step("revoke " + id, service -> {
                service.setPrerequisiteCompleted(id, false);
                return "OK";
            });
        }

        Object runOn(EnrollmentService service) {
            try {
                return action.apply(service);
            } catch (CourseWaitlistException e) {
                return new Failure(e.getErrorCode());
            } catch (Throwable t) {
                return new Unexpected(t.getClass().getName(), String.valueOf(t.getMessage()));
            }
        }
    }

    /**
     * Per-thread programs run against a fresh rig prepared by {@code setup}. {@code arm}, if present,
     * is applied only to concurrent runs, after setup, to arm the race amplifier's rendezvous.
     */
    private record Scenario(String name, int capacity, Consumer<Rig> setup, List<List<Step>> programs,
                            List<String> universe, Consumer<Rig> arm) {
    }

    /** Everything observable once the scenario has finished. */
    private record FinalState(Map<String, Object> registrations, OfferingSummary summary,
                              Map<String, Boolean> eligibility) {
    }

    /** What every step returned, per thread and in program order, plus the final state. */
    private record Observation(List<List<Object>> results, FinalState state) {
    }

    private static FinalState snapshot(Rig rig, List<String> universe) {
        Map<String, Object> registrations = new LinkedHashMap<>();
        Map<String, Boolean> eligibility = new LinkedHashMap<>();
        for (String id : universe) {
            registrations.put(id, registrationOrNone(rig.service, id));
            eligibility.put(id, rig.eligibility.peek(id));
        }
        return new FinalState(registrations, rig.service.getSummary(), eligibility);
    }

    private static List<Integer> lengths(Scenario scenario) {
        return scenario.programs().stream().map(List::size).toList();
    }

    /** Every merge of the threads' programs that keeps each thread's own steps in order. */
    private static List<List<Integer>> interleavings(List<Integer> lengths) {
        List<List<Integer>> out = new ArrayList<>();
        extend(lengths.stream().mapToInt(Integer::intValue).toArray(), new ArrayList<>(), out);
        return out;
    }

    private static void extend(int[] remaining, List<Integer> current, List<List<Integer>> out) {
        boolean extended = false;
        for (int thread = 0; thread < remaining.length; thread++) {
            if (remaining[thread] > 0) {
                extended = true;
                remaining[thread]--;
                current.add(thread);
                extend(remaining, current, out);
                current.remove(current.size() - 1);
                remaining[thread]++;
            }
        }
        if (!extended) {
            out.add(List.copyOf(current));
        }
    }

    /** Runs one serial order on a fresh rig. */
    private static Observation replay(Scenario scenario, List<Integer> order) {
        Rig rig = new Rig(scenario.capacity(), false);
        scenario.setup().accept(rig);
        List<List<Object>> results = new ArrayList<>();
        for (int i = 0; i < scenario.programs().size(); i++) {
            results.add(new ArrayList<>());
        }
        int[] next = new int[scenario.programs().size()];
        for (int thread : order) {
            Step step = scenario.programs().get(thread).get(next[thread]++);
            results.get(thread).add(step.runOn(rig.service));
        }
        return new Observation(results, snapshot(rig, scenario.universe()));
    }

    private static Set<Observation> serialOutcomes(Scenario scenario) {
        Set<Observation> outcomes = new LinkedHashSet<>();
        for (List<Integer> order : interleavings(lengths(scenario))) {
            outcomes.add(replay(scenario, order));
        }
        return outcomes;
    }

    @SuppressWarnings("unchecked")
    private Observation runConcurrently(Scenario scenario) throws Exception {
        Rig rig = new Rig(scenario.capacity(), true);
        scenario.setup().accept(rig);
        if (scenario.arm() != null) {
            scenario.arm().accept(rig);
        }
        List<Callable<Object>> tasks = new ArrayList<>();
        for (List<Step> program : scenario.programs()) {
            tasks.add(() -> {
                List<Object> results = new ArrayList<>();
                for (Step step : program) {
                    results.add(step.runOn(rig.service));
                }
                return results;
            });
        }
        List<List<Object>> perThread = new ArrayList<>();
        for (Outcome outcome : race(tasks)) {
            if (outcome.error() != null) {
                throw new AssertionError("worker failed", outcome.error());
            }
            perThread.add((List<Object>) outcome.value());
        }
        return new Observation(perThread, snapshot(rig, scenario.universe()));
    }

    /**
     * Runs the scenario concurrently {@code trials} times and requires every observation to equal the
     * outcome of some serial execution. Returns the distinct observations, for scenario-specific checks.
     */
    private Set<Observation> verifyScenario(Scenario scenario, int trials) throws Exception {
        Set<Observation> serial = serialOutcomes(scenario);
        Set<Observation> observed = new LinkedHashSet<>();
        for (int trial = 0; trial < trials; trial++) {
            Observation observation = runConcurrently(scenario);
            for (List<Object> perThread : observation.results()) {
                for (Object result : perThread) {
                    if (result instanceof Unexpected unexpected) {
                        throw new AssertionError(scenario.name() + " trial " + trial
                                + ": unexpected exception " + unexpected);
                    }
                }
            }
            if (!serial.contains(observation)) {
                throw new AssertionError(scenario.name() + " trial " + trial
                        + ": this outcome is not explained by any serial order.\nObserved: " + observation
                        + "\nValid serial outcomes (" + serial.size() + "):\n  "
                        + String.join("\n  ", serial.stream().map(Object::toString).toList()));
            }
            observed.add(observation);
        }
        diag("%s: %d interleavings, %d distinct serial outcomes; %d distinct outcomes observed in %d concurrent trials",
                scenario.name(), interleavings(lengths(scenario)).size(), serial.size(), observed.size(), trials);
        return observed;
    }

    private static Set<Object> dropResults(Set<Observation> observations, int thread, int step) {
        Set<Object> results = new LinkedHashSet<>();
        for (Observation observation : observations) {
            results.add(observation.results().get(thread).get(step));
        }
        return results;
    }

    // ======================================================================================
    // Rig, probing eligibility store and thread helpers
    // ======================================================================================

    private static final class Rig {
        final ProbingEligibility eligibility;
        final EnrollmentService service;

        Rig(int capacity, boolean amplify) {
            eligibility = new ProbingEligibility(amplify);
            service = new EnrollmentService(
                    new InMemoryOfferingRepository(new CourseOffering("CS-1", capacity, "JAVA-101")),
                    eligibility);
        }

        void grant(String... ids) {
            for (String id : ids) {
                service.setPrerequisiteCompleted(id, true);
            }
        }

        void grant(Collection<String> ids) {
            for (String id : ids) {
                service.setPrerequisiteCompleted(id, true);
            }
        }

        void revoke(String... ids) {
            for (String id : ids) {
                service.setPrerequisiteCompleted(id, false);
            }
        }

        void enroll(String... ids) {
            for (String id : ids) {
                service.enroll(id);
            }
        }
    }

    /**
     * A test-side decorator over the real in-memory eligibility store. It records every lookup in
     * order, and can widen race windows. It changes no answer.
     *
     * <p>Lookups are logged inside the service's critical sections, so the log order is the order in
     * which the service examined candidates, which is how FIFO promotion is observed.
     */
    private static final class ProbingEligibility implements LearnerEligibilityRepository {
        private final LearnerEligibilityRepository delegate = new InMemoryLearnerEligibilityRepository();
        private final List<String> log = Collections.synchronizedList(new ArrayList<>());
        private final boolean amplify;

        // Scenario E3's bounded rendezvous (inactive unless armed).
        private volatile String watchedId;
        private volatile boolean watchedRead;
        private final AtomicInteger writes = new AtomicInteger();

        ProbingEligibility(boolean amplify) {
            this.amplify = amplify;
        }

        void armRendezvous(String id) {
            writes.set(0);
            watchedRead = false;
            watchedId = id;
        }

        @Override
        public boolean isEligible(String learnerId) {
            boolean answer = delegate.isEligible(learnerId);   // the answer is fixed before any waiting
            log.add(learnerId);
            if (amplify) {
                Thread.yield();
                for (int i = 0; i < 200; i++) {
                    Thread.onSpinWait();
                }
            }
            String watched = watchedId;
            if (watched != null && watched.equals(learnerId)) {
                watchedRead = true;
                spinUntil(() -> writes.get() >= 2, RENDEZVOUS_NANOS);
            }
            return answer;
        }

        @Override
        public void setCompleted(String learnerId, boolean completed) {
            if (watchedId != null && writes.get() == 0) {
                spinUntil(() -> watchedRead, RENDEZVOUS_NANOS);
            }
            delegate.setCompleted(learnerId, completed);
            writes.incrementAndGet();
        }

        /** Reads the flag without logging; for building final-state snapshots after quiescence. */
        boolean peek(String learnerId) {
            return delegate.isEligible(learnerId);
        }

        List<String> log() {
            synchronized (log) {
                return new ArrayList<>(log);
            }
        }

        void clearLog() {
            log.clear();
        }

        private static void spinUntil(BooleanSupplier condition, long nanos) {
            long deadline = System.nanoTime() + nanos;
            while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
        }
    }

    /** What one worker produced: a value, or whatever it threw. */
    private record Outcome(Object value, Throwable error) {
    }

    /** Starts all tasks together on a barrier and collects their outcomes, with every wait bounded. */
    private List<Outcome> race(List<Callable<Object>> tasks) throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(tasks.size());
        List<Future<Outcome>> futures = new ArrayList<>();
        for (Callable<Object> task : tasks) {
            futures.add(pool.submit(() -> {
                barrier.await(WAIT_SECONDS, TimeUnit.SECONDS);
                try {
                    return new Outcome(task.call(), null);
                } catch (Throwable t) {
                    return new Outcome(null, t);
                }
            }));
        }
        List<Outcome> outcomes = new ArrayList<>();
        for (Future<Outcome> future : futures) {
            outcomes.add(future.get(WAIT_SECONDS, TimeUnit.SECONDS));
        }
        return outcomes;
    }

    /** A value, or a domain failure by error code. Anything else is a test failure. */
    private static Object settle(Outcome outcome) {
        if (outcome.error() == null) {
            return outcome.value();
        }
        if (outcome.error() instanceof CourseWaitlistException e) {
            return new Failure(e.getErrorCode());
        }
        throw new AssertionError("unexpected exception in a worker: " + outcome.error(), outcome.error());
    }

    private static List<Object> settleAll(List<Outcome> outcomes) {
        return outcomes.stream().map(EnrollmentServiceConcurrencyTest::settle).toList();
    }

    private static List<Callable<Object>> forEachId(List<String> ids, Function<String, Object> operation) {
        List<Callable<Object>> tasks = new ArrayList<>();
        for (String id : ids) {
            tasks.add(() -> operation.apply(id));
        }
        return tasks;
    }

    private static List<Callable<Object>> repeat(int times, Callable<Object> task) {
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            tasks.add(task);
        }
        return tasks;
    }

    // ======================================================================================
    // Shared assertions and small helpers
    // ======================================================================================

    private static Object registrationOrNone(EnrollmentService service, String id) {
        try {
            return service.getRegistration(id);
        } catch (NotRegisteredException e) {
            return "none";
        }
    }

    private static void assertNotRegistered(EnrollmentService service, String id) {
        assertThat(registrationOrNone(service, id)).as("%s should not be registered", id).isEqualTo("none");
    }

    /**
     * Invariants through the public API, once writers have finished. Not directly observable: a learner
     * present in both internal sets (it surfaces as a count mismatch below) and the internal order of the
     * enrolled set. The aggregate's private tripwire covers the first inside the workers.
     */
    private static void assertConsistent(EnrollmentService service, int capacity, Collection<String> universe,
                                         String context) {
        OfferingSummary summary = service.getSummary();
        assertThat(summary.capacity()).as(context).isEqualTo(capacity);
        assertThat(summary.enrolled()).as("%s: enrolled never exceeds capacity", context)
                .isLessThanOrEqualTo(capacity);
        int enrolled = 0;
        List<Integer> positions = new ArrayList<>();
        for (String id : universe) {
            Object registration = registrationOrNone(service, id);
            if (registration instanceof Registration r) {
                if (r.status() == ENROLLED) {
                    enrolled++;
                } else {
                    positions.add(r.position());
                }
            }
        }
        assertThat(enrolled).as("%s: learners reported ENROLLED match the summary", context)
                .isEqualTo(summary.enrolled());
        assertThat(positions).as("%s: learners reported WAITLISTED match the summary", context)
                .hasSize(summary.waitlisted());
        Collections.sort(positions);
        assertThat(positions).as("%s: positions are exactly 1..W with no gaps or repeats", context)
                .containsExactlyElementsOf(range(1, summary.waitlisted()));
        if (summary.waitlisted() > 0) {
            assertThat(summary.enrolled()).as("%s: a non-empty waitlist implies a full offering", context)
                    .isEqualTo(capacity);
        }
    }

    private static List<String> ids(String prefix, int count) {
        return IntStream.range(0, count).mapToObj(i -> String.format("%s%02d", prefix, i)).toList();
    }

    private static List<Integer> range(int fromInclusive, int toInclusive) {
        return IntStream.rangeClosed(fromInclusive, toInclusive).boxed().toList();
    }

    private static void diag(String format, Object... args) {
        System.out.println("[T6] " + String.format(format, args));
    }
}
