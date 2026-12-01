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
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ListingScopeTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final Department TECNOLOGIA = new Department("Tecnologia");
    private static final Department ARQUITETURA = new Department("Arquitetura");
    private static final EmployeeId SELF = EmployeeId.of("100000001");

    private static Employee employee(String id, Role role, Department department) {
        return Employee.restore(EmployeeId.of(id), "Pessoa " + id, Email.of("p" + id + "@" + DOMAIN, DOMAIN),
            department, role, EmployeeStatus.ACTIVE, NOW, NOW, 0L);
    }

    // ADR 0003: id = self OU (role ∈ roles E (department nulo OU department = d))
    @Test
    void includesSelfOrRoleInDepartment() {
        ListingScope scope = new ListingScope(SELF, Set.of(Role.TEAM_MEMBER), TECNOLOGIA);

        assertThat(scope.includes(employee("100000001", Role.COORD, TECNOLOGIA))).as("si mesmo").isTrue();
        assertThat(scope.includes(employee("100000001", Role.MANAGER, ARQUITETURA))).as("si mesmo, outro dado")
            .isTrue();
        assertThat(scope.includes(employee("100000002", Role.TEAM_MEMBER, TECNOLOGIA))).isTrue();
        assertThat(scope.includes(employee("100000003", Role.TEAM_MEMBER, ARQUITETURA))).isFalse();
        assertThat(scope.includes(employee("100000004", Role.COORD, TECNOLOGIA))).isFalse();

        ListingScope anyDepartment = new ListingScope(null, Set.of(Role.TEAM_MEMBER, Role.COORD), null);
        assertThat(anyDepartment.includes(employee("100000003", Role.TEAM_MEMBER, ARQUITETURA))).isTrue();
        assertThat(anyDepartment.includes(employee("100000004", Role.COORD, TECNOLOGIA))).isTrue();
        assertThat(anyDepartment.includes(employee("100000005", Role.MANAGER, TECNOLOGIA))).isFalse();
        assertThat(anyDepartment.includes(employee("100000001", Role.MANAGER, TECNOLOGIA))).as("sem self").isFalse();
        assertThat(anyDepartment.isEmpty()).isFalse();
        assertThat(new ListingScope(SELF, Set.of(), null).isEmpty()).isFalse();
    }

    // Design 003: alcance vazio não inclui ninguém; os cargos são uma cópia imutável
    @Test
    void emptyScopeIncludesNobody() {
        ListingScope none = ListingScope.none();

        assertThat(none.isEmpty()).isTrue();
        assertThat(new ListingScope(null, null, null).isEmpty()).isTrue();
        for (Role role : Role.values()) {
            assertThat(none.includes(employee("100000002", role, TECNOLOGIA))).isFalse();
        }

        Set<Role> roles = new HashSet<>(EnumSet.of(Role.TEAM_MEMBER));
        ListingScope scope = new ListingScope(null, roles, null);
        roles.add(Role.MANAGER);
        assertThat(scope.roles()).containsExactly(Role.TEAM_MEMBER);
        assertThatThrownBy(() -> scope.roles().add(Role.COORD)).isInstanceOf(UnsupportedOperationException.class);
    }
}
