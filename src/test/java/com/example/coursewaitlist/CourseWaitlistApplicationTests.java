package com.example.coursewaitlist;

import com.example.coursewaitlist.model.CourseOffering;
import com.example.coursewaitlist.repository.InMemoryLearnerEligibilityRepository;
import com.example.coursewaitlist.repository.InMemoryOfferingRepository;
import com.example.coursewaitlist.service.EnrollmentService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@SpringBootTest
@Import(CourseWaitlistApplicationTests.TemporaryTestWiring.class)
class CourseWaitlistApplicationTests {

    @Test
    void contextLoads() {
    }

    /**
     * <b>TEMPORARY, to be removed in T9.</b>
     *
     * <p>The controllers added in T8 need an {@link EnrollmentService} bean, but the production wiring
     * ({@code AppConfig} and {@code OfferingProperties}) belongs to T9 and does not exist yet. Without
     * this class the full-context test would fail with an unsatisfied dependency. It stands in for that
     * wiring using the real in-memory repositories and a small hard-coded offering, and it lives in test
     * code only, so nothing is added to {@code src/main}.
     *
     * <p>T9 must <b>delete this class and the {@code @Import} above</b>, so that this test exercises the
     * real production configuration instead.
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class TemporaryTestWiring {

        @Bean
        EnrollmentService enrollmentService() {
            return new EnrollmentService(
                    new InMemoryOfferingRepository(new CourseOffering("TEMP-1", 1, "TEMP-PREREQ")),
                    new InMemoryLearnerEligibilityRepository());
        }
    }
}
