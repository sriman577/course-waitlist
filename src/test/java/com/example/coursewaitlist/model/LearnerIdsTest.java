package com.example.coursewaitlist.model;

import com.example.coursewaitlist.exception.ErrorCode;
import com.example.coursewaitlist.exception.InvalidLearnerIdException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LearnerIdsTest {

    // ---- valid ids -------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"a", "Z", "0", "_", "-", "L-100", "learner_42", "ABC-xyz_019", "-_-", "007"})
    void acceptsValidIds(String id) {
        assertThat(LearnerIds.requireValid(id)).isEqualTo(id);
    }

    @Test
    void acceptsLowerBoundaryOfOneCharacter() {
        assertThat(LearnerIds.requireValid("x")).isEqualTo("x");
    }

    @Test
    void acceptsUpperBoundaryOf64Characters() {
        String id = "a".repeat(64);
        assertThat(LearnerIds.requireValid(id)).isEqualTo(id);
    }

    @Test
    void returnsTheSameInstanceItWasGiven() {
        String id = new String("L-1");
        assertThat(LearnerIds.requireValid(id)).isSameAs(id);
    }

    // ---- invalid ids -----------------------------------------------------------------------

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "   ", "\t", "\n", " \t\r\n "})
    void rejectsNullEmptyAndBlank(String id) {
        assertRejected(id);
    }

    @ParameterizedTest
    @ValueSource(strings = {" L-1", "L-1 ", " L-1 ", "\tL-1", "L-1\n", "L-1\r\n", " L-1"})
    void rejectsWhitespacePaddedIdsWithoutTrimming(String id) {
        assertRejected(id);
    }

    @Test
    void rejectsIdOf65Characters() {
        assertRejected("a".repeat(65));
    }

    @Test
    void rejectsVeryLongId() {
        assertRejected("a".repeat(10_000));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "L 1",          // inner space
            "L.1", "L/1", "L\\1", "L@1", "L#1", "L$1", "L%1", "L:1", "L;1", "L,1", "L+1", "L=1",
            "L*1", "L?1", "L!1", "L(1)", "L[1]", "L{1}", "L<1>", "L'1", "L\"1", "L`1", "L~1",
            "L\u00001",     // NUL
            "L\u001f1",     // control character
            "é",       // e with acute accent
            "Lé1",     // accented letter inside an id
            "٣",       // Arabic-Indic digit three
            "１",       // fullwidth digit one
            "Ａ",       // fullwidth letter A
            "中文", // CJK
            "😀"  // emoji (surrogate pair)
    })
    void rejectsInvalidCharacters(String id) {
        assertRejected(id);
    }

    @Test
    void rejectsPathLikeAndInjectionLikeInput() {
        assertRejected("../etc/passwd");
        assertRejected("L-1; DROP TABLE x");
        assertRejected("<script>");
    }

    // ---- no normalization ------------------------------------------------------------------

    @Test
    void neverTrimsOrNormalizes() {
        assertThatThrownBy(() -> LearnerIds.requireValid(" L-1 "))
                .isInstanceOf(InvalidLearnerIdException.class);
        // Case is significant and preserved.
        assertThat(LearnerIds.requireValid("Learner")).isEqualTo("Learner");
        assertThat(LearnerIds.requireValid("learner")).isEqualTo("learner");
    }

    // ---- error reporting -------------------------------------------------------------------

    @Test
    void failureCarriesInvalidLearnerIdCodeAndRuleDescription() {
        assertThatThrownBy(() -> LearnerIds.requireValid("bad id"))
                .isInstanceOfSatisfying(InvalidLearnerIdException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_LEARNER_ID);
                    assertThat(e.getMessage()).contains("1 to 64 characters");
                });
    }

    @Test
    void messageIsIdenticalForEveryKindOfInvalidInput() {
        String forNull = messageFor(null);
        assertThat(forNull).contains("1 to 64 characters");
        assertThat(messageFor("")).isEqualTo(forNull);
        assertThat(messageFor("bad id")).isEqualTo(forNull);
        assertThat(messageFor("a".repeat(65))).isEqualTo(forNull);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "secret value",                   // plain text with a space
            "a\nb\u0000c",                    // control characters
            "L​1",                       // zero-width space
            "L‮1",                       // right-to-left override (bidi formatting)
            "L⁦⁩",                  // bidi isolates
            "😀"                    // emoji
    })
    void rejectedInputIsNeverExposedInTheMessage(String rejected) {
        String message = messageFor(rejected);
        assertThat(message).doesNotContain(rejected);
        assertThat(message).doesNotContain("​", "‮", "⁦", "⁩", "\u0000", "\n");
        // The message is pure ASCII: nothing from the input, and nothing invisible, can appear.
        assertThat(message.chars()).allMatch(c -> c >= 0x20 && c < 0x7f);
    }

    @Test
    void messageDoesNotGrowWithInputLength() {
        assertThat(messageFor("a".repeat(5_000))).hasSizeLessThan(200);
    }

    private static String messageFor(String id) {
        try {
            LearnerIds.requireValid(id);
        } catch (InvalidLearnerIdException e) {
            return e.getMessage();
        }
        throw new AssertionError("expected id to be rejected: " + id);
    }

    private static void assertRejected(String id) {
        assertThatThrownBy(() -> LearnerIds.requireValid(id))
                .as("id %s should be rejected", id == null ? "null" : "\"" + id.replaceAll("\\p{Cntrl}", "?") + "\"")
                .isInstanceOf(InvalidLearnerIdException.class);
    }
}
