package com.user.userapi.domain.employee;

/**
 * Alteração pedida para um funcionário (R003-08). {@code null} significa "campo não enviado".
 * O nome chega como veio (o {@code strip} e a validação ficam com o {@link Employee}); o e-mail já normalizado.
 */
public record EmployeeUpdate(String name, Email email, Department department, Role role) {

    public EmployeeUpdate {
        if (name == null && email == null && department == null && role == null) {
            throw new InvalidEmployeeDataException("update", "Informe ao menos um campo para alterar.");
        }
    }
}
