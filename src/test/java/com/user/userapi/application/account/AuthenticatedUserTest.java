package com.user.userapi.application.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;
import org.junit.jupiter.api.Test;

class AuthenticatedUserTest {

    private static final EmployeeId ID = EmployeeId.of("123456789");
    private static final SessionId SID = SessionId.newRandom();
    private static final Department DEPARTMENT = new Department("Tecnologia");

    // Cargo e departamento existem para EMPLOYEE e são nulos para ADMIN
    @Test
    void employeeHasRoleAndDepartmentAndAdminHasNone() {
        AuthenticatedUser employee = new AuthenticatedUser(ID, SID, AccountType.EMPLOYEE, Role.MANAGER, DEPARTMENT,
            false);
        AuthenticatedUser admin = new AuthenticatedUser(ID, SID, AccountType.ADMIN, null, null, true);

        assertThat(employee.role()).isEqualTo(Role.MANAGER);
        assertThat(admin.department()).isNull();

        assertThatThrownBy(() -> new AuthenticatedUser(ID, SID, AccountType.EMPLOYEE, null, DEPARTMENT, false))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AuthenticatedUser(ID, SID, AccountType.ADMIN, Role.MANAGER, null, false))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AuthenticatedUser(null, SID, AccountType.ADMIN, null, null, false))
            .isInstanceOf(NullPointerException.class);
    }
}
