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
 * The e-mail must belong exactly to the configured corporate domain ({@code app.employee.email-domain}).
 * Null or blank values are accepted here ({@code @NotBlank} reports them).
 */
@Documented
@Constraint(validatedBy = CorporateEmailValidator.class)
@Target({FIELD, PARAMETER})
@Retention(RUNTIME)
public @interface CorporateEmail {

    String message() default "O e-mail deve ser válido e pertencer ao domínio corporativo.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
