package com.user.userapi.application.employee;

import com.user.userapi.domain.employee.Role;

/**
 * Input of the "register employee" use case. Values are validated by the domain.
 */
public record RegisterEmployeeCommand(String name, String email, String department, Role role) {
}
