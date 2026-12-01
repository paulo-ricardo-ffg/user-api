package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.support.AuthFixtures;
import com.user.userapi.support.AuthFixtures.TestAccount;
import com.user.userapi.support.AuthHttp;
import com.user.userapi.support.AuthHttp.Tokens;
import com.user.userapi.support.EmployeeHttp;
import com.user.userapi.support.MutableClock;
import com.user.userapi.support.MutableClockTestConfiguration;
import com.user.userapi.support.TestSecurityProperties;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T21 (spec 003): operações sobre funcionários ponta a ponta, por HTTP contra a aplicação real e PostgreSQL de
 * Testcontainers: senha temporária no cadastro, {@code PATCH}, reativação, redefinição de senha, login dos
 * funcionários e logs (R003-05 CA-04, R003-07, R003-08, R003-12, R003-13, R003-14, R003-18).
 *
 * <p><b>Tempo:</b> {@link MutableClock} {@code @Primary}; cada teste começa às 10:00:00 de 30/11/2026 e avança o
 * relógio quando precisa ver a data de atualização mudar, sem {@code sleep}.
 *
 * <p><b>Logs:</b> o teste de logs roda por último e confere a saída da classe inteira contra todas as senhas
 * (inclusive as temporárias recebidas), tokens e hashes usados.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
