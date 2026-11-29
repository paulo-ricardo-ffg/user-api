package com.user.userapi.adapter.in.web.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.employee.port.in.DepartmentQuery;
import jakarta.validation.ConstraintValidatorContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * T16: {@code @KnownDepartment} asks the application port whether the name is in the list.
 */
@ExtendWith(MockitoExtension.class)
class KnownDepartmentValidatorTest {

    @Mock
    private DepartmentQuery departmentQuery;

    private final ConstraintValidatorContext context = mock(ConstraintValidatorContext.class);

    private KnownDepartmentValidator validator;

    @BeforeEach
    void setUp() {
        validator = new KnownDepartmentValidator(departmentQuery);
    }

    // Design: null or blank is valid here (@NotBlank reports it; in GET it means "no filter")
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void nullOrBlankIsValidWithoutQuerying(String value) {
        assertThat(validator.isValid(value, context)).isTrue();
        verifyNoInteractions(departmentQuery);
    }

    // R001-06 CA-01
    @Test
    void knownDepartmentIsValid() {
        when(departmentQuery.exists("Recursos Humanos")).thenReturn(true);

        assertThat(validator.isValid("Recursos Humanos", context)).isTrue();
    }

    // R001-06 CA-04: more than 50 characters is invalid without querying the database
    @ParameterizedTest
    @ValueSource(ints = {51, 100, 1000})
    void moreThanFiftyCharactersIsInvalidWithoutQuerying(int length) {
        assertThat(validator.isValid("T".repeat(length), context)).isFalse();
        verifyNoInteractions(departmentQuery);
    }

    // R001-06 CA-04: exactly 50 characters is still asked to the port (the limit is inclusive)
    @Test
    void fiftyCharactersIsStillAskedToThePort() {
        String fifty = "T".repeat(50);
        when(departmentQuery.exists(fifty)).thenReturn(false);

        assertThat(validator.isValid(fifty, context)).isFalse();
        verify(departmentQuery).exists(fifty);
    }

    // R001-06 CA-02: the value is passed exactly as given (no trim, no case change)
    @ParameterizedTest
    @ValueSource(strings = {"tecnologia", "Ecommerce", " Tecnologia", "Financeiro"})
    void unknownOrMisspelledDepartmentIsInvalid(String value) {
        when(departmentQuery.exists(value)).thenReturn(false);

        assertThat(validator.isValid(value, context)).isFalse();
        verify(departmentQuery).exists(value);
    }
}
