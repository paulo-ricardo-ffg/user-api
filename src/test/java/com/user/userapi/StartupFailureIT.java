package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.user.userapi.support.ProgrammaticStartup;
import com.user.userapi.support.TestJwtKeys;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T22: a aplicação não sobe com configuração de segurança ausente ou inválida, e a falha explica o motivo sem imprimir
 * o valor (R002-08 CA-01, CA-03; R002-21 CA-06; R002-24 CA-02).
 *
 * <p>Cada subida é programática ({@link ProgrammaticStartup}) num banco novo e vazio (sem ADMIN). A falha é conferida
 * em dois lugares: na saída capturada (o log que o operador lê) e na cadeia de mensagens da exceção devolvida por
 * {@code SpringApplication.run}. A captura é registrada por método, para que cada teste veja só as próprias subidas.
 *
 * <p>Os testes de variável ausente exigem que as variáveis de ambiente reais não estejam definidas na máquina de
 * teste; isso é conferido explicitamente (falha clara, nunca teste ignorado).
 */
@Testcontainers
class StartupFailureIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final String KEY_VARIABLE = "APP_SECURITY_JWT_PRIVATE_KEY";
    private static final String PASSWORD_VARIABLE = "APP_SECURITY_ADMIN_INITIAL_PASSWORD";

    private ProgrammaticStartup startup;

    @BeforeEach
    void setUp() {
        startup = new ProgrammaticStartup(POSTGRES);
    }

    // R002-08 CA-01: chave ausente ou vazia → a subida falha citando a variável, sem imprimir valor algum
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void failsWithoutJwtPrivateKeyNamingTheVariable(CapturedOutput output) throws Exception {
        assertThat(System.getenv(KEY_VARIABLE)).as("pré-condição: %s não definida no ambiente do teste",
            KEY_VARIABLE).isNull();
        String initialPassword = "Senha-Ficticia-Admin-" + UUID.randomUUID();

        // Ausente: nenhuma propriedade nem variável
        String database = startup.newDatabase();
        List<String> missing = new ArrayList<>(startup.databaseArgs(database));
        missing.add("--app.security.admin.initial-password=" + initialPassword);
        int mark = output.getAll().length();
        String missingFailure = failureOf(missing);
        String missingLog = output.getAll().substring(mark);

        // Hoje o placeholder não resolvido chega ao leitor da chave, e a mensagem é a de chave inválida (relatado
        // na T22); o critério exige que a falha cite a variável e não mostre valor nem o placeholder cru
        assertThat(missingFailure).contains(KEY_VARIABLE).doesNotContain("${");
        assertThat(missingLog).contains(KEY_VARIABLE).doesNotContain("${");
        assertNoAdmin(database);

        // Vazia (só espaços)
        String blankDatabase = startup.newDatabase();
        List<String> blank = new ArrayList<>(startup.databaseArgs(blankDatabase));
        blank.add("--app.security.jwt.private-key=   ");
        blank.add("--app.security.admin.initial-password=" + initialPassword);
        mark = output.getAll().length();
        String blankFailure = failureOf(blank);
        String blankLog = output.getAll().substring(mark);

        assertThat(blankFailure).contains("A variável de ambiente " + KEY_VARIABLE + " está vazia.");
        assertThat(blankLog).contains("A variável de ambiente " + KEY_VARIABLE + " está vazia.");
        assertNoAdmin(blankDatabase);

        // Nenhuma chave nem a senha inicial aparecem
        assertThat(output.getAll()).doesNotContain(TestJwtKeys.privateKeyBase64()).doesNotContain(initialPassword)
            .doesNotContain("Using generated security password");
    }

    // R002-08 CA-03: chave fraca (RSA 1024), não RSA (EC) ou lixo → falha clara, sem imprimir a entrada
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void failsWithWeakOrInvalidKeyWithoutPrintingIt(CapturedOutput output) throws Exception {
        String weak = Base64.getEncoder().encodeToString(TestJwtKeys.generate(1024).getPrivate().getEncoded());
        KeyPairGenerator ecGenerator = KeyPairGenerator.getInstance("EC");
        ecGenerator.initialize(new ECGenParameterSpec("secp256r1"));
        String ec = Base64.getEncoder().encodeToString(ecGenerator.generateKeyPair().getPrivate().getEncoded());
        String garbage = "chave-ficticia-invalida-" + UUID.randomUUID();
        String weakPem = "-----BEGIN PRIVATE KEY-----\n" + weak + "\n-----END PRIVATE KEY-----";

        Map<String, String> expectedMessage = new LinkedHashMap<>();
        expectedMessage.put(weak, "A chave de " + KEY_VARIABLE + " tem menos de 2048 bits.");
        expectedMessage.put(weakPem, "A chave de " + KEY_VARIABLE + " tem menos de 2048 bits.");
        expectedMessage.put(ec, KEY_VARIABLE + " não contém uma chave privada RSA PKCS#8 válida.");
        expectedMessage.put(garbage, KEY_VARIABLE + " não contém uma chave privada RSA PKCS#8 válida.");

        for (Map.Entry<String, String> entry : expectedMessage.entrySet()) {
            String key = entry.getKey();
            List<String> args = new ArrayList<>(startup.databaseArgs(startup.newDatabase()));
            args.add("--app.security.jwt.private-key=" + key);
            args.add("--app.security.admin.initial-password=Senha-Ficticia-Admin-" + UUID.randomUUID());
            int mark = output.getAll().length();
            String failure = failureOf(args);
            String log = output.getAll().substring(mark);

            assertThat(failure).contains(entry.getValue());
            assertThat(log).contains(entry.getValue());
            for (String fragment : fragmentsOf(key)) {
                assertThat(log.contains(fragment)).as("trecho da chave no log (valor omitido)").isFalse();
                assertThat(failure.contains(fragment)).as("trecho da chave na exceção (valor omitido)").isFalse();
            }
        }
    }

    // R002-21 CA-06: sem ADMIN e sem a senha inicial (ausente ou em branco) → falha citando a variável
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void failsWithoutInitialPasswordWhenNoAdmin(CapturedOutput output) throws Exception {
        assertThat(System.getenv(PASSWORD_VARIABLE)).as("pré-condição: %s não definida no ambiente do teste",
            PASSWORD_VARIABLE).isNull();
        String expected = "A variável de ambiente " + PASSWORD_VARIABLE
            + " é obrigatória enquanto não existir conta ADMIN.";

        for (String value : new String[] {null, "", "    "}) {
            String database = startup.newDatabase();
            List<String> args = withKey(database);
            if (value != null) {
                args.add("--app.security.admin.initial-password=" + value);
            }
            int mark = output.getAll().length();
            String failure = failureOf(args);
            String log = output.getAll().substring(mark);

            assertThat(failure).contains(expected);
            assertThat(log).contains(expected);
            assertNoAdmin(database);
        }
        assertThat(output.getAll()).doesNotContain(TestJwtKeys.privateKeyBase64());
    }

    // R002-21 CA-06: senha inicial fora das regras do R002-18 → falha citando a variável e a regra, sem o valor
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void failsWithInvalidInitialPasswordNamingTheRule(CapturedOutput output) throws Exception {
        Map<String, String> expectedRule = new LinkedHashMap<>();
        expectedRule.put("Curta-Fict1", "A senha deve ter pelo menos 12 caracteres.");
        expectedRule.put("Longa-Ficticia-" + "x".repeat(50), "A senha deve ter no máximo 64 caracteres.");
        // 49 caracteres e 90 bytes em UTF-8
        expectedRule.put("Fictícia-" + "ç".repeat(40), "A senha deve ter no máximo 72 bytes em UTF-8");

        for (Map.Entry<String, String> entry : expectedRule.entrySet()) {
            String password = entry.getKey();
            String database = startup.newDatabase();
            List<String> args = withKey(database);
            args.add("--app.security.admin.initial-password=" + password);
            int mark = output.getAll().length();
            String failure = failureOf(args);
            String log = output.getAll().substring(mark);

            String prefix = "A variável de ambiente " + PASSWORD_VARIABLE + " não atende às regras de senha:";
            assertThat(failure).contains(prefix).contains(entry.getValue());
            assertThat(log).contains(prefix).contains(entry.getValue());
            assertThat(log.contains(password)).as("senha inicial no log (valor omitido)").isFalse();
            assertThat(failure.contains(password)).as("senha inicial na exceção (valor omitido)").isFalse();
            assertNoAdmin(database);
        }
    }

    // ---- apoio ----

    private List<String> withKey(String database) {
        List<String> args = new ArrayList<>(startup.databaseArgs(database));
        args.add("--app.security.jwt.private-key=" + TestJwtKeys.privateKeyBase64());
        return args;
    }

    /** Sobe a aplicação esperando falha; devolve as mensagens de toda a cadeia de causas da exceção. */
    private static String failureOf(List<String> args) {
        Throwable thrown = catchThrowable(() -> ProgrammaticStartup.run(WebApplicationType.NONE, args).close());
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

    /** Trechos de 24 caracteres espalhados pela entrada (além dela inteira). */
    private static List<String> fragmentsOf(String value) {
        List<String> fragments = new ArrayList<>();
        fragments.add(value);
        String compact = value.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
        for (int start = 0; start + 24 <= compact.length(); start += 24) {
            String fragment = compact.substring(start, start + 24);
            // Prefixos fixos da codificação PKCS#8 se repetem em qualquer chave; os trechos aleatórios bastam
            if (start >= 48 || compact.startsWith("chave-ficticia")) {
                fragments.add(fragment);
            }
        }
        return fragments;
    }

    /** Se as tabelas existirem (Flyway já rodou), não há nenhuma conta ADMIN. */
    private void assertNoAdmin(String database) throws Exception {
        try (Connection connection = startup.connect(database); Statement statement = connection.createStatement()) {
            try (ResultSet exists = statement.executeQuery("SELECT to_regclass('public.accounts') IS NOT NULL")) {
                exists.next();
                if (!exists.getBoolean(1)) {
                    return;
                }
            }
            try (ResultSet rs = statement.executeQuery("SELECT count(*) FROM accounts WHERE type = 'ADMIN'")) {
                rs.next();
                assertThat(rs.getLong(1)).isZero();
            }
        }
    }
}
