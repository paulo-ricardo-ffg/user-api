package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebSecurityTestConfiguration.ADMIN;
import static com.user.userapi.adapter.in.web.WebSecurityTestConfiguration.ADMIN_ID;
import static com.user.userapi.adapter.in.web.WebSecurityTestConfiguration.SESSION_ID;
import static com.user.userapi.adapter.in.web.WebSecurityTestConfiguration.expiredBearer;
import static com.user.userapi.adapter.in.web.WebSecurityTestConfiguration.otherKeyBearer;
import static com.user.userapi.adapter.in.web.WebSecurityTestConfiguration.validBearer;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.application.account.port.in.LoadAuthenticatedUserUseCase;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * T16: regras da cadeia do Spring Security com a configuração real ({@link WebSecurityTestConfiguration}): decoder
 * de produção, conversor, entry point e handler (R002-07 CA-03 a CA-05, R002-14 CA-04, R002-15 CA-02 e CA-05,
 * R002-19 CA-01 e CA-02, R002-22 CA-01 a CA-05, R002-24 CA-01).
 *
 * <p>As rotas {@code /auth} só ganham controller na T17. Aqui um controller de sondagem ({@link AuthRoutesProbe})
 * responde nessas rotas, para provar que a requisição passou (ou não) pela cadeia e que o principal chega ao
 * controller como {@link AuthenticatedUser} via {@code @AuthenticationPrincipal}.
 *
 * <p>Os textos esperados vêm do design 002 ("Textos fixos"), não do código.
 */
@WebMvcTest(EmployeeController.class)
@Import({WebSecurityTestConfiguration.class, SecurityRulesWebTest.AuthRoutesProbe.class})
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
class SecurityRulesWebTest {

    static final String UNAUTHORIZED_TITLE = "Não autenticado";
    static final String UNAUTHORIZED_DETAIL = "Autenticação ausente, inválida ou expirada.";
    static final String FORBIDDEN_TITLE = "Acesso negado";
    static final String FORBIDDEN_DETAIL =
        "A troca de senha é obrigatória. Use POST /auth/change-password ou faça logout.";

    /** Textos da biblioteca de JWT, do Spring Security ou do conversor que nunca podem chegar à resposta. */
    static final List<String> SECURITY_LIBRARY_FRAGMENTS = List.of(
        "error_description", "invalid_token", "Jwt", "JWT", "jwt", "Bearer token", "expired", "Expired",
        "signature", "Signature", "Nimbus", "nimbus", "Unsupported", "issuer", "iss claim", "Full authentication",
        "Autenticacao invalida", "Invalid token", "Access Denied", "Unauthorized", "Forbidden");

    private static final String VALID_EMPLOYEE_BODY = """
        {"name": "Ana Souza", "email": "ana.souza@itau-unibanco.com.br", "department": "Tecnologia", "role": "COORD"}
        """;

    private static final AuthenticatedUser EMPLOYEE_WITH_REQUIRED_CHANGE = new AuthenticatedUser(
        EmployeeId.of("123456789"), SESSION_ID, AccountType.EMPLOYEE, Role.TEAM_MEMBER, new Department("Tecnologia"),
        true);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LoadAuthenticatedUserUseCase loadAuthenticatedUser;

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

    /**
     * Rotas {@code /auth} de mentira: devolvem a funcional do principal (ou "anonimo"), para o teste saber que a
     * requisição chegou ao controller e com qual usuário.
     */
    @RestController
    static class AuthRoutesProbe {

        @PostMapping({"/auth/login", "/auth/refresh", "/auth/logout", "/auth/change-password"})
        ResponseEntity<String> probe(@AuthenticationPrincipal AuthenticatedUser user) {
            return ResponseEntity.ok(user == null ? "anonimo" : user.accountId().value());
        }
    }

    @BeforeEach
    void defaults() {
        when(loadAuthenticatedUser.load(anyString(), anyString())).thenAnswer(inv ->
            ADMIN_ID.value().equals(inv.getArgument(0)) && SESSION_ID.value().toString().equals(inv.getArgument(1))
                ? Optional.of(ADMIN) : Optional.empty());
        when(departmentQuery.exists(anyString())).thenReturn(true);
        when(listEmployeesUseCase.list(any(), any(), any())).thenReturn(new PageResult<>(List.of(), 0, 0, 20));
    }

    static Stream<MockHttpServletRequestBuilder> employeeRoutes() {
        return Stream.of(
            get("/employees"),
            post("/employees").contentType(MediaType.APPLICATION_JSON).content(VALID_EMPLOYEE_BODY),
            delete("/employees/{id}", "123456789"));
    }

