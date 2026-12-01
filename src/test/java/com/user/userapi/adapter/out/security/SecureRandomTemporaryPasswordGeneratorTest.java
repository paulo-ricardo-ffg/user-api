package com.user.userapi.adapter.out.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.domain.account.PasswordPolicy;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** T12: gerador da senha temporária (R003-07 CA-02), sem Spring. */
class SecureRandomTemporaryPasswordGeneratorTest {

    private static final int SAMPLES = 500;

    // R003-07 CA-02: 20 caracteres alfanuméricos ASCII, todos distintos entre si e dentro do R002-18
    @Test
    void generatesTwentyAlphanumericDistinctValuesWithinPolicy() {
        SecureRandomTemporaryPasswordGenerator generator = new SecureRandomTemporaryPasswordGenerator();
        Set<String> values = new HashSet<>();
        Set<Character> seen = new HashSet<>();

        for (int i = 0; i < SAMPLES; i++) {
            TemporaryPassword password = generator.generate();
            String value = password.value();
            assertThat(value).hasSize(20).matches("[A-Za-z0-9]{20}");
            assertThat(PasswordPolicy.violationsOf(value)).isEmpty();
            values.add(value);
            value.chars().forEach(c -> seen.add((char) c));
        }

        assertThat(values).hasSize(SAMPLES);
        // Com 10 mil caracteres sorteados, o alfabeto inteiro (maiúsculas, minúsculas e dígitos) aparece.
        assertThat(seen).hasSize(62);
    }
}
