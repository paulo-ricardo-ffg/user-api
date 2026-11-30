package com.user.userapi.domain.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class RefreshTokenHashTest {

    /** Valor fictício no formato de um refresh token (43 caracteres base64url); gerado só para o teste. */
    private static final String FAKE_TOKEN = "q3YpZ0ficticioParaTesteSemValorReal-_abcdef";

    // R002-09 CA-02: SHA-256 conferido com vetores conhecidos (FIPS 180-2 para "abc" e entrada vazia)
    @Test
    void matchesKnownSha256Vector() {
        assertThat(RefreshTokenHash.of("abc").value())
            .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assertThat(RefreshTokenHash.of("").value())
            .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        assertThat(RefreshTokenHash.of(FAKE_TOKEN)).isEqualTo(RefreshTokenHash.of(FAKE_TOKEN));
        assertThat(RefreshTokenHash.of(FAKE_TOKEN)).isNotEqualTo(RefreshTokenHash.of(FAKE_TOKEN + "x"));
    }

    // Design: o hash é guardado como 64 caracteres hexadecimais minúsculos e nunca contém o token
    @Test
    void isSixtyFourLowercaseHex() {
        String value = RefreshTokenHash.of(FAKE_TOKEN).value();

        assertThat(value).hasSize(64).matches("[0-9a-f]{64}").doesNotContain(FAKE_TOKEN);
    }

    // Design: o construtor só aceita 64 hexadecimais minúsculos
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD",
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015a",
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad0",
        "za7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"})
    void rejectsInvalidHexText(String value) {
        assertThatThrownBy(() -> new RefreshTokenHash(value)).isInstanceOf(InvalidAccountDataException.class);
    }

    // Design: token nulo não pode ser convertido
    @Test
    void ofRejectsNullToken() {
        assertThatThrownBy(() -> RefreshTokenHash.of(null)).isInstanceOf(InvalidAccountDataException.class);
    }

    // R002-24 CA-03: o hash do refresh token não aparece no toString (nem no da entrada)
    @Test
    void toStringIsMasked() {
        RefreshTokenHash hash = RefreshTokenHash.of(FAKE_TOKEN);
        RefreshTokenEntry entry = new RefreshTokenEntry(hash, SessionId.newRandom(),
            Instant.parse("2026-11-30T10:00:00Z"), null);

        assertThat(hash.toString()).isEqualTo("RefreshTokenHash[***]");
        assertThat(entry.toString()).doesNotContain(hash.value()).doesNotContain(FAKE_TOKEN);
    }

    // Design: entrada de refresh token sabe se já foi usada e exige os campos obrigatórios
    @Test
    void entryKnowsWhetherItWasUsed() {
        RefreshTokenHash hash = RefreshTokenHash.of(FAKE_TOKEN);
        SessionId sessionId = SessionId.newRandom();
        Instant issuedAt = Instant.parse("2026-11-30T10:00:00Z");

        assertThat(new RefreshTokenEntry(hash, sessionId, issuedAt, null).isUsed()).isFalse();
        assertThat(new RefreshTokenEntry(hash, sessionId, issuedAt, issuedAt.plusSeconds(600)).isUsed()).isTrue();
        assertThatThrownBy(() -> new RefreshTokenEntry(null, sessionId, issuedAt, null))
            .isInstanceOf(InvalidAccountDataException.class);
        assertThatThrownBy(() -> new RefreshTokenEntry(hash, null, issuedAt, null))
            .isInstanceOf(InvalidAccountDataException.class);
        assertThatThrownBy(() -> new RefreshTokenEntry(hash, sessionId, null, null))
            .isInstanceOf(InvalidAccountDataException.class);
    }
}
