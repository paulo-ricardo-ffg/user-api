package com.user.userapi.adapter.in.web.validation;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * The department must match exactly one item of the allowed list. Null or blank values are accepted here
 * ({@code @NotBlank} reports them in the body; in the query string they mean "no filter").
 */
@Documented
@Constraint(validatedBy = KnownDepartmentValidator.class)
@Target({FIELD, PARAMETER})
@Retention(RUNTIME)
public @interface KnownDepartment {

    String message() default "Departamento não permitido. Use exatamente um dos departamentos cadastrados.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
