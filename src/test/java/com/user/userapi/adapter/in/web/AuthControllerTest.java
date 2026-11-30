package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebSecurityTestConfiguration.ADMIN;
import static com.user.userapi.adapter.in.web.WebSecurityTestConfiguration.NOW;
import static com.user.userapi.adapter.in.web.WebSecurityTestConfiguration.validBearer;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectBadRequest;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectOnlyFieldError;
import static com.user.userapi.adapter.in.web.WebTestSupport.expectProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.user.userapi.application.account.ChangePasswordCommand;
import com.user.userapi.application.account.CurrentPasswordMismatchException;
import com.user.userapi.application.account.InvalidCredentialsException;
import com.user.userapi.application.account.InvalidNewPasswordException;
import com.user.userapi.application.account.InvalidRefreshTokenException;
import com.user.userapi.application.account.IssuedTokens;
import com.user.userapi.application.account.LoginCommand;
import com.user.userapi.application.account.PasswordChangeRequiredException;
import com.user.userapi.application.account.SessionNoLongerValidException;
import com.user.userapi.application.account.port.in.ChangePasswordUseCase;
import com.user.userapi.application.account.port.in.LoginUseCase;
import com.user.userapi.application.account.port.in.LogoutUseCase;
import com.user.userapi.application.account.port.in.RefreshSessionUseCase;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * T17: contrato das rotas {@code /auth} com a cadeia real do Spring Security ({@link WebSecurityTestConfiguration}) e
 * os casos de uso simulados (R002-05, R002-06, R002-10, R002-15, R002-16, R002-18, R002-19, R002-23, R002-24).
 *
 * <p>Os textos esperados vêm do design 002 ("Textos fixos"), não do código. Senhas e tokens são fictícios.
 */
@WebMvcTest(AuthController.class)
@Import(WebSecurityTestConfiguration.class)
@TestPropertySource(properties = "app.employee.email-domain=itau-unibanco.com.br")
class AuthControllerTest {

    private static final String UNAUTHORIZED_TITLE = "Não autenticado";
    private static final String LOGIN_FAILED_DETAIL = "Funcional ou senha inválidos.";
    private static final String REFRESH_FAILED_DETAIL = "Sessão inválida ou expirada. Faça login novamente.";
    private static final String SESSION_INVALID_DETAIL = "Autenticação ausente, inválida ou expirada.";
    private static final String FORBIDDEN_TITLE = "Acesso negado";
    private static final String REFRESH_FORBIDDEN_DETAIL =
        "A troca de senha é obrigatória. Faça login novamente e troque a senha.";

    private static final String PASSWORD = "senha-ficticia-123";
    private static final String NEW_PASSWORD = "nova-senha-ficticia-456";
    private static final String ACCESS_TOKEN = "eyJ.access-token-ficticio.assinatura";
    private static final String REFRESH_TOKEN = "refresh-token-ficticio-0123456789abcdefghijk";
    private static final String NEW_REFRESH_TOKEN = "refresh-token-ficticio-novo-0123456789abcdef";
    private static final Instant SESSION_END = Instant.parse("2026-11-30T14:00:00Z");
    private static final IssuedTokens TOKENS = new IssuedTokens(ACCESS_TOKEN, NOW.plus(Duration.ofMinutes(15)),
        REFRESH_TOKEN, SESSION_END, false);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LoginUseCase loginUseCase;

    @MockitoBean
    private RefreshSessionUseCase refreshSessionUseCase;

    @MockitoBean
    private LogoutUseCase logoutUseCase;

    @MockitoBean
    private ChangePasswordUseCase changePasswordUseCase;

