package com.user.userapi.domain.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class EmployeeUpdateTest {

    private static final Email EMAIL = Email.of("ana.nova@itau-unibanco.com.br", "itau-unibanco.com.br");

    // Design 003: a alteração precisa de ao menos um campo (defesa; o {} já é recusado na web)
    @Test
    void requiresAtLeastOneField() {
        assertThatThrownBy(() -> new EmployeeUpdate(null, null, null, null))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .isInstanceOf(DomainException.class);

        assertThat(new EmployeeUpdate("Ana Nova", null, null, null).name()).isEqualTo("Ana Nova");
        assertThat(new EmployeeUpdate(null, EMAIL, null, null).email()).isEqualTo(EMAIL);
        assertThat(new EmployeeUpdate(null, null, new Department("Arquitetura"), null).department())
            .isEqualTo(new Department("Arquitetura"));
        assertThat(new EmployeeUpdate(null, null, null, Role.COORD).role()).isEqualTo(Role.COORD);
    }
}
