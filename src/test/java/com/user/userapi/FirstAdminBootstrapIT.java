package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.support.AuthHttp;
import com.user.userapi.support.AuthHttp.Tokens;
import com.user.userapi.support.ProgrammaticStartup;
import com.user.userapi.support.TestJwtKeys;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpStatus;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T22: criação do primeiro ADMIN na subida real da aplicação (R002-21 CA-01 a CA-05, R002-24 CA-02).
 *
 * <p>Cada teste usa um banco novo e vazio no mesmo contêiner PostgreSQL e sobe a aplicação de forma programática
 * ({@link ProgrammaticStartup}), com a chave de teste em memória e uma senha inicial fictícia sorteada. A funcional do
 * ADMIN é lida do log da subida, como o README orienta. A captura de saída ({@link OutputCaptureExtension}) é
 * registrada por método, e não na classe, para que cada teste veja só a saída das próprias subidas.
 */
@Testcontainers
class FirstAdminBootstrapIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final Pattern CREATED_LOG =
        Pattern.compile("Primeiro ADMIN criado\\. Funcional: ([1-9][0-9]{8})\\.");
    private static final String MUST_CHANGE_DETAIL =
        "A troca de senha é obrigatória. Use POST /auth/change-password ou faça logout.";
    private static final long TIMEOUT_SECONDS = 120;

    /**
     * Mesma chave do lock consultivo da criação do ADMIN ({@code AccountPersistenceAdapter.ADMIN_CREATION_LOCK_KEY},
     * visível só no pacote do adaptador).
     */
    private static final long ADMIN_CREATION_LOCK_KEY = 0x7573657261706901L;

    private final Set<String> secrets = ConcurrentHashMap.newKeySet();
    private ProgrammaticStartup startup;

    @BeforeEach
    void setUp() {
        startup = new ProgrammaticStartup(POSTGRES);
    }

    // R002-21 CA-01, CA-05; R002-19 (troca obrigatória até trocar a senha)
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void adminCreatedOnStartupCanLoginAndMustChangePassword(CapturedOutput output) throws Exception {
        String database = startup.newDatabase();
        String initialPassword = newPassword();

        try (ConfigurableApplicationContext context = ProgrammaticStartup.run(WebApplicationType.SERVLET,
            args(database, initialPassword))) {
            String adminId = createdAdminId(output.getAll());

            // CA-01: uma conta ADMIN, funcional de 9 dígitos, hash BCrypt e troca obrigatória
            List<Map<String, Object>> admins = query(database,
                "SELECT id, type, employee_id, password_hash, password_change_required FROM accounts");
            assertThat(admins).singleElement().satisfies(row -> {
                assertThat(row.get("id")).isEqualTo(adminId);
                assertThat(row.get("type")).isEqualTo("ADMIN");
                assertThat(row.get("employee_id")).isNull();
                assertThat((String) row.get("password_hash")).matches("\\$2[aby]?\\$10\\$[./A-Za-z0-9]{53}");
                assertThat(row.get("password_change_required")).isEqualTo(true);
            });
            assertThat(query(database, "SELECT id FROM employees WHERE id = '" + adminId + "'")).isEmpty();

            // CA-05: login com a senha inicial → 200, sujeito à troca obrigatória
            AuthHttp http = http(context);
            Tokens tokens = http.loginOk(adminId, initialPassword);
            assertThat(tokens.passwordChangeRequired()).isTrue();
            ResponseCheck.forbidden(http, http.listEmployees(tokens.bearer()), MUST_CHANGE_DETAIL);

            String newPassword = newPassword();
            assertThat(http.changePassword(tokens.bearer(), initialPassword, newPassword).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
            Tokens fresh = http.loginOk(adminId, newPassword);
            assertThat(fresh.passwordChangeRequired()).isFalse();
            assertThat(http.listEmployees(fresh.bearer()).getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(http.login(adminId, initialPassword).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
    }

    // R002-21 CA-03: subir de novo (com outra senha, ou sem a variável) não cria conta nem muda a senha do ADMIN
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void restartKeepsExistingAdmin(CapturedOutput output) throws Exception {
        String database = startup.newDatabase();
        String adminId;
        try (ConfigurableApplicationContext first = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(database, newPassword()))) {
            adminId = createdAdminId(output.getAll());
        }
        Map<String, Object> before = single(query(database, "SELECT * FROM accounts"));

        List<List<String>> restarts = List.of(
            args(database, newPassword()),
            args(database, "   "),
            args(database, null),
            args(database, "curta"));
        for (List<String> restartArgs : restarts) {
            int mark = output.getAll().length();
            try (ConfigurableApplicationContext again = ProgrammaticStartup.run(WebApplicationType.NONE,
                restartArgs)) {
                assertThat(again.isActive()).isTrue();
            }
            assertThat(output.getAll().substring(mark)).doesNotContain("Primeiro ADMIN criado");
            List<Map<String, Object>> accounts = query(database, "SELECT * FROM accounts");
            assertThat(accounts).hasSize(1);
            assertThat(single(accounts)).isEqualTo(before);
            assertThat(single(accounts).get("id")).isEqualTo(adminId);
        }
    }

    /**
     * R002-21 CA-04: três instâncias subindo juntas num banco sem ADMIN criam um só.
     *
     * <p>Para que as três cheguem de fato ao trecho crítico ao mesmo tempo, o teste segura antes o mesmo lock
     * consultivo que a criação do ADMIN usa (sessão própria, {@code pg_advisory_lock}); sobe as instâncias uma a uma
     * (o sistema de log do Spring Boot não aceita duas inicializações simultâneas na mesma JVM), espera cada uma ficar
     * parada no lock e só então solta o lock: as três disputam a criação juntas. Se a chave do lock divergir da
     * aplicação, nenhuma instância para no lock e o teste falha pelo prazo.
     */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void concurrentBootstrapCreatesSingleAdmin(CapturedOutput output) throws Exception {
        String database = startup.newDatabase();
        int instances = 3;
        ExecutorService executor = Executors.newFixedThreadPool(instances);
        List<ConfigurableApplicationContext> contexts = new ArrayList<>();
        try (Connection lockHolder = startup.connect(database)) {
            try (Statement statement = lockHolder.createStatement()) {
                statement.execute("SELECT pg_advisory_lock(" + ADMIN_CREATION_LOCK_KEY + ")");
            }
            List<Future<ConfigurableApplicationContext>> futures = new ArrayList<>();
            for (int i = 1; i <= instances; i++) {
                List<String> instanceArgs = args(database, newPassword());
                futures.add(executor.submit(() -> ProgrammaticStartup.run(WebApplicationType.NONE, instanceArgs)));
                awaitAdvisoryWaiters(database, i);
            }
            assertThat(query(database, "SELECT id FROM accounts")).as("nenhuma criou o ADMIN antes do lock")
                .isEmpty();
            try (Statement statement = lockHolder.createStatement()) {
                statement.execute("SELECT pg_advisory_unlock(" + ADMIN_CREATION_LOCK_KEY + ")");
            }
            for (Future<ConfigurableApplicationContext> future : futures) {
                contexts.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }

            assertThat(contexts).allSatisfy(context -> assertThat(context.isActive()).isTrue());
            List<Map<String, Object>> admins = query(database, "SELECT id FROM accounts WHERE type = 'ADMIN'");
            assertThat(admins).hasSize(1);
            Matcher created = CREATED_LOG.matcher(output.getAll());
            List<String> logged = new ArrayList<>();
            while (created.find()) {
                logged.add(created.group(1));
            }
            assertThat(logged).containsExactly((String) single(admins).get("id"));
        } finally {
            contexts.forEach(ConfigurableApplicationContext::close);
            executor.shutdownNow();
        }
    }

    /**
     * R002-21 CA-02, R002-24 CA-02: o log mostra a funcional e nunca a senha nem o hash. A subida roda com o pacote da
     * aplicação em {@code TRACE} e o Spring Security em {@code DEBUG}, para cobrir os níveis detalhados dos nossos
     * componentes (o log de parâmetros SQL do Hibernate fica no padrão: ligá-lo é escolha de operação).
     */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void logShowsIdNeverPasswordOrHash(CapturedOutput output) throws Exception {
        String database = startup.newDatabase();
        String initialPassword = newPassword();
        List<String> verboseArgs = new ArrayList<>(args(database, initialPassword));
        verboseArgs.add("--logging.level.com.user.userapi=TRACE");
        verboseArgs.add("--logging.level.org.springframework.security=DEBUG");

        try (ConfigurableApplicationContext context = ProgrammaticStartup.run(WebApplicationType.SERVLET,
            verboseArgs)) {
            // Também o primeiro login e a troca, que leem e gravam o hash
            AuthHttp http = http(context);
            String adminId = createdAdminId(output.getAll());
            Tokens tokens = http.loginOk(adminId, initialPassword);
            http.changePassword(tokens.bearer(), initialPassword, newPassword());

            String hash = (String) single(query(database, "SELECT password_hash FROM accounts")).get("password_hash");
            secrets.add(hash);
            secrets.add(TestJwtKeys.privateKeyBase64());

            String all = output.getAll();
            assertThat(all).contains("Primeiro ADMIN criado. Funcional: " + adminId
                + ". Faça login com a senha inicial e troque a senha.");
            assertThat(all).doesNotContain("Using generated security password");
            List<String> checked = new ArrayList<>(secrets);
            assertThat(checked).hasSizeGreaterThanOrEqualTo(5);
            long leaked = checked.stream().filter(all::contains).count();
            assertThat(leaked).as("quantidade de senhas, tokens, hashes ou chaves no log (valores omitidos)")
                .isZero();
        }
    }

    // ---- apoio ----

    private String newPassword() {
        String password = "Senha-Ficticia-Admin-" + UUID.randomUUID();
        secrets.add(password);
        return password;
    }

    /** Banco, chave de teste e, se informada, a senha inicial do ADMIN. */
    private List<String> args(String database, String initialPassword) {
        List<String> args = new ArrayList<>(startup.databaseArgs(database));
        args.add("--app.security.jwt.private-key=" + TestJwtKeys.privateKeyBase64());
        if (initialPassword != null) {
            args.add("--app.security.admin.initial-password=" + initialPassword);
        }
        return args;
    }

    private AuthHttp http(ConfigurableApplicationContext context) {
        TestRestTemplate rest = new TestRestTemplate(new RestTemplateBuilder()
            .rootUri("http://localhost:" + ProgrammaticStartup.localPort(context)));
        return new AuthHttp(rest, context.getBean(ObjectMapper.class), secrets);
    }

    /** Espera até haver {@code expected} conexões paradas no lock consultivo do banco (sondagem curta, com prazo). */
    private void awaitAdvisoryWaiters(String database, int expected) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(TIMEOUT_SECONDS);
        String sql = """
            SELECT count(*) FROM pg_stat_activity
             WHERE datname = current_database() AND pid <> pg_backend_pid()
               AND wait_event_type = 'Lock' AND wait_event = 'advisory'
            """;
        try (Connection connection = startup.connect(database); Statement statement = connection.createStatement()) {
            while (System.nanoTime() < deadline) {
                try (ResultSet rs = statement.executeQuery(sql)) {
                    rs.next();
                    if (rs.getInt(1) >= expected) {
                        return;
                    }
                }
                // Intervalo curto entre consultas; o laço termina assim que vê a espera.
                Thread.sleep(50);
            }
        }
        throw new AssertionError("Instâncias paradas no lock do ADMIN: esperadas " + expected);
    }

    private static String createdAdminId(String log) {
        Matcher matcher = CREATED_LOG.matcher(log);
        assertThat(matcher.find()).as("log da criação do primeiro ADMIN").isTrue();
        String id = matcher.group(1);
        assertThat(matcher.find()).as("um único log de criação").isFalse();
        return id;
    }

    private List<Map<String, Object>> query(String database, String sql) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Connection connection = startup.connect(database); Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(sql)) {
            int columns = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= columns; i++) {
                    row.put(rs.getMetaData().getColumnName(i), rs.getObject(i));
                }
                rows.add(row);
            }
        }
        return rows;
    }

    private static Map<String, Object> single(List<Map<String, Object>> rows) {
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    /** Conferência do 403 em Problem Details. */
    private static final class ResponseCheck {

        static void forbidden(AuthHttp http, org.springframework.http.ResponseEntity<String> response,
                              String detail) {
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(http.json(response).get("title").asText()).isEqualTo("Acesso negado");
            assertThat(http.json(response).get("detail").asText()).isEqualTo(detail);
        }
    }
}
