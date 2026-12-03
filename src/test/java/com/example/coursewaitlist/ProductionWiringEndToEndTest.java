package com.example.coursewaitlist;

import com.example.coursewaitlist.config.OfferingProperties;
import com.example.coursewaitlist.model.OfferingSummary;
import com.example.coursewaitlist.repository.OfferingRepository;
import com.example.coursewaitlist.service.EnrollmentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Uses the whole application exactly as configured in production: the real controllers, the real
 * {@code AppConfig} and the real {@code application.properties}. Nothing is mocked and no test
 * configuration supplies a bean. Expected values are read from the injected
 * {@link OfferingProperties}, never repeated here as literals.
 *
 * <p>This is a fresh offering per Spring context, and the context is cached across tests in a run, so
 * these tests use learner ids no other test class uses and finish by dropping every learner they add.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ProductionWiringEndToEndTest {

    @Autowired
    ApplicationContext context;

    @Autowired
    OfferingProperties properties;

    @Autowired
    MockMvc mvc;

    @Test
    void theContextHoldsTheProductionBeansAndNoSubstitutes() {
        assertThat(context.getBeansOfType(OfferingRepository.class)).hasSize(1);
        assertThat(context.getBeansOfType(EnrollmentService.class)).hasSize(1);
        assertThat(context.getBeansOfType(com.example.coursewaitlist.model.CourseOffering.class))
                .as("the aggregate is not a bean of its own").isEmpty();
    }

    @Test
    void thePropertiesComeFromApplicationPropertiesAndAreValid() {
        assertThat(properties.id()).isNotBlank();
        assertThat(properties.prerequisite()).isNotBlank();
        assertThat(properties.capacity()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void theServiceAndTheRepositoryReflectTheConfiguredOffering() {
        OfferingRepository repository = context.getBean(OfferingRepository.class);
        EnrollmentService service = context.getBean(EnrollmentService.class);

        OfferingSummary fromService = service.getSummary();

        assertThat(fromService.id()).isEqualTo(properties.id());
        assertThat(fromService.capacity()).isEqualTo(properties.capacity());
        assertThat(fromService.prerequisite()).isEqualTo(properties.prerequisite());
        assertThat(repository.find().summary().capacity()).isEqualTo(properties.capacity());
        assertThat(repository.find()).as("the same live aggregate on every call").isSameAs(repository.find());
    }

    @Test
    void theOfferingEndpointReportsTheConfiguredValues() throws Exception {
        mvc.perform(get("/api/v1/offering"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacity").value(properties.capacity()))
                .andExpect(jsonPath("$.prerequisite").value(properties.prerequisite()));
    }

    /**
     * The full flow through the real application: grant, fill every seat, waitlist, drop and promote.
     * The number of seats is read from the configuration, so the test works for any configured capacity.
     */
    @Test
    void fillingTheOfferingWaitlistingAndPromotingFollowsFifoOrder() throws Exception {
        int capacity = properties.capacity();
        int extra = 3;
        String[] seated = new String[capacity];
        String[] waiting = new String[extra];
        for (int i = 0; i < capacity; i++) {
            seated[i] = "e2e-seat-" + i;
        }
        for (int i = 0; i < extra; i++) {
            waiting[i] = "e2e-wait-" + i;
        }
        try {
            // Everyone starts ineligible: enrolling before the prerequisite is recorded is refused.
            mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"learnerId\":\"" + seated[0] + "\"}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("PREREQUISITE_NOT_MET"));

            for (String id : concat(seated, waiting)) {
                mvc.perform(put("/api/v1/learners/{id}/prerequisite", id).contentType(MediaType.APPLICATION_JSON)
                                .content("{\"completed\":true}"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.completed").value(true));
            }

            // Fill every seat.
            for (String id : seated) {
                mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                                .content("{\"learnerId\":\"" + id + "\"}"))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.status").value("ENROLLED"))
                        .andExpect(jsonPath("$.position").doesNotExist());
            }
            mvc.perform(get("/api/v1/offering"))
                    .andExpect(jsonPath("$.enrolled").value(capacity))
                    .andExpect(jsonPath("$.waitlisted").value(0));

            // The next learners are waitlisted in arrival order.
            for (int i = 0; i < extra; i++) {
                mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                                .content("{\"learnerId\":\"" + waiting[i] + "\"}"))
                        .andExpect(status().isAccepted())
                        .andExpect(jsonPath("$.status").value("WAITLISTED"))
                        .andExpect(jsonPath("$.position").value(i + 1));
            }

            // A duplicate is idempotent and keeps its position.
            mvc.perform(post("/api/v1/enrollments").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"learnerId\":\"" + waiting[1] + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.position").value(2));

            // Dropping an enrolled learner promotes the earliest waiter, and only that one.
            mvc.perform(delete("/api/v1/enrollments/{id}", seated[0]))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.dropped").value("ENROLLED"))
                    .andExpect(jsonPath("$.promotedLearnerId").value(waiting[0]))
                    .andExpect(jsonPath("$.removedIneligible").isEmpty());
            mvc.perform(get("/api/v1/enrollments/{id}", waiting[0]))
                    .andExpect(jsonPath("$.status").value("ENROLLED"));
            mvc.perform(get("/api/v1/enrollments/{id}", waiting[1]))
                    .andExpect(jsonPath("$.status").value("WAITLISTED"))
                    .andExpect(jsonPath("$.position").value(1));

            // A waiter who lost eligibility is skipped when promotion reaches them. waiting[0] was just
            // promoted, so it holds a seat whatever the configured capacity is; dropping it frees one.
            mvc.perform(put("/api/v1/learners/{id}/prerequisite", waiting[1])
                            .contentType(MediaType.APPLICATION_JSON).content("{\"completed\":false}"))
                    .andExpect(status().isOk());
            mvc.perform(get("/api/v1/enrollments/{id}", waiting[1]))
                    .andExpect(jsonPath("$.status").value("WAITLISTED"))
                    .andExpect(jsonPath("$.position").value(1));   // still queued until promotion reaches them
            mvc.perform(delete("/api/v1/enrollments/{id}", waiting[0]))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.removedIneligible[0]").value(waiting[1]))
                    .andExpect(jsonPath("$.promotedLearnerId").value(waiting[2]));
            mvc.perform(get("/api/v1/enrollments/{id}", waiting[1]))
                    .andExpect(status().isNotFound());

            // Dropping someone who is no longer registered is a 404.
            mvc.perform(delete("/api/v1/enrollments/{id}", seated[0]))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_REGISTERED"));
        } finally {
            // Leave the shared application context as it was found.
            for (String id : concat(seated, waiting)) {
                mvc.perform(delete("/api/v1/enrollments/{id}", id));
            }
        }
        mvc.perform(get("/api/v1/offering"))
                .andExpect(jsonPath("$.enrolled").value(0))
                .andExpect(jsonPath("$.waitlisted").value(0));
    }

    private static String[] concat(String[] a, String[] b) {
        String[] all = new String[a.length + b.length];
        System.arraycopy(a, 0, all, 0, a.length);
        System.arraycopy(b, 0, all, a.length, b.length);
        return all;
    }
}
