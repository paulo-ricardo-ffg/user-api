package com.user.userapi.application.employee;

import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;

/**
 * Filtros da busca de funcionários. Texto em branco significa "sem filtro" (null); status ausente significa
 * ACTIVE. Texto preenchido fica como veio.
 */
public record EmployeeSearchCriteria(String name, String email, String department, Role role,
                                     EmployeeStatus status) {

    public EmployeeSearchCriteria {
        name = blankToNull(name);
        email = blankToNull(email);
        department = blankToNull(department);
        status = status == null ? EmployeeStatus.ACTIVE : status;
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }
}
