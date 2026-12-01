package com.user.adminserver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.CookieManager;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.web.context.support.StandardServletEnvironment;

/**
 * Subida do Admin com e sem as credenciais (spec 006, T12; R006-07 CA-05, R006-11 CA-01 e CA-02).
 *
 * <p>Cada teste sobe o Admin de verdade ({@link SpringApplicationBuilder}, servidor em porta aleatória) num ambiente
 * <b>sem as variáveis de ambiente do sistema</b>: assim o resultado não depende do que estiver definido na máquina ou
 * no CI, e só valem as propriedades fictícias passadas pelo próprio teste.
 */
@ExtendWith(OutputCaptureExtension.class)
class AdminStartupTest {

    private static final String GENERATED_PASSWORD_LOG = "Using generated security password";

    @Test
    void failsWithoutCredentialsNamingTheVariable(CapturedOutput output) {
        Map<String, Object> properties = technicalCredential();

        Throwable failure = startExpectingFailure(properties);

        assertThat(rootMessage(failure))
            .contains("ADMIN_SERVER_USERNAME")
            .contains("ADMIN_SERVER_PASSWORD");
        assertNoSecrets(output.getAll());
    }

    @Test
    void failsWithOnlyOneCredential(CapturedOutput output) {
        Map<String, Object> onlyUsername = technicalCredential();
        onlyUsername.put("ADMIN_SERVER_USERNAME", TestCredentials.PANEL_USERNAME);
        assertThat(rootMessage(startExpectingFailure(onlyUsername)))
            .startsWith("ADMIN_SERVER_PASSWORD ")
            .doesNotContain(TestCredentials.PANEL_USERNAME);

        Map<String, Object> onlyPassword = technicalCredential();
        onlyPassword.put("ADMIN_SERVER_PASSWORD", TestCredentials.PANEL_PASSWORD);
        assertThat(rootMessage(startExpectingFailure(onlyPassword)))
            .startsWith("ADMIN_SERVER_USERNAME ")
            .doesNotContain(TestCredentials.PANEL_PASSWORD);

        assertNoSecrets(output.getAll());
    }

    @Test
    void failsWithShortPassword(CapturedOutput output) {
        String shortPassword = "Curta-11chr";
        Map<String, Object> properties = technicalCredential();
        properties.put("ADMIN_SERVER_USERNAME", TestCredentials.PANEL_USERNAME);
        properties.put("ADMIN_SERVER_PASSWORD", shortPassword);

        Throwable failure = startExpectingFailure(properties);

        assertThat(rootMessage(failure))
            .isEqualTo(AdminSecurityProperties.SHORT_PASSWORD_MESSAGE)
            .doesNotContain(shortPassword);
        assertThat(output.getAll()).doesNotContain(shortPassword);
        assertNoSecrets(output.getAll());
    }

    @Test
    void failsWithoutTechnicalCredentialNamingTheVariable(CapturedOutput output) {
        Map<String, Object> withoutBoth = panelCredential();
        assertThat(fullMessage(startExpectingFailure(withoutBoth))).contains("APP_SECURITY_ACTUATOR_");

        Map<String, Object> withoutUsername = panelCredential();
        withoutUsername.put("APP_SECURITY_ACTUATOR_PASSWORD", TestCredentials.TECHNICAL_PASSWORD);
        assertThat(fullMessage(startExpectingFailure(withoutUsername)))
            .contains("APP_SECURITY_ACTUATOR_USERNAME")
            .doesNotContain(TestCredentials.TECHNICAL_PASSWORD);

        Map<String, Object> withoutPassword = panelCredential();
        withoutPassword.put("APP_SECURITY_ACTUATOR_USERNAME", TestCredentials.TECHNICAL_USERNAME);
        assertThat(fullMessage(startExpectingFailure(withoutPassword)))
            .contains("APP_SECURITY_ACTUATOR_PASSWORD");

        assertNoSecrets(output.getAll());
    }

    /**
     * Subida completa: sem senha gerada pelo Spring Security e sem segredo no log, inclusive depois de o Admin
     * consultar a "API" (um servidor HTTP falso local que responde ao {@code health}) e de um login no painel.
     */
    @Test
    void noGeneratedSecurityPasswordAndNoSecretsInLog(CapturedOutput output) throws Exception {
        CountDownLatch healthChecked = new CountDownLatch(1);
        HttpServer fakeApi = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fakeApi.createContext("/actuator/health", exchange -> {
            byte[] body = "{\"status\":\"UP\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
            healthChecked.countDown();
        });
        fakeApi.start();
        try {
            Map<String, Object> properties = panelCredential();
            properties.putAll(technicalCredential());
            properties.put("USER_API_URL", "http://127.0.0.1:" + fakeApi.getAddress().getPort());

            try (ConfigurableApplicationContext context = builder(properties).run()) {
                assertThat(healthChecked.await(30, TimeUnit.SECONDS)).as("o Admin consultou o health").isTrue();
                int port = context.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
                loginWithWrongAndRightPassword(port);
            }
        } finally {
            fakeApi.stop(0);
        }

        assertThat(output.getAll()).doesNotContain(GENERATED_PASSWORD_LOG);
        assertNoSecrets(output.getAll());
    }

