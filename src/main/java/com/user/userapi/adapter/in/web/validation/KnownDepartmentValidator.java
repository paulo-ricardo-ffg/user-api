package com.user.userapi.adapter.in.web.validation;

import com.user.userapi.application.employee.port.in.DepartmentQuery;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Objects;

/**
 * Asks the application whether the department exists, passing the value exactly as given.
 * Instantiated by Spring's constraint validator factory, which injects the {@link DepartmentQuery}.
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
        return departmentQuery.exists(value);
    }
}
