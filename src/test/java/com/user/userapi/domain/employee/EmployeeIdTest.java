package com.user.userapi.domain.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class EmployeeIdTest {

    // R001-02: 9 digits, range 100000000-999999999, kept as text
    @ParameterizedTest
    @ValueSource(strings = {"100000000", "999999999", "123456789", "500000001"})
    void acceptsNineDigitsWithinRange(String raw) {
        EmployeeId id = EmployeeId.of(raw);

        assertThat(id.value()).isEqualTo(raw);
        assertThat(EmployeeId.isValid(raw)).isTrue();
    }

    // R001-02 (format), R001-11 CA-03: leading zero, 8/10 digits, letters, spaces and non-ASCII digits are invalid
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "099999999",   // below range (leading zero)
        "012345678",
        "000000000",
        "12345678",    // 8 digits
        "1234567890",  // 10 digits
        "12345678a",   // letter
        "abcdefghi",
        " 123456789",  // surrounding spaces are not trimmed
        "123456789 ",
        "-12345678",
        "１２３４５６７８９" // full-width digits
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

    // Design: InvalidEmployeeDataException extends the abstract DomainException (a RuntimeException)
    @Test
    void invalidEmployeeDataExceptionIsADomainException() {
        assertThatThrownBy(() -> EmployeeId.of("1"))
            .isInstanceOf(DomainException.class)
            .isInstanceOf(RuntimeException.class);
    }
}
