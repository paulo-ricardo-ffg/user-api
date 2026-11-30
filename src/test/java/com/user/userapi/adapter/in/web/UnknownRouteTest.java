package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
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
        verifyNoInteractions(registerEmployeeUseCase, listEmployeesUseCase, deactivateEmployeeUseCase);
    }

    // R001-12 CA-03: GET /employees/{id} (para onde o Location aponta até a Fase 3) só aceita DELETE -> nosso 405
    @Test
    void getOnDeleteOnlyRouteReturnsOurMethodNotAllowedProblem() throws Exception {
        ResultActions result = mockMvc.perform(get("/employees/123456789"));

        expectProblem(result, 405);
        result.andExpect(jsonPath("$.title").value(METHOD_NOT_ALLOWED_TITLE))
            .andExpect(header().string(HttpHeaders.ALLOW, containsString("DELETE")))
            .andExpect(header().string(HttpHeaders.ALLOW, not(containsString("GET"))));
        expectNoSpringDefaultText(result);
        verifyNoInteractions(registerEmployeeUseCase, listEmployeesUseCase, deactivateEmployeeUseCase);
    }
}
