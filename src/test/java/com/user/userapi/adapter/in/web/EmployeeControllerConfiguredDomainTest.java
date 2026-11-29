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

import com.user.userapi.application.employee.RegisterEmployeeCommand;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * T16/T17: the web validator reads the domain from {@code app.employee.email-domain} (R001-04 CA-04).
 */
@WebMvcTest(EmployeeController.class)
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

    // R001-04 CA-04: an e-mail of the configured domain is accepted
    @Test
    void acceptsEmailOfConfiguredDomain() throws Exception {
        when(registerEmployeeUseCase.register(any())).thenAnswer(inv -> {
            RegisterEmployeeCommand command = inv.getArgument(0);
            return Employee.register(EmployeeId.of("123456789"), command.name(),
                Email.of(command.email(), "example.com"), new Department(command.department()), command.role(),
                WebTestSupport.NOW);
        });

        mockMvc.perform(post("/employees").contentType(MediaType.APPLICATION_JSON).content(body("ana@example.com")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value("ana@example.com"));
    }

    // R001-04 CA-04: the default domain is no longer accepted when another one is configured
    @Test
    void rejectsDefaultDomainWhenAnotherIsConfigured() throws Exception {
        expectOnlyFieldError(
            mockMvc.perform(post("/employees").contentType(MediaType.APPLICATION_JSON)
                .content(body("ana@itau-unibanco.com.br"))),
            "email");
        verifyNoInteractions(registerEmployeeUseCase);
    }
}
