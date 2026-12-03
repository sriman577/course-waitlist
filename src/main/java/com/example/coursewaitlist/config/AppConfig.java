package com.example.coursewaitlist.config;

import com.example.coursewaitlist.model.CourseOffering;
import com.example.coursewaitlist.repository.InMemoryLearnerEligibilityRepository;
import com.example.coursewaitlist.repository.InMemoryOfferingRepository;
import com.example.coursewaitlist.repository.LearnerEligibilityRepository;
import com.example.coursewaitlist.repository.OfferingRepository;
import com.example.coursewaitlist.service.EnrollmentService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Production wiring. There is exactly one live {@link CourseOffering} per application context: it is
 * built here, handed to the one {@link OfferingRepository}, and is deliberately <b>not</b> a bean of
 * its own, so the only way to reach it is through that repository, which only
 * {@link EnrollmentService} consumes. The service owns the single lock.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OfferingProperties.class)
public class AppConfig {

    /**
     * Builds the one aggregate from the configured properties. The {@code CourseOffering} constructor
     * is the only validator; if it rejects the settings, its exception is kept as the cause of an
     * {@link InvalidOfferingConfigurationException} so that startup stops with a readable report
     * (see {@code OfferingConfigurationFailureAnalyzer}) and not a raw bean-creation stack trace.
     */
    @Bean
    OfferingRepository offeringRepository(OfferingProperties properties) {
        CourseOffering offering;
        try {
            offering = new CourseOffering(properties.id(), properties.capacity(), properties.prerequisite());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvalidOfferingConfigurationException(properties, e);
        }
        return new InMemoryOfferingRepository(offering);
    }

    @Bean
    LearnerEligibilityRepository learnerEligibilityRepository() {
        return new InMemoryLearnerEligibilityRepository();
    }

    @Bean
    EnrollmentService enrollmentService(OfferingRepository offerings, LearnerEligibilityRepository eligibility) {
        return new EnrollmentService(offerings, eligibility);
    }

    /**
     * The offering settings were rejected by the {@code CourseOffering} constructor. Carries the
     * values that were bound, for the startup report, and keeps the original exception as its cause.
     * Package-private: it exists only to let one analyzer recognise exactly this failure.
     */
    static final class InvalidOfferingConfigurationException extends IllegalStateException {

        private final transient OfferingProperties properties;
        private final String reason;

        InvalidOfferingConfigurationException(OfferingProperties properties, RuntimeException cause) {
            super("Invalid offering configuration under 'course.offering.*': " + describe(cause), cause);
            this.properties = properties;
            this.reason = describe(cause);
        }

        OfferingProperties properties() {
            return properties;
        }

        String reason() {
            return reason;
        }

        /**
         * A null argument is reported by the constructor as a {@link NullPointerException} whose message
         * is just the parameter name, which reads badly on its own.
         */
        private static String describe(RuntimeException cause) {
            if (cause instanceof NullPointerException) {
                return cause.getMessage() == null
                        ? "a required value is missing"
                        : "'" + cause.getMessage() + "' is required but is not set";
            }
            return cause.getMessage();
        }
    }
}
