package com.example.coursewaitlist.repository;

import com.example.coursewaitlist.model.CourseOffering;

import java.util.Objects;

/**
 * In-memory {@link OfferingRepository} holding exactly one {@link CourseOffering}.
 *
 * <p>{@link #find()} returns the instance given to the constructor, every time. It is never
 * copied, rebuilt or wrapped, so callers see and change the live aggregate. The reference is a
 * final field and so is safely published, but the aggregate behind it is <b>not thread-safe</b>:
 * this class adds no locking of its own, and access must be serialized by {@code
 * EnrollmentService}, its sole intended consumer, while it holds its lock.
 *
 * <p>The offering's settings are validated by the {@code CourseOffering} constructor, not here.
 */
public final class InMemoryOfferingRepository implements OfferingRepository {

    private final CourseOffering offering;

    /**
     * @throws NullPointerException if {@code offering} is null
     */
    public InMemoryOfferingRepository(CourseOffering offering) {
        this.offering = Objects.requireNonNull(offering, "offering");
    }

    @Override
    public CourseOffering find() {
        return offering;
    }
}
