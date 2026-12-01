package com.user.userapi.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * Regras da credencial técnica do Actuator (spec 006, R006-05 CA-02 a CA-04; design, "Propriedades e validação da
 * credencial técnica"). As mensagens esperadas vêm da tabela do design, não do código. Valores fictícios.
 */
class ActuatorSecurityPropertiesTest {

    private static final String USERNAME_VARIABLE = "APP_SECURITY_ACTUATOR_USERNAME";
    private static final String PASSWORD_VARIABLE = "APP_SECURITY_ACTUATOR_PASSWORD";
    private static final String USERNAME = "tecnico-ficticio";
    private static final String PASSWORD = "Senha-Tecnica-Ficticia-1";

    // CA-02 / Dúvida 4 = A: nenhuma das duas definida → sem credencial (a aplicação sobe)
    @Test
    void absentCredentialsMeanNoUser() {
        assertThat(new ActuatorSecurityProperties(null, null).credentials()).isEmpty();
    }

    @Test
    void blankValuesCountAsAbsent() {
        assertThat(new ActuatorSecurityProperties("", "").credentials()).isEmpty();
        assertThat(new ActuatorSecurityProperties("   ", "\t").credentials()).isEmpty();
        assertThat(new ActuatorSecurityProperties(null, "  ").credentials()).isEmpty();

        // Só a senha em branco conta como ausente: com usuário definido, a falha cita a senha
        assertThatThrownBy(() -> new ActuatorSecurityProperties(USERNAME, "  ").credentials())
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(PASSWORD_VARIABLE + " não está definida, mas " + USERNAME_VARIABLE
                + " está. Defina as duas ou nenhuma.");
    }

    @Test
    void onlyUsernameFailsNamingPasswordVariable() {
        assertThatThrownBy(() -> new ActuatorSecurityProperties(USERNAME, null).credentials())
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(PASSWORD_VARIABLE + " não está definida, mas " + USERNAME_VARIABLE
                + " está. Defina as duas ou nenhuma.");
    }

    @Test
    void onlyPasswordFailsNamingUsernameVariable() {
        assertThatThrownBy(() -> new ActuatorSecurityProperties(null, PASSWORD).credentials())
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(USERNAME_VARIABLE + " não está definida, mas " + PASSWORD_VARIABLE
                + " está. Defina as duas ou nenhuma.");
        assertThatThrownBy(() -> new ActuatorSecurityProperties("", PASSWORD).credentials())
            .isInstanceOf(IllegalStateException.class)
            .hasMessageStartingWith(USERNAME_VARIABLE + " não está definida");
    }

    // CA-03: senha curta → falha; 12 caracteres (inclusive não ASCII) é o mínimo aceito
    @Test
    void passwordShorterThan12Fails() {
        assertThatThrownBy(() -> new ActuatorSecurityProperties(USERNAME, "Curta-Fict1").credentials())
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(PASSWORD_VARIABLE + " deve ter no mínimo 12 caracteres.");

        assertThat(new ActuatorSecurityProperties(USERNAME, "Exata-Fict12").credentials()).isPresent();
        // 12 caracteres e mais de 12 bytes em UTF-8
        assertThat(new ActuatorSecurityProperties(USERNAME, "çççççççççççç").credentials()).isPresent();
    }

    // Design (Dúvida D3, decisão do design para a credencial técnica): acima de 72 bytes em UTF-8 → falha
    @Test
    void passwordLongerThan72BytesFails() {
        String exactly72 = "x".repeat(72);
        assertThat(new ActuatorSecurityProperties(USERNAME, exactly72).credentials()).isPresent();

        assertThatThrownBy(() -> new ActuatorSecurityProperties(USERNAME, "x".repeat(73)).credentials())
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(PASSWORD_VARIABLE + " deve ter no máximo 72 bytes (limite do BCrypt).");

        // 40 caracteres e 80 bytes: o limite é em bytes, não em caracteres
        String multibyte = "ç".repeat(40);
        assertThat(multibyte.getBytes(StandardCharsets.UTF_8)).hasSize(80);
        assertThatThrownBy(() -> new ActuatorSecurityProperties(USERNAME, multibyte).credentials())
            .isInstanceOf(IllegalStateException.class)
            .hasMessage(PASSWORD_VARIABLE + " deve ter no máximo 72 bytes (limite do BCrypt).");
    }

    @Test
    void usernameWithColonOrControlCharacterFails() {
        for (String username : new String[] {"tecnico:ficticio", ":", "tecnico\nficticio", "tecnico\u0000",
            "\u007ftecnico"}) {
            assertThatThrownBy(() -> new ActuatorSecurityProperties(username, PASSWORD).credentials())
                .as("usuário inválido (valor omitido)")
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(USERNAME_VARIABLE + " não pode conter ':' nem caracteres de controle.");
        }
        assertThat(new ActuatorSecurityProperties("tecnico.ficticio-01", PASSWORD).credentials())
            .hasValueSatisfying(credentials -> {
                assertThat(credentials.username()).isEqualTo("tecnico.ficticio-01");
                assertThat(credentials.password()).isEqualTo(PASSWORD);
            });
    }

    // CA-04: nenhuma mensagem de falha traz o valor do usuário ou da senha
    @Test
    void messagesNeverContainValues() {
        String shortPassword = "Curta-Fic01";
        String longPassword = "Longa-Ficticia-" + "z".repeat(70);
        String badUsername = "usuario-ficticio:invalido";
        ActuatorSecurityProperties[] invalid = {
            new ActuatorSecurityProperties(USERNAME, null),
            new ActuatorSecurityProperties(null, PASSWORD),
            new ActuatorSecurityProperties(USERNAME, shortPassword),
            new ActuatorSecurityProperties(USERNAME, longPassword),
            new ActuatorSecurityProperties(badUsername, PASSWORD),
        };
        for (ActuatorSecurityProperties properties : invalid) {
            Throwable failure = catchThrowable(properties::credentials);
            assertThat(failure).isInstanceOf(IllegalStateException.class);
            String message = failure.getMessage();
            assertThat(message).contains("APP_SECURITY_ACTUATOR_");
            assertThat(message.contains(USERNAME)).as("usuário na mensagem (valor omitido)").isFalse();
            assertThat(message.contains(PASSWORD)).as("senha na mensagem (valor omitido)").isFalse();
            assertThat(message.contains(shortPassword)).as("senha curta na mensagem (valor omitido)").isFalse();
            assertThat(message.contains(longPassword)).as("senha longa na mensagem (valor omitido)").isFalse();
            assertThat(message.contains(badUsername)).as("usuário inválido na mensagem (valor omitido)").isFalse();
        }
    }

    @Test
    void toStringMasksPassword() {
        ActuatorSecurityProperties properties = new ActuatorSecurityProperties(USERNAME, PASSWORD);

        assertThat(properties.toString()).doesNotContain(PASSWORD).contains("password=***").contains(USERNAME);
        assertThat(properties.credentials()).hasValueSatisfying(credentials ->
            assertThat(credentials.toString()).doesNotContain(PASSWORD).contains("password=***"));
    }
}
