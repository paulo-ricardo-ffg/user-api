package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T28 (R001-12 CA-03): uma rota inexistente responde com o nosso próprio 404, e uma rota existente chamada com
 * um método que ela não aceita responde com o nosso 405 e o cabeçalho {@code Allow}, ambos em Problem Details.
 * Desde a spec 002 (Dúvida 1 = A), isso vale para requisições com autenticação válida: todas as requisições deste
 * teste levam um Bearer válido ({@link ValidBearerTestConfiguration}); sem token, a resposta é 401
 * ({@code SecurityRulesWebTest}).
 */
@WebMvcTest(EmployeeController.class)
@Import(ValidBearerTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
class UnknownRouteTest {

    static final String NOT_FOUND_TITLE = "Recurso não encontrado";
    static final String METHOD_NOT_ALLOWED_TITLE = "Método não permitido";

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

    /** Nada das mensagens padrão do Spring em inglês no detail. */
    static void expectNoSpringDefaultText(ResultActions result) throws Exception {
        result.andExpect(jsonPath("$.detail", not(containsStringIgnoringCase("static"))))
            .andExpect(jsonPath("$.detail", not(containsStringIgnoringCase("resource"))))
            .andExpect(jsonPath("$.detail", not(containsString("No "))))
            .andExpect(jsonPath("$.detail", not(containsString("Not Found"))))
            .andExpect(jsonPath("$.detail", not(containsString("not supported"))))
            .andExpect(jsonPath("$.detail", not(containsString("Request method"))));
    }

    // R001-12 CA-03: rotas que não existem de forma alguma -> nosso 404
    @ParameterizedTest
    @ValueSource(strings = {"/inexistente", "/employees/123456789/extra"})
    void unknownRouteReturnsOurNotFoundProblem(String path) throws Exception {
        ResultActions result = mockMvc.perform(get(path));

        expectProblem(result, 404);
        result.andExpect(jsonPath("$.title").value(NOT_FOUND_TITLE));
        expectNoSpringDefaultText(result);
        verifyNoInteractions(registerEmployeeUseCase, listEmployeesUseCase, deactivateEmployeeUseCase,
            getEmployeeUseCase, updateEmployeeUseCase, reactivateEmployeeUseCase, resetEmployeePasswordUseCase);
    }

    // R001-12 CA-03, R003-05 CA-04: desde a spec 003 o GET /employees/{id} existe; o nosso 405 passa a ser
    // testado com PUT, que a rota não aceita. O Allow lista GET, PATCH e DELETE (e nunca PUT).
    @Test
    void putOnEmployeeRouteReturnsOurMethodNotAllowed() throws Exception {
        ResultActions result = mockMvc.perform(put("/employees/123456789"));

        expectProblem(result, 405);
        result.andExpect(jsonPath("$.title").value(METHOD_NOT_ALLOWED_TITLE))
            .andExpect(jsonPath("$.detail").value("O método PUT não é aceito nesta rota."))
            .andExpect(header().string(HttpHeaders.ALLOW, containsString("GET")))
            .andExpect(header().string(HttpHeaders.ALLOW, containsString("PATCH")))
            .andExpect(header().string(HttpHeaders.ALLOW, containsString("DELETE")))
            .andExpect(header().string(HttpHeaders.ALLOW, not(containsString("PUT"))));
        expectNoSpringDefaultText(result);
        verifyNoInteractions(registerEmployeeUseCase, listEmployeesUseCase, deactivateEmployeeUseCase,
            getEmployeeUseCase, updateEmployeeUseCase, reactivateEmployeeUseCase, resetEmployeePasswordUseCase);
    }
}
