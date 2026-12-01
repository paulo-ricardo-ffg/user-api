package com.user.userapi.adapter.in.web.validation;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.ElementType.RECORD_COMPONENT;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * A senha deve atender às regras de formação do R002-18 ({@code PasswordPolicy} do domínio). Cada regra violada
 * vira uma mensagem própria no campo. Nulo é aceito aqui (quem o reporta é o {@code @NotNull}).
 *
 * <p>Usada só na nova senha da troca: o login não valida o formato da senha (R002-06 CA-04).
 */
@Documented
@Constraint(validatedBy = ValidPasswordValidator.class)
@Target({FIELD, PARAMETER, RECORD_COMPONENT})
@Retention(RUNTIME)
public @interface ValidPassword {

    /** Mensagem de reserva; na prática o validador usa a mensagem de cada regra violada. */
    String message() default "A senha não atende às regras de formação.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
