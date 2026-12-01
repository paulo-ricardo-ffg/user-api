package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebSecurityTestConfiguration.validBearer;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.user.userapi.application.account.port.in.ChangePasswordUseCase;
import com.user.userapi.application.account.port.in.LoginUseCase;
import com.user.userapi.application.account.port.in.LogoutUseCase;
import com.user.userapi.application.account.port.in.RefreshSessionUseCase;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T09 (spec 005): 415 e 406 em Problem Details com textos fixos em português, sem ecoar o tipo de mídia do cliente
 * e sem detalhe interno (R005-06), com a cadeia real do Spring Security ({@link WebSecurityTestConfiguration}).
 *
 * <p>Os textos esperados vêm do design 005 ("Contratos da API"), não do código.
 */
@WebMvcTest({EmployeeController.class, AuthController.class})
@Import(WebSecurityTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
class ContentNegotiationWebTest {

    private static final String UNSUPPORTED_MEDIA_TYPE_TITLE = "Tipo de mídia não suportado";
    private static final String UNSUPPORTED_MEDIA_TYPE_DETAIL =
        "O tipo de conteúdo da requisição não é aceito nesta rota.";
    private static final String NOT_ACCEPTABLE_TITLE = "Formato de resposta indisponível";
    private static final String NOT_ACCEPTABLE_DETAIL =
        "Não é possível responder no formato solicitado. Use application/json.";

    private static final String VALID_EMPLOYEE_BODY = """
        {"name": "Ana Souza", "email": "ana.souza@itau-unibanco.com.br", "department": "Tecnologia", "role": "COORD"}
        """;

    /** Senha fictícia: não pode voltar na resposta. */
    private static final String PASSWORD = "senha-ficticia-415";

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

    @MockitoBean
    private LoginUseCase loginUseCase;

    @MockitoBean
    private RefreshSessionUseCase refreshSessionUseCase;

    @MockitoBean
    private LogoutUseCase logoutUseCase;

    @MockitoBean
    private ChangePasswordUseCase changePasswordUseCase;

    @BeforeEach
    void defaults() {
        when(departmentQuery.exists(anyString())).thenReturn(true);
        when(listEmployeesUseCase.list(any(), any(), any())).thenReturn(new PageResult<>(List.of(), 0, 0, 20));
    }

    // R005-06 CA-01: ADMIN autenticado, POST /employees com text/plain -> 415 Problem Details sem ecoar o tipo
    @Test
    void textPlainOnCreateEmployeeReturns415ProblemWithoutEcho() throws Exception {
        ResultActions result = mockMvc.perform(post("/employees").header(HttpHeaders.AUTHORIZATION, validBearer())
            .contentType(MediaType.TEXT_PLAIN).content(VALID_EMPLOYEE_BODY));

        expectProblem(result, 415);
        result.andExpect(jsonPath("$.title").value(UNSUPPORTED_MEDIA_TYPE_TITLE))
            .andExpect(jsonPath("$.detail").value(UNSUPPORTED_MEDIA_TYPE_DETAIL))
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(content().string(not(containsString("text/plain"))));
        verifyNoInteractions(registerEmployeeUseCase);
    }

    // R005-06 CA-02: sem token, POST /auth/login sem Content-Type -> 415 Problem Details, sem tentativa de login
    @Test
    void missingContentTypeOnLoginReturns415Problem() throws Exception {
        ResultActions result = mockMvc.perform(post("/auth/login")
            .content("{\"id\": \"900000001\", \"password\": \"" + PASSWORD + "\"}"));

        expectProblem(result, 415);
        result.andExpect(jsonPath("$.title").value(UNSUPPORTED_MEDIA_TYPE_TITLE))
            .andExpect(jsonPath("$.detail").value(UNSUPPORTED_MEDIA_TYPE_DETAIL))
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(content().string(not(containsString(PASSWORD))));
        verifyNoInteractions(loginUseCase);
    }

    // R005-06 CA-03 (Dúvida 11 = A): Accept application/xml -> 406 em application/problem+json, sem ecoar o tipo
    @Test
    void unacceptableAcceptReturns406Problem() throws Exception {
        ResultActions result = mockMvc.perform(get("/employees").header(HttpHeaders.AUTHORIZATION, validBearer())
            .accept(MediaType.APPLICATION_XML));

        expectProblem(result, 406);
        result.andExpect(jsonPath("$.title").value(NOT_ACCEPTABLE_TITLE))
            .andExpect(jsonPath("$.detail").value(NOT_ACCEPTABLE_DETAIL))
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(content().string(not(containsString("xml"))));
    }
}
