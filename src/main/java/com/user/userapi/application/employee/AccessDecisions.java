package com.user.userapi.application.employee;

import com.user.userapi.domain.authorization.AccessDecision;
import java.util.Objects;

/**
 * Traduz a decisão da política em exceções da application, num único lugar: {@code NOT_VISIBLE} vira o mesmo 404
 * de um funcionário inexistente (R003-02 CA-04, R003-19 CA-02); {@code FORBIDDEN}, o 403 da política.
 */
public final class AccessDecisions {

    private AccessDecisions() {
    }

    public static void enforce(AccessDecision decision) {
        switch (Objects.requireNonNull(decision, "decision")) {
            case ALLOWED -> {
            }
            case NOT_VISIBLE -> throw new EmployeeNotFoundException();
            case FORBIDDEN -> throw new EmployeeOperationForbiddenException();
        }
    }
}