@Import(MutableClockTestConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class EmployeeOperationsIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final Instant T_10_00 = MutableClockTestConfiguration.START;
    private static final Duration TIMEOUT = Duration.ofSeconds(60);
    private static final String DOMAIN = "@itau-unibanco.com.br";

    private static final String LOGIN_FAILED_DETAIL = "Funcional ou senha inválidos.";
    private static final String FILTER_UNAUTHORIZED_DETAIL = "Autenticação ausente, inválida ou expirada.";
    private static final String MUST_CHANGE_DETAIL =
        "A troca de senha é obrigatória. Use POST /auth/change-password ou faça logout.";
    private static final String BAD_REQUEST_TITLE = "Requisição inválida";
    private static final String EMPTY_UPDATE_DETAIL =
        "Informe ao menos um dos campos: name, email, department ou role.";
    private static final String CONFLICT_TITLE = "Conflito";
    private static final String CONCURRENT_UPDATE_DETAIL =
        "O funcionário foi alterado por outra operação. Tente novamente.";
    private static final String ALREADY_ACTIVE_DETAIL = "O funcionário já está ativo.";
    private static final String INTERNAL_ERROR_TITLE = "Erro interno";
    private static final String INTERNAL_ERROR_DETAIL = "Erro interno. Tente novamente mais tarde.";

    /** BCrypt de custo 10 gravado pela aplicação (design 003, "Armazenamento"). */
    private static final String BCRYPT_COST_10 = "\\$2[aby]?\\$10\\$[./A-Za-z0-9]{53}";

    /** Senha temporária: 20 caracteres alfanuméricos ASCII (decisão interna do requirements 003). */
    private static final String TEMPORARY_PASSWORD_FORMAT = "[A-Za-z0-9]{20}";

    private static final Set<String> SECRETS = ConcurrentHashMap.newKeySet();

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        TestSecurityProperties.register(registry);
    }

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    private AuthFixtures fixtures;
    private AuthHttp auth;
    private EmployeeHttp http;
    private String admin;

    @BeforeEach
    void setUp() {
        clock.setInstant(T_10_00);
        fixtures = new AuthFixtures(jdbc, clock, SECRETS);
        auth = new AuthHttp(rest, objectMapper, SECRETS);
        http = new EmployeeHttp(rest, objectMapper, SECRETS);
        admin = auth.loginOk(fixtures.admin(false)).bearer();
    }

    // R003-05 CA-04: o criador lê a URL do Location (sempre vê o que pôde criar, R003-06)
    @Test
    void locationOfCreatedEmployeeIsReadable() {
        String coord = auth.loginOk(fixtures.employee(false, "COORD", "Tecnologia")).bearer();
        String manager = auth.loginOk(fixtures.employee(false, "MANAGER", "Tecnologia")).bearer();
        List<String[]> cases = List.of(
            new String[] {coord, "TEAM_MEMBER", "Tecnologia"},
            new String[] {manager, "TEAM_MEMBER", "Arquitetura"},
            new String[] {manager, "COORD", "Arquitetura"},
            new String[] {admin, "MANAGER", "Arquitetura"});
        for (String[] c : cases) {
            String email = "location." + suffix() + DOMAIN;
            ResponseEntity<String> created = http.create(c[0], "Pessoa Criada", email, c[2], c[1]);
            assertThat(created.getStatusCode().value()).isEqualTo(201);
            String id = http.json(created).get("id").asText();
            String location = created.getHeaders().getFirst(HttpHeaders.LOCATION);
            assertThat(location).isEqualTo("/employees/" + id);

            ResponseEntity<String> read = http.exchange(HttpMethod.GET, location, null, c[0]);

            assertThat(read.getStatusCode().value()).as("%s em %s", c[1], c[2]).isEqualTo(200);
            JsonNode body = http.json(read);
            assertThat(body.get("id").asText()).isEqualTo(id);
            assertThat(body.get("email").asText()).isEqualTo(email);
            assertThat(body.get("role").asText()).isEqualTo(c[1]);
            assertThat(body.get("department").asText()).isEqualTo(c[2]);
            assertThat(body.get("status").asText()).isEqualTo("ACTIVE");
            assertThat(body.has(EmployeeHttp.TEMPORARY_PASSWORD)).isFalse();
        }
        // GET /employees/{id} existe: deixou de responder 405 (R001-12 CA-03 revisto)
        assertThat(http.get(admin, fixtures.newId()).getStatusCode().value()).isEqualTo(404);
    }

    // R003-07 CA-01, CA-03, CA-05; R003-14 CA-01, CA-02; R003-05 CA-05
    @Test
    void createdEmployeeLogsInWithTemporaryPasswordAndMustChange() {
        TestAccount teamMember = fixtures.employee(false, "TEAM_MEMBER", "Tecnologia");
        String email = "nova.coord." + suffix() + DOMAIN;

        ResponseEntity<String> created = http.create(admin, "Nova Coord", email, "Tecnologia", "COORD");

        assertThat(created.getStatusCode().value()).isEqualTo(201);
        assertThat(created.getHeaders().getCacheControl()).contains("no-store");
        assertThat(created.getHeaders().getFirst(HttpHeaders.LOCATION)).isNotBlank();
        JsonNode body = http.json(created);
        String id = body.get("id").asText();
        assertThat(body.get("name").asText()).isEqualTo("Nova Coord");
        assertThat(body.get("email").asText()).isEqualTo(email);
        assertThat(body.get("department").asText()).isEqualTo("Tecnologia");
        assertThat(body.get("role").asText()).isEqualTo("COORD");
        assertThat(body.get("status").asText()).isEqualTo("ACTIVE");
        String temporary = http.temporaryPassword(created);
        // CA-05: funcionário e conta gravados juntos, com troca obrigatória
        assertThat(fixtures.employeeStatus(id)).isEqualTo("ACTIVE");
        assertThat(fixtures.passwordChangeRequired(id)).isTrue();

        // CA-03: login com a senha temporária, sujeito à troca obrigatória (R002-19)
        Tokens first = auth.loginOk(id, temporary);
        assertThat(first.passwordChangeRequired()).isTrue();
        ResponseEntity<String> ownRecord = http.get(first.bearer(), id);
        assertThat(ownRecord.getStatusCode().value()).isEqualTo(403);
        assertThat(http.json(ownRecord).get("detail").asText()).isEqualTo(MUST_CHANGE_DETAIL);
        assertThat(http.list(first.bearer(), "").getStatusCode().value()).isEqualTo(403);

        // Depois da troca, a matriz do cargo vale (R003-14 CA-02): COORD de Tecnologia
        String newPassword = fixtures.newPassword();
        assertThat(auth.changePassword(first.bearer(), temporary, newPassword).getStatusCode().value())
            .isEqualTo(204);
        Tokens after = auth.loginOk(id, newPassword);
        assertThat(after.passwordChangeRequired()).isFalse();
        assertThat(http.get(after.bearer(), id).getStatusCode().value()).isEqualTo(200);
        assertThat(http.get(after.bearer(), teamMember.id()).getStatusCode().value()).isEqualTo(200);
        assertThat(http.ids(http.list(after.bearer(), "?email=" + teamMember.id()))).containsExactly(teamMember.id());
        assertThat(http.create(after.bearer(), "Pessoa Nova", "tm." + suffix() + DOMAIN, "Tecnologia",
            "TEAM_MEMBER").getStatusCode().value()).isEqualTo(201);
        assertThat(http.create(after.bearer(), "Pessoa Nova", "coord." + suffix() + DOMAIN, "Tecnologia",
            "COORD").getStatusCode().value()).isEqualTo(403);
        // A senha temporária deixou de valer
        assertThat(auth.login(id, temporary).getStatusCode().value()).isEqualTo(401);
    }

    // R003-07 CA-02 (também para reativação e redefinição)
    @Test
    void temporaryPasswordsDifferAndFollowPolicy() {
        List<String> passwords = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ResponseEntity<String> created = http.create(admin, "Pessoa Sorteio", "sorteio." + suffix() + DOMAIN,
                "Tecnologia", "TEAM_MEMBER");
            assertThat(created.getStatusCode().value()).isEqualTo(201);
            passwords.add(http.temporaryPassword(created));
            ids.add(http.json(created).get("id").asText());
        }
        for (int i = 0; i < 2; i++) {
            ResponseEntity<String> reset = http.passwordReset(admin, ids.get(0));
            assertThat(reset.getStatusCode().value()).isEqualTo(200);
            passwords.add(http.temporaryPassword(reset));
        }
        assertThat(http.delete(admin, ids.get(1)).getStatusCode().value()).isEqualTo(204);
        ResponseEntity<String> reactivated = http.reactivate(admin, ids.get(1));
        assertThat(reactivated.getStatusCode().value()).isEqualTo(200);
        passwords.add(http.temporaryPassword(reactivated));

        assertThat(passwords).hasSize(8).doesNotHaveDuplicates();
        for (String password : passwords) {
            // R002-18: 12 a 64 caracteres, até 72 bytes
            assertThat(password.length()).isBetween(12, 64);
            assertThat(password.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(72);
            assertThat(password).matches(TEMPORARY_PASSWORD_FORMAT);
        }
        // Só a última senha de cada pessoa vale
        assertThat(auth.login(ids.get(0), passwords.get(0)).getStatusCode().value()).isEqualTo(401);
        assertThat(auth.login(ids.get(0), passwords.get(5)).getStatusCode().value()).isEqualTo(401);
        auth.loginOk(ids.get(0), passwords.get(6));
        auth.loginOk(ids.get(1), passwords.get(7));
    }

    // R003-07 CA-04, R003-18 CA-03 (nenhuma outra rota mostra a senha temporária)
    @Test
    void temporaryPasswordNeverShownAgain() {
        String manager = auth.loginOk(fixtures.employee(false, "MANAGER", "Tecnologia")).bearer();
        String email = "uma.vez." + suffix() + DOMAIN;
        ResponseEntity<String> created = http.create(manager, "Pessoa Uma Vez", email, "Arquitetura", "COORD");
        assertThat(created.getStatusCode().value()).isEqualTo(201);
        String id = http.json(created).get("id").asText();
        String temporary = http.temporaryPassword(created);

        List<ResponseEntity<String>> later = new ArrayList<>();
        later.add(http.get(manager, id));
        later.add(http.get(admin, id));
        later.add(http.list(manager, "?email=" + email));
        later.add(http.list(admin, "?size=100&name=Uma Vez"));
        later.add(http.patch(manager, id, "{\"name\": \"Pessoa Renomeada\"}"));
        later.add(http.create(manager, "Pessoa Repetida", email, "Arquitetura", "COORD"));
        later.add(http.create(manager, "Pessoa Proibida", email, "Arquitetura", "MANAGER"));
        later.add(http.reactivate(manager, id));
        later.add(http.patch(manager, id, "{\"name\": null}"));
        Tokens tokens = auth.loginOk(id, temporary);
        later.add(auth.listEmployees(tokens.bearer()));
        later.add(http.get(tokens.bearer(), id));

        for (ResponseEntity<String> response : later) {
            assertThat(response.getBody()).as("status %s", response.getStatusCode())
                .doesNotContain(temporary)
                .doesNotContain(EmployeeHttp.TEMPORARY_PASSWORD);
        }
        assertThat(later.get(0).getStatusCode().value()).isEqualTo(200);
        assertThat(later.get(2).getStatusCode().value()).isEqualTo(200);
        assertThat(http.ids(later.get(2))).containsExactly(id);
        assertThat(later.get(4).getStatusCode().value()).isEqualTo(200);
        assertThat(later.get(5).getStatusCode().value()).isEqualTo(409);
        assertThat(later.get(6).getStatusCode().value()).isEqualTo(403);
        assertThat(later.get(7).getStatusCode().value()).isEqualTo(409);
    }

    // R003-18 CA-04, R003-07 CA-05: o banco só tem o hash BCrypt das senhas temporárias
    @Test
    void onlyBcryptHashIsStored() {
        BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
        ResponseEntity<String> created = http.create(admin, "Pessoa Hash", "hash." + suffix() + DOMAIN,
            "Tecnologia", "TEAM_MEMBER");
        assertThat(created.getStatusCode().value()).isEqualTo(201);
        String id = http.json(created).get("id").asText();
        List<String> temporaries = new ArrayList<>(List.of(http.temporaryPassword(created)));
        ResponseEntity<String> reset = http.passwordReset(admin, id);
        assertThat(reset.getStatusCode().value()).isEqualTo(200);
        temporaries.add(http.temporaryPassword(reset));
        assertThat(http.delete(admin, id).getStatusCode().value()).isEqualTo(204);
        ResponseEntity<String> reactivated = http.reactivate(admin, id);
        assertThat(reactivated.getStatusCode().value()).isEqualTo(200);
        temporaries.add(http.temporaryPassword(reactivated));

        String hash = fixtures.passwordHash(id);
        assertThat(hash).matches(BCRYPT_COST_10);
        assertThat(bcrypt.matches(temporaries.get(2), hash)).isTrue();
        assertThat(bcrypt.matches(temporaries.get(0), hash)).isFalse();

        // Nenhuma tabela guarda o texto de nenhuma das senhas temporárias
        String everything = String.valueOf(fixtures.snapshot());
        for (String temporary : temporaries) {
            assertThat(everything.contains(temporary)).as("senha temporária no banco (valor omitido)").isFalse();
        }
    }

    // R003-08 CA-01 a CA-07; R003-10 CA-03 e CA-05
    @Test
    void patchContractEndToEnd() throws Exception {
        String manager = auth.loginOk(fixtures.employee(false, "MANAGER", "Tecnologia")).bearer();
        String target = fixtures.employee(false, "TEAM_MEMBER", "Tecnologia", "Nome Original").id();
        Map<String, Object> original = fixtures.employeeRow(target);

        // CA-01: só os campos enviados mudam; 200 com o registro atualizado
        clock.advance(Duration.ofMinutes(5));
        ResponseEntity<String> renamed = http.patch(manager, target, "{\"name\": \"  Nome Novo  \"}");
        assertThat(renamed.getStatusCode().value()).isEqualTo(200);
        assertThat(renamed.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
        JsonNode body = http.json(renamed);
        assertThat(body.get("name").asText()).isEqualTo("Nome Novo");
        assertThat(body.get("email").asText()).isEqualTo(original.get("email"));
        assertThat(body.get("department").asText()).isEqualTo("Tecnologia");
        assertThat(body.get("role").asText()).isEqualTo("TEAM_MEMBER");
        assertThat(body.get("status").asText()).isEqualTo("ACTIVE");
        Map<String, Object> afterRename = fixtures.employeeRow(target);
        assertThat(afterRename.get("name")).isEqualTo("Nome Novo");
        assertThat(afterRename.get("email")).isEqualTo(original.get("email"));
        assertThat(afterRename.get("version")).isEqualTo((Long) original.get("version") + 1);
        assertThat(jdbc.queryForObject("SELECT updated_at FROM employees WHERE id = ?", OffsetDateTime.class, target)
            .toInstant()).isEqualTo(clock.instant());

        // CA-06: e-mail normalizado (espaços e caixa)
        String local = "ana.nova." + suffix();
        ResponseEntity<String> emailChange = http.patch(manager, target,
            "{\"email\": \" " + local.toUpperCase() + "@ITAU-UNIBANCO.COM.BR \"}");
        assertThat(emailChange.getStatusCode().value()).isEqualTo(200);
        assertThat(http.json(emailChange).get("email").asText()).isEqualTo(local + DOMAIN);
        assertThat(fixtures.employeeRow(target).get("email")).isEqualTo(local + DOMAIN);

        // R003-10 CA-03 e CA-05: e-mail que só muda a caixa e corpo com valores atuais não mudam nada
        Map<String, Object> current = fixtures.employeeRow(target);
        clock.advance(Duration.ofMinutes(5));
        for (String same : List.of("{\"email\": \"" + local.toUpperCase() + "@itau-unibanco.com.br\"}",
            "{\"name\": \"Nome Novo\", \"email\": \"" + local + DOMAIN
                + "\", \"department\": \"Tecnologia\", \"role\": \"TEAM_MEMBER\"}")) {
            ResponseEntity<String> unchanged = http.patch(manager, target, same);
            assertThat(unchanged.getStatusCode().value()).isEqualTo(200);
            assertThat(http.json(unchanged).get("name").asText()).isEqualTo("Nome Novo");
            assertThat(fixtures.employeeRow(target)).as("sem mudar data nem versão").isEqualTo(current);
        }

        // CA-02, CA-04, CA-05: 400 e nada muda
        Map<String, String> invalidBodies = Map.of(
            "{\"nickname\": \"Ana\"}", "A requisição contém campos não permitidos.",
            "{\"id\": \"123456789\"}", "A requisição contém campos não permitidos.",
            "{\"status\": \"INACTIVE\"}", "A requisição contém campos não permitidos.",
            "{\"name\": null}", "Um ou mais campos são inválidos.",
            "{\"name\": \"Nome Valido\", \"department\": null}", "Um ou mais campos são inválidos.",
            "{}", EMPTY_UPDATE_DETAIL,
            "{\"name\": \"Nome", "O corpo da requisição está ausente ou não é um JSON válido.");
        for (Map.Entry<String, String> invalid : invalidBodies.entrySet()) {
            ResponseEntity<String> response = http.patch(manager, target, invalid.getKey());
            assertThat(response.getStatusCode().value()).as(invalid.getKey()).isEqualTo(400);
            assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .isTrue();
            assertThat(http.json(response).get("title").asText()).isEqualTo(BAD_REQUEST_TITLE);
            assertThat(http.json(response).get("detail").asText()).as(invalid.getKey()).isEqualTo(invalid.getValue());
        }
        assertThat(auth.errorFields(http.patch(manager, target, "{\"name\": null}"))).containsExactly("name");
        assertThat(auth.errorFields(http.patch(manager, target, "{\"id\": \"123456789\"}"))).containsExactly("id");

        // CA-03: todas as regras do cadastro, num único 400 com todos os campos
        ResponseEntity<String> allInvalid = http.patch(manager, target,
            "{\"name\": \"Nome\\u0001Controle\", \"email\": \"fora@outro.com\", \"department\": \"Inexistente\", "
                + "\"role\": \"ADMIN\"}");
        assertThat(allInvalid.getStatusCode().value()).isEqualTo(400);
        assertThat(auth.errorFields(allInvalid)).contains("name", "email", "department", "role");
        assertThat(http.patch(manager, target, "{\"name\": \"   \"}").getStatusCode().value()).isEqualTo(400);
        assertThat(http.patch(manager, target, "{\"name\": \"" + "a".repeat(101) + "\"}").getStatusCode().value())
            .isEqualTo(400);
        assertThat(fixtures.employeeRow(target)).as("nenhum 400 mudou o registro").isEqualTo(current);

        // CA-07: alterações simultâneas nunca se perdem em silêncio: cada uma é 200 ou 409, e a versão final
        // soma exatamente as que responderam 200
        TestAccount otherManager = fixtures.employee(false, "MANAGER", "Arquitetura");
        String secondBearer = auth.loginOk(otherManager).bearer();
        int successes = 0;
        int conflicts = 0;
        long versionBefore = (Long) fixtures.employeeRow(target).get("version");
        for (int round = 0; round < 5; round++) {
            String nameOne = "Rodada Um " + (char) ('A' + round);
            String nameTwo = "Rodada Dois " + (char) ('A' + round);
            List<ResponseEntity<String>> responses = concurrently(
                () -> http.patch(manager, target, "{\"name\": \"" + nameOne + "\"}"),
                () -> http.patch(secondBearer, target, "{\"name\": \"" + nameTwo + "\"}"));
            for (ResponseEntity<String> response : responses) {
                int status = response.getStatusCode().value();
                assertThat(status).as("corpo: %s", response.getBody()).isIn(200, 409);
                if (status == 200) {
                    successes++;
                } else {
                    conflicts++;
                    assertThat(http.json(response).get("title").asText()).isEqualTo(CONFLICT_TITLE);
                    assertThat(http.json(response).get("detail").asText()).isEqualTo(CONCURRENT_UPDATE_DETAIL);
                }
            }
            assertThat(fixtures.employeeRow(target).get("name")).isIn(nameOne, nameTwo);
        }
        assertThat(successes + conflicts).isEqualTo(10);
        assertThat(successes).isGreaterThanOrEqualTo(5);
        assertThat(fixtures.employeeRow(target).get("version")).isEqualTo(versionBefore + successes);
    }

    // R003-12 CA-01, CA-02, CA-08; Dúvida 6 (reativação zera tentativas e bloqueio)
    @Test
    void reactivationIssuesNewPasswordAndOldTokensStayRevoked() {
        String manager = auth.loginOk(fixtures.employee(false, "MANAGER", "Tecnologia")).bearer();
        TestAccount person = fixtures.employee(false, "COORD", "Arquitetura", "Pessoa Reativada");
        Tokens sessionOne = auth.loginOk(person);
        Tokens sessionTwo = auth.loginOk(person);
        Map<String, Object> before = fixtures.employeeRow(person.id());

        assertThat(http.delete(manager, person.id()).getStatusCode().value()).isEqualTo(204);
        assertThat(fixtures.revocationReasons(person.id())).containsOnly("EMPLOYEE_DEACTIVATED");
        fixtures.lockUntil(person.id(), clock.instant().plus(Duration.ofMinutes(10)));

        ResponseEntity<String> reactivated = http.reactivate(manager, person.id());

        assertThat(reactivated.getStatusCode().value()).isEqualTo(200);
        assertThat(reactivated.getHeaders().getCacheControl()).contains("no-store");
        JsonNode body = http.json(reactivated);
        assertThat(body.get("id").asText()).isEqualTo(person.id());
        assertThat(body.get("name").asText()).isEqualTo(before.get("name"));
        assertThat(body.get("email").asText()).isEqualTo(before.get("email"));
        assertThat(body.get("department").asText()).isEqualTo("Arquitetura");
        assertThat(body.get("role").asText()).isEqualTo("COORD");
        assertThat(body.get("status").asText()).isEqualTo("ACTIVE");
        String temporary = http.temporaryPassword(reactivated);
        assertThat(fixtures.lockedUntil(person.id())).isEmpty();
        assertThat(fixtures.failedAttempts(person.id())).isZero();

        // CA-08: sessões anteriores à exclusão continuam revogadas
        for (Tokens old : List.of(sessionOne, sessionTwo)) {
            ResponseEntity<String> access = http.list(old.bearer(), "");
            assertThat(access.getStatusCode().value()).isEqualTo(401);
            assertThat(http.json(access).get("detail").asText()).isEqualTo(FILTER_UNAUTHORIZED_DETAIL);
            assertThat(auth.refresh(old.refreshToken()).getStatusCode().value()).isEqualTo(401);
        }
        assertThat(fixtures.revocationReasons(person.id())).containsOnly("EMPLOYEE_DEACTIVATED");

        // CA-02: senha anterior → 401; a temporária → 200 com troca obrigatória
        ResponseEntity<String> oldPassword = auth.login(person.id(), person.password());
        assertThat(oldPassword.getStatusCode().value()).isEqualTo(401);
        assertThat(http.json(oldPassword).get("detail").asText()).isEqualTo(LOGIN_FAILED_DETAIL);
        Tokens fresh = auth.loginOk(person.id(), temporary);
        assertThat(fresh.passwordChangeRequired()).isTrue();

        // Reativar de novo um registro já ativo: 409 e nada muda
        Map<String, Object> accountBefore = fixtures.accountRow(person.id());
        ResponseEntity<String> again = http.reactivate(manager, person.id());
        assertThat(again.getStatusCode().value()).isEqualTo(409);
        assertThat(http.json(again).get("detail").asText()).isEqualTo(ALREADY_ACTIVE_DETAIL);
        assertThat(fixtures.accountRow(person.id())).isEqualTo(accountBefore);
    }

    // R003-12 CA-09: duas reativações simultâneas → uma 200 e uma 409
    @Test
    void concurrentReactivationYieldsOne200AndOne409() throws Exception {
        String manager = auth.loginOk(fixtures.employee(false, "MANAGER", "Tecnologia")).bearer();
        BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
        for (int round = 0; round < 5; round++) {
            String id = fixtures.inactiveEmployee("TEAM_MEMBER", "Tecnologia", "Pessoa Disputada").id();
            long versionBefore = (Long) fixtures.employeeRow(id).get("version");

            List<ResponseEntity<String>> responses = concurrently(
                () -> http.reactivate(admin, id),
                () -> http.reactivate(manager, id));

            List<Integer> statuses = responses.stream().map(r -> r.getStatusCode().value()).sorted().toList();
            assertThat(statuses).as("rodada %s", round).containsExactly(200, 409);
            ResponseEntity<String> winner = responses.stream()
                .filter(r -> r.getStatusCode().value() == 200).findFirst().orElseThrow();
            ResponseEntity<String> loser = responses.stream()
                .filter(r -> r.getStatusCode().value() == 409).findFirst().orElseThrow();
            assertThat(http.json(loser).get("title").asText()).isEqualTo(CONFLICT_TITLE);
            assertThat(loser.getBody()).doesNotContain(EmployeeHttp.TEMPORARY_PASSWORD);

            String temporary = http.temporaryPassword(winner);
            assertThat(fixtures.employeeStatus(id)).isEqualTo("ACTIVE");
            assertThat(fixtures.employeeRow(id).get("version")).isEqualTo(versionBefore + 1);
            // A senha gravada é a da resposta vencedora (a transação perdedora foi desfeita)
            assertThat(bcrypt.matches(temporary, fixtures.passwordHash(id))).isTrue();
            assertThat(auth.loginOk(id, temporary).passwordChangeRequired()).isTrue();
        }
    }

    // Achado E1 (decisão do usuário em 01/12/2026): duas reativações e uma redefinição simultâneas sobre o mesmo
    // alvo inativo. Com a reativação travando a conta antes do funcionário, a ordem de travas era inversa à da
    // redefinição (funcionário -> conta) e podia haver deadlock (500). Toda resposta precisa ser de contrato.
    // A largada da redefinição é atrasada de 0 a 87 ms, em passos de 3 ms, para varrer o intervalo em que ela deixa
    // de ver o alvo inativo (404) e passa a vê-lo reativado (200) enquanto a outra reativação ainda está em curso.
    // Regressão: com o código anterior este teste também passou (o UPDATE com a versão antiga não casa com a linha
    // já confirmada e não espera a trava); fica para garantir a ordem de travas funcionário -> conta.
    @Test
    void concurrentReactivationAndPasswordResetNeverReturn500() throws Exception {
        String manager = auth.loginOk(fixtures.employee(false, "MANAGER", "Tecnologia")).bearer();
        for (int round = 0; round < 30; round++) {
            String id = fixtures.inactiveEmployee("TEAM_MEMBER", "Tecnologia", "Pessoa Tripla").id();
            long resetDelayMillis = round * 3L;

            List<ResponseEntity<String>> responses = concurrently(
                () -> http.reactivate(admin, id),
                () -> http.reactivate(manager, id),
                () -> {
                    pause(resetDelayMillis);
                    return http.passwordReset(admin, id);
                });

            for (int i = 0; i < 2; i++) {
                assertThat(responses.get(i).getStatusCode().value())
                    .as("rodada %s, reativação %s: %s", round, i, responses.get(i).getBody()).isIn(200, 409);
            }
            assertThat(responses.get(2).getStatusCode().value())
                .as("rodada %s, redefinição: %s", round, responses.get(2).getBody()).isIn(200, 404);
            long reactivated = responses.subList(0, 2).stream()
                .filter(r -> r.getStatusCode().value() == 200).count();
            assertThat(reactivated).as("rodada %s: exatamente uma reativação vence", round).isEqualTo(1);
            assertThat(fixtures.employeeStatus(id)).isEqualTo("ACTIVE");
        }
    }

    // R003-13 CA-01 a CA-03, CA-07
    @Test
    void passwordResetRevokesTargetSessionsAndKeepsActorSessions() {
        TestAccount actor = fixtures.employee(false, "MANAGER", "Tecnologia");
        Tokens actorTokens = auth.loginOk(actor);
        TestAccount target = fixtures.employee(false, "COORD", "Tecnologia");
        Tokens one = auth.loginOk(target);
        Tokens two = auth.loginOk(target);
        assertThat(http.list(one.bearer(), "").getStatusCode().value()).isEqualTo(200);

        ResponseEntity<String> reset = http.passwordReset(actorTokens.bearer(), target.id());

        assertThat(reset.getStatusCode().value()).isEqualTo(200);
        assertThat(reset.getHeaders().getCacheControl()).contains("no-store");
        assertThat(http.json(reset).get("id").asText()).isEqualTo(target.id());
        String temporary = http.temporaryPassword(reset);

        // CA-03: as duas sessões do alvo caem imediatamente (access e refresh)
        for (Tokens session : List.of(one, two)) {
            ResponseEntity<String> access = http.list(session.bearer(), "");
            assertThat(access.getStatusCode().value()).isEqualTo(401);
            assertThat(http.json(access).get("detail").asText()).isEqualTo(FILTER_UNAUTHORIZED_DETAIL);
            assertThat(auth.refresh(session.refreshToken()).getStatusCode().value()).isEqualTo(401);
        }
        assertThat(fixtures.revocationReasons(target.id())).hasSize(2).containsOnly("PASSWORD_RESET");

        // CA-07: as sessões de quem redefiniu continuam válidas
        assertThat(http.list(actorTokens.bearer(), "").getStatusCode().value()).isEqualTo(200);
        assertThat(fixtures.revocationReasons(actor.id())).containsOnlyNulls();
        Tokens actorRefreshed = auth.refreshOk(actorTokens.refreshToken());
        assertThat(http.list(actorRefreshed.bearer(), "").getStatusCode().value()).isEqualTo(200);

        // CA-02: senha anterior → 401; a temporária → 200 com troca obrigatória
        assertThat(auth.login(target.id(), target.password()).getStatusCode().value()).isEqualTo(401);
        Tokens fresh = auth.loginOk(target.id(), temporary);
        assertThat(fresh.passwordChangeRequired()).isTrue();
        assertThat(fixtures.passwordChangeRequired(target.id())).isTrue();
    }

    // R003-13 CA-06 (Dúvida 6 = A): a redefinição zera tentativas e bloqueio
    @Test
    void passwordResetClearsLock() {
        TestAccount target = fixtures.employee(false, "TEAM_MEMBER", "Tecnologia");
        for (int i = 0; i < 3; i++) {
            assertThat(auth.login(target.id(), fixtures.newPassword()).getStatusCode().value()).isEqualTo(401);
        }
        assertThat(fixtures.failedAttempts(target.id())).isEqualTo(3);

        ResponseEntity<String> first = http.passwordReset(admin, target.id());
        assertThat(first.getStatusCode().value()).isEqualTo(200);
        assertThat(fixtures.failedAttempts(target.id())).isZero();

        // Bloqueada até daqui a 15 minutos: depois da redefinição, entra já, sem esperar o relógio
        fixtures.lockUntil(target.id(), clock.instant().plus(Duration.ofMinutes(15)));
        ResponseEntity<String> locked = auth.login(target.id(), http.temporaryPassword(first));
        assertThat(locked.getStatusCode().value()).isEqualTo(401);

        ResponseEntity<String> second = http.passwordReset(admin, target.id());

        assertThat(second.getStatusCode().value()).isEqualTo(200);
        assertThat(fixtures.lockedUntil(target.id())).isEmpty();
        assertThat(fixtures.failedAttempts(target.id())).isZero();
        assertThat(auth.loginOk(target.id(), http.temporaryPassword(second)).passwordChangeRequired()).isTrue();
    }

    // R003-14 CA-03 e CA-01: conta criada na spec 002 (sem senha utilizável) entra depois da redefinição
    @Test
    void employeeFromSpec002WithoutPasswordLogsInAfterReset() {
        String id = fixtures.employeeWithUnusablePassword("TEAM_MEMBER", "Tecnologia");
        for (int i = 0; i < 2; i++) {
            ResponseEntity<String> denied = auth.login(id, fixtures.newPassword());
            assertThat(denied.getStatusCode().value()).isEqualTo(401);
            assertThat(http.json(denied).get("detail").asText()).isEqualTo(LOGIN_FAILED_DETAIL);
        }
        assertThat(fixtures.sessionCount(id)).isZero();

        ResponseEntity<String> reset = http.passwordReset(admin, id);

        assertThat(reset.getStatusCode().value()).isEqualTo(200);
        String temporary = http.temporaryPassword(reset);
        assertThat(fixtures.passwordHash(id)).matches(BCRYPT_COST_10);
        Tokens first = auth.loginOk(id, temporary);
        assertThat(first.passwordChangeRequired()).isTrue();
        String newPassword = fixtures.newPassword();
        assertThat(auth.changePassword(first.bearer(), temporary, newPassword).getStatusCode().value())
            .isEqualTo(204);
        Tokens after = auth.loginOk(id, newPassword);
        assertThat(http.get(after.bearer(), id).getStatusCode().value()).isEqualTo(200);
        assertThat(http.ids(http.list(after.bearer(), ""))).containsExactly(id);
    }

    // Dúvida 8 (design 003): funcionário sem conta → 500 genérico e nada gravado
    @Test
    void employeeWithoutAccountFailsWithoutChanges() {
        String id = fixtures.employeeWithoutAccount("TEAM_MEMBER", "Tecnologia");
        Map<String, Object> before = fixtures.employeeRow(id);

        ResponseEntity<String> reset = http.passwordReset(admin, id);

        assertInternalError(reset);
        assertThat(fixtures.employeeRow(id)).isEqualTo(before);
        assertThat(fixtures.accountCount(id)).isZero();

        fixtures.markEmployeeInactive(id);
        Map<String, Object> inactive = fixtures.employeeRow(id);
        ResponseEntity<String> reactivate = http.reactivate(admin, id);

        assertInternalError(reactivate);
        assertThat(fixtures.employeeRow(id)).as("continua inativo, sem mudança").isEqualTo(inactive);
        assertThat(fixtures.accountCount(id)).isZero();
    }

    // R003-18 CA-01: as três respostas com senha temporária usam Cache-Control: no-store
    @Test
    void credentialResponsesUseNoStore() {
        ResponseEntity<String> created = http.create(admin, "Pessoa Cache", "cache." + suffix() + DOMAIN,
            "Tecnologia", "TEAM_MEMBER");
        String id = http.json(created).get("id").asText();
        ResponseEntity<String> reset = http.passwordReset(admin, id);
        assertThat(http.delete(admin, id).getStatusCode().value()).isEqualTo(204);
        ResponseEntity<String> reactivated = http.reactivate(admin, id);

        for (ResponseEntity<String> response : List.of(created, reset, reactivated)) {
            assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
            assertThat(response.getHeaders().getCacheControl()).contains("no-store");
            assertThat(http.json(response).get(EmployeeHttp.TEMPORARY_PASSWORD).asText())
                .matches(TEMPORARY_PASSWORD_FORMAT);
        }
        assertThat(created.getStatusCode().value()).isEqualTo(201);
        assertThat(reset.getStatusCode().value()).isEqualTo(200);
        assertThat(reactivated.getStatusCode().value()).isEqualTo(200);
    }

    // R003-18 CA-02 (roda por último: confere a saída da classe inteira)
    @Test
    @Order(Integer.MAX_VALUE)
    void logsNeverContainTemporaryPasswordsOrHashes(CapturedOutput output) {
        // Mais um ciclo completo, inclusive com erros, para que a saída tenha de tudo
        ResponseEntity<String> created = http.create(admin, "Pessoa Log", "log." + suffix() + DOMAIN,
            "Tecnologia", "COORD");
        String id = http.json(created).get("id").asText();
        http.passwordReset(admin, id);
        http.delete(admin, id);
        http.reactivate(admin, id);
        http.reactivate(admin, id);
        http.passwordReset(admin, fixtures.employeeWithoutAccount("COORD", "Tecnologia"));
        http.patch(admin, id, "{\"name\": null}");
        fixtures.registerAllStoredHashes();

        String all = output.getAll();
        assertThat(all).contains("Erro inesperado ao processar POST /employees/");
        List<String> secrets = SECRETS.stream().filter(secret -> secret.length() >= 12).toList();
        List<String> temporaries = secrets.stream().filter(s -> s.matches(TEMPORARY_PASSWORD_FORMAT)).toList();
        assertThat(temporaries).as("senhas temporárias recebidas na classe").hasSizeGreaterThan(10);
        assertThat(secrets.stream().filter(s -> s.startsWith("$2")).count()).isGreaterThan(10);
        long leaked = secrets.stream().filter(all::contains).count();
        assertThat(leaked).as("quantidade de senhas, tokens ou hashes encontrados no log (valores omitidos)")
            .isZero();
    }

    // ---- apoio ----

    private void assertInternalError(ResponseEntity<String> response) {
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
            .isTrue();
        JsonNode body = http.json(response);
        assertThat(body.get("title").asText()).isEqualTo(INTERNAL_ERROR_TITLE);
        assertThat(body.get("detail").asText()).isEqualTo(INTERNAL_ERROR_DETAIL);
        assertThat(body.has(EmployeeHttp.TEMPORARY_PASSWORD)).isFalse();
    }

    /** Dispara as chamadas ao mesmo tempo (latch de largada) e devolve as respostas na ordem dada. */
    @SafeVarargs
    private static List<ResponseEntity<String>> concurrently(Supplier<ResponseEntity<String>>... calls)
        throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(calls.length);
        try {
            CountDownLatch ready = new CountDownLatch(calls.length);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<ResponseEntity<String>>> futures = new ArrayList<>();
            for (Supplier<ResponseEntity<String>> call : calls) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    assertThat(start.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
                    return call.get();
                }));
            }
            assertThat(ready.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<ResponseEntity<String>> responses = new ArrayList<>();
            for (Future<ResponseEntity<String>> future : futures) {
                responses.add(future.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS));
            }
            return responses;
        } finally {
            executor.shutdownNow();
        }
    }

    /** Atraso de largada de uma chamada concorrente (não substitui o relógio da aplicação). */
    private static void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
