package com.user.userapi.domain.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class DepartmentTest {

    // R001-06 CA-01: o texto fica exatamente como veio
    @ParameterizedTest
    @ValueSource(strings = {"Arquitetura", "E-commerce", "Tecnologia", "Recursos Humanos"})
    void keepsNameExactly(String name) {
        assertThat(new Department(name).name()).isEqualTo(name);
    }

    // Design: sem normalização (a comparação exata com a tabela departments acontece na aplicação)
    @Test
    void doesNotNormalizeName() {
        assertThat(new Department(" Tecnologia ").name()).isEqualTo(" Tecnologia ");
        assertThat(new Department("tecnologia").name()).isEqualTo("tecnologia");
    }

    @Test
    void accepts50Characters() {
        String name = "d".repeat(50);

        assertThat(new Department(name).name()).isEqualTo(name);
    }

    // R001-06 CA-02 (ausente/vazio), design: até 50 caracteres
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void rejectsMissingOrBlank(String name) {
        assertThatThrownBy(() -> new Department(name))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("department"));
    }

    @Test
    void rejectsLongerThan50Characters() {
        assertThatThrownBy(() -> new Department("d".repeat(51)))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("department"));
    }

    @Test
    void equalityIsByName() {
        assertThat(new Department("Tecnologia")).isEqualTo(new Department("Tecnologia"));
        assertThat(new Department("Tecnologia")).isNotEqualTo(new Department("tecnologia"));
    }
}
