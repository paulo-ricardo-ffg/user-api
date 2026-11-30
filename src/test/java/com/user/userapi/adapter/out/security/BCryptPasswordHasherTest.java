package com.user.userapi.adapter.out.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.domain.account.PasswordHash;
import org.junit.jupiter.api.Test;

/**
 * T15 (R002-18 CA-05, R002-06 CA-03): hash BCrypt de custo 10 e verificação fictícia. Senhas fictícias.
 */
class BCryptPasswordHasherTest {

    private static final String PASSWORD = "senha-ficticia-123";

    private final BCryptPasswordHasher hasher = new BCryptPasswordHasher();

    // R002-18 CA-05: a coluna guarda um hash BCrypt (60 caracteres, custo 10), nunca o texto
    @Test
    void producesBcryptHashOfSixtyChars() {
        PasswordHash hash = hasher.hash(PASSWORD);

        assertThat(hash.value())
            .hasSize(60)
            .startsWith("$2")
            .contains("$10$")
            .doesNotContain(PASSWORD);
        assertThat(hasher.hash(PASSWORD).value()).as("sal aleatório").isNotEqualTo(hash.value());
    }

    @Test
    void matches() {
        PasswordHash hash = hasher.hash(PASSWORD);

        assertThat(hasher.matches(PASSWORD, hash)).isTrue();
        assertThat(hasher.matches("outra-senha-ficticia", hash)).isFalse();
        assertThat(hasher.matches(null, hash)).isFalse();
        // Acima de 72 bytes nunca confere, mesmo com o prefixo certo (o BCrypt truncaria)
        assertThat(hasher.matches(PASSWORD + "x".repeat(80), hash)).isFalse();
    }

    // R002-06 CA-03: a verificação fictícia roda o BCrypt de verdade e nunca dá certo
    @Test
    void dummyVerificationNeverMatches() {
        for (String input : new String[] {PASSWORD, "", "entrada-fora-do-limite-do-bcrypt", "á".repeat(40), null}) {
            assertThat(hasher.dummyMatches(input)).as("entrada fictícia").isFalse();
            hasher.verifyAgainstDummy(input);
        }
    }
}
