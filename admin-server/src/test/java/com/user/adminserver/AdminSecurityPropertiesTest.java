package com.user.adminserver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Regras da credencial do painel (spec 006, T11; R006-07 CA-05; Dúvida D3 = A). Valores fictícios.
 */
class AdminSecurityPropertiesTest {

    private static final String USERNAME = "painel-ficticio";
    private static final String PASSWORD = "Painel-Ficticio-2026!";

    @Test
    void bothRequired() {
        assertThatIllegalStateException().isThrownBy(() -> new AdminSecurityProperties(null, null).credentials())
            .withMessage(AdminSecurityProperties.MISSING_BOTH_MESSAGE)
            .withMessageContaining("ADMIN_SERVER_USERNAME")
            .withMessageContaining("ADMIN_SERVER_PASSWORD");
        assertThatIllegalStateException().isThrownBy(() -> new AdminSecurityProperties(" ", "").credentials())
            .withMessage(AdminSecurityProperties.MISSING_BOTH_MESSAGE);
        assertThatIllegalStateException().isThrownBy(() -> new AdminSecurityProperties(USERNAME, null).credentials())
            .withMessage(AdminSecurityProperties.MISSING_PASSWORD_MESSAGE)
            .withMessageStartingWith("ADMIN_SERVER_PASSWORD ");
        assertThatIllegalStateException().isThrownBy(() -> new AdminSecurityProperties(USERNAME, "  ").credentials())
            .withMessage(AdminSecurityProperties.MISSING_PASSWORD_MESSAGE);
        assertThatIllegalStateException().isThrownBy(() -> new AdminSecurityProperties(null, PASSWORD).credentials())
            .withMessage(AdminSecurityProperties.MISSING_USERNAME_MESSAGE)
            .withMessageStartingWith("ADMIN_SERVER_USERNAME ");
        assertThatIllegalStateException().isThrownBy(() -> new AdminSecurityProperties("", PASSWORD).credentials())
            .withMessage(AdminSecurityProperties.MISSING_USERNAME_MESSAGE);
    }

    @Test
    void validCredentialsAreReturned() {
        AdminSecurityProperties.Credentials credentials = new AdminSecurityProperties(USERNAME, PASSWORD).credentials();

        assertThat(credentials.username()).isEqualTo(USERNAME);
        assertThat(credentials.password()).isEqualTo(PASSWORD);
    }

    @Test
    void shortPasswordFails() {
        assertThatIllegalStateException()
            .isThrownBy(() -> new AdminSecurityProperties(USERNAME, "Curta-11chr").credentials())
            .withMessage(AdminSecurityProperties.SHORT_PASSWORD_MESSAGE)
            .withMessageContaining("ADMIN_SERVER_PASSWORD");
        // Exatamente 12 caracteres é aceito.
        assertThat(new AdminSecurityProperties(USERNAME, "Exata-12char").credentials()).isNotNull();
    }

    @Test
    void passwordLongerThan72BytesFails() {
        String seventyTwoBytes = "a".repeat(72);
        assertThat(new AdminSecurityProperties(USERNAME, seventyTwoBytes).credentials()).isNotNull();

        assertThatIllegalStateException()
            .isThrownBy(() -> new AdminSecurityProperties(USERNAME, "a".repeat(73)).credentials())
            .withMessage(AdminSecurityProperties.LONG_PASSWORD_MESSAGE);
        // 37 caracteres "ç" = 74 bytes em UTF-8: o limite é em bytes, não em caracteres.
        assertThatIllegalStateException()
            .isThrownBy(() -> new AdminSecurityProperties(USERNAME, "ç".repeat(37)).credentials())
            .withMessage(AdminSecurityProperties.LONG_PASSWORD_MESSAGE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"painel:ficticio", "painel\tficticio", "painel\nficticio", "painel\u0000ficticio"})
    void usernameWithColonOrControlCharacterFails(String username) {
        assertThatIllegalStateException()
            .isThrownBy(() -> new AdminSecurityProperties(username, PASSWORD).credentials())
            .withMessage(AdminSecurityProperties.INVALID_USERNAME_MESSAGE);
    }

    @Test
    void messagesNeverContainValues() {
        String username = "usuario-secreto-ficticio";
        String shortPassword = "segredo-01";
        String longPassword = "segredo-longo-".repeat(6);
        List<AdminSecurityProperties> invalid = List.of(
            new AdminSecurityProperties(username, null),
            new AdminSecurityProperties(null, shortPassword),
            new AdminSecurityProperties(username, shortPassword),
            new AdminSecurityProperties(username, longPassword),
            new AdminSecurityProperties(username + ":x", PASSWORD));

        for (AdminSecurityProperties properties : invalid) {
            Throwable thrown = catchThrowable(properties::credentials);
            assertThat(thrown).isInstanceOf(IllegalStateException.class);
            assertThat(thrown.getMessage())
                .doesNotContain(username)
                .doesNotContain(shortPassword)
                .doesNotContain(longPassword)
                .doesNotContain(PASSWORD);
        }
    }

    @Test
    void toStringMasksPassword() {
        AdminSecurityProperties properties = new AdminSecurityProperties(USERNAME, PASSWORD);

        assertThat(properties.toString())
            .isEqualTo("AdminSecurityProperties[username=" + USERNAME + ", password=***]")
            .doesNotContain(PASSWORD);
        assertThat(properties.credentials().toString())
            .isEqualTo("Credentials[username=" + USERNAME + ", password=***]")
            .doesNotContain(PASSWORD);
    }
}
