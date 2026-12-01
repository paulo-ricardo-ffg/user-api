package com.user.userapi.domain.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ActorTest {

    private static final EmployeeId ID = EmployeeId.of("123456789");
    private static final Department TECNOLOGIA = new Department("Tecnologia");

    // Design 003: o ADMIN é conta técnica, sem cargo nem departamento; funcionário exige os dois
    @Test
    void adminHasNoRoleNorDepartment() {
        Actor admin = Actor.admin(ID);

        assertThat(admin.admin()).isTrue();
        assertThat(admin.role()).isNull();
        assertThat(admin.department()).isNull();
        assertThat(admin.id()).isEqualTo(ID);

        Actor coord = Actor.employee(ID, Role.COORD, TECNOLOGIA);
        assertThat(coord.admin()).isFalse();
        assertThat(coord.role()).isEqualTo(Role.COORD);
        assertThat(coord.department()).isEqualTo(TECNOLOGIA);

        assertThatThrownBy(() -> new Actor(ID, true, Role.MANAGER, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Actor(ID, true, null, TECNOLOGIA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Actor.employee(ID, null, TECNOLOGIA)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Actor.employee(ID, Role.COORD, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Actor.admin(null)).isInstanceOf(IllegalArgumentException.class);
    }

    // Design 003: "si mesmo" é a mesma funcional
    @Test
    void isSelfComparesId() {
        Instant now = Instant.parse("2026-12-01T10:00:00Z");
        Employee same = Employee.restore(ID, "Ana Souza", Email.of("ana@itau-unibanco.com.br", "itau-unibanco.com.br"),
            TECNOLOGIA, Role.COORD, EmployeeStatus.ACTIVE, now, now, 0L);
        Employee other = Employee.restore(EmployeeId.of("987654321"), "Bia Lima",
            Email.of("bia@itau-unibanco.com.br", "itau-unibanco.com.br"), TECNOLOGIA, Role.COORD,
            EmployeeStatus.ACTIVE, now, now, 0L);

        assertThat(Actor.employee(ID, Role.COORD, TECNOLOGIA).isSelf(same)).isTrue();
        assertThat(Actor.employee(ID, Role.COORD, TECNOLOGIA).isSelf(other)).isFalse();
    }
}
