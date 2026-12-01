package com.user.userapi.domain.audit;

import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;

/**
 * Foto imutável dos valores auditáveis de um funcionário. Necessária porque o {@link Employee} é mutável: o serviço
 * tira a foto "antes" depois da política e antes dos métodos com intenção, e a foto "depois" a partir do registro
 * gravado.
 */
public record EmployeeSnapshot(EmployeeId id, String name, String email, String department, Role role,
                               EmployeeStatus status) {

    public EmployeeSnapshot {
        if (id == null || name == null || email == null || department == null || role == null || status == null) {
            throw new InvalidAuditRecordException("snapshot", "A foto do funcionário exige todos os valores.");
        }
    }

    public static EmployeeSnapshot of(Employee employee) {
        if (employee == null) {
            throw new InvalidAuditRecordException("snapshot", "O funcionário é obrigatório.");
        }
        return new EmployeeSnapshot(employee.id(), employee.name(), employee.email().value(),
            employee.department().name(), employee.role(), employee.status());
    }

    /** Evita levar nome e e-mail a log por acidente. */
    @Override
    public String toString() {
        return "EmployeeSnapshot[id=" + id.value() + ", role=" + role + ", status=" + status + "]";
    }
}
