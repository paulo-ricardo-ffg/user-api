package com.user.userapi.support;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.time.Instant;
import java.util.UUID;

/**
 * Atores e alvos fictícios para os testes unitários dos casos de uso da spec 003 (sem Spring). Os nomes seguem as
 * convenções do requirements: departamentos {@code Tecnologia} (T) e {@code Arquitetura} (A).
 */
public final class TestActors {

    public static final String DOMAIN = "itau-unibanco.com.br";
    public static final Department TECNOLOGIA = new Department("Tecnologia");
    public static final Department ARQUITETURA = new Department("Arquitetura");
    public static final Instant CREATED = Instant.parse("2026-11-01T09:00:00Z");
    public static final EmployeeId ADMIN_ID = EmployeeId.of("900000001");

    private static final SessionId SESSION = new SessionId(UUID.fromString("0f1e2d3c-4b5a-4c6d-8e7f-0123456789ab"));

    private TestActors() {
    }

    public static AuthenticatedUser admin() {
        return new AuthenticatedUser(ADMIN_ID, SESSION, AccountType.ADMIN, null, null, false);
    }

    public static AuthenticatedUser employee(String id, Role role, Department department) {
        return new AuthenticatedUser(EmployeeId.of(id), SESSION, AccountType.EMPLOYEE, role, department, false);
    }

    /** Funcionário persistido (versão 0), com e-mail derivado da funcional. */
    public static Employee persisted(String id, Role role, Department department, EmployeeStatus status) {
        return Employee.restore(EmployeeId.of(id), "Pessoa " + id, Email.of("p" + id + "@" + DOMAIN, DOMAIN),
            department, role, status, CREATED, CREATED, 0L);
    }

    public static Employee active(String id, Role role, Department department) {
        return persisted(id, role, department, EmployeeStatus.ACTIVE);
    }

    public static Employee inactive(String id, Role role, Department department) {
        return persisted(id, role, department, EmployeeStatus.INACTIVE);
    }
}
