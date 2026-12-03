package com.example.coursewaitlist.repository;

import com.example.coursewaitlist.model.CourseOffering;

/**
 * Access to the single course offering.
 *
 * <p>There is deliberately no {@code save}, update, delete or lookup-by-id: the aggregate is
 * mutated in place and nothing is persisted, so a {@code save} would imply a durability this
 * system does not have.
 *
 * <p><b>Contract:</b> the returned {@link CourseOffering} is the one live, shared instance. It is
 * <b>not thread-safe</b> and must not be accessed outside the service's lock-protected operations.
 *
 * <p><b>Intended consumer:</b> {@code EnrollmentService} is the sole intended consumer. It must
 * call {@link #find()} only while holding its lock, and must not let the aggregate escape that
 * critical section. This abstraction does not protect the aggregate's invariants; the service lock
 * does. A persistent implementation would need a load-modify-save cycle with a transaction or
 * version check, which is out of scope.
 */
public interface OfferingRepository {

    /**
     * @return the single live offering; the same instance on every call
     */
    CourseOffering find();
}
