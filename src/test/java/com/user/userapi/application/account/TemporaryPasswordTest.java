package com.user.userapi.application.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** T06: a senha temporária cumpre o R002-18 e nunca aparece em mensagem nem em {@code toString} (R003-18 CA-03). */
class TemporaryPasswordTest {

    // R003-07 CA-02: valor fora da política é defeito do gerador; a exceção não repete o valor
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Curta12345", "abcdefghijk", "x"})
    void rejectsValueOutsidePasswordPolicyWithoutEchoingIt(String value) {
        assertThatThrownBy(() -> new TemporaryPassword(value))
            .isInstanceOf(IllegalStateException.class)
            .satisfies(e -> {
                if (value != null && !value.isEmpty()) {
                    assertThat(e.getMessage()).doesNotContain(value);
                }
            });

        String tooLong = "SenhaFicticiaLonga".repeat(4);
        assertThatThrownBy(() -> new TemporaryPassword(tooLong))
            .isInstanceOf(IllegalStateException.class)
            .satisfies(e -> assertThat(e.getMessage()).doesNotContain(tooLong));
    }

    // R003-18 CA-03: valor válido fica acessível só por value(); o toString é mascarado
    @Test
    void validValueIsKeptAndMasked() {
        TemporaryPassword password = new TemporaryPassword("SenhaFicticia2026abc");

        assertThat(password.value()).isEqualTo("SenhaFicticia2026abc");
        assertThat(password.toString()).doesNotContain("SenhaFicticia2026abc").contains("***");
    }
}
