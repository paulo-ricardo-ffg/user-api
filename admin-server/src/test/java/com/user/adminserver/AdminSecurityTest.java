package com.user.adminserver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Login do painel por formulário, logout e CSRF (spec 006, T11; R006-07 CA-01 a CA-04 e CA-06).
 */
@SpringBootTest(properties = {
    TestCredentials.PANEL_USERNAME_PROPERTY,
    TestCredentials.PANEL_PASSWORD_PROPERTY,
    TestCredentials.TECHNICAL_USERNAME_PROPERTY,
    TestCredentials.TECHNICAL_PASSWORD_PROPERTY,
    TestCredentials.UNREACHABLE_API_PROPERTY
})
@AutoConfigureMockMvc
class AdminSecurityTest {

    private static final String LOGIN_URL = "http://localhost/login";

    @Autowired
    private MockMvc mvc;

    @Test
    void rootRedirectsToLogin() throws Exception {
        mvc.perform(get("/").accept(MediaType.TEXT_HTML))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl(LOGIN_URL))
            .andExpect(unauthenticated());
    }

    /** A API interna do painel ({@code /instances}, {@code /applications}) não entrega dados sem login. */
    @Test
    void instancesApiRequiresLogin() throws Exception {
        for (String path : new String[] {"/instances", "/applications", "/instances/events"}) {
            MvcResult result = mvc.perform(get(path).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl(LOGIN_URL))
                .andReturn();
            assertThat(result.getResponse().getContentAsString()).as(path).doesNotContain("user-api");
        }
    }

    @Test
    void loginPageIsPublic() throws Exception {
        mvc.perform(get("/login").accept(MediaType.TEXT_HTML))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
            .andExpect(unauthenticated());
    }

    /**
     * Credencial errada volta à página de login com {@code ?error}. A página do SBA mostra só a mensagem genérica
     * {@code login.error.invalid_username_or_password} (texto montado pelo JavaScript a partir do parâmetro), sem
     * dizer se o erro foi no usuário ou na senha.
     */
    @Test
    void wrongCredentialsShowGenericError() throws Exception {
        mvc.perform(formLogin("/login").user(TestCredentials.PANEL_USERNAME).password("Senha-Errada-Ficticia-1"))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/login?error"))
            .andExpect(unauthenticated());

        String page = mvc.perform(get("/login").param("error", "").accept(MediaType.TEXT_HTML))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        assertThat(page)
            .doesNotContain(TestCredentials.PANEL_USERNAME)
            .doesNotContain("Senha-Errada-Ficticia-1")
            .doesNotContain("Bad credentials");
    }

    @Test
    void unknownUserAndWrongPasswordLookTheSame() throws Exception {
        MvcResult unknownUser = mvc.perform(formLogin("/login").user("usuario-inexistente")
                .password(TestCredentials.PANEL_PASSWORD))
            .andExpect(unauthenticated())
            .andReturn();
        MvcResult wrongPassword = mvc.perform(formLogin("/login").user(TestCredentials.PANEL_USERNAME)
                .password("Senha-Errada-Ficticia-1"))
            .andExpect(unauthenticated())
            .andReturn();

        assertThat(unknownUser.getResponse().getStatus()).isEqualTo(wrongPassword.getResponse().getStatus());
        assertThat(unknownUser.getResponse().getRedirectedUrl())
            .isEqualTo(wrongPassword.getResponse().getRedirectedUrl())
            .isEqualTo("/login?error");
        assertThat(unknownUser.getResponse().getContentAsString())
            .isEqualTo(wrongPassword.getResponse().getContentAsString());
    }

    @Test
    void validLoginGrantsAccess() throws Exception {
        MockHttpSession session = login();

        mvc.perform(get("/applications").session(session).accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(authenticated().withUsername(TestCredentials.PANEL_USERNAME).withRoles("ADMIN_UI"));
        mvc.perform(get("/").session(session).accept(MediaType.TEXT_HTML))
            .andExpect(status().isOk());
    }

    @Test
    void logoutRequiresLoginAgain() throws Exception {
        MockHttpSession session = login();

        mvc.perform(post("/logout").session(session).with(csrf()))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/login?logout"))
            .andExpect(unauthenticated());

        mvc.perform(get("/").session(session).accept(MediaType.TEXT_HTML))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl(LOGIN_URL))
            .andExpect(unauthenticated());
    }

    @Test
    void loginWithoutCsrfIsRejected() throws Exception {
        mvc.perform(post("/login")
                .param("username", TestCredentials.PANEL_USERNAME)
                .param("password", TestCredentials.PANEL_PASSWORD))
            .andExpect(status().isForbidden())
            .andExpect(unauthenticated());
    }

    @Test
    void logoutWithoutCsrfIsRejected() throws Exception {
        MockHttpSession session = login();

        mvc.perform(post("/logout").session(session))
            .andExpect(status().isForbidden());

        // A sessão continua autenticada: o logout sem token não teve efeito.
        mvc.perform(get("/applications").session(session).accept(MediaType.APPLICATION_JSON))
            .andExpect(status().isOk())
            .andExpect(authenticated().withUsername(TestCredentials.PANEL_USERNAME));
    }

    /** Faz o login com a credencial fictícia (com CSRF) e devolve a sessão autenticada. */
    private MockHttpSession login() throws Exception {
        MvcResult result = mvc.perform(formLogin("/login")
                .user(TestCredentials.PANEL_USERNAME)
                .password(TestCredentials.PANEL_PASSWORD))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/"))
            .andExpect(authenticated().withUsername(TestCredentials.PANEL_USERNAME))
            .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        return session;
    }
}
