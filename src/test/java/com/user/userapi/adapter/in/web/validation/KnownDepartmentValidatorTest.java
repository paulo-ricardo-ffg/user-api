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
 * T16: {@code @KnownDepartment} pergunta à porta da aplicação se o nome está na lista.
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

    // Design: null ou vazio é válido aqui (o @NotBlank informa; no GET significa "sem filtro")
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

    // R001-06 CA-04: mais de 50 caracteres é inválido sem consultar o banco
    @ParameterizedTest
    @ValueSource(ints = {51, 100, 1000})
    void moreThanFiftyCharactersIsInvalidWithoutQuerying(int length) {
        assertThat(validator.isValid("T".repeat(length), context)).isFalse();
        verifyNoInteractions(departmentQuery);
    }

    // R001-06 CA-04: exatamente 50 caracteres ainda é consultado na porta (o limite é inclusivo)
    @Test
    void fiftyCharactersIsStillAskedToThePort() {
        String fifty = "T".repeat(50);
        when(departmentQuery.exists(fifty)).thenReturn(false);

        assertThat(validator.isValid(fifty, context)).isFalse();
        verify(departmentQuery).exists(fifty);
    }

    // R001-06 CA-02 (revisão de segurança de 29/11/2026): caractere de controle nunca está na lista;
    // é recusado sem consultar a porta, porque o PostgreSQL não aceita NUL em texto (geraria 500)
    @ParameterizedTest
    @ValueSource(strings = {"Tecnologia\u0000", "\u0000", "Tecno\nlogia", "Tecnologia\t"})
    void controlCharacterIsInvalidWithoutQuerying(String value) {
        assertThat(validator.isValid(value, context)).isFalse();
        verifyNoInteractions(departmentQuery);
    }

    // R001-06 CA-02: o valor é passado exatamente como veio (sem trim, sem mudar maiúsculas/minúsculas)
    @ParameterizedTest
    @ValueSource(strings = {"tecnologia", "Ecommerce", " Tecnologia", "Financeiro"})
    void unknownOrMisspelledDepartmentIsInvalid(String value) {
        when(departmentQuery.exists(value)).thenReturn(false);

        assertThat(validator.isValid(value, context)).isFalse();
        verify(departmentQuery).exists(value);
    }
}
