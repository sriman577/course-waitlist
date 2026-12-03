package com.example.coursewaitlist.service;

import com.example.coursewaitlist.exception.InvalidLearnerIdException;
import com.example.coursewaitlist.exception.NotRegisteredException;
import com.example.coursewaitlist.exception.PrerequisiteNotMetException;
import com.example.coursewaitlist.model.DropResult;
import com.example.coursewaitlist.model.EnrollmentResult;
import com.example.coursewaitlist.model.LearnerIds;
import com.example.coursewaitlist.model.OfferingSummary;
import com.example.coursewaitlist.model.Registration;
import com.example.coursewaitlist.repository.LearnerEligibilityRepository;
import com.example.coursewaitlist.repository.OfferingRepository;

import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * The application's entry point to the course offering. It coordinates the offering aggregate and
 * the eligibility store and owns the single lock that serializes every access to them.
 *
 * <p>This class decides nothing about enrollment. The rules live in the {@code CourseOffering}
 * aggregate; the service only takes the lock, hands the aggregate the eligibility lookup, makes one
 * call and returns an immutable result. Expected failures propagate unchanged.
 *
 * <p><b>Locking:</b> one {@link ReentrantLock}, taken only here, covers every read and write of the
 * offering and of the eligibility data. Every public method runs its whole body, including id
 * validation and the eligibility lookups the aggregate makes, inside {@link #locked(Supplier)}, so
 * an eligibility decision and the mutation it leads to are one atomic step, and an eligibility
 * update cannot interleave with a promotion. Neither repository nor the aggregate takes a lock, and
 * no public method calls another, so nothing nests.
 *
 * <p><b>Aggregate access:</b> this class is the sole intended consumer of {@link OfferingRepository}
 * and {@link LearnerEligibilityRepository}. The aggregate is fetched inside the lock, never cached
 * in a field and never returned; everything that leaves this class is an immutable record.
 */
public final class EnrollmentService {

    private final OfferingRepository offerings;
    private final LearnerEligibilityRepository eligibility;
    private final ReentrantLock lock = new ReentrantLock();

    /**
     * @throws NullPointerException if either repository is null
     */
    public EnrollmentService(OfferingRepository offerings, LearnerEligibilityRepository eligibility) {
        this.offerings = Objects.requireNonNull(offerings, "offerings");
        this.eligibility = Objects.requireNonNull(eligibility, "eligibility");
    }

    /**
     * Enrolls the learner, or waitlists them if the offering is full. A learner who already holds a
     * registration gets it back with {@code created=false}.
     *
     * @throws InvalidLearnerIdException   if the id is invalid
     * @throws PrerequisiteNotMetException if a new learner has not completed the prerequisite
     */
    public EnrollmentResult enroll(String learnerId) {
        return locked(() -> offerings.find().enroll(learnerId, eligibility::isEligible));
    }

    /**
     * Drops the learner. Dropping an enrolled learner promotes at most one waiting learner;
     * dropping a waitlisted learner promotes nobody.
     *
     * @throws InvalidLearnerIdException if the id is invalid
     * @throws NotRegisteredException    if the learner is neither enrolled nor waitlisted
     */
    public DropResult drop(String learnerId) {
        return locked(() -> offerings.find().drop(learnerId, eligibility::isEligible));
    }

    /**
     * @throws InvalidLearnerIdException if the id is invalid (reported as invalid, never as absent)
     * @throws NotRegisteredException    if the learner is neither enrolled nor waitlisted
     */
    public Registration getRegistration(String learnerId) {
        return locked(() -> offerings.find().registrationOf(learnerId)
                .orElseThrow(() -> new NotRegisteredException(learnerId)));
    }

    public OfferingSummary getSummary() {
        return locked(() -> offerings.find().summary());
    }

    /**
     * Records whether the learner has completed the prerequisite. This is a setup/simulation
     * operation, not learner management. It never touches the offering, so revoking eligibility
     * does not remove an enrolled or waitlisted learner; a waitlisted learner who lost eligibility
     * is only removed when a promotion walk reaches them.
     *
     * <p>The id is validated here because this operation never reaches the aggregate.
     *
     * @throws InvalidLearnerIdException if the id is invalid; nothing is written
     */
    public void setPrerequisiteCompleted(String learnerId, boolean completed) {
        locked(() -> {
            LearnerIds.requireValid(learnerId);
            eligibility.setCompleted(learnerId, completed);
            return null;
        });
    }

    /** Runs {@code action} holding the lock, releasing it however the action ends. */
    private <T> T locked(Supplier<T> action) {
        lock.lock();
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
    }
}
