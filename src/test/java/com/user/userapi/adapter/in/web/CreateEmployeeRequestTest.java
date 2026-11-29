package com.user.userapi.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.domain.employee.Role;
import jakarta.validation.constraints.Pattern;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * T16: the compact constructor strips name and e-mail before validation; department is kept as given.
 */
class CreateEmployeeRequestTest {

    // R001-03 CA-03, R001-04 CA-02, R001-06 CA-02 (department matches exactly, so it is not trimmed)
    @Test
    void stripsNameAndEmail() {
        CreateEmployeeRequest request = new CreateEmployeeRequest(
            "  Ana Souza  ", " Ana.Souza@ITAU-UNIBANCO.COM.BR ", " Tecnologia ", "TEAM_MEMBER");

        assertThat(request.name()).isEqualTo("Ana Souza");
        assertThat(request.email()).isEqualTo("Ana.Souza@ITAU-UNIBANCO.COM.BR");
        assertThat(request.department()).isEqualTo(" Tecnologia ");
        assertThat(request.role()).isEqualTo("TEAM_MEMBER");
    }

    // R001-03 CA-02: the size check sees the stripped value (" A " has length 1 after strip)
    @Test
    void strippedNameIsWhatValidationSees() {
        CreateEmployeeRequest request = new CreateEmployeeRequest(" A ", "a@itau-unibanco.com.br", "Tecnologia", "COORD");

        assertThat(request.name()).isEqualTo("A");
    }

    // R001-07 CA-01/CA-02 (design, correção 8): the @Pattern of role lists exactly the values of Role
    @Test
    void rolePatternMatchesRoleValues() throws NoSuchFieldException {
        Pattern pattern = CreateEmployeeRequest.class.getDeclaredField("role").getAnnotation(Pattern.class);

        assertThat(pattern).as("@Pattern on role").isNotNull();
        List<String> options = List.of(pattern.regexp().split("\\|"));
        List<String> roles = Arrays.stream(Role.values()).map(Role::name).toList();
        assertThat(options).containsExactlyInAnyOrderElementsOf(roles);
    }

    // Design: stripping is null-safe (@NotBlank reports the missing value)
    @Test
    void keepsNullValues() {
        CreateEmployeeRequest request = new CreateEmployeeRequest(null, null, null, null);

        assertThat(request.name()).isNull();
        assertThat(request.email()).isNull();
        assertThat(request.department()).isNull();
        assertThat(request.role()).isNull();
    }
}
