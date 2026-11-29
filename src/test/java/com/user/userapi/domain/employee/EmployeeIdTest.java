package com.user.userapi.domain.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class EmployeeIdTest {

    // R001-02: 9 dígitos, faixa 100000000-999999999, guardado como texto
    @ParameterizedTest
    @ValueSource(strings = {"100000000", "999999999", "123456789", "500000001"})
    void acceptsNineDigitsWithinRange(String raw) {
        EmployeeId id = EmployeeId.of(raw);

        assertThat(id.value()).isEqualTo(raw);
        assertThat(EmployeeId.isValid(raw)).isTrue();
    }

    // R001-02 (formato), R001-11 CA-03: zero à esquerda, 8/10 dígitos, letras, espaços e dígitos não ASCII são inválidos
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "099999999",   // abaixo da faixa (zero à esquerda)
        "012345678",
        "000000000",
        "12345678",    // 8 dígitos
        "1234567890",  // 10 dígitos
        "12345678a",   // letra
        "abcdefghi",
        " 123456789",  // espaços nas pontas não são removidos
        "123456789 ",
        "-12345678",
        "１２３４５６７８９" // dígitos de largura total
    })
    void rejectsInvalidFormat(String raw) {
        assertThat(EmployeeId.isValid(raw)).isFalse();
        assertThatThrownBy(() -> EmployeeId.of(raw))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("id"));
    }

    @Test
    void equalityIsByValue() {
        assertThat(EmployeeId.of("123456789")).isEqualTo(EmployeeId.of("123456789"));
        assertThat(EmployeeId.of("123456789")).isNotEqualTo(EmployeeId.of("123456788"));
    }

    // Design: InvalidEmployeeDataException estende a DomainException abstrata (uma RuntimeException)
    @Test
    void invalidEmployeeDataExceptionIsADomainException() {
        assertThatThrownBy(() -> EmployeeId.of("1"))
            .isInstanceOf(DomainException.class)
            .isInstanceOf(RuntimeException.class);
    }
}
