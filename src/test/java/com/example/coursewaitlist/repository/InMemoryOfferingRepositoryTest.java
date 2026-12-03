package com.example.coursewaitlist.repository;

import com.example.coursewaitlist.model.CourseOffering;
import com.example.coursewaitlist.model.OfferingSummary;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests the repository's own contract only: it holds one reference and hands it back unchanged.
 * Aggregate behaviour is covered by CourseOfferingTest.
 */
class InMemoryOfferingRepositoryTest {

    private static CourseOffering offering(String id, int capacity) {
        return new CourseOffering(id, capacity, "JAVA-101");
    }

    @Test
    void rejectsANullOfferingNamingTheParameter() {
        assertThatThrownBy(() -> new InMemoryOfferingRepository(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("offering");
    }

    @Test
    void findReturnsTheExactInstanceSuppliedToTheConstructor() {
        CourseOffering supplied = offering("CS-1", 2);
        OfferingRepository repository = new InMemoryOfferingRepository(supplied);

        assertThat(repository.find()).isSameAs(supplied);
    }

    @Test
    void repeatedFindCallsReturnTheSameInstance() {
        OfferingRepository repository = new InMemoryOfferingRepository(offering("CS-1", 2));

        CourseOffering first = repository.find();
        CourseOffering second = repository.find();
        CourseOffering third = repository.find();

        assertThat(second).isSameAs(first);
        assertThat(third).isSameAs(first);
    }

    @Test
    void theReturnedAggregateIsLiveSoChangesAreVisibleThroughALaterFind() {
        OfferingRepository repository = new InMemoryOfferingRepository(offering("CS-1", 2));
        assertThat(repository.find().summary().enrolled()).isZero();

        repository.find().enroll("A", id -> true);
        repository.find().enroll("B", id -> true);
        repository.find().enroll("C", id -> true);   // full at 2, so C waits

        assertThat(repository.find().summary())
                .isEqualTo(new OfferingSummary("CS-1", 2, 2, 1, "JAVA-101"));
        assertThat(repository.find().registrationOf("C")).isPresent();
    }

    @Test
    void aMutationThroughOneReferenceIsVisibleThroughAnother() {
        CourseOffering supplied = offering("CS-1", 3);
        OfferingRepository repository = new InMemoryOfferingRepository(supplied);

        repository.find().enroll("A", id -> true);

        // The caller's original reference sees it too: nothing was copied.
        assertThat(supplied.summary().enrolled()).isEqualTo(1);
        assertThat(supplied.registrationOf("A")).isPresent();
    }

    @Test
    void aMutationThroughTheSuppliedReferenceIsVisibleThroughFind() {
        CourseOffering supplied = offering("CS-1", 3);
        OfferingRepository repository = new InMemoryOfferingRepository(supplied);

        supplied.enroll("A", id -> true);

        assertThat(repository.find().summary().enrolled()).isEqualTo(1);
        assertThat(repository.find().registrationOf("A")).isPresent();
    }

    @Test
    void findReturnsTheAggregateItselfNotAWrapperOrSubclass() {
        CourseOffering supplied = offering("CS-1", 2);
        OfferingRepository repository = new InMemoryOfferingRepository(supplied);

        assertThat(repository.find().getClass()).isEqualTo(CourseOffering.class);
        assertThat(repository.find()).isSameAs(supplied);
    }

    @Test
    void repositoriesHoldingDifferentAggregatesAreIndependent() {
        CourseOffering first = offering("CS-1", 2);
        CourseOffering second = offering("CS-2", 5);
        OfferingRepository firstRepository = new InMemoryOfferingRepository(first);
        OfferingRepository secondRepository = new InMemoryOfferingRepository(second);

        assertThat(firstRepository.find()).isSameAs(first).isNotSameAs(second);
        assertThat(secondRepository.find()).isSameAs(second).isNotSameAs(first);

        firstRepository.find().enroll("A", id -> true);

        assertThat(firstRepository.find().summary().enrolled()).isEqualTo(1);
        assertThat(secondRepository.find().summary().enrolled()).isZero();
        assertThat(secondRepository.find().registrationOf("A")).isEmpty();
        assertThat(secondRepository.find().summary().id()).isEqualTo("CS-2");
    }

    @Test
    void twoRepositoriesMayShareOneAggregateAndSeeTheSameState() {
        CourseOffering shared = offering("CS-1", 2);
        OfferingRepository one = new InMemoryOfferingRepository(shared);
        OfferingRepository two = new InMemoryOfferingRepository(shared);

        one.find().enroll("A", id -> true);

        assertThat(two.find()).isSameAs(one.find());
        assertThat(two.find().registrationOf("A")).isPresent();
    }
}
