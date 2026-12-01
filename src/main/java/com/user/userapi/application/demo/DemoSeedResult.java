package com.user.userapi.application.demo;

import com.user.userapi.domain.employee.EmployeeId;
import java.util.List;
import java.util.Objects;

/**
 * Resultado da carga do perfil {@code demo}: dados criados ({@link Seeded}) ou carga ignorada porque o banco não
 * estava vazio ({@link Skipped}, R004-09 CA-02, CA-03).
 */
public sealed interface DemoSeedResult {

    /**
     * Carga feita: funcionários criados, na ordem da configuração, e a funcional do {@code ADMIN} de demonstração.
     */
    record Seeded(List<SeededEmployee> employees, EmployeeId adminId) implements DemoSeedResult {

        public Seeded {
            employees = List.copyOf(employees);
            Objects.requireNonNull(adminId, "adminId");
        }
    }

    /** Banco com alguma conta ou algum funcionário: nada foi criado nem alterado. */
    record Skipped() implements DemoSeedResult {
    }
}