    /** 401 do filtro: Problem Details com os textos fixos e {@code WWW-Authenticate: Bearer} sem parâmetros. */
    private static void expectUnauthorized(ResultActions result) throws Exception {
        expectProblem(result, 401);
        result.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
            .andExpect(jsonPath("$.title").value(UNAUTHORIZED_TITLE))
            .andExpect(jsonPath("$.detail").value(UNAUTHORIZED_DETAIL))
            .andExpect(jsonPath("$.errors").doesNotExist());
        expectNoSecurityInternals(result);
    }

    /** 403 da troca obrigatória: Problem Details com os textos fixos e sem {@code WWW-Authenticate}. */
    private static void expectPasswordChangeForbidden(ResultActions result) throws Exception {
        expectProblem(result, 403);
        result.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
            .andExpect(jsonPath("$.title").value(FORBIDDEN_TITLE))
            .andExpect(jsonPath("$.detail").value(FORBIDDEN_DETAIL))
            .andExpect(jsonPath("$.errors").doesNotExist());
        expectNoSecurityInternals(result);
    }

    private static void expectNoSecurityInternals(ResultActions result) throws Exception {
        for (String fragment : SECURITY_LIBRARY_FRAGMENTS) {
            result.andExpect(content().string(not(containsString(fragment))));
        }
    }

    private void verifyNoEmployeeUseCaseCalled() {
        verifyNoInteractions(registerEmployeeUseCase, listEmployeesUseCase, deactivateEmployeeUseCase,
            getEmployeeUseCase, updateEmployeeUseCase, reactivateEmployeeUseCase, resetEmployeePasswordUseCase);
    }

    // R002-22 CA-01: sem Authorization, as três rotas de funcionário respondem 401 em Problem Details
    @ParameterizedTest
    @MethodSource("employeeRoutes")
    void employeeRoutesWithoutTokenReturn401Problem(MockHttpServletRequestBuilder request) throws Exception {
        expectUnauthorized(mockMvc.perform(request));

        verifyNoEmployeeUseCaseCalled();
        verifyNoInteractions(loadAuthenticatedUser);
    }

    static Stream<Arguments> invalidAuthorizationHeaders() {
        return Stream.of(
            Arguments.of("não é JWT", "Bearer nao-e-um-jwt"),
            Arguments.of("três partes sem sentido", "Bearer a.b.c"),
            Arguments.of("Bearer vazio", "Bearer "),
            Arguments.of("Bearer com espaço", "Bearer abc def"),
            Arguments.of("expirado", expiredBearer()),
            Arguments.of("outra chave", otherKeyBearer()),
            Arguments.of("adulterado", tamper(validBearer())),
            Arguments.of("esquema Basic", "Basic YWRtaW46c2VuaGE="));
    }

    /**
     * Troca o primeiro caractere da assinatura de um token válido (o primeiro caractere carrega 6 bits da assinatura;
     * o último poderia ter só bits de preenchimento e não mudar nada).
     */
    private static String tamper(String bearer) {
        int signatureStart = bearer.lastIndexOf('.') + 1;
        char first = bearer.charAt(signatureStart);
        return bearer.substring(0, signatureStart) + (first == 'A' ? 'B' : 'A') + bearer.substring(signatureStart + 1);
    }

    // R002-07 CA-03 a CA-05: token expirado, adulterado, de outra chave ou que nem é JWT -> 401 em Problem Details
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidAuthorizationHeaders")
    void invalidOrNonJwtBearerReturns401Problem(String description, String authorization) throws Exception {
        expectUnauthorized(mockMvc.perform(get("/employees").header(HttpHeaders.AUTHORIZATION, authorization)));

        verifyNoEmployeeUseCaseCalled();
        verifyNoInteractions(loadAuthenticatedUser);
    }

    // R002-14 CA-01, CA-02 / R002-15 CA-02: token válido, mas a sessão (ou a conta) não vale mais no banco -> 401
    @Test
    void tokenOfRevokedSessionReturns401() throws Exception {
        when(loadAuthenticatedUser.load(anyString(), anyString())).thenReturn(Optional.empty());

        expectUnauthorized(mockMvc.perform(get("/employees").header(HttpHeaders.AUTHORIZATION, validBearer())));

        verify(loadAuthenticatedUser).load(ADMIN_ID.value(), SESSION_ID.value().toString());
        verifyNoEmployeeUseCaseCalled();
    }

