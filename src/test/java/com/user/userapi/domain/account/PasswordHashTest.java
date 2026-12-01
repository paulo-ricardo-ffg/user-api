package com.user.userapi.domain.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordHashTest {

    /** Texto fictício no formato de um hash BCrypt; não corresponde a nenhuma senha real. */
    private static final String FAKE_HASH = "$2a$10$" + "x".repeat(53);

    // R002-24 CA-03: o toString nunca mostra o hash
    @Test
    void toStringIsMasked() {
        PasswordHash hash = new PasswordHash(FAKE_HASH);

        assertThat(hash.toString()).isEqualTo("PasswordHash[***]").doesNotContain(FAKE_HASH).doesNotContain("$2a$");
        assertThat(hash.value()).isEqualTo(FAKE_HASH);
    }

    // Design: o texto do hash é obrigatório e não vazio
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void rejectsNullOrBlank(String value) {
        assertThatThrownBy(() -> new PasswordHash(value)).isInstanceOf(InvalidAccountDataException.class);
    }
}
