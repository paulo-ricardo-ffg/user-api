package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.user.userapi.support.ProgrammaticStartup;
import com.user.userapi.support.TestJwtKeys;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T07 (spec 006): subida da API conforme a credencial técnica do Actuator (R006-05 CA-02 a CA-05, R006-11 CA-01).
 *
 * <p>Cada subida é programática ({@link ProgrammaticStartup}), com servidor web real (a cadeia do Actuator só existe
 * em aplicação servlet) e banco novo. As falhas são conferidas na saída capturada e na cadeia de mensagens da exceção.
 * As mensagens esperadas vêm da tabela do design ("Propriedades e validação da credencial técnica"). Credenciais
 * fictícias, só em memória.
 *
 * <p>Os testes exigem que as variáveis de ambiente reais da credencial técnica não estejam definidas na máquina de
 * teste; isso é conferido explicitamente (falha clara, nunca teste ignorado).
 */
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class ActuatorStartupIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final String USERNAME_VARIABLE = "APP_SECURITY_ACTUATOR_USERNAME";
    private static final String PASSWORD_VARIABLE = "APP_SECURITY_ACTUATOR_PASSWORD";
    private static final String MISSING_PASSWORD = PASSWORD_VARIABLE + " não está definida, mas " + USERNAME_VARIABLE
        + " está. Defina as duas ou nenhuma.";
    private static final String MISSING_USERNAME = USERNAME_VARIABLE + " não está definida, mas " + PASSWORD_VARIABLE
        + " está. Defina as duas ou nenhuma.";
    private static final String SHORT_PASSWORD = PASSWORD_VARIABLE + " deve ter no mínimo 12 caracteres.";

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10)).build();

    private ProgrammaticStartup startup;

    @BeforeEach
    void setUp() {
        startup = new ProgrammaticStartup(POSTGRES);
        assertThat(System.getenv(USERNAME_VARIABLE)).as("pré-condição: %s não definida no ambiente do teste",
            USERNAME_VARIABLE).isNull();
        assertThat(System.getenv(PASSWORD_VARIABLE)).as("pré-condição: %s não definida no ambiente do teste",
            PASSWORD_VARIABLE).isNull();
    }

    // R006-05 CA-02 (Dúvida 4 = A): sem credencial a API sobe; só o status do health é público; qualquer Basic → 401
    @Test
    void startsWithoutCredentialAndOnlyStatusIsPublic() throws Exception {
        try (ConfigurableApplicationContext context = ProgrammaticStartup.run(WebApplicationType.SERVLET,
            baseArgs())) {
            int port = ProgrammaticStartup.localPort(context);

            HttpResponse<String> health = get(port, "/actuator/health", null);
            assertThat(health.statusCode()).isEqualTo(200);
            assertThat(health.body()).isEqualTo("{\"status\":\"UP\"}");

            // Qualquer credencial Basic falha (repositório vazio); o health continua só com o status
            String anyBasic = basic("tecnico-ficticio", "Senha-Tecnica-Ficticia-" + UUID.randomUUID());
            assertThat(get(port, "/actuator/health", anyBasic).body()).isEqualTo("{\"status\":\"UP\"}");
            for (String path : List.of("/actuator", "/actuator/metrics", "/actuator/info", "/actuator/health/db")) {
                for (String credential : new String[] {null, anyBasic, basic("", "")}) {
                    HttpResponse<String> response = get(port, path, credential);
                    assertThat(response.statusCode()).as("status de %s", path).isEqualTo(401);
                    assertThat(response.headers().firstValue("WWW-Authenticate")).hasValue("Basic realm=\"actuator\"");
                }
            }
        }
    }

    // R006-05 CA-03: só o usuário (ou só a senha) → a subida falha citando a variável ausente
    @Test
    void partialConfigurationFailsNamingTheVariable(CapturedOutput output) {
        List<String> onlyUsername = baseArgs();
        onlyUsername.add("--app.security.actuator.username=tecnico-ficticio");
        int mark = output.getAll().length();
        String failure = failureOf(onlyUsername);
        assertThat(failure).contains(MISSING_PASSWORD);
        assertThat(output.getAll().substring(mark)).contains(MISSING_PASSWORD);

        List<String> onlyPassword = baseArgs();
        onlyPassword.add("--app.security.actuator.password=Senha-Tecnica-Ficticia-" + UUID.randomUUID());
        mark = output.getAll().length();
        failure = failureOf(onlyPassword);
        assertThat(failure).contains(MISSING_USERNAME);
        assertThat(output.getAll().substring(mark)).contains(MISSING_USERNAME);
    }

    // R006-05 CA-04: senha com menos de 12 caracteres → a subida falha citando a variável
    @Test
    void shortPasswordFailsNamingTheVariable(CapturedOutput output) {
        List<String> args = baseArgs();
        args.add("--app.security.actuator.username=tecnico-ficticio");
        args.add("--app.security.actuator.password=Curta-Fic01");
        int mark = output.getAll().length();

        String failure = failureOf(args);

        assertThat(failure).contains(SHORT_PASSWORD);
        assertThat(output.getAll().substring(mark)).contains(SHORT_PASSWORD);
    }

    // R006-05 CA-03 a CA-05: nenhuma falha de subida mostra o usuário ou a senha configurados
    @Test
    void failureLogNeverContainsValues(CapturedOutput output) {
        String username = "usuario-ficticio-" + UUID.randomUUID();
        String shortPassword = "Fic-" + UUID.randomUUID().toString().substring(0, 6);
        String password = "Senha-Tecnica-Ficticia-" + UUID.randomUUID();
        String longPassword = "Longa-Ficticia-" + UUID.randomUUID() + "-" + UUID.randomUUID();
        List<List<String>> invalid = List.of(
            List.of("--app.security.actuator.username=" + username),
            List.of("--app.security.actuator.password=" + password),
            List.of("--app.security.actuator.username=" + username, "--app.security.actuator.password=" + shortPassword),
            List.of("--app.security.actuator.username=" + username, "--app.security.actuator.password=" + longPassword),
            List.of("--app.security.actuator.username=" + username + ":x", "--app.security.actuator.password=" + password));
        StringBuilder failures = new StringBuilder();
        int mark = output.getAll().length();
        for (List<String> extra : invalid) {
            List<String> args = baseArgs();
            args.addAll(extra);
            failures.append(failureOf(args));
        }
        String log = output.getAll().substring(mark);

        assertThat(failures.toString()).contains(USERNAME_VARIABLE).contains(PASSWORD_VARIABLE);
        assertThat(log).contains(PASSWORD_VARIABLE).contains(USERNAME_VARIABLE);
        for (String value : List.of(username, shortPassword, password, longPassword)) {
            assertThat(log.contains(value)).as("valor no log (omitido)").isFalse();
            assertThat(failures.toString().contains(value)).as("valor na exceção (omitido)").isFalse();
        }
    }

    // R006-11 CA-01: com ou sem credencial técnica, o Spring Security não gera senha padrão
    @Test
    void noGeneratedSecurityPassword(CapturedOutput output) throws Exception {
        String password = "Senha-Tecnica-Ficticia-" + UUID.randomUUID();
        List<String> withCredential = baseArgs();
        withCredential.add("--app.security.actuator.username=tecnico-ficticio");
        withCredential.add("--app.security.actuator.password=" + password);
        int mark = output.getAll().length();

        try (ConfigurableApplicationContext context = ProgrammaticStartup.run(WebApplicationType.SERVLET,
            withCredential)) {
            HttpResponse<String> metrics = get(ProgrammaticStartup.localPort(context), "/actuator/metrics",
                basic("tecnico-ficticio", password));
            assertThat(metrics.statusCode()).isEqualTo(200);
        }
        try (ConfigurableApplicationContext context = ProgrammaticStartup.run(WebApplicationType.SERVLET,
            baseArgs())) {
            assertThat(get(ProgrammaticStartup.localPort(context), "/actuator/health", null).statusCode())
                .isEqualTo(200);
        }

        String log = output.getAll().substring(mark);
        // As duas subidas aconteceram (o log cobre a inicialização inteira)
        assertThat(log.split("Tomcat started on port", -1)).hasSize(3);
        assertThat(log).doesNotContain("Using generated security password");
        assertThat(log.contains(password)).as("senha técnica no log (valor omitido)").isFalse();
    }

    // ---- apoio ----

    /** Banco novo, chave do JWT e senha inicial do ADMIN; nada da credencial técnica. */
    private List<String> baseArgs() {
        List<String> args = new ArrayList<>(startup.databaseArgs(startup.newDatabase()));
        args.add("--app.security.jwt.private-key=" + TestJwtKeys.privateKeyBase64());
        args.add("--app.security.admin.initial-password=Senha-Ficticia-Admin-" + UUID.randomUUID());
        return args;
    }

    /** Sobe a aplicação esperando falha; devolve as mensagens de toda a cadeia de causas da exceção. */
    private static String failureOf(List<String> args) {
        Throwable thrown = catchThrowable(() -> ProgrammaticStartup.run(WebApplicationType.SERVLET, args).close());
        assertThat(thrown).as("a subida deveria falhar").isNotNull();
        StringBuilder messages = new StringBuilder();
        for (Throwable current = thrown; current != null; current = current.getCause()) {
            messages.append(current.getClass().getName()).append(": ").append(current.getMessage()).append('\n');
            if (current.getCause() == current) {
                break;
            }
        }
        return messages.toString();
    }

    private HttpResponse<String> get(int port, String path, String authorization) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .timeout(Duration.ofSeconds(30)).GET();
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String basic(String username, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((username + ":" + password)
            .getBytes(StandardCharsets.UTF_8));
    }
}
