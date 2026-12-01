package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.DEPARTMENTS;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectOnlyFieldError;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.application.employee.RegisterEmployeeCommand;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T16/T17: o validador web lê o domínio de {@code app.employee.email-domain} (R001-04 CA-04).
 */
@WebMvcTest(EmployeeController.class)
@Import(ValidBearerTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=example.com")
class EmployeeControllerConfiguredDomainTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RegisterEmployeeUseCase registerEmployeeUseCase;

    @MockitoBean
    private ListEmployeesUseCase listEmployeesUseCase;

    @MockitoBean
    private DeactivateEmployeeUseCase deactivateEmployeeUseCase;

    @MockitoBean
    private GetEmployeeUseCase getEmployeeUseCase;

    @MockitoBean
    private UpdateEmployeeUseCase updateEmployeeUseCase;

    @MockitoBean
    private ReactivateEmployeeUseCase reactivateEmployeeUseCase;

    @MockitoBean
    private ResetEmployeePasswordUseCase resetEmployeePasswordUseCase;

    @MockitoBean
    private DepartmentQuery departmentQuery;

    @BeforeEach
    void departmentListFromMigration() {
        when(departmentQuery.exists(anyString())).thenAnswer(inv -> DEPARTMENTS.contains(inv.<String>getArgument(0)));
    }

    private static String body(String email) {
        return """
            {"name": "Ana Souza", "email": "%s", "department": "Tecnologia", "role": "COORD"}
            """.formatted(email);
    }

    // R001-04 CA-04: um e-mail do domínio configurado é aceito
    @Test
    void acceptsEmailOfConfiguredDomain() throws Exception {
        when(registerEmployeeUseCase.register(any(), any())).thenAnswer(inv -> {
            RegisterEmployeeCommand command = inv.getArgument(1);
            return new EmployeeWithTemporaryPassword(Employee.register(EmployeeId.of("123456789"), command.name(),
                Email.of(command.email(), "example.com"), new Department(command.department()), command.role(),
                WebTestSupport.NOW), new TemporaryPassword("TemporariaFicticia20"));
        });

        mockMvc.perform(post("/employees").contentType(MediaType.APPLICATION_JSON).content(body("ana@example.com")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value("ana@example.com"));
    }

    // R001-04 CA-04: o domínio padrão deixa de ser aceito quando outro é configurado
    @Test
    void rejectsDefaultDomainWhenAnotherIsConfigured() throws Exception {
        expectOnlyFieldError(
            mockMvc.perform(post("/employees").contentType(MediaType.APPLICATION_JSON)
                .content(body("ana@itau-unibanco.com.br"))),
            "email");
        verifyNoInteractions(registerEmployeeUseCase);
    }
}
