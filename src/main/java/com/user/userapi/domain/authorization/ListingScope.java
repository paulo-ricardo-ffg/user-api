package com.user.userapi.domain.authorization;

import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;
import java.util.Set;

/**
 * Alcance de registros de um ator, como dado puro (ADR 0003). Significado:
 * {@code id = self OU (role ∈ roles E (department nulo OU department = d))}.
 * <p>
 * {@link #includes(Employee)} implementa o predicado em memória; o adaptador de persistência traduz a mesma regra
 * para SQL, aplicada antes da paginação (R003-04). A situação (ativo/inativo) não faz parte do alcance.
 *
 * @param self       funcional do próprio ator, ou {@code null}
 * @param roles      cargos alcançados (cópia imutável; pode ser vazio)
 * @param department departamento a que os cargos se limitam, ou {@code null} para qualquer um
 */
public record ListingScope(EmployeeId self, Set<Role> roles, Department department) {

    public ListingScope {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }

    /** Alcance que não inclui ninguém. */
    public static ListingScope none() {
        return new ListingScope(null, Set.of(), null);
    }

    public boolean includes(Employee employee) {
        if (self != null && self.equals(employee.id())) {
            return true;
        }
        return roles.contains(employee.role()) && (department == null || department.equals(employee.department()));
    }

    /** Sem {@code self} e sem cargos: nenhum registro pode ser incluído. */
    public boolean isEmpty() {
        return self == null && roles.isEmpty();
    }
}
