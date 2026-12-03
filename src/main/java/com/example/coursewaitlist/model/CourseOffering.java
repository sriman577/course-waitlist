package com.example.coursewaitlist.model;

import com.example.coursewaitlist.exception.NotRegisteredException;
import com.example.coursewaitlist.exception.PrerequisiteNotMetException;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The course offering aggregate: one offering with a fixed capacity, an enrolled set and a FIFO
 * waitlist. It owns every enrollment rule and the structural invariants; it knows nothing about
 * threads, Spring, HTTP or where eligibility data comes from.
 *
 * <p><b>Thread safety:</b> this class is mutable and <b>not thread-safe</b>. It may only be reached
 * through {@code EnrollmentService}, and only while that service holds its lock. Its methods are
 * public because Java packages require it, not because other components may call them.
 *
 * <p><b>Failure model:</b> every expected failure (invalid id, ineligible learner, not registered)
 * is detected before any state changes, so a rejected request leaves the aggregate untouched.
 * {@link #assertInvariants()} is an internal correctness check, not a rollback mechanism: if it
 * ever fires, that is a programming error in this class and the instance should be treated as
 * suspect.
 *
 * <p><b>Invariants:</b>
 * <ul>
 *   <li>the enrolled count never exceeds the capacity;
 *   <li>a learner is never in both the enrolled set and the waitlist;
 *   <li>if anyone is waiting, every seat is taken. A waitlist entry is only created while the
 *       offering is full, and a seat is only freed by a drop, which promotes before it returns;
 *   <li>the waitlist keeps arrival order, so a waiting learner's position never gets worse.
 * </ul>
 */
public final class CourseOffering {

    private final String id;
    private final int capacity;
    private final String prerequisite;
    private final LinkedHashSet<String> enrolled = new LinkedHashSet<>();
    private final LinkedHashSet<String> waitlist = new LinkedHashSet<>();

    /**
     * @throws NullPointerException     if {@code id} or {@code prerequisite} is null
     * @throws IllegalArgumentException if either is blank or {@code capacity} is below 1
     */
    public CourseOffering(String id, int capacity, String prerequisite) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(prerequisite, "prerequisite");
        if (id.isBlank()) {
            throw new IllegalArgumentException("id must not be blank");
        }
        if (prerequisite.isBlank()) {
            throw new IllegalArgumentException("prerequisite must not be blank");
        }
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be at least 1");
        }
        this.id = id;
        this.capacity = capacity;
        this.prerequisite = prerequisite;
    }

    /**
     * Enrolls the learner, or appends them to the waitlist if the offering is full.
     *
     * <p>A learner who is already enrolled or waitlisted gets their current registration back with
     * {@code created=false}; nothing changes and eligibility is not consulted again. {@code
     * eligible} is called at most once, and only for a valid, genuinely new learner.
     *
     * @throws NullPointerException        if {@code eligible} is null
     * @throws InvalidLearnerIdException   if the id is invalid
     * @throws PrerequisiteNotMetException if a new learner is not eligible
     */
    public EnrollmentResult enroll(String learnerId, Predicate<String> eligible) {
        Objects.requireNonNull(eligible, "eligible");
        LearnerIds.requireValid(learnerId);

        if (enrolled.contains(learnerId)) {
            return new EnrollmentResult(
                    new Registration(learnerId, RegistrationStatus.ENROLLED, null), false);
        }
        if (waitlist.contains(learnerId)) {
            return new EnrollmentResult(
                    new Registration(learnerId, RegistrationStatus.WAITLISTED, positionOf(learnerId)),
                    false);
        }
        if (!eligible.test(learnerId)) {
            throw new PrerequisiteNotMetException(learnerId);
        }

        if (enrolled.size() < capacity) {
            enrolled.add(learnerId);
            assertInvariants();
            return new EnrollmentResult(
                    new Registration(learnerId, RegistrationStatus.ENROLLED, null), true);
        }
        waitlist.add(learnerId);
        assertInvariants();
        return new EnrollmentResult(
                new Registration(learnerId, RegistrationStatus.WAITLISTED, waitlist.size()), true);
    }

    /**
     * Removes the learner from the offering.
     *
     * <p>Dropping an enrolled learner frees a seat and promotes at most one waiting learner:
     * the walk starts at the head of the queue, removes ineligible entries as it reaches them,
     * promotes the first eligible one and stops. Learners behind that point are not examined.
     * Dropping a waitlisted learner only removes them; nobody is promoted.
     *
     * <p>All calls to {@code eligible} happen before any state changes, so if it throws, the
     * aggregate is unchanged.
     *
     * @throws NullPointerException      if {@code eligible} is null
     * @throws InvalidLearnerIdException if the id is invalid
     * @throws NotRegisteredException    if the learner is neither enrolled nor waitlisted
     */
    public DropResult drop(String learnerId, Predicate<String> eligible) {
        Objects.requireNonNull(eligible, "eligible");
        LearnerIds.requireValid(learnerId);

        if (enrolled.contains(learnerId)) {
            PromotionPlan plan = planPromotion(eligible);   // read-only; may call the predicate
            enrolled.remove(learnerId);                     // No user-supplied code or expected validation runs after this point.
            applyPromotion(plan);
            assertInvariants();
            return new DropResult(learnerId, RegistrationStatus.ENROLLED,
                    plan.promoted(), plan.skipped());
        }
        if (waitlist.remove(learnerId)) {
            assertInvariants();
            return new DropResult(learnerId, RegistrationStatus.WAITLISTED, null, List.of());
        }
        throw new NotRegisteredException(learnerId);
    }

    /**
     * Read-only lookup.
     *
     * @throws InvalidLearnerIdException if the id is invalid
     */
    public Optional<Registration> registrationOf(String learnerId) {
        LearnerIds.requireValid(learnerId);
        if (enrolled.contains(learnerId)) {
            return Optional.of(new Registration(learnerId, RegistrationStatus.ENROLLED, null));
        }
        if (waitlist.contains(learnerId)) {
            return Optional.of(
                    new Registration(learnerId, RegistrationStatus.WAITLISTED, positionOf(learnerId)));
        }
        return Optional.empty();
    }

    /** Read-only snapshot of the counts. */
    public OfferingSummary summary() {
        return new OfferingSummary(id, capacity, enrolled.size(), waitlist.size(), prerequisite);
    }

    // ---- promotion ---------------------------------------------------------------------------

    /** What a promotion will do: ineligible heads to remove, then the learner to seat (or null). */
    private record PromotionPlan(String promoted, List<String> skipped) {
    }

    /**
     * Walks the queue from the head without changing anything: collects ineligible entries until
     * the first eligible learner, who is the one to promote. Stops there, so a single drop
     * promotes at most one learner. If nobody eligible is found, the whole queue is skipped.
     */
    private PromotionPlan planPromotion(Predicate<String> eligible) {
        List<String> skipped = new ArrayList<>();
        for (String candidate : waitlist) {
            if (eligible.test(candidate)) {
                return new PromotionPlan(candidate, skipped);
            }
            skipped.add(candidate);
        }
        return new PromotionPlan(null, skipped);
    }

    private void applyPromotion(PromotionPlan plan) {
        for (String skipped : plan.skipped()) {
            waitlist.remove(skipped);
        }
        if (plan.promoted() != null) {
            waitlist.remove(plan.promoted());
            enrolled.add(plan.promoted());
        }
    }

    // ---- helpers -----------------------------------------------------------------------------

    /** 1-based queue position. Only called for a learner known to be in the waitlist. */
    private int positionOf(String learnerId) {
        int position = 1;
        for (String queued : waitlist) {
            if (queued.equals(learnerId)) {
                return position;
            }
            position++;
        }
        throw new IllegalStateException("Learner " + learnerId + " is not in the waitlist");
    }

    /**
     * Internal correctness check, called at the end of every path that changes state. It is a
     * tripwire for bugs in this class, not a rollback mechanism. Uniqueness within each collection
     * and arrival order are structural (both are insertion-ordered sets), and capacity is a final
     * field checked once in the constructor, so none of those need a runtime check.
     */
    private void assertInvariants() {
        if (enrolled.size() > capacity) {
            throw new IllegalStateException("Invariant violated: " + enrolled.size()
                    + " enrolled exceeds capacity " + capacity);
        }
        if (!waitlist.isEmpty() && enrolled.size() != capacity) {
            throw new IllegalStateException(
                    "Invariant violated: learners are waiting while a seat is free");
        }
        Set<String> smaller = enrolled.size() <= waitlist.size() ? enrolled : waitlist;
        Set<String> larger = smaller == enrolled ? waitlist : enrolled;
        for (String learnerId : smaller) {
            if (larger.contains(learnerId)) {
                throw new IllegalStateException(
                        "Invariant violated: learner " + learnerId + " is both enrolled and waitlisted");
            }
        }
    }
}
