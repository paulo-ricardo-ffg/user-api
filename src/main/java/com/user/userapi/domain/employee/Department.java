package com.user.userapi.domain.employee;

/**
 * Department name, kept exactly as given (no normalization). Membership in the allowed list is checked
 * by the application through a port.
 */
public record Department(String name) {

    public static final int MAX_LENGTH = 50;

    public Department {
        if (name == null || name.isBlank()) {
            throw new InvalidEmployeeDataException("department", "O departamento é obrigatório.");
        }
        if (name.length() > MAX_LENGTH) {
            throw new InvalidEmployeeDataException("department", "O departamento deve ter no máximo 50 caracteres.");
        }
    }
}
