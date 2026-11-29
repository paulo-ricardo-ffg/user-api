package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * T12: o mapper converte domínio <-> entidade JPA sem perder nenhum atributo (R001-01, R001-13).
 */
class EmployeeJpaMapperTest {

    private static final String DOMAIN = "itau-unibanco.com.br";

    private final EmployeeJpaMapper mapper = new EmployeeJpaMapper();

    // R001-01: todo atributo sobrevive à ida e volta, inclusive status e version
    @Test
    void roundTripKeepsAllFields() {
        Employee original = Employee.restore(
            EmployeeId.of("123456789"),
            "Ana Souza",
            Email.of("ana.souza@itau-unibanco.com.br", DOMAIN),
            new Department("Recursos Humanos"),
            Role.COORD,
            EmployeeStatus.INACTIVE,
            Instant.parse("2026-11-01T10:15:30Z"),
            Instant.parse("2026-11-20T08:00:00Z"),
            7L);

        Employee restored = mapper.toDomain(mapper.toEntity(original));

        assertThat(restored.id()).isEqualTo(original.id());
        assertThat(restored.name()).isEqualTo("Ana Souza");
        assertThat(restored.email()).isEqualTo(original.email());
        assertThat(restored.department()).isEqualTo(original.department());
        assertThat(restored.role()).isEqualTo(Role.COORD);
        assertThat(restored.status()).isEqualTo(EmployeeStatus.INACTIVE);
        assertThat(restored.createdAt()).isEqualTo(original.createdAt());
        assertThat(restored.updatedAt()).isEqualTo(original.updatedAt());
        assertThat(restored.version()).isEqualTo(7L);
    }

    // Design: version nula significa "entidade nova" (o Spring Data faz persist em vez de merge)
    @Test
    void roundTripKeepsNullVersionOfNewEmployee() {
        Instant now = Instant.parse("2026-11-28T12:00:00Z");
        Employee original = Employee.register(
            EmployeeId.of("987654321"),
            "Bruno Lima",
            Email.of("bruno.lima@itau-unibanco.com.br", DOMAIN),
            new Department("Tecnologia"),
            Role.TEAM_MEMBER,
            now);

        Employee restored = mapper.toDomain(mapper.toEntity(original));

        assertThat(restored.version()).isNull();
        assertThat(restored.status()).isEqualTo(EmployeeStatus.ACTIVE);
        assertThat(restored.createdAt()).isEqualTo(now);
        assertThat(restored.updatedAt()).isEqualTo(now);
        assertThat(restored.department().name()).isEqualTo("Tecnologia");
    }
}
