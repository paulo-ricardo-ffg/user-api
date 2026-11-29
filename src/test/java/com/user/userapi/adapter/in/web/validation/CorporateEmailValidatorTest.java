package com.user.userapi.adapter.in.web.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.user.userapi.domain.employee.Email;
import jakarta.validation.ConstraintValidatorContext;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * T16: {@code @CorporateEmail} aceita exatamente o que o domínio aceita para o domínio configurado.
 */
class CorporateEmailValidatorTest {

    private static final String DOMAIN = "itau-unibanco.com.br";

    private final ConstraintValidatorContext context = mock(ConstraintValidatorContext.class);
    private final CorporateEmailValidator validator = new CorporateEmailValidator(DOMAIN);

    // Design: null ou vazio é válido aqui; o @NotBlank informa (evita erro duplicado)
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void nullOrBlankIsValid(String value) {
        assertThat(validator.isValid(value, context)).isTrue();
    }

    // R001-04 CA-02: aceito após a normalização (espaços nas pontas, maiúsculas)
    @ParameterizedTest
    @ValueSource(strings = {
        "ana.souza@itau-unibanco.com.br",
        " Ana.Souza@ITAU-UNIBANCO.COM.BR ",
        "ana_souza+rh@itau-unibanco.com.br"})
    void acceptsCorporateEmail(String value) {
        assertThat(validator.isValid(value, context)).isTrue();
    }

    // R001-04 CA-01, CA-03: formato inválido, subdomínio e domínios parecidos são rejeitados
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

    // Design: a regra fica num só lugar; o validador responde exatamente como Email.isAcceptable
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

    // R001-04 CA-04: o domínio configurado é respeitado
    @ParameterizedTest
    @ValueSource(strings = {"ana@example.com", "ANA@EXAMPLE.COM"})
    void acceptsConfiguredDomain(String value) {
        CorporateEmailValidator otherDomain = new CorporateEmailValidator("example.com");

        assertThat(otherDomain.isValid(value, context)).isTrue();
        assertThat(otherDomain.isValid("ana@itau-unibanco.com.br", context)).isFalse();
    }
}
