package com.user.userapi.domain.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class SessionIdTest {

    // R002-14 (claim sid): texto que não é um UUID canônico vira vazio, sem exceção
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "   ",
        "not-a-uuid",
        "1-1-1-1-1",
        "0f8fad5b-d9cb-469f-a165-70867728950",
        "0f8fad5b-d9cb-469f-a165-70867728950e0",
        "0f8fad5bd9cb469fa16570867728950e",
        " 0f8fad5b-d9cb-469f-a165-70867728950e",
        "0f8fad5b-d9cb-469f-a165-70867728950g",
        "{0f8fad5b-d9cb-469f-a165-70867728950e}"})
    void parseRejectsInvalidText(String text) {
        assertThat(SessionId.parse(text)).isEmpty();
    }

    // Design: UUID canônico é aceito, em minúsculas ou maiúsculas
    @Test
    void parseAcceptsCanonicalUuid() {
        UUID uuid = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");

        assertThat(SessionId.parse("0f8fad5b-d9cb-469f-a165-70867728950e")).contains(new SessionId(uuid));
        assertThat(SessionId.parse("0F8FAD5B-D9CB-469F-A165-70867728950E")).contains(new SessionId(uuid));
    }

    // Design: newRandom gera ids distintos que voltam iguais pelo parse do próprio texto
    @Test
    void newRandomIsDistinctAndRoundTrips() {
        SessionId first = SessionId.newRandom();
        SessionId second = SessionId.newRandom();

        assertThat(first).isNotEqualTo(second);
        assertThat(SessionId.parse(first.value().toString())).contains(first);
    }

    // Design: o valor é obrigatório
    @Test
    void rejectsNullValue() {
        assertThatThrownBy(() -> new SessionId(null)).isInstanceOf(InvalidAccountDataException.class);
    }
}
