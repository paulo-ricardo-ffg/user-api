package com.user.userapi.adapter.out.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * T15 (R002-09 CA-01): refresh token opaco e aleatório.
 */
class SecureRandomRefreshTokenGeneratorTest {

    @Test
    void generates43CharBase64UrlDistinctValues() {
        SecureRandomRefreshTokenGenerator generator = new SecureRandomRefreshTokenGenerator();
        Set<String> values = new HashSet<>();

        for (int i = 0; i < 1000; i++) {
            String token = generator.generate();
            assertThat(token).hasSize(43).matches("[A-Za-z0-9_-]{43}");
            // Não é JWT (sem pontos) nem tem preenchimento
            assertThat(token).doesNotContain(".").doesNotContain("=");
            values.add(token);
        }

        assertThat(values).hasSize(1000);
    }
}
