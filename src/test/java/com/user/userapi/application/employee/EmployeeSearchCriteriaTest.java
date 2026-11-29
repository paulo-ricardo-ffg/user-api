package com.user.userapi.application.employee;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class EmployeeSearchCriteriaTest {

    // R001-09 CA-01: status padrão é ACTIVE; texto vazio significa "sem filtro" (null)
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void defaultsToActiveAndIgnoresBlankText(String blank) {
        EmployeeSearchCriteria criteria = new EmployeeSearchCriteria(blank, blank, blank, null, null);

        assertThat(criteria.status()).isEqualTo(EmployeeStatus.ACTIVE);
        assertThat(criteria.name()).isNull();
        assertThat(criteria.email()).isNull();
        assertThat(criteria.department()).isNull();
        assertThat(criteria.role()).isNull();
    }

    // R001-09 CA-03..CA-06: valores preenchidos ficam como vieram (decisão: o texto não sofre strip)
    @Test
    void keepsFilledValuesUnchanged() {
        EmployeeSearchCriteria criteria =
            new EmployeeSearchCriteria(" sou ", "ANA", "Tecnologia", Role.COORD, EmployeeStatus.INACTIVE);

        assertThat(criteria.name()).isEqualTo(" sou ");
        assertThat(criteria.email()).isEqualTo("ANA");
        assertThat(criteria.department()).isEqualTo("Tecnologia");
        assertThat(criteria.role()).isEqualTo(Role.COORD);
        assertThat(criteria.status()).isEqualTo(EmployeeStatus.INACTIVE);
    }
}
