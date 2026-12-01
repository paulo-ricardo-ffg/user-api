package com.user.userapi.domain.audit;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** T01: a foto do funcionário é uma cópia imutável dos valores do momento. */
class EmployeeSnapshotTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant CREATED = Instant.parse("2026-11-01T09:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    // Design 004: a foto "antes" não muda quando o agregado muda depois
    @Test
    void copiesCurrentValuesAndIgnoresLaterChanges() {
        Employee employee = Employee.restore(EmployeeId.of("123456789"), "Ana Souza",
            Email.of("ana@" + DOMAIN, DOMAIN), new Department("Tecnologia"), Role.TEAM_MEMBER,
            EmployeeStatus.ACTIVE, CREATED, CREATED, 0L);

        EmployeeSnapshot before = EmployeeSnapshot.of(employee);
        employee.rename("Ana Lima", NOW);
        employee.changeEmail(Email.of("ana.lima@" + DOMAIN, DOMAIN), NOW);
        employee.transferTo(new Department("Arquitetura"), NOW);
        employee.changeRole(Role.COORD, NOW);
        employee.deactivate(NOW);

        assertThat(before).isEqualTo(new EmployeeSnapshot(EmployeeId.of("123456789"), "Ana Souza",
            "ana@" + DOMAIN, "Tecnologia", Role.TEAM_MEMBER, EmployeeStatus.ACTIVE));
        assertThat(EmployeeSnapshot.of(employee)).isEqualTo(new EmployeeSnapshot(EmployeeId.of("123456789"),
            "Ana Lima", "ana.lima@" + DOMAIN, "Arquitetura", Role.COORD, EmployeeStatus.INACTIVE));
        assertThat(before.toString()).doesNotContain("Ana Souza", "ana@");
    }
}
