package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.user.userapi.support.AuthFixtures;
import com.user.userapi.support.AuthHttp;
import com.user.userapi.support.TestSecurityProperties;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T05 (spec 006): Actuator protegido, ponta a ponta contra a aplicação real e PostgreSQL de Testcontainers (R006-01 a
 * R006-04, R006-05 CA-05, R006-11 CA-02). Os comportamentos esperados vêm do requirements e da tabela "Contratos da
 * API (Actuator)" do design, não do código.
 *
 * <p>A credencial técnica é fictícia, sorteada em memória por execução e registrada por {@code @DynamicPropertySource}.
 * As requisições ao Actuator usam {@link HttpClient} (controle total dos cabeçalhos); as rotas de negócio, o
 * {@link AuthHttp}. O ADMIN do teste é criado por {@link AuthFixtures}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class ActuatorSecurityIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    /** Credencial técnica fictícia, só em memória. */
    private static final String TECH_USERNAME = "tecnico-ficticio-" + UUID.randomUUID().toString().substring(0, 8);
    private static final String TECH_PASSWORD = "Senha-Tecnica-Ficticia-" + UUID.randomUUID();
    private static final String TECH_BASIC = basic(TECH_USERNAME, TECH_PASSWORD);

    private static final String PROBLEM_JSON = "application/problem+json";
    private static final String BASIC_CHALLENGE = "Basic realm=\"actuator\"";

    private static final Set<String> SECRETS = ConcurrentHashMap.newKeySet();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        TestSecurityProperties.register(registry);
        registry.add("app.security.actuator.username", () -> TECH_USERNAME);
        registry.add("app.security.actuator.password", () -> TECH_PASSWORD);
    }

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Clock clock;

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10)).build();

    private AuthFixtures fixtures;
    private AuthHttp authHttp;

    @BeforeEach
    void setUp() {
        SECRETS.add(TECH_PASSWORD);
        SECRETS.add(TECH_BASIC.substring("Basic ".length()));
        fixtures = new AuthFixtures(jdbc, clock, SECRETS);
        authHttp = new AuthHttp(rest, objectMapper, SECRETS);
    }

    // R006-01 CA-01: com credencial, o índice lista só health, info e metrics (além de self e dos links com modelo)
    @Test
    void indexListsOnlyHealthInfoAndMetrics() throws Exception {
        HttpResponse<String> response = get("/actuator", TECH_BASIC);

        assertThat(response.statusCode()).isEqualTo(200);
        List<String> links = fieldNames(json(response).path("_links"));
        Set<String> endpoints = new TreeSet<>();
        links.forEach(link -> endpoints.add(link.split("-", 2)[0]));
        assertThat(endpoints).containsExactlyInAnyOrder("self", "health", "info", "metrics");
        assertThat(links).isSubsetOf("self", "health", "health-path", "info", "metrics",
            "metrics-requiredMetricName");
    }

    // R006-01 CA-02: endpoints sensíveis não existem, mesmo com a credencial técnica (404, sem dados)
    @Test
    void sensitiveEndpointsAreNotFoundEvenWithCredential() throws Exception {
        List<HttpResponse<String>> responses = new ArrayList<>();
        for (String path : List.of("/actuator/env", "/actuator/heapdump", "/actuator/configprops",
            "/actuator/beans", "/actuator/loggers", "/actuator/threaddump", "/actuator/mappings")) {
            responses.add(get(path, TECH_BASIC));
        }
        responses.add(send(HttpRequest.newBuilder(uri("/actuator/shutdown"))
            .POST(HttpRequest.BodyPublishers.noBody()).header("Authorization", TECH_BASIC)));

        for (HttpResponse<String> response : responses) {
            String path = response.request().uri().getPath();
            assertThat(response.statusCode()).as("status de %s", path).isEqualTo(404);
            assertThat(response.headers().firstValue("Content-Type")).as("tipo de %s", path).hasValueSatisfying(
                type -> assertThat(type).startsWith(PROBLEM_JSON));
            JsonNode problem = json(response);
            assertThat(problem.path("status").asInt()).isEqualTo(404);
            assertThat(problem.path("title").asText()).isEqualTo("Recurso não encontrado");
            assertThat(response.body()).as("corpo de %s", path)
                .doesNotContain("jdbc:").doesNotContain("spring.").doesNotContain("JAVA_HOME")
                .doesNotContain("propertySources").doesNotContain("activeProfiles").doesNotContain("contexts")
                .doesNotContain(POSTGRES.getPassword());
            assertThat(fieldNames(problem)).as("campos de %s", path).doesNotContain("propertySources", "contexts",
                "threads", "levels");
        }
    }

    // R006-01 CA-03
    @Test
    void metricsRespondWithCredential() throws Exception {
        HttpResponse<String> index = get("/actuator/metrics", TECH_BASIC);
        HttpResponse<String> metric = get("/actuator/metrics/jvm.memory.used", TECH_BASIC);

        assertThat(index.statusCode()).isEqualTo(200);
        assertThat(json(index).path("names").isArray()).isTrue();
        assertThat(fieldValues(json(index).path("names"))).contains("jvm.memory.used");
        assertThat(metric.statusCode()).isEqualTo(200);
        assertThat(json(metric).path("name").asText()).isEqualTo("jvm.memory.used");
        assertThat(json(metric).path("measurements").isArray()).isTrue();
    }

    // R006-01 CA-04 (Dúvida 2 = A): info só com o bloco build; nada de ambiente, configuração ou banco
    @Test
    void infoHasOnlyBuildData() throws Exception {
        HttpResponse<String> response = get("/actuator/info", TECH_BASIC);

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json(response);
        assertThat(fieldNames(body)).containsExactly("build");
        assertThat(body.path("build").path("name").asText()).isEqualTo("user-api");
        assertThat(body.path("build").path("artifact").asText()).isEqualTo("user-api");
        assertThat(body.path("build").path("version").asText()).isEqualTo("0.0.1-SNAPSHOT");
        assertThat(response.body().toLowerCase(Locale.ROOT))
            .doesNotContain("jdbc").doesNotContain("password").doesNotContain("datasource")
            .doesNotContain("java_home").doesNotContain("\"env\"");
        assertThat(response.body()).doesNotContain(POSTGRES.getPassword()).doesNotContain(TECH_PASSWORD);
    }

    // R006-02 CA-01: health público com só o status
    @Test
    void publicHealthHasOnlyStatus() throws Exception {
        HttpResponse<String> response = get("/actuator/health", null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertOnlyStatus(response, "UP");
        assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
    }

    // R006-02 CA-03: Basic errado, Bearer inválido e Bearer válido de ADMIN não mudam o health público
    @Test
    void invalidCredentialsDoNotChangePublicHealth() throws Exception {
        String adminBearer = authHttp.loginOk(fixtures.admin(false)).bearer();
        List<String> credentials = List.of(
            basic(TECH_USERNAME, "Senha-Errada-Ficticia-" + UUID.randomUUID()),
            basic("inexistente-ficticio", TECH_PASSWORD),
            "Basic nao-e-base64-valido!",
            "Bearer eyJhbGciOiJSUzI1NiJ9.token-ficticio-invalido.assinatura",
            adminBearer);

        for (String credential : credentials) {
            HttpResponse<String> response = get("/actuator/health", credential);
            assertThat(response.statusCode()).as("health com credencial inválida").isEqualTo(200);
            assertOnlyStatus(response, "UP");
        }
    }

    // R006-02 CA-04 (Dúvida 3 = A): com credencial, componentes e detalhes
    @Test
    void healthWithCredentialShowsComponents() throws Exception {
        HttpResponse<String> response = get("/actuator/health", TECH_BASIC);

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode body = json(response);
        assertThat(body.path("status").asText()).isEqualTo("UP");
        assertThat(fieldNames(body.path("components"))).contains("db", "diskSpace", "ping");
        assertThat(body.path("components").path("db").path("details").path("database").asText())
            .isEqualTo("PostgreSQL");

        HttpResponse<String> db = get("/actuator/health/db", TECH_BASIC);
        assertThat(db.statusCode()).isEqualTo(200);
        assertThat(json(db).path("status").asText()).isEqualTo("UP");
    }

    // R006-03 CA-01 e CA-02: sem credencial, toda rota protegida dá o mesmo 401 (não revela se o endpoint existe)
    @Test
    void protectedPathsWithoutCredentialReturnSame401() throws Exception {
        List<String> paths = List.of("/actuator", "/actuator/metrics", "/actuator/info", "/actuator/env",
            "/actuator/heapdump", "/actuator/inexistente", "/actuator/health/db", "/actuator/metrics/jvm.memory.used");
        JsonNode reference = null;
        for (String path : paths) {
            HttpResponse<String> response = get(path, null);
            JsonNode problem = assertActuator401(response, path);
            ObjectNode withoutInstance = ((ObjectNode) problem.deepCopy());
            withoutInstance.remove("instance");
            if (reference == null) {
                reference = withoutInstance;
            }
            assertThat(withoutInstance).as("corpo de %s", path).isEqualTo(reference);
        }
        // Outros métodos também não revelam nada
        HttpResponse<String> post = send(HttpRequest.newBuilder(uri("/actuator/shutdown"))
            .POST(HttpRequest.BodyPublishers.noBody()));
        assertActuator401(post, "/actuator/shutdown");
    }

    // R006-03 CA-03: senha errada e usuário inexistente dão o mesmo 401
    @Test
    void wrongPasswordAndUnknownUserGiveSame401() throws Exception {
        HttpResponse<String> wrongPassword = get("/actuator/metrics",
            basic(TECH_USERNAME, "Senha-Errada-Ficticia-" + UUID.randomUUID()));
        HttpResponse<String> unknownUser = get("/actuator/metrics", basic("inexistente-ficticio", TECH_PASSWORD));
        HttpResponse<String> none = get("/actuator/metrics", null);

        JsonNode first = assertActuator401(wrongPassword, "/actuator/metrics");
        JsonNode second = assertActuator401(unknownUser, "/actuator/metrics");
        assertThat(first).isEqualTo(second).isEqualTo(json(none));
        assertThat(wrongPassword.body()).isEqualTo(unknownUser.body());
    }

    // R006-03 CA-04 e CA-05: sem cookie de sessão e nada lembrado entre requisições
    @Test
    void noSessionCookieAndNothingRemembered() throws Exception {
        CookieManager cookies = new CookieManager();
        HttpClient withCookies = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).cookieHandler(cookies)
            .connectTimeout(Duration.ofSeconds(10)).build();

        HttpResponse<String> authenticated = withCookies.send(HttpRequest.newBuilder(uri("/actuator/metrics"))
            .header("Authorization", TECH_BASIC).GET().build(), HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> next = withCookies.send(HttpRequest.newBuilder(uri("/actuator/metrics")).GET().build(),
            HttpResponse.BodyHandlers.ofString());

        assertThat(authenticated.statusCode()).isEqualTo(200);
        assertThat(authenticated.headers().allValues("Set-Cookie")).isEmpty();
        assertThat(cookies.getCookieStore().getCookies()).isEmpty();
        assertActuator401(next, "/actuator/metrics");
        assertThat(next.headers().allValues("Set-Cookie")).isEmpty();
    }

    // R006-04 CA-01: token válido de ADMIN não abre o Actuator
    @Test
    void adminBearerDoesNotOpenActuator() throws Exception {
        String adminBearer = authHttp.loginOk(fixtures.admin(false)).bearer();

        // O token é válido para a API
        assertThat(authHttp.listEmployees(adminBearer).getStatusCode()).isEqualTo(HttpStatus.OK);
        for (String path : List.of("/actuator/metrics", "/actuator", "/actuator/info", "/actuator/health/db")) {
            assertActuator401(get(path, adminBearer), path);
        }
    }

    // R006-04 CA-02: a credencial técnica não abre as rotas de negócio (401 igual ao de sem token)
    @Test
    void technicalBasicDoesNotOpenEmployees() throws Exception {
        for (String path : List.of("/employees", "/employees/123456789")) {
            HttpResponse<String> withBasic = get(path, TECH_BASIC);
            HttpResponse<String> withoutToken = get(path, null);

            assertThat(withBasic.statusCode()).as("status de %s com Basic", path).isEqualTo(401);
            assertThat(withBasic.headers().firstValue("WWW-Authenticate")).hasValue("Bearer");
            assertThat(withBasic.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith(PROBLEM_JSON));
            assertThat(withBasic.statusCode()).isEqualTo(withoutToken.statusCode());
            assertThat(json(withBasic)).isEqualTo(json(withoutToken));
            assertThat(withBasic.headers().firstValue("WWW-Authenticate"))
                .isEqualTo(withoutToken.headers().firstValue("WWW-Authenticate"));
        }
    }

    // R006-04 CA-03: a credencial técnica não serve para login, e nenhuma conta é criada ou alterada
    @Test
    void technicalCredentialIsNotALogin() throws Exception {
        List<List<Map<String, Object>>> before = fixtures.snapshot();

        ResponseEntity<String> technical = authHttp.login(TECH_USERNAME, TECH_PASSWORD);
        ResponseEntity<String> unknown = authHttp.login(fixtures.newId(), "Senha-Errada-Ficticia-" + UUID.randomUUID());

        assertThat(technical.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(authHttp.json(technical)).isEqualTo(authHttp.json(unknown));
        assertThat(fixtures.snapshot()).isEqualTo(before);
        assertThat(fixtures.accountCount(TECH_USERNAME)).isZero();
    }

    // R006-05 CA-05, R006-11 CA-02: o log não traz a senha técnica nem o cabeçalho Authorization
    @Test
    void logsNeverContainTechnicalPasswordOrAuthorization(CapturedOutput output) throws Exception {
        get("/actuator/metrics", TECH_BASIC);
        get("/actuator/health", TECH_BASIC);
        get("/actuator/metrics", basic(TECH_USERNAME, "Senha-Errada-Ficticia-" + UUID.randomUUID()));
        get("/actuator/env", TECH_BASIC);
        get("/actuator/env", null);
        get("/employees", TECH_BASIC);
        authHttp.login(TECH_USERNAME, TECH_PASSWORD);

        String log = output.getAll();
        assertThat(log).isNotEmpty();
        for (String secret : SECRETS) {
            assertThat(log.contains(secret)).as("segredo no log (valor omitido)").isFalse();
        }
        assertThat(log).doesNotContain("Authorization").doesNotContain("Basic ")
            .doesNotContain("Using generated security password");
    }

    // ---- apoio ----

    private static String basic(String username, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((username + ":" + password)
            .getBytes(StandardCharsets.UTF_8));
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private HttpResponse<String> get(String path, String authorization) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path)).GET();
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        return send(builder);
    }

    private HttpResponse<String> send(HttpRequest.Builder builder) throws IOException, InterruptedException {
        return http.send(builder.timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode json(HttpResponse<String> response) throws IOException {
        return objectMapper.readTree(response.body());
    }

    /** 401 da cadeia do Actuator: Problem Details, desafio Basic, textos fixos e sem cookie. */
    private JsonNode assertActuator401(HttpResponse<String> response, String path) throws IOException {
        assertThat(response.statusCode()).as("status de %s", path).isEqualTo(401);
        assertThat(response.headers().firstValue("WWW-Authenticate")).as("desafio de %s", path)
            .hasValue(BASIC_CHALLENGE);
        assertThat(response.headers().firstValue("Content-Type")).as("tipo de %s", path).hasValueSatisfying(
            type -> assertThat(type).startsWith(PROBLEM_JSON));
        assertThat(response.headers().allValues("Set-Cookie")).as("cookie em %s", path).isEmpty();
        JsonNode problem = json(response);
        assertThat(fieldNames(problem)).containsExactlyInAnyOrder("type", "title", "status", "detail", "instance");
        assertThat(problem.path("title").asText()).isEqualTo("Não autenticado");
        assertThat(problem.path("detail").asText()).isEqualTo("Credencial ausente ou inválida.");
        assertThat(problem.path("status").asInt()).isEqualTo(401);
        assertThat(problem.path("instance").asText()).isEqualTo(path);
        return problem;
    }

    private void assertOnlyStatus(HttpResponse<String> response, String status) throws IOException {
        JsonNode body = json(response);
        assertThat(fieldNames(body)).containsExactly("status");
        assertThat(body.path("status").asText()).isEqualTo(status);
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static List<String> fieldValues(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(value -> values.add(value.asText()));
        return values;
    }
}
