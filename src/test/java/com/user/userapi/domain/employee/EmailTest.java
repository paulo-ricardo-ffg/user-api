package com.user.userapi.domain.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class EmailTest {

    private static final String DOMAIN = "itau-unibanco.com.br";

    private static void assertRejected(String raw, String allowedDomain) {
        assertThat(Email.isAcceptable(raw, allowedDomain)).isFalse();
        assertThatThrownBy(() -> Email.of(raw, allowedDomain))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("email"));
    }

    // R001-04 CA-02
    @Test
    void normalizesTrimAndLowercase() {
        Email email = Email.of(" Ana.Souza@ITAU-UNIBANCO.COM.BR ", DOMAIN);

        // FALHA PROPOSITAL (spec 005, T15): demonstra o CI barrando um teste quebrado. Não mesclar; será revertido.
        assertThat(email.value()).isEqualTo("Ana.Souza@itau-unibanco.com.br");
        assertThat(Email.isAcceptable(" Ana.Souza@ITAU-UNIBANCO.COM.BR ", DOMAIN)).isTrue();
    }

    @Test
    void equalityIsByNormalizedValue() {
        assertThat(Email.of("ANA@itau-unibanco.com.br", DOMAIN)).isEqualTo(Email.of("ana@itau-unibanco.com.br", DOMAIN));
    }

    // R001-04 CA-03: só o domínio exato é aceito
    @ParameterizedTest
    @ValueSource(strings = {
        "ana@rh.itau-unibanco.com.br",
        "ana@itau-unibanco.com.br.evil.com",
        "ana@itauunibanco.com.br",
        "ana@itau-unibanco.com",
        "ana@xitau-unibanco.com.br",
        "ana@gmail.com"
    })
    void rejectsSubdomainAndLookalikeDomains(String raw) {
        assertRejected(raw, DOMAIN);
    }

    // R001-04 CA-04: o domínio permitido é configurável (e também normalizado)
    @Test
    void acceptsConfiguredDomain() {
        assertThat(Email.of("ana@example.com", "example.com").value()).isEqualTo("ana@example.com");
        assertThat(Email.of("Ana@Example.COM", "  EXAMPLE.com ").value()).isEqualTo("ana@example.com");
        assertRejected("ana@itau-unibanco.com.br", "example.com");
    }

    // Decisão: tamanho máximo de 254 caracteres (parte local 64 + "@" + domínio de 189 caracteres = 254)
    @Test
    void acceptsExactly254Characters() {
        String domain = "b".repeat(63) + "." + "b".repeat(63) + "." + "c".repeat(57) + ".com";
        String raw = "a".repeat(64) + "@" + domain;
        assertThat(raw).hasSize(254);

        assertThat(Email.of(raw, domain).value()).isEqualTo(raw);
    }

    // Decisão: tamanho máximo de 254 caracteres
    @Test
    void rejectsLongerThan254() {
        String domain = "b".repeat(63) + "." + "b".repeat(63) + "." + "c".repeat(58) + ".com";
        String raw = "a".repeat(64) + "@" + domain;
        assertThat(raw).hasSize(255);

        assertRejected(raw, domain);
    }

    // Design: parte local com 1-64 caracteres em [a-z0-9._%+-]
    @ParameterizedTest
    @ValueSource(strings = {
        "a@itau-unibanco.com.br",
        "ana.souza+tag_1%x-y@itau-unibanco.com.br",
        "a1.b2@itau-unibanco.com.br"
    })
    void acceptsValidLocalParts(String raw) {
        assertThat(Email.of(raw, DOMAIN).value()).isEqualTo(raw);
    }

    @Test
    void acceptsLocalPartWith64Characters() {
        String raw = "a".repeat(64) + "@" + DOMAIN;

        assertThat(Email.of(raw, DOMAIN).value()).isEqualTo(raw);
    }

    // R001-04 CA-01: e-mail ausente, vazio ou malformado
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "   ",
        "ana.itau-unibanco.com.br",        // sem @
        "ana@x@itau-unibanco.com.br",      // dois @
        "ana@@itau-unibanco.com.br",
        "@itau-unibanco.com.br",           // parte local vazia
        ".ana@itau-unibanco.com.br",       // ponto no início
        "ana.@itau-unibanco.com.br",       // ponto no fim
        "an..a@itau-unibanco.com.br",      // pontos consecutivos
        "ana souza@itau-unibanco.com.br",  // espaço interno
        "ana#x@itau-unibanco.com.br",      // caractere fora do conjunto permitido
        "ana\"x@itau-unibanco.com.br",
        "ana@"
    })
    void rejectsInvalidFormat(String raw) {
        assertRejected(raw, DOMAIN);
    }

    @Test
    void rejectsLocalPartLongerThan64() {
        assertRejected("a".repeat(65) + "@" + DOMAIN, DOMAIN);
    }
}
