package com.user.userapi.domain.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RoleTest {

    // R001-07: só TEAM_MEMBER, COORD e MANAGER; ADMIN não é um role
    @Test
    void hasOnlyTeamMemberCoordAndManager() {
        assertThat(Role.values()).extracting(Enum::name).containsExactly("TEAM_MEMBER", "COORD", "MANAGER");
    }

    // R001-07 CA-02
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "team_member", "Coord", "DIRECTOR"})
    void rejectsUnknownNames(String name) {
        assertThatThrownBy(() -> Role.valueOf(name)).isInstanceOf(IllegalArgumentException.class);
    }

    // Design: EmployeeStatus tem exatamente ACTIVE e INACTIVE
    @Test
    void employeeStatusHasOnlyActiveAndInactive() {
        assertThat(EmployeeStatus.values()).extracting(Enum::name).containsExactly("ACTIVE", "INACTIVE");
    }
}
