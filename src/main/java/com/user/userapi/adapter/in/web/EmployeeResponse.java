package com.user.userapi.adapter.in.web;

import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Funcionário como a API o devolve (sem datas e sem versão).
 */
@Schema(description = "Funcionário")
public record EmployeeResponse(
    @Schema(description = "Funcional (9 dígitos)", example = "123456789") String id,
    @Schema(example = "Ana Souza") String name,
    @Schema(example = "ana.souza@itau-unibanco.com.br") String email,
    @Schema(example = "Tecnologia") String department,
    Role role,
    EmployeeStatus status) {

    static EmployeeResponse from(Employee employee) {
        return new EmployeeResponse(
            employee.id().value(),
            employee.name(),
            employee.email().value(),
            employee.department().name(),
            employee.role(),
            employee.status());
    }
}
