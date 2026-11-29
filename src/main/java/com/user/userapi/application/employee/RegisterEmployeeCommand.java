package com.user.userapi.application.employee;

import com.user.userapi.domain.employee.Role;

/**
 * Entrada do caso de uso "cadastrar funcionário". Os valores são validados pelo domínio.
 */
public record RegisterEmployeeCommand(String name, String email, String department, Role role) {
}
