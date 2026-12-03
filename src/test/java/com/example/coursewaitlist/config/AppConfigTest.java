package com.example.coursewaitlist.config;

import com.example.coursewaitlist.model.CourseOffering;
import com.example.coursewaitlist.model.OfferingSummary;
import com.example.coursewaitlist.repository.LearnerEligibilityRepository;
import com.example.coursewaitlist.repository.OfferingRepository;
import com.example.coursewaitlist.service.EnrollmentService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the production wiring in isolation, using {@link AppConfig} alone and explicit property
 * values, so no web layer is needed. Failure cases check both that startup stops and what the
 * operator is told, by running the same {@link OfferingConfigurationFailureAnalyzer} that Spring Boot
 * runs on a failed startup.
 */
class AppConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(AppConfig.class);

    private ApplicationContextRunner withOffering(String id, String capacity, String prerequisite) {
        ApplicationContextRunner configured = runner;
        if (id != null) {
            configured = configured.withPropertyValues("course.offering.id=" + id);
        }
        if (capacity != null) {
            configured = configured.withPropertyValues("course.offering.capacity=" + capacity);
        }
        if (prerequisite != null) {
            configured = configured.withPropertyValues("course.offering.prerequisite=" + prerequisite);
        }
        return configured;
    }

    /** The report Spring Boot would print for this failure, or null if the analyzer does not claim it. */
    private static FailureAnalysis analyze(Throwable failure) {
        return new OfferingConfigurationFailureAnalyzer().analyze(failure);
    }

    // ---- valid configuration -------------------------------------------------------------------

    @Test
    void startsAndBindsTheConfiguredValues() {
        withOffering("CS-9", "7", "JAVA-9").run(context -> {
            assertThat(context).hasNotFailed();
            OfferingProperties properties = context.getBean(OfferingProperties.class);
            assertThat(properties).isEqualTo(new OfferingProperties("CS-9", 7, "JAVA-9"));
        });
    }

    @Test
    void theServiceReportsTheConfiguredOffering() {
        withOffering("CS-9", "7", "JAVA-9").run(context -> {
            OfferingSummary summary = context.getBean(EnrollmentService.class).getSummary();
            assertThat(summary).isEqualTo(new OfferingSummary("CS-9", 7, 0, 0, "JAVA-9"));
        });
    }

    @Test
    void aCapacityOfOneIsAccepted() {
        withOffering("CS-1", "1", "P").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(EnrollmentService.class).getSummary().capacity()).isEqualTo(1);
        });
    }

    // ---- beans and identity --------------------------------------------------------------------

    @Test
    void thereIsExactlyOneOfEachProductionBean() {
        withOffering("CS-1", "3", "P").run(context -> {
            assertThat(context).hasSingleBean(OfferingRepository.class);
            assertThat(context).hasSingleBean(LearnerEligibilityRepository.class);
            assertThat(context).hasSingleBean(EnrollmentService.class);
            assertThat(context).hasSingleBean(OfferingProperties.class);
        });
    }

    @Test
    void theAggregateIsNotExposedAsABeanOfItsOwn() {
        withOffering("CS-1", "3", "P").run(context ->
                assertThat(context).doesNotHaveBean(CourseOffering.class));
    }

    @Test
    void theRepositoryAlwaysHandsOutTheSameLiveAggregate() {
        withOffering("CS-1", "3", "P").run(context -> {
            OfferingRepository repository = context.getBean(OfferingRepository.class);
            CourseOffering first = repository.find();

            assertThat(repository.find()).isSameAs(first);
            assertThat(repository.find()).isSameAs(first);
            assertThat(first.summary()).isEqualTo(new OfferingSummary("CS-1", 3, 0, 0, "P"));
        });
    }

    @Test
    void theServiceAndTheRepositoryShareTheSameAggregate() {
        withOffering("CS-1", "3", "P").run(context -> {
            OfferingRepository repository = context.getBean(OfferingRepository.class);
            EnrollmentService service = context.getBean(EnrollmentService.class);
            LearnerEligibilityRepository eligibility = context.getBean(LearnerEligibilityRepository.class);

            eligibility.setCompleted("L-1", true);
            service.enroll("L-1");

            // A change made through the service is visible on the aggregate the repository returns.
            assertThat(repository.find().summary().enrolled()).isEqualTo(1);
            assertThat(repository.find().registrationOf("L-1")).isPresent();
        });
    }

    @Test
    void theServiceUsesTheSameEligibilityStoreThatIsInTheContext() {
        withOffering("CS-1", "3", "P").run(context -> {
            EnrollmentService service = context.getBean(EnrollmentService.class);
            LearnerEligibilityRepository eligibility = context.getBean(LearnerEligibilityRepository.class);

            eligibility.setCompleted("L-1", true);

            assertThat(service.enroll("L-1").created()).isTrue();
        });
    }

    @Test
    void twoContextsDoNotShareAnAggregate() {
        withOffering("CS-1", "3", "P").run(first ->
                withOffering("CS-1", "3", "P").run(second -> {
                    assertThat(first.getBean(OfferingRepository.class).find())
                            .isNotSameAs(second.getBean(OfferingRepository.class).find());
                    assertThat(first.getBean(EnrollmentService.class))
                            .isNotSameAs(second.getBean(EnrollmentService.class));
                }));
    }

    // ---- invalid configuration the aggregate rejects: startup stops with a readable report ------

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "-100"})
    void aCapacityBelowOneStopsStartupWithAReadableReport(String capacity) {
        withOffering("CS-1", capacity, "P").run(context -> {
            assertThat(context).hasFailed();
            FailureAnalysis analysis = analyze(context.getStartupFailure());

            assertThat(analysis).as("the analyzer claims this failure").isNotNull();
            assertThat(analysis.getDescription())
                    .contains("capacity must be at least 1")
                    .contains("course.offering.capacity = " + capacity)
                    .contains("course.offering.id = \"CS-1\"");
            assertThat(analysis.getAction()).contains("course.offering");
            assertThat(analysis.getCause()).isInstanceOf(IllegalStateException.class)
                    .hasCauseInstanceOf(IllegalArgumentException.class);
        });
    }

    @Test
    void aMissingCapacityIsReportedAndTheReportExplainsThatAnUnsetCapacityIsZero() {
        withOffering("CS-1", null, "P").run(context -> {
            assertThat(context).hasFailed();
            FailureAnalysis analysis = analyze(context.getStartupFailure());

            assertThat(analysis).isNotNull();
            assertThat(analysis.getDescription()).contains("capacity must be at least 1")
                    .contains("course.offering.capacity = 0");
            assertThat(analysis.getAction()).contains("0 for capacity");
        });
    }

    @Test
    void aMissingIdIsReportedByNameNotAsABareParameterName() {
        withOffering(null, "3", "P").run(context -> {
            assertThat(context).hasFailed();
            FailureAnalysis analysis = analyze(context.getStartupFailure());

            assertThat(analysis).isNotNull();
            assertThat(analysis.getDescription()).contains("'id' is required but is not set")
                    .contains("course.offering.id = <not set>");
            assertThat(analysis.getCause().getCause()).isInstanceOf(NullPointerException.class);
        });
    }

    @Test
    void aMissingPrerequisiteIsReportedByName() {
        withOffering("CS-1", "3", null).run(context -> {
            assertThat(context).hasFailed();
            FailureAnalysis analysis = analyze(context.getStartupFailure());

            assertThat(analysis).isNotNull();
            assertThat(analysis.getDescription()).contains("'prerequisite' is required but is not set")
                    .contains("course.offering.prerequisite = <not set>");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void aBlankIdIsRejectedWithTheAggregatesMessage(String blank) {
        withOffering(blank, "3", "P").run(context -> {
            assertThat(context).hasFailed();
            FailureAnalysis analysis = analyze(context.getStartupFailure());

            assertThat(analysis).isNotNull();
            assertThat(analysis.getDescription()).contains("id must not be blank");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void aBlankPrerequisiteIsRejectedWithTheAggregatesMessage(String blank) {
        withOffering("CS-1", "3", blank).run(context -> {
            assertThat(context).hasFailed();
            FailureAnalysis analysis = analyze(context.getStartupFailure());

            assertThat(analysis).isNotNull();
            assertThat(analysis.getDescription()).contains("prerequisite must not be blank");
        });
    }

    @Test
    void nothingIsConfiguredAtAllIsReportedAndStartupStops() {
        runner.run(context -> {
            assertThat(context).hasFailed();
            FailureAnalysis analysis = analyze(context.getStartupFailure());

            assertThat(analysis).isNotNull();
            assertThat(analysis.getDescription())
                    .contains("course.offering.id = <not set>")
                    .contains("course.offering.capacity = 0")
                    .contains("course.offering.prerequisite = <not set>");
        });
    }

    @Test
    void theOriginalExceptionIsPreservedAsTheCause() {
        withOffering("CS-1", "0", "P").run(context -> {
            Throwable failure = context.getStartupFailure();
            Throwable cause = failure;
            boolean found = false;
            while (cause != null) {
                if (cause instanceof IllegalArgumentException && "capacity must be at least 1".equals(cause.getMessage())) {
                    found = true;
                }
                cause = cause.getCause();
            }
            assertThat(found).as("the constructor's own exception is in the cause chain").isTrue();
        });
    }

    // ---- numeric conversion errors keep Spring Boot's own report -------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"abc", "2.5", "99999999999"})
    void aNonNumericCapacityStopsStartupAndIsLeftToSpringBootsBindingReport(String capacity) {
        withOffering("CS-1", capacity, "P").run(context -> {
            assertThat(context).hasFailed();

            // The offering analyzer must not claim a value that never reached the aggregate...
            assertThat(analyze(context.getStartupFailure())).isNull();
            // ...so Spring Boot's report, which names the property and the offending value, applies.
            Throwable cause = context.getStartupFailure();
            while (cause != null && !(cause instanceof org.springframework.boot.context.properties.bind.BindException)) {
                cause = cause.getCause();
            }
            assertThat(cause).as("a Spring Boot BindException is in the chain").isNotNull();
            assertThat(cause.getMessage()).contains("course.offering.capacity");
        });
    }

    // ---- the analyzer is specific -------------------------------------------------------------

    @Test
    void theAnalyzerIgnoresUnrelatedFailures() {
        assertThat(analyze(new IllegalStateException("something else entirely"))).isNull();
        assertThat(analyze(new IllegalArgumentException("capacity must be at least 1"))).isNull();
        assertThat(analyze(new RuntimeException("boom"))).isNull();
    }

    @Test
    void theFailureAnalyzerIsRegisteredWithSpringBoot() {
        java.util.List<String> registered = org.springframework.core.io.support.SpringFactoriesLoader
                .loadFactoryNames(org.springframework.boot.diagnostics.FailureAnalyzer.class, getClass().getClassLoader());

        assertThat(registered).contains(OfferingConfigurationFailureAnalyzer.class.getName());
    }
}