    // R002-19 CA-01: com troca obrigatória, as rotas de funcionário respondem 403 com o texto da troca
    @ParameterizedTest
    @MethodSource("employeeRoutes")
    void passwordChangeRequiredGets403OnEmployeeRoutes(MockHttpServletRequestBuilder request) throws Exception {
        when(loadAuthenticatedUser.load(anyString(), anyString())).thenReturn(Optional.of(EMPLOYEE_WITH_REQUIRED_CHANGE));

        expectPasswordChangeForbidden(mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, validBearer())));

        verifyNoEmployeeUseCaseCalled();
    }

    // R002-19 CA-02, R002-15 CA-06: com troca obrigatória, logout e troca de senha passam pela cadeia
    @ParameterizedTest
    @ValueSource(strings = {"/auth/logout", "/auth/change-password"})
    void passwordChangeRequiredCanLogoutAndChangePassword(String path) throws Exception {
        when(loadAuthenticatedUser.load(anyString(), anyString())).thenReturn(Optional.of(EMPLOYEE_WITH_REQUIRED_CHANGE));

        mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, validBearer()))
            .andExpect(status().isOk())
            // o principal chega ao controller como o AuthenticatedUser relido do banco
            .andExpect(content().string("123456789"));
    }

    // R002-22 CA-02: login e refresh são públicos, mesmo com Authorization expirado, inválido ou de outra chave
    @ParameterizedTest
    @ValueSource(strings = {"/auth/login", "/auth/refresh"})
    void loginAndRefreshArePublicEvenWithExpiredAuthorizationHeader(String path) throws Exception {
        mockMvc.perform(post(path)).andExpect(status().isOk()).andExpect(content().string("anonimo"));
        for (String authorization : List.of(expiredBearer(), "Bearer nao-e-um-jwt", otherKeyBearer(), "Bearer ")) {
            mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk())
                .andExpect(content().string("anonimo"));
        }
        verifyNoInteractions(loadAuthenticatedUser);

        // Só o POST é público: outro método na mesma rota continua exigindo autenticação.
        expectUnauthorized(mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, expiredBearer())));
    }

    // R002-15 CA-05 e R002-16 CA-07: logout e troca sem token, com token inválido ou de sessão revogada -> 401
    @ParameterizedTest
    @ValueSource(strings = {"/auth/logout", "/auth/change-password"})
    void logoutWithoutValidTokenReturns401(String path) throws Exception {
        expectUnauthorized(mockMvc.perform(post(path)));
        expectUnauthorized(mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, "Bearer nao-e-um-jwt")));
        expectUnauthorized(mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, expiredBearer())));

        when(loadAuthenticatedUser.load(anyString(), anyString())).thenReturn(Optional.empty());
        expectUnauthorized(mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, validBearer())));
    }

    // R002-24 CA-01: todo 401/403 da cadeia é problem+json em português, sem detalhe interno nem da biblioteca de JWT
    @Test
    void authErrorsAreProblemJsonWithoutInternals() throws Exception {
        List<ResultActions> unauthorized = new ArrayList<>();
        unauthorized.add(mockMvc.perform(get("/employees")));
        unauthorized.add(mockMvc.perform(get("/employees").header(HttpHeaders.AUTHORIZATION, expiredBearer())));
        unauthorized.add(mockMvc.perform(get("/employees").header(HttpHeaders.AUTHORIZATION, otherKeyBearer())));
        unauthorized.add(mockMvc.perform(get("/employees").header(HttpHeaders.AUTHORIZATION, "Bearer x.y.z")));
        unauthorized.add(mockMvc.perform(get("/inexistente")));
        for (ResultActions result : unauthorized) {
            expectUnauthorized(result);
            result.andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, not(containsString("error"))));
        }
        unauthorized.get(0).andExpect(jsonPath("$.instance").value("/employees"));

        // Sessão revogada: o texto interno do conversor nunca chega à resposta.
        when(loadAuthenticatedUser.load(anyString(), anyString())).thenReturn(Optional.empty());
        expectUnauthorized(mockMvc.perform(get("/employees").header(HttpHeaders.AUTHORIZATION, validBearer())));

        when(loadAuthenticatedUser.load(anyString(), anyString())).thenReturn(Optional.of(EMPLOYEE_WITH_REQUIRED_CHANGE));
        ResultActions forbidden = mockMvc.perform(get("/employees").header(HttpHeaders.AUTHORIZATION, validBearer()));
        expectPasswordChangeForbidden(forbidden);
        forbidden.andExpect(jsonPath("$.type").value("about:blank")).andExpect(jsonPath("$.status").value(403));
    }

    // R002-22 CA-04: nenhuma resposta cria sessão HTTP nem envia cookie (sucesso, 401, 403 e rota pública)
    @Test
    void noSessionOrCookieIsCreated() throws Exception {
        List<MvcResult> results = new ArrayList<>();
        results.add(mockMvc.perform(get("/employees").header(HttpHeaders.AUTHORIZATION, validBearer()))
            .andExpect(status().isOk()).andReturn());
        results.add(mockMvc.perform(get("/employees")).andExpect(status().isUnauthorized()).andReturn());
        results.add(mockMvc.perform(post("/auth/login")).andExpect(status().isOk()).andReturn());
        results.add(mockMvc.perform(post("/auth/logout").header(HttpHeaders.AUTHORIZATION, validBearer()))
            .andExpect(status().isOk()).andReturn());

        when(loadAuthenticatedUser.load(anyString(), anyString())).thenReturn(Optional.of(EMPLOYEE_WITH_REQUIRED_CHANGE));
        results.add(mockMvc.perform(get("/employees").header(HttpHeaders.AUTHORIZATION, validBearer()))
            .andExpect(status().isForbidden()).andReturn());

        for (MvcResult result : results) {
            assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
            assertThat(result.getResponse().getCookies()).isEmpty();
            assertThat(result.getRequest().getSession(false)).isNull();
        }
    }

    // R002-22 CA-05: token válido de conta sem troca obrigatória -> 200 em GET /employees, sem regra de cargo
    @Test
    void validTokenWithoutRequiredChangeReachesEmployeeRoutes() throws Exception {
        mockMvc.perform(get("/employees").header(HttpHeaders.AUTHORIZATION, validBearer()))
            .andExpect(status().isOk());

        verify(loadAuthenticatedUser).load(ADMIN_ID.value(), SESSION_ID.value().toString());
    }

    // R002-22 CA-03 (parte da cadeia): Swagger e OpenAPI não exigem token. Sem o springdoc nesta fatia de teste,
    // a rota responde 404 do próprio MVC, e não 401; o OpenApiDocumentIT (T24) confere o 200 com a aplicação inteira.
    @ParameterizedTest
    @ValueSource(strings = {"/v3/api-docs", "/v3/api-docs/swagger-config", "/swagger-ui.html", "/swagger-ui/index.html"})
    void swaggerRoutesAreNotBlockedByTheChain(String path) throws Exception {
        MvcResult result = mockMvc.perform(get(path)).andReturn();

        assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
    }

    // Firewall padrão do Spring Security mantido (decisão do usuário em 30/11/2026, opção A): requisição recusada
    // (";" no caminho, barra codificada) -> 400 em Problem Details, com ou sem token, sem detalhe da recusa
    @ParameterizedTest
    @ValueSource(strings = {"/employees;x=y", "/employees;jsessionid=abc", "/employees%2F123456789"})
    void firewallRejectionIsBadRequestProblem(String path) throws Exception {
        for (ResultActions result : List.of(
            mockMvc.perform(get(path)),
            mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, validBearer())))) {
            expectProblem(result, 400);
            result.andExpect(jsonPath("$.title").value("Requisição inválida"))
                .andExpect(jsonPath("$.detail").value("A requisição contém caracteres ou trechos não permitidos."))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.instance").doesNotExist())
                .andExpect(content().string(not(containsString("semicolon"))))
                .andExpect(content().string(not(containsString("rejected"))))
                .andExpect(content().string(not(containsString("x=y"))));
            expectNoSecurityInternals(result);
        }
        verifyNoEmployeeUseCaseCalled();
        verifyNoInteractions(loadAuthenticatedUser);
    }

    static Stream<MockHttpServletRequestBuilder> newEmployeeRoutes() {
        return Stream.of(
            get("/employees/{id}", "123456789"),
            patch("/employees/{id}", "123456789").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"Ana Souza Lima\"}"),
            post("/employees/{id}/reactivate", "123456789"),
            post("/employees/{id}/password-reset", "123456789"));
    }

    // T17 (spec 003), R002-19, R002-22 CA-01: as quatro rotas novas exigem autenticação válida (401 sem token) e
    // PASSWORD_OK (403 da troca obrigatória); sem regra de cargo na cadeia, o token válido chega ao caso de uso
    @Test
    void newEmployeeRoutesRequireAuthenticationAndPasswordOk() throws Exception {
        Employee target = WebTestSupport.activeEmployee("123456789", "Ana Souza", "ana.souza@itau-unibanco.com.br",
            "Tecnologia", Role.TEAM_MEMBER);
        EmployeeWithTemporaryPassword withPassword =
            new EmployeeWithTemporaryPassword(target, new TemporaryPassword("TemporariaFicticia20"));
        when(getEmployeeUseCase.get(any(), anyString())).thenReturn(target);
        when(updateEmployeeUseCase.update(any(), anyString(), any())).thenReturn(target);
        when(reactivateEmployeeUseCase.reactivate(any(), anyString())).thenReturn(withPassword);
        when(resetEmployeePasswordUseCase.resetPassword(any(), anyString())).thenReturn(withPassword);

        // Sem token: 401, sem ler sessão nem chamar caso de uso.
        for (MockHttpServletRequestBuilder request : newEmployeeRoutes().toList()) {
            expectUnauthorized(mockMvc.perform(request));
        }
        verifyNoInteractions(loadAuthenticatedUser);

        // Token de sessão revogada: 401.
        when(loadAuthenticatedUser.load(anyString(), anyString())).thenReturn(Optional.empty());
        for (MockHttpServletRequestBuilder request : newEmployeeRoutes().toList()) {
            expectUnauthorized(mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, validBearer())));
        }

        // Troca obrigatória pendente: 403 com o texto da troca.
        when(loadAuthenticatedUser.load(anyString(), anyString())).thenReturn(Optional.of(EMPLOYEE_WITH_REQUIRED_CHANGE));
        for (MockHttpServletRequestBuilder request : newEmployeeRoutes().toList()) {
            expectPasswordChangeForbidden(mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, validBearer())));
        }
        verifyNoEmployeeUseCaseCalled();

        // Token válido de conta sem troca obrigatória: a requisição chega ao caso de uso (200).
        when(loadAuthenticatedUser.load(anyString(), anyString())).thenReturn(Optional.of(ADMIN));
        for (MockHttpServletRequestBuilder request : newEmployeeRoutes().toList()) {
            mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, validBearer())).andExpect(status().isOk());
        }
        verify(getEmployeeUseCase).get(ADMIN, "123456789");
        verify(updateEmployeeUseCase).update(eq(ADMIN), eq("123456789"), any());
        verify(reactivateEmployeeUseCase).reactivate(ADMIN, "123456789");
        verify(resetEmployeePasswordUseCase).resetPassword(ADMIN, "123456789");
    }

    // Design 002, "Falha de infraestrutura" (revisão de segurança S2/B1): Bearer válido, mas o banco está fora ao
    // carregar o usuário -> 500 em Problem Details genérico, sem WWW-Authenticate, sem a causa e sem caso de uso
    @Test
    void infrastructureFailureDuringAuthenticationReturns500Problem() throws Exception {
        when(loadAuthenticatedUser.load(anyString(), anyString()))
            .thenThrow(new DataAccessResourceFailureException("conexao recusada: senha-ficticia-do-banco"));

        for (MockHttpServletRequestBuilder request : Stream.concat(employeeRoutes(), newEmployeeRoutes()).toList()) {
            ResultActions result = mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, validBearer()));
            expectProblem(result, 500);
            result.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.title").value("Erro interno"))
                .andExpect(jsonPath("$.detail").value("Erro interno. Tente novamente mais tarde."))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(content().string(not(containsString("conexao recusada"))))
                .andExpect(content().string(not(containsString("senha-ficticia"))))
                .andExpect(content().string(not(containsString("DataAccess"))));
            expectNoSecurityInternals(result);
        }
        verifyNoEmployeeUseCaseCalled();

        // Com o banco de volta, a falha de credencial continua 401 (não vira 500). doReturn: o when() chamaria o
        // dublê, que ainda lança a exceção.
        doReturn(Optional.empty()).when(loadAuthenticatedUser).load(anyString(), anyString());
        expectUnauthorized(mockMvc.perform(get("/employees").header(HttpHeaders.AUTHORIZATION, validBearer())));
    }

    // Dúvida 1 = A: rota inexistente sem token -> 401 (com token válido, o 404 do UnknownRouteTest)
    @Test
    void unknownRouteWithoutTokenReturns401() throws Exception {
        expectUnauthorized(mockMvc.perform(get("/inexistente")));
        mockMvc.perform(get("/inexistente").header(HttpHeaders.AUTHORIZATION, validBearer()))
            .andExpect(status().isNotFound());
    }
}
