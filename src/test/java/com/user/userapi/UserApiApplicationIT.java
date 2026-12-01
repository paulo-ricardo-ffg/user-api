package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.application.account.port.out.AccessTokenIssuer;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.Session;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.support.TestJwtKeys;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.RequestEntity;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T23: a aplicação inteira contra um PostgreSQL real (Testcontainers). Substitui o
 * {@code UserApiApplicationTests} do Initializr (design, Dúvida 2 = B).
 *
 * <p>Cada teste só olha os registros que criou (filtra pelo próprio e-mail único), para que os testes não
 * dependam uns dos outros nem do tamanho de página padrão.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class UserApiApplicationIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final String NOT_FOUND_TITLE = "Recurso não encontrado";
    private static final String METHOD_NOT_ALLOWED_TITLE = "Método não permitido";
    private static final String BAD_REQUEST_TITLE = "Requisição inválida";

    /** Fragmentos que nunca podem chegar ao corpo de uma resposta (R001-12 CA-01). */
    private static final List<String> INTERNAL_FRAGMENTS = List.of(
        "Exception", "exception", "trace", "at com.", "at org.", "java.", "org.springframework", "org.hibernate",
        "SQL", "PSQL", "static resource", "No static");

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private Flyway flyway;

    @Autowired
    private Environment environment;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private SessionRepository sessionRepository;

    @Autowired
    private PasswordHasher passwordHasher;

    @Autowired
    private AccessTokenIssuer accessTokenIssuer;

    @Autowired
    private Clock clock;

    /** Funcional fictícia do ADMIN de teste (fora do padrão dos registros criados pelos testes). */
    private static final EmployeeId TEST_ADMIN_ID = EmployeeId.of("900000009");

    /** Cabeçalho Authorization da sessão de teste, criado uma vez por classe. */
    private static volatile String bearer;

    /** Põe o Bearer da sessão de teste em toda requisição do {@link TestRestTemplate}. */
    private static final ClientHttpRequestInterceptor BEARER_INTERCEPTOR = (request, body, execution) -> {
        request.getHeaders().set(HttpHeaders.AUTHORIZATION, bearer);
        return execution.execute(request, body);
    };

    /**
     * Senha inicial fictícia do primeiro ADMIN, sorteada a cada execução (dentro das regras do R002-18): desde a T18,
     * a subida cria o primeiro ADMIN e exige a senha enquanto não houver nenhum (R002-21). Nunca gravada em arquivo.
     */
    private static final String TEST_ADMIN_INITIAL_PASSWORD = "Senha-Ficticia-Teste-" + UUID.randomUUID();

    /** Chave RSA gerada em memória para esta JVM de teste (nunca gravada em arquivo; R002-08 CA-02). */
    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        registry.add("app.security.jwt.private-key", TestJwtKeys::privateKeyBase64);
        registry.add("app.security.admin.initial-password", () -> TEST_ADMIN_INITIAL_PASSWORD);
    }

    /**
     * Spec 002 (T23): a API passou a exigir autenticação. As requisições do {@link #rest} usam uma conta ADMIN
     * fictícia própria, sem troca obrigatória, e uma sessão gravadas direto pelas portas de persistência
     * (o ADMIN criado na subida exige troca de senha antes de acessar {@code /employees}); o access token é emitido
     * pelo emissor real da aplicação (chave de teste) e passa por toda a validação real da cadeia (assinatura,
     * emissor, tempo e leitura da sessão no banco).
     */
    @BeforeEach
    void authenticateAsTestAdmin() {
        if (bearer == null) {
            Instant now = Instant.now(clock);
            if (!accountRepository.existsById(TEST_ADMIN_ID)) {
                // Senha aleatória descartada: só serve para a conta ter um hash válido; ninguém faz login com ela.
                accountRepository.insert(Account.restore(TEST_ADMIN_ID, AccountType.ADMIN,
                    passwordHasher.hash(UUID.randomUUID().toString()), false, 0, null, now, now));
            }
            Session session = Session.open(SessionId.newRandom(), TEST_ADMIN_ID, now);
            sessionRepository.insert(session);
            bearer = "Bearer " + accessTokenIssuer.issue(TEST_ADMIN_ID, session.id(), now,
                session.accessTokenExpiry(now));
        }
        List<ClientHttpRequestInterceptor> interceptors = rest.getRestTemplate().getInterceptors();
        if (!interceptors.contains(BEARER_INTERCEPTOR)) {
            interceptors.add(BEARER_INTERCEPTOR);
        }
    }

    private ResponseEntity<String> postEmployee(String json) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.postForEntity("/employees", new HttpEntity<>(json, headers), String.class);
    }

    /** GET com URI relativa já codificada (sem expandir template, para {@code %00} chegar ao servidor). */
    private ResponseEntity<String> getRaw(String encodedRelativeUri) {
        return rest.exchange(RequestEntity.get(URI.create(encodedRelativeUri)).build(), String.class);
    }

    private List<String> listedIds(String url) throws Exception {
        ResponseEntity<String> response = rest.getForEntity(url, String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode array = objectMapper.readTree(response.getBody());
        assertThat(array.isArray()).isTrue();
        List<String> ids = new ArrayList<>();
        array.forEach(item -> ids.add(item.get("id").asText()));
        return ids;
    }

    private void assertProblem(ResponseEntity<String> response, HttpStatus status) throws Exception {
        assertThat(response.getStatusCode()).as("status (body: %s)", response.getBody()).isEqualTo(status);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .as("Content-Type %s", response.getHeaders().getContentType()).isTrue();
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("status").asInt()).isEqualTo(status.value());
        assertThat(INTERNAL_FRAGMENTS).allSatisfy(fragment ->
            assertThat(response.getBody()).as("no internal detail").doesNotContain(fragment));
    }

    private void assertBadRequestOn(ResponseEntity<String> response, String field) throws Exception {
        assertProblem(response, HttpStatus.BAD_REQUEST);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("title").asText()).isEqualTo(BAD_REQUEST_TITLE);
        List<String> fields = new ArrayList<>();
        body.path("errors").forEach(error -> fields.add(error.get("field").asText()));
        assertThat(fields).contains(field);
    }

    // R001-13 CA-01; R002-04 CA-03: num banco vazio, todas as migrations (V1, V2 e a correção V3) são aplicadas em
    // ordem, nada fica pendente e o Hibernate só valida o schema. Spec 004 (R004-05 CA-01): inclui a V5 da auditoria,
    // validada pelo Hibernate com @ElementCollection + @OrderColumn.
    @Test
    void contextLoadsWithMigrationsAndValidate() {
        MigrationInfo[] applied = flyway.info().applied();

        assertThat(applied).extracting(info -> info.getVersion().getVersion()).containsExactly("1", "2", "3", "4", "5");
        assertThat(applied).allSatisfy(info -> assertThat(info.getState().isFailed()).isFalse());
        assertThat(flyway.info().pending()).isEmpty();
        assertThat(environment.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
    }

    /** Cliente sem o interceptor do Bearer, para as requisições sem autenticação. */
    private TestRestTemplate anonymous() {
        return new TestRestTemplate(new RestTemplateBuilder().rootUri(rest.getRootUri()));
    }

    private void assertUnauthorizedProblem(ResponseEntity<String> response) throws Exception {
        assertProblem(response, HttpStatus.UNAUTHORIZED);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("title").asText()).isEqualTo("Não autenticado");
        assertThat(body.get("detail").asText()).isEqualTo("Autenticação ausente, inválida ou expirada.");
        assertThat(response.getHeaders().get(HttpHeaders.WWW_AUTHENTICATE)).containsExactly("Bearer");
    }

    // R002-22 CA-01: sem Authorization, GET/POST /employees e DELETE /employees/{id} → 401 em Problem Details,
    // e nada é gravado
    @Test
    void employeeRoutesWithoutTokenReturn401EndToEnd() throws Exception {
        TestRestTemplate anonymous = anonymous();
        String email = "sem.token.e2e@itau-unibanco.com.br";
        HttpHeaders json = new HttpHeaders();
        json.setContentType(MediaType.APPLICATION_JSON);

        assertUnauthorizedProblem(anonymous.getForEntity("/employees", String.class));
        assertUnauthorizedProblem(anonymous.postForEntity("/employees", new HttpEntity<>("""
            {"name": "Sem Token", "email": "%s", "department": "Tecnologia", "role": "COORD"}
            """.formatted(email), json), String.class));
        assertUnauthorizedProblem(anonymous.exchange("/employees/123456789", HttpMethod.DELETE, null, String.class));

        assertThat(listedIds("/employees?email=" + email)).isEmpty();
    }

    // Dúvida 1 do design = A (negação por padrão): sem token, rota inexistente e método não aceito → 401;
    // com token, os mesmos casos chegam ao 404 e ao 405 (testes abaixo, que usam o Bearer da sessão de teste)
    @Test
    void unknownRouteAndWrongMethodWithoutTokenReturn401EndToEnd() throws Exception {
        TestRestTemplate anonymous = anonymous();

        assertUnauthorizedProblem(anonymous.getForEntity("/inexistente", String.class));
        assertUnauthorizedProblem(anonymous.getForEntity("/employees/123456789", String.class));
        // Desde a spec 003 o GET acima é rota existente; o método não aceito passa a ser o PUT (R003-05 CA-04).
        assertUnauthorizedProblem(anonymous.exchange("/employees/123456789", HttpMethod.PUT, null, String.class));
    }

    // R002-21 CA-01 (T18): a subida criou o primeiro ADMIN, com hash BCrypt e troca obrigatória (detalhes na T22)
    @Test
    void firstAdminIsCreatedOnStartup() {
        assertThat(jdbcTemplate.queryForList(
            "SELECT id, password_hash, password_change_required FROM accounts WHERE type = 'ADMIN' AND id <> ?",
            TEST_ADMIN_ID.value()))
            .singleElement()
            .satisfies(row -> {
                assertThat((String) row.get("id")).matches("[1-9][0-9]{8}");
                assertThat((String) row.get("password_hash")).startsWith("$2").hasSize(60)
                    .doesNotContain(TEST_ADMIN_INITIAL_PASSWORD);
                assertThat(row.get("password_change_required")).isEqualTo(true);
            });
    }

    // R001-08 CA-01, R001-09 CA-01, CA-06, R001-11 CA-01: POST -> GET -> DELETE -> GET padrão / INACTIVE
    @Test
    void createListAndDeactivateEndToEnd() throws Exception {
        ResponseEntity<String> created = postEmployee("""
            {"name": "  Ana Souza  ", "email": " Ana.Souza.E2E@ITAU-UNIBANCO.COM.BR ",
             "department": "Tecnologia", "role": "TEAM_MEMBER"}
            """);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        JsonNode body = objectMapper.readTree(created.getBody());
        String id = body.get("id").asText();
        assertThat(id).matches("[1-9][0-9]{8}");
        assertThat(created.getHeaders().getLocation()).hasToString("/employees/" + id);
        assertThat(body.get("name").asText()).isEqualTo("Ana Souza");
        assertThat(body.get("email").asText()).isEqualTo("ana.souza.e2e@itau-unibanco.com.br");
        assertThat(body.get("status").asText()).isEqualTo("ACTIVE");

        // R002-02 CA-02, R003-07 CA-05: o cadastro criou a conta EMPLOYEE com o hash BCrypt da senha temporária
        // (nunca o texto dela) e troca obrigatória
        assertThat(jdbcTemplate.queryForList(
            "SELECT type, employee_id, password_hash, password_change_required FROM accounts WHERE id = ?", id))
            .singleElement()
            .satisfies(row -> {
                assertThat(row.get("type")).isEqualTo("EMPLOYEE");
                assertThat(row.get("employee_id")).isEqualTo(id);
                assertThat((String) row.get("password_hash")).matches("\\$2[aby]?\\$10\\$[./A-Za-z0-9]{53}")
                    .isNotEqualTo(body.get("temporaryPassword").asText());
                assertThat(row.get("password_change_required")).isEqualTo(true);
            });

        String mine = "/employees?email=ana.souza.e2e@itau-unibanco.com.br";
        assertThat(listedIds(mine)).containsExactly(id);

        ResponseEntity<Void> deleted = rest.exchange("/employees/" + id, HttpMethod.DELETE, null, Void.class);
        assertThat(deleted.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(listedIds(mine)).isEmpty();
        assertThat(listedIds(mine + "&status=INACTIVE")).containsExactly(id);

        ResponseEntity<Void> deletedAgain = rest.exchange("/employees/" + id, HttpMethod.DELETE, null, Void.class);
        assertThat(deletedAgain.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    // R001-05 CA-01, CA-03: a pilha real responde 409 em Problem Details para e-mail duplicado
    @Test
    void duplicateEmailReturns409EndToEnd() throws Exception {
        String json = """
            {"name": "Bruno Lima", "email": "bruno.lima.e2e@itau-unibanco.com.br",
             "department": "Arquitetura", "role": "COORD"}
            """;
        assertThat(postEmployee(json).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<String> duplicated = postEmployee(json.replace("bruno.lima.e2e", "BRUNO.LIMA.E2E"));

        assertThat(duplicated.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicated.getHeaders().getContentType()).isNotNull();
        assertThat(duplicated.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .isTrue();
        assertThat(objectMapper.readTree(duplicated.getBody()).get("status").asInt()).isEqualTo(409);
        assertThat(listedIds("/employees?email=bruno.lima.e2e@itau-unibanco.com.br")).hasSize(1);
    }

    // R001-08 CA-02 com o application.yaml real (falha em propriedades desconhecidas)
    @Test
    void unknownPropertyIsRejectedEndToEnd() throws Exception {
        ResponseEntity<String> response = postEmployee("""
            {"name": "Carla Dias", "email": "carla.dias.e2e@itau-unibanco.com.br",
             "department": "Tecnologia", "role": "COORD", "status": "INACTIVE"}
            """);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(listedIds("/employees?email=carla.dias.e2e")).isEmpty();
    }

    // R001-11 CA-03: formato de id inválido -> 404 pela pilha inteira (nunca 400)
    @ParameterizedTest
    @ValueSource(strings = {"abc", "12345678", "012345678"})
    void deleteWithInvalidFormatReturns404EndToEnd(String id) throws Exception {
        ResponseEntity<String> response = rest.exchange("/employees/" + id, HttpMethod.DELETE, null, String.class);

        assertProblem(response, HttpStatus.NOT_FOUND);
    }

    // R001-10 CA-06: página enorme no banco real -> 200 com [] e o total real, nunca 500
    @Test
    void hugePageReturnsEmptyArrayEndToEnd() throws Exception {
        assertThat(postEmployee("""
            {"name": "Diego Alves", "email": "diego.alves.e2e@itau-unibanco.com.br",
             "department": "E-commerce", "role": "TEAM_MEMBER"}
            """).getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<String> response = rest.getForEntity(
            "/employees?email=diego.alves.e2e@itau-unibanco.com.br&page=21474837&size=100", String.class);

        assertThat(response.getStatusCode()).as("status (body: %s)", response.getBody()).isEqualTo(HttpStatus.OK);
        JsonNode array = objectMapper.readTree(response.getBody());
        assertThat(array.isArray()).isTrue();
        assertThat(array).isEmpty();
        assertThat(response.getHeaders().getFirst("X-Total-Count")).isEqualTo("1");
        assertThat(response.getHeaders().getFirst("X-Page")).isEqualTo("21474837");
        assertThat(response.getHeaders().getFirst(HttpHeaders.LINK))
            .contains("page=0&size=100>; rel=\"last\"")
            .contains("page=0&size=100>; rel=\"prev\"");
    }

    // R001-10 CA-06: o exemplo exato da spec, sem filtros
    @Test
    void hugePageWithoutFiltersReturns200EndToEnd() throws Exception {
        ResponseEntity<String> response = rest.getForEntity("/employees?page=21474837&size=100", String.class);

        assertThat(response.getStatusCode()).as("status (body: %s)", response.getBody()).isEqualTo(HttpStatus.OK);
        assertThat(objectMapper.readTree(response.getBody())).isEmpty();
        assertThat(response.getHeaders().getFirst("X-Total-Count")).matches("[0-9]+");
    }

    // R001-12 CA-03: rota inexistente -> nosso 404, em português
    @Test
    void unknownRouteReturnsOurNotFoundEndToEnd() throws Exception {
        ResponseEntity<String> response = rest.getForEntity("/inexistente", String.class);

        assertProblem(response, HttpStatus.NOT_FOUND);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("title").asText()).isEqualTo(NOT_FOUND_TITLE);
        assertThat(body.get("detail").asText()).doesNotContainIgnoringCase("resource").doesNotContain("No ");
    }

    // R001-12 CA-03, R003-05 CA-04: desde a spec 003 o GET /employees/{id} existe; o nosso 405 passa a ser
    // testado com PUT, que a rota não aceita (Allow com GET, PATCH e DELETE)
    @Test
    void putOnEmployeeRouteReturnsOurMethodNotAllowedEndToEnd() throws Exception {
        ResponseEntity<String> response = rest.exchange("/employees/123456789", HttpMethod.PUT, null, String.class);

        assertProblem(response, HttpStatus.METHOD_NOT_ALLOWED);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("title").asText()).isEqualTo(METHOD_NOT_ALLOWED_TITLE);
        assertThat(body.get("detail").asText()).doesNotContain("not supported").doesNotContain("Request method");
        assertThat(response.getHeaders().getAllow())
            .contains(HttpMethod.GET, HttpMethod.PATCH, HttpMethod.DELETE)
            .doesNotContain(HttpMethod.PUT);
    }

    // R001-03 CA-04 no banco real: NUL ou quebra de linha no nome -> 400 em name, nunca 500
    @ParameterizedTest
    @ValueSource(strings = {"Ana\\u0000Souza", "Ana\\nSouza"})
    void nameWithControlCharacterReturns400EndToEnd(String jsonEscapedName) throws Exception {
        String email = "controle." + Math.abs(jsonEscapedName.hashCode()) + ".e2e@itau-unibanco.com.br";

        ResponseEntity<String> response = postEmployee("""
            {"name": "%s", "email": "%s", "department": "Tecnologia", "role": "COORD"}
            """.formatted(jsonEscapedName, email));

        assertBadRequestOn(response, "name");
        assertThat(listedIds("/employees?email=" + email)).isEmpty();
    }

    // R001-06 CA-02 no banco real (revisão de segurança de 29/11/2026): NUL no filtro de departamento -> 400
    @ParameterizedTest
    @ValueSource(strings = {"department=Tecnologia%00", "department=%00"})
    void departmentFilterWithControlCharacterReturns400EndToEnd(String query) throws Exception {
        assertBadRequestOn(getRaw("/employees?" + query), "department");
    }

    // R001-06 CA-02 no banco real (revisão de segurança de 29/11/2026): NUL no departamento do POST -> 400
    @Test
    void departmentWithControlCharacterReturns400EndToEnd() throws Exception {
        String email = "departamento.nul.e2e@itau-unibanco.com.br";

        ResponseEntity<String> response = postEmployee("""
            {"name": "Ana Souza", "email": "%s", "department": "Tecnologia\\u0000", "role": "COORD"}
            """.formatted(email));

        assertBadRequestOn(response, "department");
        assertThat(listedIds("/employees?email=" + email)).isEmpty();
    }

    // R001-09 CA-08 no banco real: %00 ou quebra de linha no filtro de nome/e-mail -> 400, nunca 500
    @ParameterizedTest
    @ValueSource(strings = {"name=%00", "name=Ana%00", "email=%00", "name=Ana%0ASouza"})
    void filterWithControlCharacterReturns400EndToEnd(String query) throws Exception {
        ResponseEntity<String> response = getRaw("/employees?" + query);

        assertBadRequestOn(response, query.substring(0, query.indexOf('=')));
    }

    // Spec 002 (decisão do usuário em 30/11/2026, opção A): no Tomcat real, o firewall do Spring Security recusa
    // parâmetros de matriz com 400 em Problem Details (e não com a página de erro padrão do Boot)
    @ParameterizedTest
    @ValueSource(strings = {"/employees;x=y", "/employees;jsessionid=abc"})
    void matrixParametersReturn400ProblemEndToEnd(String encodedUri) throws Exception {
        ResponseEntity<String> response = getRaw(encodedUri);

        assertProblem(response, HttpStatus.BAD_REQUEST);
        assertThat(objectMapper.readTree(response.getBody()).get("title").asText()).isEqualTo(BAD_REQUEST_TITLE);
        assertThat(response.getBody()).doesNotContain("x=y").doesNotContain("jsessionid").doesNotContain("\"path\"");
        assertThat(response.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
    }

    // ---- Spec 005 (T11): 415, chave JSON duplicada e %00 no caminho com o servidor real ----

    // R005-06 CA-01: POST /employees com text/plain -> 415 em Problem Details, textos fixos, sem ecoar o tipo
    // enviado; nada é gravado
    @Test
    void unsupportedMediaTypeReturns415ProblemEndToEnd() throws Exception {
        String email = "midia.texto.e2e@itau-unibanco.com.br";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.TEXT_PLAIN);

        ResponseEntity<String> response = rest.postForEntity("/employees", new HttpEntity<>("""
            {"name": "Midia Texto", "email": "%s", "department": "Tecnologia", "role": "COORD"}
            """.formatted(email), headers), String.class);

        assertProblem(response, HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("title").asText()).isEqualTo("Tipo de mídia não suportado");
        assertThat(body.get("detail").asText()).isEqualTo("O tipo de conteúdo da requisição não é aceito nesta rota.");
        assertThat(response.getBody()).doesNotContain("text/plain");
        assertThat(listedIds("/employees?email=" + email)).isEmpty();
    }

    // R005-07 CA-01: email duas vezes no JSON -> 400 de corpo ilegível pela configuração real do application.yaml;
    // nenhum funcionário é criado com nenhum dos dois e-mails
    @Test
    void duplicateKeyReturns400AndCreatesNothingEndToEnd() throws Exception {
        String first = "chave.duplicada.um.e2e@itau-unibanco.com.br";
        String second = "chave.duplicada.dois.e2e@itau-unibanco.com.br";

        ResponseEntity<String> response = postEmployee("""
            {"name": "Chave Duplicada", "email": "%s", "department": "Tecnologia", "role": "COORD", "email": "%s"}
            """.formatted(first, second));

        assertProblem(response, HttpStatus.BAD_REQUEST);
        JsonNode body = objectMapper.readTree(response.getBody());
        assertThat(body.get("title").asText()).isEqualTo(BAD_REQUEST_TITLE);
        assertThat(body.get("detail").asText())
            .isEqualTo("O corpo da requisição está ausente ou não é um JSON válido.");
        assertThat(response.getBody()).doesNotContain("Duplicate").doesNotContain(first).doesNotContain(second);
        assertThat(listedIds("/employees?email=" + first)).isEmpty();
        assertThat(listedIds("/employees?email=" + second)).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM employees WHERE email IN (?, ?)", Integer.class, first, second)).isZero();
    }

    // R005-08 CA-01 (Dúvida 6 = A): GET /employees/%00 no Tomcat real -> 4xx sem versão do servidor nem stack
    // trace. Usa o HttpClient do JDK, que envia o %00 sem recodificar (URI.create mantém a forma codificada).
    @Test
    void encodedNulInPathDoesNotRevealServerInternals() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(rest.getRootUri() + "/employees/%00"))
            .header(HttpHeaders.AUTHORIZATION, bearer)
            .GET()
            .build();

        HttpResponse<String> response;
        try (HttpClient client = HttpClient.newHttpClient()) {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        }

        assertThat(response.statusCode()).as("status (body: %s)", response.body()).isBetween(400, 499);
        assertThat(response.body())
            .doesNotContain("Apache Tomcat/")
            .doesNotContain("Exception")
            .doesNotContain("at com.")
            .doesNotContain("at org.")
            .doesNotContain("at java.");
        assertThat(response.headers().firstValue("Server")).satisfiesAnyOf(
            server -> assertThat(server).isEmpty(),
            server -> assertThat(server.orElseThrow()).doesNotContain("Tomcat/"));
        assertThat(response.headers().map().values()).allSatisfy(values ->
            assertThat(values).allSatisfy(value -> assertThat(value).doesNotContain("Apache Tomcat/")));
        // Resposta observada registrada no relatório do teste, para a verification (T12).
        System.out.printf("R005-08 %%00: status=%d, Content-Type=%s, body=%s%n", response.statusCode(),
            response.headers().firstValue("Content-Type").orElse("(ausente)"), response.body());
    }

    // Design, correção 7: a página de fallback /error nunca mostra stack trace, mensagem ou exceção
    @Test
    void errorEndpointDoesNotExposeInternals() {
        ResponseEntity<String> response = rest.getForEntity("/error?trace=true&message=true&errors=true",
            String.class);

        assertThat(response.getBody()).isNotNull()
            .doesNotContain("\"trace\"")
            .doesNotContain("\"exception\"")
            .doesNotContain("\"message\"")
            .doesNotContain("at org.")
            .doesNotContain("java.");
    }

    // Design, correção 7: server.error.* travado explicitamente no application.yaml (não só padrões do Boot)
    @Test
    void serverErrorPropertiesAreLockedDown() {
        assertThat(environment.getProperty("server.error.include-stacktrace")).isEqualTo("never");
        assertThat(environment.getProperty("server.error.include-message")).isEqualTo("never");
        assertThat(environment.getProperty("server.error.include-binding-errors")).isEqualTo("never");
        assertThat(environment.getProperty("server.error.include-exception")).isEqualTo("false");
    }
}