    private ResultActions postJson(String path, String json) throws Exception {
        return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions postJsonAuthenticated(String path, String json) throws Exception {
        return mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, validBearer())
            .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String loginJson(String id, String password) {
        return "{\"id\": \"" + id + "\", \"password\": \"" + password + "\"}";
    }

    private static String changeJson(String current, String newPassword) {
        return "{\"currentPassword\": \"" + current + "\", \"newPassword\": \"" + newPassword + "\"}";
    }

    /** Resposta de tokens: corpo do contrato, {@code no-store}, sem cookie (R002-05 CA-01, CA-02, R002-23). */
    private static void expectTokens(ResultActions result, String refreshToken, boolean changeRequired)
        throws Exception {
        result.andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
            .andExpect(jsonPath("$.accessToken").value(ACCESS_TOKEN))
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.expiresIn").value(900))
            .andExpect(jsonPath("$.refreshToken").value(refreshToken))
            .andExpect(jsonPath("$.sessionExpiresAt").value("2026-11-30T14:00:00Z"))
            .andExpect(jsonPath("$.passwordChangeRequired").value(changeRequired))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
            .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        MockHttpServletResponse response = result.andReturn().getResponse();
        assertThat(response.getCookies()).isEmpty();
        assertThat(result.andReturn().getRequest().getSession(false)).isNull();
    }

    /** 401 dos casos de uso: textos fixos, {@code WWW-Authenticate: Bearer}, sem tokens nem {@code errors}. */
    private static void expectUnauthorized(ResultActions result, String detail) throws Exception {
        expectProblem(result, 401);
        result.andExpect(jsonPath("$.title").value(UNAUTHORIZED_TITLE))
            .andExpect(jsonPath("$.detail").value(detail))
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.accessToken").doesNotExist())
            .andExpect(jsonPath("$.refreshToken").doesNotExist())
            .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
    }

    /** Nenhuma senha ou token da requisição volta na resposta (R002-24 CA-01). */
    private static void expectNoSecretsEchoed(ResultActions result, String... secrets) throws Exception {
        for (String secret : secrets) {
            result.andExpect(content().string(not(containsString(secret))));
        }
    }

    // ---- Login ----

    // R002-05 CA-01, CA-02: 200 com os tokens no corpo, Cache-Control no-store e sem Set-Cookie
    @Test
    void loginReturnsTokensWithNoStoreAndNoCookie() throws Exception {
        when(loginUseCase.login(any())).thenReturn(TOKENS);

        expectTokens(postJson("/auth/login", loginJson("123456789", PASSWORD)), REFRESH_TOKEN, false);

        verify(loginUseCase).login(new LoginCommand("123456789", PASSWORD));
    }

    // R002-19 CA-05 (parte web): login de conta com troca obrigatória informa o indicador no corpo
    @Test
    void loginInformsPasswordChangeRequired() throws Exception {
        when(loginUseCase.login(any())).thenReturn(new IssuedTokens(ACCESS_TOKEN, NOW.plus(Duration.ofMinutes(15)),
            REFRESH_TOKEN, SESSION_END, true));

        expectTokens(postJson("/auth/login", loginJson("123456789", PASSWORD)), REFRESH_TOKEN, true);
    }

    // R002-07 CA-02 (parte web): expiresIn acompanha a expiração do access token, menor perto do fim da sessão
    @Test
    void expiresInFollowsAccessTokenExpiry() throws Exception {
        when(loginUseCase.login(any())).thenReturn(new IssuedTokens(ACCESS_TOKEN, NOW.plus(Duration.ofSeconds(42)),
            REFRESH_TOKEN, NOW.plus(Duration.ofSeconds(42)), false));

        postJson("/auth/login", loginJson("123456789", PASSWORD))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.expiresIn").value(42));
    }

    static Stream<Arguments> invalidLoginBodies() {
        return Stream.of(
            Arguments.of("JSON malformado", "{\"id\": \"123456789\", \"password\": "),
            Arguments.of("corpo vazio", ""),
            Arguments.of("não é objeto", "[]"),
            Arguments.of("propriedade desconhecida", "{\"id\": \"123456789\", \"password\": \"x\", \"role\": \"ADMIN\"}"),
            Arguments.of("sem id", "{\"password\": \"" + PASSWORD + "\"}"),
            Arguments.of("sem senha", "{\"id\": \"123456789\"}"),
            Arguments.of("objeto vazio", "{}"),
            Arguments.of("id nulo", "{\"id\": null, \"password\": \"" + PASSWORD + "\"}"));
    }

    // R002-05 CA-03: corpo malformado, vazio, com propriedade desconhecida ou campo ausente -> 400, sem chamar o login
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidLoginBodies")
    void invalidLoginBodyReturns400(String description, String json) throws Exception {
        ResultActions result = postJson("/auth/login", json);

        expectBadRequest(result);
        result.andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
            .andExpect(jsonPath("$.accessToken").doesNotExist());
        expectNoSecretsEchoed(result, PASSWORD);
        verifyNoInteractions(loginUseCase);
    }

    // R002-05 CA-03: o campo ausente é apontado em errors
    @Test
    void missingLoginFieldsAreReportedByName() throws Exception {
        postJson("/auth/login", "{}")
            .andExpect(jsonPath("$.errors[*].field", hasItem("id")))
            .andExpect(jsonPath("$.errors[*].field", hasItem("password")));
        expectOnlyFieldError(postJson("/auth/login", "{\"id\": \"123456789\"}"), "password");
    }

    // R002-06 CA-01, CA-02, CA-04: todos os casos de falha (o caso de uso lança a mesma exceção) dão respostas
    // idênticas; senha curta, longa ou com mais de 72 bytes e funcional malformada não são validadas na web
    @Test
    void loginFailuresAreIdentical() throws Exception {
        when(loginUseCase.login(any())).thenThrow(new InvalidCredentialsException());
        List<String> bodies = List.of(
            loginJson("999999999", PASSWORD),                // funcional inexistente
            loginJson("abc", PASSWORD),                      // formato inválido
            loginJson("012345678", PASSWORD),                // formato inválido (zero à esquerda)
            loginJson("123456789", "senha-errada-123"),      // senha errada, conta inativa ou bloqueada
            loginJson("123456789", "curta"),                 // menos de 12 caracteres (R002-06 CA-04)
            loginJson("123456789", "x".repeat(65)),          // mais de 64 caracteres
            loginJson("123456789", "é".repeat(40)),          // mais de 72 bytes
            loginJson("", ""));                              // vazios, mas presentes

        List<MvcResult> results = new ArrayList<>();
        for (String body : bodies) {
            ResultActions result = postJson("/auth/login", body);
            expectUnauthorized(result, LOGIN_FAILED_DETAIL);
            results.add(result.andReturn());
        }

        MockHttpServletResponse first = results.get(0).getResponse();
        for (MvcResult result : results) {
            MockHttpServletResponse response = result.getResponse();
            assertThat(response.getStatus()).isEqualTo(first.getStatus());
            assertThat(response.getContentAsString()).isEqualTo(first.getContentAsString());
            assertThat(response.getContentType()).isEqualTo(first.getContentType());
            assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE))
                .isEqualTo(first.getHeader(HttpHeaders.WWW_AUTHENTICATE));
            assertThat(response.getHeader(HttpHeaders.CACHE_CONTROL))
                .isEqualTo(first.getHeader(HttpHeaders.CACHE_CONTROL));
            assertThat(response.getHeaderNames()).containsExactlyInAnyOrderElementsOf(first.getHeaderNames());
            assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).isNull();
            assertThat(response.getContentAsString()).doesNotContain(PASSWORD).doesNotContain("senha-errada");
        }
        verify(loginUseCase).login(new LoginCommand("abc", PASSWORD));
        verify(loginUseCase).login(new LoginCommand("123456789", "curta"));
    }

    // ---- Refresh ----

    // R002-10 CA-01, R002-23: o refresh devolve o novo par de tokens com no-store
    @Test
    void refreshReturnsNewTokensWithNoStore() throws Exception {
        when(refreshSessionUseCase.refresh(REFRESH_TOKEN)).thenReturn(new IssuedTokens(ACCESS_TOKEN,
            NOW.plus(Duration.ofMinutes(15)), NEW_REFRESH_TOKEN, SESSION_END, false));

        expectTokens(postJson("/auth/refresh", "{\"refreshToken\": \"" + REFRESH_TOKEN + "\"}"),
            NEW_REFRESH_TOKEN, false);

        verify(refreshSessionUseCase).refresh(REFRESH_TOKEN);
    }

    // R002-10 CA-02: token inexistente, usado, de sessão revogada/expirada ou de conta inativa -> 401 genérico
    @Test
    void refreshInvalidReturns401() throws Exception {
        when(refreshSessionUseCase.refresh(anyString())).thenThrow(new InvalidRefreshTokenException());

        ResultActions result = postJson("/auth/refresh", "{\"refreshToken\": \"" + REFRESH_TOKEN + "\"}");

        expectUnauthorized(result, REFRESH_FAILED_DETAIL);
        expectNoSecretsEchoed(result, REFRESH_TOKEN);
        assertThat(result.andReturn().getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();
    }

    // R002-10 (corpo): refresh sem o campo, malformado ou com propriedade desconhecida -> 400
    @Test
    void invalidRefreshBodyReturns400() throws Exception {
        expectOnlyFieldError(postJson("/auth/refresh", "{}"), "refreshToken");
        expectBadRequest(postJson("/auth/refresh", ""));
        expectBadRequest(postJson("/auth/refresh", "{\"refreshToken\": "));
        expectBadRequest(postJson("/auth/refresh", "{\"refreshToken\": \"x\", \"sid\": \"y\"}"));
        verifyNoInteractions(refreshSessionUseCase);
    }

    // R002-19 CA-04: refresh com troca obrigatória -> 403 em Problem Details, sem tokens, com a orientação
    @Test
    void refreshDuringRequiredChangeReturns403() throws Exception {
        when(refreshSessionUseCase.refresh(anyString())).thenThrow(new PasswordChangeRequiredException());

        ResultActions result = postJson("/auth/refresh", "{\"refreshToken\": \"" + REFRESH_TOKEN + "\"}");

        expectProblem(result, 403);
        result.andExpect(jsonPath("$.title").value(FORBIDDEN_TITLE))
            .andExpect(jsonPath("$.detail").value(REFRESH_FORBIDDEN_DETAIL))
            .andExpect(jsonPath("$.errors").doesNotExist())
            .andExpect(jsonPath("$.accessToken").doesNotExist())
            .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
        expectNoSecretsEchoed(result, REFRESH_TOKEN);
    }

    // ---- Logout ----

    // R002-15 CA-01: logout com sessão válida -> 204 e o caso de uso recebe o usuário autenticado pela cadeia
    @Test
    void logoutReturns204() throws Exception {
        mockMvc.perform(post("/auth/logout").header(HttpHeaders.AUTHORIZATION, validBearer()))
            .andExpect(status().isNoContent())
            .andExpect(content().string(""));

        verify(logoutUseCase).logout(ADMIN);
    }

    // Design ("Contratos da API"): o corpo do logout é ignorado
    @Test
    void logoutIgnoresBody() throws Exception {
        mockMvc.perform(post("/auth/logout").header(HttpHeaders.AUTHORIZATION, validBearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"qualquer\": \"coisa\"}"))
            .andExpect(status().isNoContent());

        verify(logoutUseCase).logout(ADMIN);
    }

    // ---- Troca de senha ----

    // R002-16 CA-01, CA-06 (ADMIN): troca válida -> 204 e o caso de uso recebe o usuário e as duas senhas
    @Test
    void changePasswordReturns204() throws Exception {
        postJsonAuthenticated("/auth/change-password", changeJson(PASSWORD, NEW_PASSWORD))
            .andExpect(status().isNoContent())
            .andExpect(content().string(""));

        verify(changePasswordUseCase).changePassword(ADMIN, new ChangePasswordCommand(PASSWORD, NEW_PASSWORD));
    }

    // R002-16 CA-04: senha atual errada -> 400 com erro só no campo currentPassword
    @Test
    void changePasswordWrongCurrentReturns400OnCurrentPassword() throws Exception {
        doThrow(new CurrentPasswordMismatchException()).when(changePasswordUseCase).changePassword(any(), any());

        ResultActions result = postJsonAuthenticated("/auth/change-password", changeJson(PASSWORD, NEW_PASSWORD));

        expectOnlyFieldError(result, "currentPassword");
        result.andExpect(jsonPath("$.errors[0].message").value("Senha atual incorreta."));
        expectNoSecretsEchoed(result, PASSWORD, NEW_PASSWORD);
    }

    static Stream<Arguments> invalidNewPasswords() {
        return Stream.of(
            Arguments.of("11 caracteres", "a".repeat(11), "A senha deve ter pelo menos 12 caracteres."),
            Arguments.of("65 caracteres", "a".repeat(65), "A senha deve ter no máximo 64 caracteres."),
            Arguments.of("37 caracteres acentuados (74 bytes)", "é".repeat(37),
                "A senha deve ter no máximo 72 bytes em UTF-8 (caracteres acentuados e emojis ocupam mais de 1 byte)."));
    }

    // R002-16 CA-05, R002-18 CA-01, CA-03: nova senha fora das regras -> 400 em newPassword, sem chamar o caso de uso
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidNewPasswords")
    void changePasswordInvalidNewReturns400OnNewPassword(String description, String newPassword, String message)
        throws Exception {
        ResultActions result = postJsonAuthenticated("/auth/change-password", changeJson(PASSWORD, newPassword));

        expectOnlyFieldError(result, "newPassword");
        result.andExpect(jsonPath("$.errors[*].message", hasItem(message)));
        expectNoSecretsEchoed(result, PASSWORD, newPassword);
        verifyNoInteractions(changePasswordUseCase);
    }

    // R002-18 CA-04: nova senha igual à atual (detectada pelo caso de uso) -> 400 em newPassword
    @Test
    void changePasswordSameAsCurrentReturns400OnNewPassword() throws Exception {
        doThrow(InvalidNewPasswordException.sameAsCurrent()).when(changePasswordUseCase).changePassword(any(), any());

        ResultActions result = postJsonAuthenticated("/auth/change-password", changeJson(PASSWORD, PASSWORD));

        expectOnlyFieldError(result, "newPassword");
        result.andExpect(jsonPath("$.errors[0].message").value("A nova senha deve ser diferente da atual."));
        expectNoSecretsEchoed(result, PASSWORD);
    }

    // R002-18 CA-02: 12 e 64 caracteres ASCII são aceitos pela validação web
    @Test
    void changePasswordAcceptsBoundaryLengths() throws Exception {
        postJsonAuthenticated("/auth/change-password", changeJson(PASSWORD, "a".repeat(12)))
            .andExpect(status().isNoContent());
        postJsonAuthenticated("/auth/change-password", changeJson(PASSWORD, "a".repeat(64)))
            .andExpect(status().isNoContent());
    }

    // Corpo da troca: campos ausentes, propriedade desconhecida ou JSON malformado -> 400
    @Test
    void invalidChangePasswordBodyReturns400() throws Exception {
        ResultActions empty = postJsonAuthenticated("/auth/change-password", "{}");
        expectBadRequest(empty);
        empty.andExpect(jsonPath("$.errors[*].field", hasItem("currentPassword")))
            .andExpect(jsonPath("$.errors[*].field", hasItem("newPassword")));
        expectBadRequest(postJsonAuthenticated("/auth/change-password", ""));
        expectBadRequest(postJsonAuthenticated("/auth/change-password",
            "{\"currentPassword\": \"" + PASSWORD + "\", \"newPassword\": \"" + NEW_PASSWORD + "\", \"id\": \"1\"}"));
        verifyNoInteractions(changePasswordUseCase);
    }

    // R002-16 CA-08 e corridas com logout/bloqueio: sessão que deixou de valer no caso de uso -> 401 da cadeia
    @Test
    void changePasswordWithSessionNoLongerValidReturns401() throws Exception {
        doThrow(new SessionNoLongerValidException()).when(changePasswordUseCase).changePassword(any(), any());

        ResultActions result = postJsonAuthenticated("/auth/change-password", changeJson(PASSWORD, NEW_PASSWORD));

        expectUnauthorized(result, SESSION_INVALID_DETAIL);
        expectNoSecretsEchoed(result, PASSWORD, NEW_PASSWORD);
    }

    // R002-16 CA-07: sem token -> 401 da cadeia, sem chamar o caso de uso
    @Test
    void changePasswordWithoutTokenReturns401() throws Exception {
        ResultActions result = postJson("/auth/change-password", changeJson(PASSWORD, NEW_PASSWORD));

        expectUnauthorized(result, SESSION_INVALID_DETAIL);
        verifyNoInteractions(changePasswordUseCase);
    }

    // ---- Cache ----

    // R002-23 CA-01: sucesso do login e do refresh com Cache-Control no-store
    @Test
    void loginAndRefreshUseNoStore() throws Exception {
        when(loginUseCase.login(any())).thenReturn(TOKENS);
        when(refreshSessionUseCase.refresh(anyString())).thenReturn(TOKENS);

        postJson("/auth/login", loginJson("123456789", PASSWORD))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
        postJson("/auth/refresh", "{\"refreshToken\": \"" + REFRESH_TOKEN + "\"}")
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")));
    }
}