    /** Tentativa recusada e login certo no painel, por HTTP real, para que o log das duas entre na verificação. */
    private static void loginWithWrongAndRightPassword(int port) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
            .cookieHandler(new CookieManager())
            .connectTimeout(Duration.ofSeconds(5))
            .build();
        String base = "http://127.0.0.1:" + port;
        // GET /login cria o cookie XSRF-TOKEN; o valor vai no campo _csrf do formulário.
        client.send(HttpRequest.newBuilder(URI.create(base + "/login")).GET().build(),
            HttpResponse.BodyHandlers.discarding());
        String csrf = ((CookieManager) client.cookieHandler().orElseThrow()).getCookieStore().getCookies()
            .stream().filter(c -> c.getName().equals("XSRF-TOKEN")).findFirst().orElseThrow().getValue();
        List<Integer> statuses = new ArrayList<>();
        for (String password : new String[] {"Senha-Errada-Ficticia-1", TestCredentials.PANEL_PASSWORD}) {
            String form = "username=" + TestCredentials.PANEL_USERNAME + "&password=" + password + "&_csrf=" + csrf;
            statuses.add(client.send(HttpRequest.newBuilder(URI.create(base + "/login"))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build(),
                HttpResponse.BodyHandlers.discarding()).statusCode());
        }
        assertThat(statuses).containsExactly(302, 302);
    }

    private static Map<String, Object> panelCredential() {
        Map<String, Object> properties = new HashMap<>();
        properties.put("ADMIN_SERVER_USERNAME", TestCredentials.PANEL_USERNAME);
        properties.put("ADMIN_SERVER_PASSWORD", TestCredentials.PANEL_PASSWORD);
        return properties;
    }

    private static Map<String, Object> technicalCredential() {
        Map<String, Object> properties = new HashMap<>();
        properties.put("APP_SECURITY_ACTUATOR_USERNAME", TestCredentials.TECHNICAL_USERNAME);
        properties.put("APP_SECURITY_ACTUATOR_PASSWORD", TestCredentials.TECHNICAL_PASSWORD);
        return properties;
    }

    private static SpringApplicationBuilder builder(Map<String, Object> properties) {
        Map<String, Object> all = new HashMap<>(properties);
        all.putIfAbsent("USER_API_URL", TestCredentials.UNREACHABLE_API_URL);
        all.put("server.port", "0");
        return new SpringApplicationBuilder(AdminServerApplication.class)
            .web(WebApplicationType.SERVLET)
            .environment(new EnvironmentWithoutSystemVariables())
            .properties(all);
    }

    private static Throwable startExpectingFailure(Map<String, Object> properties) {
        Throwable failure = catchThrowable(() -> {
            try (ConfigurableApplicationContext ignored = builder(properties).run()) {
                // Não deveria subir.
            }
        });
        assertThat(failure).as("a subida deveria falhar").isNotNull();
        return failure;
    }

    private static String rootMessage(Throwable failure) {
        Throwable root = failure;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root.getMessage();
    }

    /** Mensagens de toda a cadeia de causas. */
    private static String fullMessage(Throwable failure) {
        StringBuilder messages = new StringBuilder();
        for (Throwable t = failure; t != null; t = t.getCause()) {
            messages.append(t.getMessage()).append('\n');
        }
        return messages.toString();
    }

    private static void assertNoSecrets(String log) {
        String technicalBasic = Base64.getEncoder().encodeToString(
            (TestCredentials.TECHNICAL_USERNAME + ":" + TestCredentials.TECHNICAL_PASSWORD)
                .getBytes(StandardCharsets.UTF_8));
        assertThat(log)
            .doesNotContain(TestCredentials.PANEL_PASSWORD)
            .doesNotContain(TestCredentials.TECHNICAL_PASSWORD)
            .doesNotContain(technicalBasic)
            .doesNotContainIgnoringCase("Authorization")
            .doesNotContain("$2a$")
            .doesNotContain("$2b$")
            .doesNotContain(GENERATED_PASSWORD_LOG);
    }

    /** Ambiente servlet sem a fonte de variáveis de ambiente do sistema operacional. */
    private static final class EnvironmentWithoutSystemVariables extends StandardServletEnvironment {

        @Override
        protected void customizePropertySources(MutablePropertySources propertySources) {
            super.customizePropertySources(propertySources);
            propertySources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        }
    }
}
