package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.infrastructure.DemoDataInitializer;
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
import org.springframework.http.ResponseEntity;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T15: perfil {@code demo} na subida real da aplicação (R004-07 a R004-11, R004-14 CA-02).
 *
 * <p>Como o {@code FirstAdminBootstrapIT}: cada teste usa um banco novo e vazio no mesmo contêiner PostgreSQL e sobe a
 * aplicação de forma programática ({@link ProgrammaticStartup}), com a chave de teste em memória. O perfil é ativado
 * só por argumento explícito ({@code --spring.profiles.active=demo}); os dados e as senhas vêm do
 * {@code application-demo.yaml} real. As funcionais são lidas do log da subida, como o README orienta. A captura de
 * saída ({@link OutputCaptureExtension}) é registrada por método, para que cada teste veja só as próprias subidas.
 */
@Testcontainers
class DemoProfileIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    /** Credenciais públicas de demonstração (application-demo.yaml e README). */
    private static final String DEMO_EMPLOYEE_PASSWORD = "Demo-Pessoas-2026!";
    private static final String DEMO_ADMIN_PASSWORD = "Demo-Admin-2026!";
    private static final String DOMAIN = "itau-unibanco.com.br";

    private static final String ACTIVE_WARNING = "Perfil demo ATIVO: cria pessoas e credenciais públicas de "
        + "demonstração. Não use em produção.";
    private static final String SKIPPED_WARNING = "Carga do perfil demo ignorada: o banco não está vazio.";
    private static final Pattern PERSON_LOG =
        Pattern.compile("(?m)Demo: funcional ([1-9][0-9]{8}) \\| ([^|\\r\\n]+) \\| ([A-Z_]+) \\| ([^\\r\\n]+)$");
    private static final Pattern ADMIN_LOG =
        Pattern.compile("Demo: ADMIN de demonstração, funcional ([1-9][0-9]{8})");
    private static final Pattern BCRYPT = Pattern.compile("\\$2[aby]?\\$10\\$[./A-Za-z0-9]{53}");
    private static final long TIMEOUT_SECONDS = 120;

    /** Mesma chave do lock consultivo do primeiro ADMIN ({@code AccountPersistenceAdapter.ADMIN_CREATION_LOCK_KEY}). */
    private static final long ADMIN_CREATION_LOCK_KEY = 0x7573657261706901L;

    /** Cenário da tabela do design 004 (Dúvida 9): nome → cargo e departamento. */
    private static final Map<String, List<String>> SCENARIO = Map.of(
        "Tiago Moreira", List.of("TEAM_MEMBER", "Tecnologia", "tiago.moreira"),
        "Carla Teixeira", List.of("COORD", "Tecnologia", "carla.teixeira"),
        "Marcos Tavares", List.of("MANAGER", "Tecnologia", "marcos.tavares"),
        "Tânia Azevedo", List.of("TEAM_MEMBER", "Arquitetura", "tania.azevedo"),
        "Caio Almeida", List.of("COORD", "Arquitetura", "caio.almeida"),
        "Mariana Assis", List.of("MANAGER", "Arquitetura", "mariana.assis"));

    private final Set<String> secrets = ConcurrentHashMap.newKeySet();
    private ProgrammaticStartup startup;

    @BeforeEach
    void setUp() {
        startup = new ProgrammaticStartup(POSTGRES);
        secrets.add(DEMO_EMPLOYEE_PASSWORD);
        secrets.add(DEMO_ADMIN_PASSWORD);
    }

    // R004-07 CA-01: sem perfil ativo, nenhuma pessoa ou conta de demonstração; só o primeiro ADMIN normal
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void defaultStartupCreatesNoDemoData(CapturedOutput output) throws Exception {
        String database = startup.newDatabase();

        try (ConfigurableApplicationContext context = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(database, false, newAdminPassword()))) {
            assertThat(context.getBeansOfType(DemoDataInitializer.class)).isEmpty();
            assertThat(context.getEnvironment().getActiveProfiles()).doesNotContain("demo");
        }

        assertThat(count(database, "SELECT count(*) FROM employees")).isZero();
        List<Map<String, Object>> accounts = query(database, "SELECT type, password_change_required FROM accounts");
        assertThat(accounts).singleElement().satisfies(row -> {
            assertThat(row.get("type")).isEqualTo("ADMIN");
            assertThat(row.get("password_change_required")).isEqualTo(true);
        });
        assertThat(output.getAll()).doesNotContain("Perfil demo").doesNotContain("Demo: ");
    }

    // R004-07 CA-03, R004-09 CA-01: banco vazio + perfil → seis pessoas e o ADMIN de demonstração, sem a senha inicial
    // do primeiro ADMIN e sem um segundo ADMIN
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void demoOnEmptyDatabaseSeedsPeopleAndAdmin(CapturedOutput output) throws Exception {
        String database = startup.newDatabase();

        try (ConfigurableApplicationContext context = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(database, true, null))) {
            assertThat(context.isActive()).isTrue();
        }

        assertThat(count(database, "SELECT count(*) FROM employees")).isEqualTo(6);
        assertThat(count(database, "SELECT count(*) FROM accounts WHERE type = 'EMPLOYEE'")).isEqualTo(6);
        List<Map<String, Object>> admins = query(database, "SELECT id FROM accounts WHERE type = 'ADMIN'");
        assertThat(admins).singleElement().satisfies(row -> assertThat(row.get("id")).isEqualTo(adminId(output)));
        assertThat(output.getAll()).doesNotContain("Primeiro ADMIN criado");
    }

    // R004-08 CA-01, CA-03: cargos e departamentos do cenário, e-mail no domínio configurado, funcional do sistema,
    // senha só como hash BCrypt, contas ligadas aos funcionários e sem troca obrigatória
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void seededDataMatchesScenario(CapturedOutput output) throws Exception {
        String database = startup.newDatabase();

        try (ConfigurableApplicationContext context = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(database, true, null))) {
            assertThat(context.isActive()).isTrue();
        }

        List<Map<String, Object>> employees = query(database,
            "SELECT id, name, email, department, role, status FROM employees ORDER BY id");
        assertThat(employees).hasSize(6);
        assertThat(employees).extracting(row -> (String) row.get("name"))
            .containsExactlyInAnyOrderElementsOf(SCENARIO.keySet());
        assertThat(employees).allSatisfy(row -> {
            List<String> expected = SCENARIO.get((String) row.get("name"));
            assertThat(row.get("role")).isEqualTo(expected.get(0));
            assertThat(row.get("department")).isEqualTo(expected.get(1));
            assertThat(row.get("email")).isEqualTo(expected.get(2) + "@" + DOMAIN);
            assertThat(row.get("status")).isEqualTo("ACTIVE");
            assertThat((String) row.get("id")).matches("[1-9][0-9]{8}");
        });
        // Funcionais do log iguais às gravadas (geradas pelo sistema, Dúvida 6)
        assertThat(loggedPeople(output.getAll())).containsExactlyInAnyOrderElementsOf(
            employees.stream().map(row -> List.of((String) row.get("id"), (String) row.get("name"),
                (String) row.get("role"), (String) row.get("department"))).toList());

        List<Map<String, Object>> accounts = query(database,
            "SELECT id, type, employee_id, password_hash, password_change_required, failed_attempts, locked_until "
                + "FROM accounts");
        assertThat(accounts).hasSize(7);
        assertThat(accounts).allSatisfy(row -> {
            assertThat((String) row.get("password_hash")).matches(BCRYPT);
            assertThat(row.get("password_hash")).isNotIn(DEMO_EMPLOYEE_PASSWORD, DEMO_ADMIN_PASSWORD);
            assertThat(row.get("password_change_required")).isEqualTo(false);
            assertThat(row.get("failed_attempts")).isEqualTo(0);
            assertThat(row.get("locked_until")).isNull();
        });
        assertThat(accounts).filteredOn(row -> "EMPLOYEE".equals(row.get("type")))
            .allSatisfy(row -> assertThat(row.get("employee_id")).isEqualTo(row.get("id")))
            .extracting(row -> row.get("id"))
            .containsExactlyInAnyOrderElementsOf(employees.stream().map(row -> row.get("id")).toList());
        assertThat(accounts).filteredOn(row -> "ADMIN".equals(row.get("type"))).singleElement()
            .satisfies(row -> assertThat(row.get("employee_id")).isNull());
        // Funcionais distintas em toda a carga, inclusive a do ADMIN
        assertThat(accounts).extracting(row -> row.get("id")).doesNotHaveDuplicates();
    }

    // R004-08 CA-01, CA-02: cada pessoa e o ADMIN entram com a senha de demonstração e listam sem 403 de troca
    // obrigatória; o ADMIN vê as seis pessoas em dois departamentos e o COORD só o próprio departamento
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void everyDemoAccountLogsInWithoutRequiredChange(CapturedOutput output) throws Exception {
        String database = startup.newDatabase();

        try (ConfigurableApplicationContext context = ProgrammaticStartup.run(WebApplicationType.SERVLET,
            args(database, true, null))) {
            AuthHttp http = http(context);
            List<List<String>> people = loggedPeople(output.getAll());
            assertThat(people).hasSize(6);

            for (List<String> person : people) {
                Tokens tokens = http.loginOk(person.get(0), DEMO_EMPLOYEE_PASSWORD);
                assertThat(tokens.passwordChangeRequired()).as(person.get(1)).isFalse();
                assertThat(http.listEmployees(tokens.bearer()).getStatusCode()).as(person.get(1))
                    .isEqualTo(HttpStatus.OK);
            }

            Tokens admin = http.loginOk(adminId(output), DEMO_ADMIN_PASSWORD);
            assertThat(admin.passwordChangeRequired()).isFalse();
            ResponseEntity<String> all = http.listEmployees(admin.bearer());
            assertThat(all.getStatusCode()).isEqualTo(HttpStatus.OK);
            JsonNode listed = http.json(all);
            assertThat(listed).hasSize(6);
            List<String> departments = new ArrayList<>();
            listed.forEach(item -> departments.add(item.get("department").asText()));
            assertThat(departments).containsOnly("Tecnologia", "Arquitetura");

            // As senhas não se cruzam: a das pessoas não abre o ADMIN, e vice-versa
            assertThat(http.login(adminId(output), DEMO_EMPLOYEE_PASSWORD).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(http.login(people.get(0).get(0), DEMO_ADMIN_PASSWORD).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

            // Roteiro do README (design 004): COORD de Tecnologia lista só ele e o TEAM_MEMBER de Tecnologia
            String coordT = idOf(people, "Carla Teixeira");
            Tokens coord = http.loginOk(coordT, DEMO_EMPLOYEE_PASSWORD);
            JsonNode coordList = http.json(http.listEmployees(coord.bearer()));
            List<String> visible = new ArrayList<>();
            coordList.forEach(item -> visible.add(item.get("id").asText()));
            assertThat(visible).containsExactlyInAnyOrder(coordT, idOf(people, "Tiago Moreira"));
        }
    }

    // R004-09 CA-02: reiniciar com o perfil não duplica nem altera nada; a carga é ignorada com WARN
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void restartDoesNotDuplicate(CapturedOutput output) throws Exception {
        String database = startup.newDatabase();
        try (ConfigurableApplicationContext first = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(database, true, null))) {
            assertThat(first.isActive()).isTrue();
        }
        List<Map<String, Object>> employeesBefore = query(database, "SELECT * FROM employees ORDER BY id");
        List<Map<String, Object>> accountsBefore = query(database, "SELECT * FROM accounts ORDER BY id");
        assertThat(employeesBefore).hasSize(6);
        assertThat(accountsBefore).hasSize(7);

        int mark = output.getAll().length();
        try (ConfigurableApplicationContext again = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(database, true, null))) {
            assertThat(again.isActive()).isTrue();
        }

        String restartLog = output.getAll().substring(mark);
        assertThat(restartLog).contains(SKIPPED_WARNING).doesNotContain("Demo: funcional")
            .doesNotContain("Demo: ADMIN").doesNotContain("Primeiro ADMIN criado");
        assertThat(query(database, "SELECT * FROM employees ORDER BY id")).isEqualTo(employeesBefore);
        assertThat(query(database, "SELECT * FROM accounts ORDER BY id")).isEqualTo(accountsBefore);
    }

    // R004-09 CA-03: banco com o primeiro ADMIN (sem perfil) ou com funcionário antigo sem conta → nada do demo, WARN
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void nonEmptyDatabaseSkipsWithWarning(CapturedOutput output) throws Exception {
        // 1) Primeiro ADMIN criado numa subida sem o perfil
        String withAdmin = startup.newDatabase();
        try (ConfigurableApplicationContext first = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(withAdmin, false, newAdminPassword()))) {
            assertThat(first.isActive()).isTrue();
        }
        List<Map<String, Object>> adminBefore = query(withAdmin, "SELECT * FROM accounts");
        int mark = output.getAll().length();
        try (ConfigurableApplicationContext demo = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(withAdmin, true, null))) {
            assertThat(demo.isActive()).isTrue();
        }
        assertSkipped(output.getAll().substring(mark));
        assertThat(count(withAdmin, "SELECT count(*) FROM employees")).isZero();
        assertThat(query(withAdmin, "SELECT * FROM accounts")).isEqualTo(adminBefore);

        // 2) Funcionário antigo sem conta (como os registros de sandbox anteriores à spec 002), nenhuma conta
        String withEmployee = startup.newDatabase();
        try (ConfigurableApplicationContext migrate = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(withEmployee, false, newAdminPassword()))) {
            assertThat(migrate.isActive()).isTrue();
        }
        execute(withEmployee, "DELETE FROM accounts");
        execute(withEmployee, """
            INSERT INTO employees (id, name, email, department, role, status, created_at, updated_at)
            VALUES ('123456789', 'Ana Souza', 'ana.souza@itau-unibanco.com.br', 'Tecnologia', 'COORD', 'ACTIVE',
                    now(), now())
            """);
        mark = output.getAll().length();
        // Sem a carga, o primeiro ADMIN segue a regra normal da spec 002 (exige a senha inicial)
        try (ConfigurableApplicationContext demo = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(withEmployee, true, newAdminPassword()))) {
            assertThat(demo.isActive()).isTrue();
        }
        String log = output.getAll().substring(mark);
        assertSkipped(log);
        assertThat(log).contains("Primeiro ADMIN criado");
        assertThat(query(withEmployee, "SELECT id FROM employees")).singleElement()
            .satisfies(row -> assertThat(row.get("id")).isEqualTo("123456789"));
        assertThat(count(withEmployee, "SELECT count(*) FROM accounts WHERE type = 'EMPLOYEE'")).isZero();
        assertThat(count(withEmployee, "SELECT count(*) FROM accounts WHERE type = 'ADMIN'")).isEqualTo(1);
    }

    /**
     * R004-09 CA-04: duas instâncias com o perfil subindo juntas no mesmo banco vazio criam um único conjunto.
     *
     * <p>Como no {@code FirstAdminBootstrapIT}: o teste segura antes o lock consultivo do primeiro ADMIN (que a carga
     * também usa), sobe as instâncias uma a uma (o sistema de log do Spring Boot não aceita duas inicializações
     * simultâneas na mesma JVM), espera cada uma ficar parada no lock e só então solta: as duas disputam a carga
     * juntas. Se a carga não usasse o lock, a primeira instância não pararia e o teste falharia pelo prazo.
     */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void concurrentStartupsSeedOnce(CapturedOutput output) throws Exception {
        // Banco novo, sem schema: a primeira instância roda o Flyway antes de parar no lock (uma subida prévia sem o
        // perfil não serviria, porque criaria o primeiro ADMIN).
        String database = startup.newDatabase();
        int instances = 2;
        ExecutorService executor = Executors.newFixedThreadPool(instances);
        List<ConfigurableApplicationContext> contexts = new ArrayList<>();
        try (Connection lockHolder = startup.connect(database)) {
            try (Statement statement = lockHolder.createStatement()) {
                statement.execute("SELECT pg_advisory_lock(" + ADMIN_CREATION_LOCK_KEY + ")");
            }
            List<Future<ConfigurableApplicationContext>> futures = new ArrayList<>();
            for (int i = 1; i <= instances; i++) {
                List<String> instanceArgs = args(database, true, null);
                futures.add(executor.submit(() -> ProgrammaticStartup.run(WebApplicationType.NONE, instanceArgs)));
                awaitAdvisoryWaiters(database, i);
            }
            assertThat(count(database, "SELECT count(*) FROM accounts")).as("nada criado antes do lock").isZero();
            try (Statement statement = lockHolder.createStatement()) {
                statement.execute("SELECT pg_advisory_unlock(" + ADMIN_CREATION_LOCK_KEY + ")");
            }
            for (Future<ConfigurableApplicationContext> future : futures) {
                contexts.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }

            assertThat(contexts).allSatisfy(context -> assertThat(context.isActive()).isTrue());
            assertThat(count(database, "SELECT count(*) FROM employees")).isEqualTo(6);
            assertThat(count(database, "SELECT count(*) FROM accounts WHERE type = 'EMPLOYEE'")).isEqualTo(6);
            List<Map<String, Object>> admins = query(database, "SELECT id FROM accounts WHERE type = 'ADMIN'");
            assertThat(admins).hasSize(1);
            String all = output.getAll();
            List<String> loggedAdmins = new ArrayList<>();
            Matcher admin = ADMIN_LOG.matcher(all);
            while (admin.find()) {
                loggedAdmins.add(admin.group(1));
            }
            assertThat(loggedAdmins).containsExactly((String) admins.get(0).get("id"));
            assertThat(occurrences(all, SKIPPED_WARNING)).isEqualTo(1);
            assertThat(all).doesNotContain("Primeiro ADMIN criado");
        } finally {
            contexts.forEach(ConfigurableApplicationContext::close);
            executor.shutdownNow();
        }
    }

    // R004-10 CA-02: com o perfil, o log traz em WARN o aviso de perfil ativo, credenciais públicas e não-produção;
    // o aviso vem também quando a carga é ignorada
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void warnsThatProfileIsActive(CapturedOutput output) throws Exception {
        String database = startup.newDatabase();
        try (ConfigurableApplicationContext first = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(database, true, null))) {
            assertThat(first.isActive()).isTrue();
        }
        try (ConfigurableApplicationContext again = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(database, true, null))) {
            assertThat(again.isActive()).isTrue();
        }

        List<String> warnings = output.getAll().lines().filter(line -> line.contains(ACTIVE_WARNING)).toList();
        assertThat(warnings).hasSize(2).allSatisfy(line -> assertThat(line).contains("WARN"));
    }

    /**
     * R004-11 CA-01, CA-02: o log mostra funcional, cargo e departamento de cada pessoa e a funcional do ADMIN, e nunca
     * as senhas de demonstração nem os hashes gravados. A subida roda com o pacote da aplicação em {@code TRACE} e o
     * Spring Security em {@code DEBUG}; os logins de todas as contas também entram na verificação.
     */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void logsShowIdsAndNeverPasswordsOrHashes(CapturedOutput output) throws Exception {
        String database = startup.newDatabase();
        List<String> verboseArgs = new ArrayList<>(args(database, true, null));
        verboseArgs.add("--logging.level.com.user.userapi=TRACE");
        verboseArgs.add("--logging.level.org.springframework.security=DEBUG");

        try (ConfigurableApplicationContext context = ProgrammaticStartup.run(WebApplicationType.SERVLET,
            verboseArgs)) {
            AuthHttp http = http(context);
            List<List<String>> people = loggedPeople(output.getAll());
            assertThat(people).hasSize(6);
            for (List<String> person : people) {
                http.loginOk(person.get(0), DEMO_EMPLOYEE_PASSWORD);
            }
            http.loginOk(adminId(output), DEMO_ADMIN_PASSWORD);

            String all = output.getAll();
            List<Map<String, Object>> employees = query(database, "SELECT id, role, department FROM employees");
            assertThat(employees).allSatisfy(row -> assertThat(all).contains("Demo: funcional " + row.get("id")
                + " | ").contains(" | " + row.get("role") + " | " + row.get("department")));
            assertThat(all).contains("Demo: ADMIN de demonstração, funcional "
                + single(query(database, "SELECT id FROM accounts WHERE type = 'ADMIN'")).get("id"));

            query(database, "SELECT password_hash FROM accounts")
                .forEach(row -> secrets.add((String) row.get("password_hash")));
            secrets.add(TestJwtKeys.privateKeyBase64());
            List<String> checked = new ArrayList<>(secrets);
            // 2 senhas, 7 hashes, a chave e os tokens dos logins
            assertThat(checked).hasSizeGreaterThanOrEqualTo(10);
            long leaked = checked.stream().filter(all::contains).count();
            assertThat(leaked).as("quantidade de senhas, tokens, hashes ou chaves no log (valores omitidos)")
                .isZero();
        }
    }

    // R004-08 CA-04: a carga não é operação da API e não grava auditoria
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void seedWritesNoAudit(CapturedOutput output) throws Exception {
        String database = startup.newDatabase();
        try (ConfigurableApplicationContext context = ProgrammaticStartup.run(WebApplicationType.NONE,
            args(database, true, null))) {
            assertThat(context.isActive()).isTrue();
        }

        assertThat(count(database, "SELECT count(*) FROM employees")).isEqualTo(6);
        assertThat(count(database, "SELECT count(*) FROM audit_records")).isZero();
        assertThat(count(database, "SELECT count(*) FROM audit_record_changes")).isZero();
    }

    // ---- apoio ----

    private void assertSkipped(String log) {
        assertThat(log).contains(ACTIVE_WARNING).contains(SKIPPED_WARNING)
            .doesNotContain("Demo: funcional").doesNotContain("Demo: ADMIN");
        assertThat(log.lines().filter(line -> line.contains(SKIPPED_WARNING)))
            .singleElement().satisfies(line -> assertThat(line).contains("WARN"));
    }

    private String newAdminPassword() {
        String password = "Senha-Ficticia-Admin-" + UUID.randomUUID();
        secrets.add(password);
        return password;
    }

    /** Banco, chave de teste, perfil demo (se pedido) e, se informada, a senha inicial do primeiro ADMIN. */
    private List<String> args(String database, boolean demo, String initialAdminPassword) {
        List<String> args = new ArrayList<>(startup.databaseArgs(database));
        args.add("--app.security.jwt.private-key=" + TestJwtKeys.privateKeyBase64());
        if (demo) {
            args.add("--spring.profiles.active=demo");
        }
        if (initialAdminPassword != null) {
            args.add("--app.security.admin.initial-password=" + initialAdminPassword);
        }
        return args;
    }

    private AuthHttp http(ConfigurableApplicationContext context) {
        TestRestTemplate rest = new TestRestTemplate(new RestTemplateBuilder()
            .rootUri("http://localhost:" + ProgrammaticStartup.localPort(context)));
        return new AuthHttp(rest, context.getBean(ObjectMapper.class), secrets);
    }

    /** Pessoas no log da carga: [funcional, nome, cargo, departamento]. */
    private static List<List<String>> loggedPeople(String log) {
        List<List<String>> people = new ArrayList<>();
        Matcher matcher = PERSON_LOG.matcher(log);
        while (matcher.find()) {
            people.add(List.of(matcher.group(1), matcher.group(2), matcher.group(3), matcher.group(4).strip()));
        }
        return people;
    }

    private static String idOf(List<List<String>> people, String name) {
        return people.stream().filter(person -> person.get(1).equals(name)).map(person -> person.get(0))
            .findFirst().orElseThrow(() -> new AssertionError("pessoa ausente no log: " + name));
    }

    /** Funcional do ADMIN de demonstração no log; exige exatamente um registro. */
    private static String adminId(CapturedOutput output) {
        Matcher matcher = ADMIN_LOG.matcher(output.getAll());
        assertThat(matcher.find()).as("log do ADMIN de demonstração").isTrue();
        String id = matcher.group(1);
        assertThat(matcher.find()).as("um único log do ADMIN de demonstração").isFalse();
        return id;
    }

    private static int occurrences(String text, String fragment) {
        int count = 0;
        for (int index = text.indexOf(fragment); index >= 0; index = text.indexOf(fragment, index + 1)) {
            count++;
        }
        return count;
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
        throw new AssertionError("Instâncias paradas no lock da carga do demo: esperadas " + expected);
    }

    private void execute(String database, String sql) throws SQLException {
        try (Connection connection = startup.connect(database); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private long count(String database, String sql) throws SQLException {
        try (Connection connection = startup.connect(database); Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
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
}
