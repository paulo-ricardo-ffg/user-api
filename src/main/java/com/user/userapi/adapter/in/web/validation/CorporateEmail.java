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
 * O e-mail deve pertencer exatamente ao domínio corporativo configurado ({@code app.employee.email-domain}).
 * Valores nulos ou em branco são aceitos aqui (quem os reporta é o {@code @NotBlank}).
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
