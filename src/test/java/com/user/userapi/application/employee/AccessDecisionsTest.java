package com.user.userapi.application.employee;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.domain.authorization.AccessDecision;
import org.junit.jupiter.api.Test;

/** T06: tradução única da decisão da política em exceções da application (R003-02 CA-04, R003-19). */
class AccessDecisionsTest {

    // NOT_VISIBLE é o mesmo 404 de inexistente; FORBIDDEN é o 403 da política; ALLOWED não lança nada
    @Test
    void notVisibleIsNotFoundAndForbiddenIs403() {
        assertThatThrownBy(() -> AccessDecisions.enforce(AccessDecision.NOT_VISIBLE))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> AccessDecisions.enforce(AccessDecision.FORBIDDEN))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertThatCode(() -> AccessDecisions.enforce(AccessDecision.ALLOWED)).doesNotThrowAnyException();
        assertThatThrownBy(() -> AccessDecisions.enforce(null)).isInstanceOf(NullPointerException.class);
    }
}
