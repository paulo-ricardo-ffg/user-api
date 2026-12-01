package com.user.userapi.application.employee;

import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.domain.employee.Employee;
import java.util.Objects;

/**
 * Resultado do cadastro, da reativação e da redefinição de senha (R003-07, R003-12, R003-13): o registro e a senha
 * temporária, que o adaptador web mostra uma única vez. O {@code toString()} mascara a senha (R003-18 CA-03).
 */
public record EmployeeWithTemporaryPassword(Employee employee, TemporaryPassword temporaryPassword) {

    public EmployeeWithTemporaryPassword {
        Objects.requireNonNull(employee, "employee");
        Objects.requireNonNull(temporaryPassword, "temporaryPassword");
    }

    @Override
    public String toString() {
        return "EmployeeWithTemporaryPassword[employee=" + employee + ", temporaryPassword=***]";
    }
}
