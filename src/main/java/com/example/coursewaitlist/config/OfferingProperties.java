package com.example.coursewaitlist.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The offering's settings, bound from {@code course.offering.*}.
 *
 * <p>This record deliberately carries no validation annotations and no defaults. The
 * {@code CourseOffering} constructor is the single place those settings are validated, so there is
 * no second copy of the rules to drift. A setting that is not configured is simply bound as
 * {@code null} (id, prerequisite) or {@code 0} (capacity), and the constructor then rejects it.
 *
 * @param id           the offering id ({@code course.offering.id})
 * @param capacity     the fixed number of seats ({@code course.offering.capacity})
 * @param prerequisite the course code a learner must have completed ({@code course.offering.prerequisite})
 */
@ConfigurationProperties("course.offering")
public record OfferingProperties(String id, int capacity, String prerequisite) {
}
