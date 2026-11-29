package com.user.userapi.adapter.in.web.validation;

import com.user.userapi.domain.employee.Email;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;

/**
 * Delega para {@link Email#isAcceptable}, para que a regra do e-mail exista num só lugar (o domínio).
 *
 * <p>Instanciado pela fábrica de validadores de restrição do Spring, que injeta o domínio configurado. O valor
 * é lido com {@code @Value} porque adaptadores não podem depender de {@code infrastructure} (regra do ArchUnit).
 */
public class CorporateEmailValidator implements ConstraintValidator<CorporateEmail, String> {

    private final String emailDomain;

    public CorporateEmailValidator(@Value("${app.employee.email-domain}") String emailDomain) {
        this.emailDomain = Objects.requireNonNull(emailDomain, "emailDomain");
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null || value.isBlank()) {
            return true;
        }
        return Email.isAcceptable(value, emailDomain);
    }
}
