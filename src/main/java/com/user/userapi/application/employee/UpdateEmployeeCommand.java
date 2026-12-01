package com.user.userapi.application.employee;

import com.user.userapi.domain.employee.Role;

/**
 * Entrada do caso de uso "alterar funcionário" (R003-08). {@code null} significa "campo não enviado". Os valores são
 * convertidos e validados pelo domínio ({@code Email}, {@code Department}, {@code Employee#rename}).
 */
public record UpdateEmployeeCommand(String name, String email, String department, Role role) {
}
