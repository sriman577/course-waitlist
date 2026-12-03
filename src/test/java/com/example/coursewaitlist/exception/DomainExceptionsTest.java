package com.example.coursewaitlist.exception;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class DomainExceptionsTest {

    @Test
    void notRegisteredCarriesCodeAndLearnerId() {
        CourseWaitlistException e = new NotRegisteredException("L-9");
        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOT_REGISTERED);
        assertThat(e.getMessage()).isEqualTo("Learner L-9 has no registration");
    }

    @Test
    void prerequisiteNotMetCarriesCodeAndLearnerId() {
        CourseWaitlistException e = new PrerequisiteNotMetException("L-7");
        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PREREQUISITE_NOT_MET);
        assertThat(e.getMessage()).isEqualTo("Learner L-7 has not completed the prerequisite");
    }

    @Test
    void invalidLearnerIdCarriesCodeAndRule() {
        CourseWaitlistException e = new InvalidLearnerIdException("x y", "some rule");
        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_LEARNER_ID);
        assertThat(e.getMessage()).isEqualTo("Invalid learner id \"x y\": some rule");
    }

    @Test
    void exceptionsAreUncheckedAndFrameworkFree() {
        assertThat(new NotRegisteredException("L-1")).isInstanceOf(RuntimeException.class);
        // The base type may not depend on Spring: its only supertypes are JDK classes.
        assertThat(CourseWaitlistException.class.getSuperclass()).isEqualTo(RuntimeException.class);
    }

    @Test
    void baseTypeRejectsNullErrorCode() {
        assertThatNullPointerException().isThrownBy(() -> new CourseWaitlistException(null, "m") { });
    }
}
