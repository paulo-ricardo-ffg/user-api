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
 * O departamento deve ser exatamente igual a um item da lista permitida. Valores nulos ou em branco são aceitos
 * aqui (no corpo, quem os reporta é o {@code @NotBlank}; na query string, significam "sem filtro").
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
