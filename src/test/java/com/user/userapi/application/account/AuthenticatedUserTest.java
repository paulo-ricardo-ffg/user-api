package com.user.userapi.application.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.audit.AuditActor;
import com.user.userapi.domain.authorization.Actor;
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

    // R003-01 CA-04: o ator da política usa o cargo e o departamento relidos do banco (os do AuthenticatedUser)
    @Test
    void actorUsesRoleAndDepartmentLoadedFromDatabase() {
        AuthenticatedUser coord = new AuthenticatedUser(ID, SID, AccountType.EMPLOYEE, Role.COORD, DEPARTMENT, false);
        Department other = new Department("Arquitetura");
        AuthenticatedUser transferred =
            new AuthenticatedUser(ID, SID, AccountType.EMPLOYEE, Role.TEAM_MEMBER, other, false);

        assertThat(coord.actor()).isEqualTo(Actor.employee(ID, Role.COORD, DEPARTMENT));
        assertThat(transferred.actor()).isEqualTo(Actor.employee(ID, Role.TEAM_MEMBER, other));
        assertThat(transferred.actor().admin()).isFalse();
    }

    // R003-16: a conta ADMIN vira o ator ADMIN, sem cargo nem departamento
    @Test
    void adminBecomesAdminActor() {
        Actor actor = new AuthenticatedUser(ID, SID, AccountType.ADMIN, null, null, false).actor();

        assertThat(actor).isEqualTo(Actor.admin(ID));
        assertThat(actor.admin()).isTrue();
        assertThat(actor.id()).isEqualTo(ID);
    }

    // R004-02 CA-01, CA-06: o ator da auditoria guarda a funcional e o tipo da conta, para ADMIN e EMPLOYEE
    @Test
    void auditActorKeepsIdAndAccountType() {
        AuditActor admin = new AuditActor(ID, AccountType.ADMIN);
        AuditActor employee = new AuditActor(ID, AccountType.EMPLOYEE);

        assertThat(new AuthenticatedUser(ID, SID, AccountType.ADMIN, null, null, false).auditActor())
            .isEqualTo(admin);
        assertThat(new AuthenticatedUser(ID, SID, AccountType.EMPLOYEE, Role.COORD, DEPARTMENT, false).auditActor())
            .isEqualTo(employee);
    }
}
