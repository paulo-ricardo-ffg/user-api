package com.user.userapi.adapter.in.web.validation;

import com.user.userapi.domain.employee.Email;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;

/**
 * Delegates to {@link Email#isAcceptable}, so the e-mail rule exists in a single place (the domain).
 *
 * <p>Instantiated by Spring's constraint validator factory, which injects the configured domain. The value
 * is read with {@code @Value} because adapters must not depend on {@code infrastructure} (ArchUnit rule).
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
