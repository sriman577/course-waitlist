package com.example.coursewaitlist.repository;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemoryLearnerEligibilityRepositoryTest {

    private final LearnerEligibilityRepository repository = new InMemoryLearnerEligibilityRepository();

    // ---- unknown learners ------------------------------------------------------------------

    @Test
    void unknownLearnerIsIneligible() {
        assertThat(repository.isEligible("L-1")).isFalse();
    }

    @Test
    void everyLearnerIsIneligibleOnAFreshRepository() {
        assertThat(repository.isEligible("A")).isFalse();
        assertThat(repository.isEligible("B")).isFalse();
        assertThat(repository.isEligible("L-100")).isFalse();
    }

    // ---- grant, revoke, re-grant -----------------------------------------------------------

    @Test
    void grantMakesTheLearnerEligible() {
        repository.setCompleted("L-1", true);
        assertThat(repository.isEligible("L-1")).isTrue();
    }

    @Test
    void revokeAfterGrantMakesTheLearnerIneligible() {
        repository.setCompleted("L-1", true);
        repository.setCompleted("L-1", false);
        assertThat(repository.isEligible("L-1")).isFalse();
    }

    @Test
    void reGrantAfterRevokeMakesTheLearnerEligibleAgain() {
        repository.setCompleted("L-1", true);
        repository.setCompleted("L-1", false);
        repository.setCompleted("L-1", true);
        assertThat(repository.isEligible("L-1")).isTrue();
    }

    @Test
    void theLastWriteWinsAcrossAnArbitrarySequence() {
        boolean[] writes = {true, true, false, true, false, false, true, false};
        for (boolean write : writes) {
            repository.setCompleted("L-1", write);
            assertThat(repository.isEligible("L-1")).isEqualTo(write);
        }
    }

    // ---- idempotency -----------------------------------------------------------------------

    @Test
    void grantingTwiceLeavesTheLearnerEligible() {
        repository.setCompleted("L-1", true);
        repository.setCompleted("L-1", true);
        assertThat(repository.isEligible("L-1")).isTrue();
    }

    @Test
    void revokingTwiceLeavesTheLearnerIneligible() {
        repository.setCompleted("L-1", true);
        repository.setCompleted("L-1", false);
        repository.setCompleted("L-1", false);
        assertThat(repository.isEligible("L-1")).isFalse();
    }

    @Test
    void revokingALearnerNothingWasRecordedForIsAllowedAndStaysIneligible() {
        assertThatCode(() -> repository.setCompleted("L-1", false)).doesNotThrowAnyException();
        assertThat(repository.isEligible("L-1")).isFalse();
    }

    // ---- independence and case sensitivity -------------------------------------------------

    @Test
    void learnersAreIndependent() {
        repository.setCompleted("A", true);
        repository.setCompleted("B", false);

        assertThat(repository.isEligible("A")).isTrue();
        assertThat(repository.isEligible("B")).isFalse();
        assertThat(repository.isEligible("C")).isFalse();

        repository.setCompleted("B", true);
        repository.setCompleted("A", false);

        assertThat(repository.isEligible("A")).isFalse();
        assertThat(repository.isEligible("B")).isTrue();
    }

    @Test
    void idsAreCaseSensitive() {
        repository.setCompleted("learner", true);

        assertThat(repository.isEligible("learner")).isTrue();
        assertThat(repository.isEligible("Learner")).isFalse();
        assertThat(repository.isEligible("LEARNER")).isFalse();
    }

    // ---- boundary lengths ------------------------------------------------------------------

    @Test
    void aOneCharacterIdWorksLikeAnyOther() {
        repository.setCompleted("x", true);
        assertThat(repository.isEligible("x")).isTrue();
        assertThat(repository.isEligible("y")).isFalse();
    }

    @Test
    void a64CharacterIdWorksLikeAnyOther() {
        String id = "a".repeat(64);
        repository.setCompleted(id, true);
        assertThat(repository.isEligible(id)).isTrue();
        assertThat(repository.isEligible("a".repeat(63))).isFalse();
    }

    @Test
    void idsDifferingOnlyInLengthAreDistinct() {
        repository.setCompleted("a".repeat(10), true);
        assertThat(repository.isEligible("a".repeat(10))).isTrue();
        assertThat(repository.isEligible("a".repeat(9))).isFalse();
        assertThat(repository.isEligible("a".repeat(11))).isFalse();
    }

    // ---- null handling ---------------------------------------------------------------------

    @Test
    void isEligibleRejectsNull() {
        assertThatThrownBy(() -> repository.isEligible(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("learnerId");
    }

    @Test
    void setCompletedRejectsNullWhetherGrantingOrRevoking() {
        assertThatThrownBy(() -> repository.setCompleted(null, true))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("learnerId");
        assertThatThrownBy(() -> repository.setCompleted(null, false))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("learnerId");
    }

    @Test
    void aRejectedNullCallChangesNothing() {
        repository.setCompleted("A", true);

        assertThatThrownBy(() -> repository.setCompleted(null, true))
                .isInstanceOf(NullPointerException.class);

        assertThat(repository.isEligible("A")).isTrue();
        assertThat(repository.isEligible("B")).isFalse();
    }

    // ---- non-null unusual ids: no validation, and isEligible never throws -------------------

    @ParameterizedTest
    @ValueSource(strings = {
            "", " ", "  ", "\t", "\n", " L-1", "L-1 ", "L 1", "L.1", "L/1",
            "é", "​", "‮", "😀", "\u0000", "Ａ",
            "../etc/passwd", "L-1; DROP TABLE x"
    })
    void isEligibleNeverThrowsForUnusualNonNullIds(String id) {
        assertThatCode(() -> repository.isEligible(id)).doesNotThrowAnyException();
        assertThat(repository.isEligible(id)).isFalse();
    }

    @Test
    void isEligibleNeverThrowsForAVeryLongId() {
        String id = "a".repeat(100_000);
        assertThatCode(() -> repository.isEligible(id)).doesNotThrowAnyException();
        assertThat(repository.isEligible(id)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", " L-1", "L 1", "é", "​", "😀"})
    void formatIsNotValidatedHereSoUnusualIdsAreStoredAsGiven(String id) {
        // Id format is LearnerIds' job, upstream. The repository stores whatever non-null id it is
        // handed, exactly and without trimming or normalization.
        assertThatCode(() -> repository.setCompleted(id, true)).doesNotThrowAnyException();
        assertThat(repository.isEligible(id)).isTrue();
    }

    @Test
    void theRepositoryDoesNotTrimOrNormalize() {
        repository.setCompleted("L-1", true);

        assertThat(repository.isEligible(" L-1")).isFalse();
        assertThat(repository.isEligible("L-1 ")).isFalse();
        assertThat(repository.isEligible("L-1")).isTrue();
    }

    // ---- independence between instances ----------------------------------------------------

    @Test
    void separateRepositoriesDoNotShareState() {
        LearnerEligibilityRepository other = new InMemoryLearnerEligibilityRepository();
        repository.setCompleted("A", true);
        assertThat(other.isEligible("A")).isFalse();
    }

    // ---- fits the aggregate's predicate shape ----------------------------------------------

    @Test
    void isEligibleCanBeUsedAsAStringPredicate() {
        repository.setCompleted("A", true);
        java.util.function.Predicate<String> predicate = repository::isEligible;
        assertThat(predicate.test("A")).isTrue();
        assertThat(predicate.test("B")).isFalse();
    }
}
