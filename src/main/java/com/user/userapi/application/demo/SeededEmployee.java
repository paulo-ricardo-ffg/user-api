package com.user.userapi.application.demo;

import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;
import java.util.Objects;

/**
 * Funcionário criado pela carga do perfil {@code demo}, com o que o log mostra (R004-11 CA-01): funcional, nome, cargo
 * e departamento. Não carrega senha nem hash.
 */
public record SeededEmployee(EmployeeId id, String name, Role role, String department) {

    public SeededEmployee {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(department, "department");
    }
}
