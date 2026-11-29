package com.user.userapi.application.employee;

import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;

/**
 * Employee search filters. Blank text means "no filter" (null); a missing status means ACTIVE.
 * Filled text is kept as given.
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
