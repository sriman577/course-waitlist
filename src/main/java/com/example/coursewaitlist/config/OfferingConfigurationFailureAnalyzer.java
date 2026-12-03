package com.example.coursewaitlist.config;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/**
 * Turns a rejected offering configuration into Spring Boot's readable "APPLICATION FAILED TO START"
 * report, in place of a raw bean-creation stack trace.
 *
 * <p>It is deliberately narrow: it recognises only {@link AppConfig.InvalidOfferingConfigurationException}.
 * It states what was rejected, using the message of the original exception, and shows the values that
 * were bound, but it does not restate any validation rule, which lives only in the
 * {@code CourseOffering} constructor. A property that cannot be converted (for example a non-numeric
 * capacity) is not claimed here, so Spring Boot's own property-binding report, which names the
 * property and the offending value, is kept. Registered in {@code META-INF/spring.factories}.
 */
class OfferingConfigurationFailureAnalyzer
        extends AbstractFailureAnalyzer<AppConfig.InvalidOfferingConfigurationException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, AppConfig.InvalidOfferingConfigurationException cause) {
        OfferingProperties properties = cause.properties();
        String description = "The course offering is configured incorrectly: " + cause.reason() + "\n\n"
                + "Configured values:\n"
                + "    course.offering.id = " + show(properties.id()) + "\n"
                + "    course.offering.capacity = " + properties.capacity() + "\n"
                + "    course.offering.prerequisite = " + show(properties.prerequisite());
        String action = "Correct the course.offering.* properties (for example in application.properties). "
                + "A property that is not set is bound as null for id and prerequisite, and as 0 for capacity.";
        return new FailureAnalysis(description, action, cause);
    }

    private static String show(String value) {
        return value == null ? "<not set>" : "\"" + value + "\"";
    }
}
