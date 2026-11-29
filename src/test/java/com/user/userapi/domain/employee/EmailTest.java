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

        assertThat(email.value()).isEqualTo("ana.souza@itau-unibanco.com.br");
        assertThat(Email.isAcceptable(" Ana.Souza@ITAU-UNIBANCO.COM.BR ", DOMAIN)).isTrue();
    }

    @Test
    void equalityIsByNormalizedValue() {
        assertThat(Email.of("ANA@itau-unibanco.com.br", DOMAIN)).isEqualTo(Email.of("ana@itau-unibanco.com.br", DOMAIN));
    }

    // R001-04 CA-03: only the exact domain is accepted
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

    // R001-04 CA-04: the allowed domain is configurable (and normalized as well)
    @Test
    void acceptsConfiguredDomain() {
        assertThat(Email.of("ana@example.com", "example.com").value()).isEqualTo("ana@example.com");
        assertThat(Email.of("Ana@Example.COM", "  EXAMPLE.com ").value()).isEqualTo("ana@example.com");
        assertRejected("ana@itau-unibanco.com.br", "example.com");
    }

    // Decision: maximum length 254 characters (local part 64 + "@" + 189-character domain = 254)
    @Test
    void acceptsExactly254Characters() {
        String domain = "b".repeat(63) + "." + "b".repeat(63) + "." + "c".repeat(57) + ".com";
        String raw = "a".repeat(64) + "@" + domain;
        assertThat(raw).hasSize(254);

        assertThat(Email.of(raw, domain).value()).isEqualTo(raw);
    }

    // Decision: maximum length 254 characters
    @Test
    void rejectsLongerThan254() {
        String domain = "b".repeat(63) + "." + "b".repeat(63) + "." + "c".repeat(58) + ".com";
        String raw = "a".repeat(64) + "@" + domain;
        assertThat(raw).hasSize(255);

        assertRejected(raw, domain);
    }

    // Design: local part 1-64 characters in [a-z0-9._%+-]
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

    // R001-04 CA-01: missing, blank or malformed e-mail
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "   ",
        "ana.itau-unibanco.com.br",        // no @
        "ana@x@itau-unibanco.com.br",      // two @
        "ana@@itau-unibanco.com.br",
        "@itau-unibanco.com.br",           // empty local part
        ".ana@itau-unibanco.com.br",       // dot at the start
        "ana.@itau-unibanco.com.br",       // dot at the end
        "an..a@itau-unibanco.com.br",      // consecutive dots
        "ana souza@itau-unibanco.com.br",  // inner space
        "ana#x@itau-unibanco.com.br",      // character outside the allowed set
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
