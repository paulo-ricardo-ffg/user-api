package com.user.userapi.domain.authorization;

import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;

/**
 * Quem pede a operação, com cargo e departamento atuais (lidos do banco a cada requisição, R003-01 CA-04).
 * O {@code ADMIN} é uma conta técnica: não tem cargo nem departamento.
 */
public record Actor(EmployeeId id, boolean admin, Role role, Department department) {

    public Actor {
        if (id == null) {
            throw new IllegalArgumentException("O ator precisa de uma funcional.");
        }
        if (admin && (role != null || department != null)) {
            throw new IllegalArgumentException("O ADMIN não tem cargo nem departamento.");
        }
        if (!admin && (role == null || department == null)) {
            throw new IllegalArgumentException("Um funcionário precisa de cargo e departamento.");
        }
    }

    public static Actor admin(EmployeeId id) {
        return new Actor(id, true, null, null);
    }

    public static Actor employee(EmployeeId id, Role role, Department department) {
        return new Actor(id, false, role, department);
    }

    /** Indica se o alvo é o próprio ator (mesma funcional). */
    public boolean isSelf(Employee target) {
        return id.equals(target.id());
    }

    boolean hasRole(Role expected) {
        return !admin && role == expected;
    }
}
