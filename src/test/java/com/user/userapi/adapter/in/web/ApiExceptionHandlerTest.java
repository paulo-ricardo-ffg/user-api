package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.GENERIC_500_DETAIL;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectBadRequest;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeIdAlreadyExistsException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T15: tratamento global de erros com Problem Details e sem detalhe interno (R001-12).
 */
@WebMvcTest(EmployeeController.class)
@Import(ValidBearerTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
class ApiExceptionHandlerTest {

    private static final String VALID_BODY = """
        {"name": "Ana Souza", "email": "ana.souza@itau-unibanco.com.br", "department": "Tecnologia", "role": "COORD"}
        """;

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
    void allDepartmentsExist() {
        when(departmentQuery.exists(anyString())).thenReturn(true);
    }

    static Stream<RuntimeException> unexpectedErrors() {
        return Stream.of(
            new IllegalStateException("boom"),
            new RuntimeException("ERROR: syntax error at or near \"select\"; SQL [select * from employees]; "
                + "org.postgresql.util.PSQLException"),
            new DataIntegrityViolationException(
                "could not execute statement [insert into employees (id) values (?)]; constraint [ck_employees_role]"),
            new NullPointerException("Cannot invoke \"com.user.userapi.domain.employee.Employee.id()\""),
            // escapou do laço de novas tentativas: não pode revelar nada (design: "se escapar, 500")
            new EmployeeIdAlreadyExistsException());
    }

    // R001-12 CA-01: qualquer erro inesperado -> 500 genérico, sem SQL, nome de classe ou mensagem interna
    @ParameterizedTest
    @MethodSource("unexpectedErrors")
    void unexpectedErrorReturnsGeneric500WithoutInternals(RuntimeException error) throws Exception {
        when(listEmployeesUseCase.list(any(), any())).thenThrow(error);

        ResultActions result = mockMvc.perform(get("/employees"));

        expectProblem(result, 500);
        result.andExpect(jsonPath("$.detail").value(GENERIC_500_DETAIL))
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.trace").doesNotExist())
            .andExpect(jsonPath("$.exception").doesNotExist());
    }

    // R001-12 CA-01: o 500 genérico também vale para o fluxo do POST
    @Test
    void unexpectedErrorOnPostReturnsGeneric500() throws Exception {
        when(registerEmployeeUseCase.register(any())).thenThrow(new IllegalStateException("database is down"));

        ResultActions result = mockMvc.perform(post("/employees").contentType(MediaType.APPLICATION_JSON)
            .content(VALID_BODY));

        expectProblem(result, 500);
        result.andExpect(jsonPath("$.detail").value(GENERIC_500_DETAIL));
    }

    // R001-12 CA-01, R001-11 CA-02
    @Test
    void notFoundIsProblemJson() throws Exception {
        doThrow(new EmployeeNotFoundException()).when(deactivateEmployeeUseCase).deactivate("123456789");

        expectProblem(mockMvc.perform(delete("/employees/{id}", "123456789")), 404);
    }

    // R001-12 CA-01, R001-05 CA-01
    @Test
    void conflictIsProblemJson() throws Exception {
        when(registerEmployeeUseCase.register(any())).thenThrow(new EmailAlreadyInUseException());

        ResultActions result = mockMvc.perform(post("/employees").contentType(MediaType.APPLICATION_JSON)
            .content(VALID_BODY));

        expectProblem(result, 409);
        result.andExpect(jsonPath("$.errors").doesNotExist());
    }

    // R001-08 CA-03, R001-12 CA-01: JSON malformado -> 400 genérico sem a mensagem do Jackson
    @Test
    void malformedJsonIsGeneric400() throws Exception {
        ResultActions result = mockMvc.perform(post("/employees").contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\": \"Ana\", \"email\": }"));

        expectBadRequest(result);
        result.andExpect(jsonPath("$.errors").doesNotExist());
    }
}
