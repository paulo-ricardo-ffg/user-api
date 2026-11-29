package com.user.userapi.adapter.in.web.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.user.userapi.domain.employee.Email;
import jakarta.validation.ConstraintValidatorContext;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * T16: {@code @CorporateEmail} accepts exactly what the domain accepts for the configured domain.
 */
class CorporateEmailValidatorTest {

    private static final String DOMAIN = "itau-unibanco.com.br";

    private final ConstraintValidatorContext context = mock(ConstraintValidatorContext.class);
    private final CorporateEmailValidator validator = new CorporateEmailValidator(DOMAIN);

    // Design: null or blank is valid here; @NotBlank reports it (avoids a duplicated error)
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void nullOrBlankIsValid(String value) {
        assertThat(validator.isValid(value, context)).isTrue();
    }

    // R001-04 CA-02: accepted after normalization (spaces at the ends, upper case)
    @ParameterizedTest
    @ValueSource(strings = {
        "ana.souza@itau-unibanco.com.br",
        " Ana.Souza@ITAU-UNIBANCO.COM.BR ",
        "ana_souza+rh@itau-unibanco.com.br"})
    void acceptsCorporateEmail(String value) {
        assertThat(validator.isValid(value, context)).isTrue();
    }

    // R001-04 CA-01, CA-03: invalid format, subdomain and lookalike domains are rejected
    @ParameterizedTest
    @ValueSource(strings = {
        "ana",
        "ana@",
        "@itau-unibanco.com.br",
        "ana@@itau-unibanco.com.br",
        ".ana@itau-unibanco.com.br",
        "ana..souza@itau-unibanco.com.br",
        "ana@rh.itau-unibanco.com.br",
        "ana@itau-unibanco.com.br.evil.com",
        "ana@itauunibanco.com.br",
        "ana@gmail.com"})
    void rejectsInvalidSubdomainAndLookalike(String value) {
        assertThat(validator.isValid(value, context)).isFalse();
    }

    // Design: the rule lives in one place; the validator answers exactly like Email.isAcceptable
    @ParameterizedTest
    @ValueSource(strings = {
        "ana@itau-unibanco.com.br",
        "ANA@ITAU-UNIBANCO.COM.BR",
        "ana@rh.itau-unibanco.com.br",
        "ana@itauunibanco.com.br",
        "ana souza@itau-unibanco.com.br",
        "ana@example.com"})
    void delegatesToDomainRule(String value) {
        assertThat(validator.isValid(value, context)).isEqualTo(Email.isAcceptable(value, DOMAIN));
    }

    // R001-04 CA-04: the configured domain is honoured
    @ParameterizedTest
    @ValueSource(strings = {"ana@example.com", "ANA@EXAMPLE.COM"})
    void acceptsConfiguredDomain(String value) {
        CorporateEmailValidator otherDomain = new CorporateEmailValidator("example.com");

        assertThat(otherDomain.isValid(value, context)).isTrue();
        assertThat(otherDomain.isValid("ana@itau-unibanco.com.br", context)).isFalse();
    }
}
