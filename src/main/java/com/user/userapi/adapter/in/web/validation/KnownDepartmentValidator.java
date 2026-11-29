package com.user.userapi.adapter.in.web.validation;

import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.domain.employee.Department;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Objects;

/**
 * Pergunta à aplicação se o departamento existe, passando o valor exatamente como veio.
 * Instanciado pela fábrica de validadores de restrição do Spring, que injeta o {@link DepartmentQuery}.
 */
public class KnownDepartmentValidator implements ConstraintValidator<KnownDepartment, String> {

    private final DepartmentQuery departmentQuery;

    public KnownDepartmentValidator(DepartmentQuery departmentQuery) {
        this.departmentQuery = Objects.requireNonNull(departmentQuery, "departmentQuery");
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        // Acima do limite nenhum departamento pode existir: recusa sem consultar o banco (R001-06 CA-04).
        if (value.length() > Department.MAX_LENGTH) {
            return false;
        }
        // Caractere de controle ({@code \p{Cc}}) nunca está na lista; recusa sem consultar o banco, porque o
        // PostgreSQL não aceita NUL em texto e a consulta geraria 500 (R001-06 CA-02).
        if (value.chars().anyMatch(c -> Character.getType(c) == Character.CONTROL)) {
            return false;
        }
        return departmentQuery.exists(value);
    }
}
