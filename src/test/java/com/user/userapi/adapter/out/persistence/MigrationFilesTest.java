package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Conteúdo dos arquivos de migration, lidos do classpath (R002-04).
 */
class MigrationFilesTest {

    private static final String V1 = "/db/migration/V1__create_departments_and_employees.sql";
    private static final String V2 = "/db/migration/V2__create_accounts_and_sessions.sql";
    private static final String V3 = "/db/migration/V3__fix_accounts_employee_link_check.sql";
    private static final String V4 = "/db/migration/V4__add_password_reset_revocation_reason.sql";
    private static final String V5 = "/db/migration/V5__create_audit_records.sql";

    /**
     * SHA-256 da V4 no commit 02d4575, com quebras de linha normalizadas para LF. Obtido com
     * {@code git show 02d4575:src/main/resources/db/migration/V4__add_password_reset_revocation_reason.sql
     * | tr -d '\r' | sha256sum}.
     */
    private static final String V4_SHA256_AT_02D4575 =
        "3dbe7104b3e6c46f1a3d7debd901f3d9226bc550160873ba55130ba266748f6e";

    /**
     * SHA-256 da V3 no commit 865e3c0, com quebras de linha normalizadas para LF. Obtido com
     * {@code git show 865e3c0:src/main/resources/db/migration/V3__fix_accounts_employee_link_check.sql | tr -d '\r'
     * | sha256sum}.
     */
    private static final String V3_SHA256_AT_865E3C0 =
        "d34c9060a992b90a69217e4984b9dc559a564bad598a9be019d4bf1c9f9002b2";

    /**
     * SHA-256 da V2 no commit 06577f6, com quebras de linha normalizadas para LF. Obtido com
     * {@code git show 06577f6:src/main/resources/db/migration/V2__create_accounts_and_sessions.sql | tr -d '\r'
     * | sha256sum}.
     */
    private static final String V2_SHA256_AT_06577F6 =
        "447c21e43b3788b488b74cabceb0f5e939194c6a5d0d74d737eae2886316f157";

    /**
     * SHA-256 da V1 no commit 07728c8, com quebras de linha normalizadas para LF. Obtido com
     * {@code git show 07728c8:src/main/resources/db/migration/V1__create_departments_and_employees.sql | tr -d '\r'
     * | sha256sum}.
     */
    private static final String V1_SHA256_AT_07728C8 =
        "1f6f3719dd18828635a6eecba265d9e3e7f409638d062cb59561ef304f58ee52";

    private static final Pattern LINE_COMMENT = Pattern.compile("--[^\n]*");
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
    private static final Pattern INSERT = Pattern.compile("\\binsert\\b");

    private static String read(String resource) throws IOException {
        try (InputStream in = MigrationFilesTest.class.getResourceAsStream(resource)) {
            assertThat(in).as("migration %s no classpath", resource).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }

    // R002-04 CA-01: a V1 já compartilhada nunca é editada (CRLF/LF não conta como mudança)
    @Test
    void v1IsUnchangedSinceCommit07728c8() throws IOException, NoSuchAlgorithmException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(read(V1).getBytes(StandardCharsets.UTF_8));

        assertThat(HexFormat.of().formatHex(digest)).isEqualTo(V1_SHA256_AT_07728C8);
    }

    // R002-04: a V2 não cria contas nem copia funcionários (comentários ignorados)
    @Test
    void v2HasNoInsert() throws IOException {
        String withoutComments = withoutComments(read(V2));

        assertThat(withoutComments).contains("CREATE TABLE accounts");
        assertThat(INSERT.matcher(withoutComments.toLowerCase(Locale.ROOT)).find()).isFalse();
    }

    // Regra das migrations: a V2, já commitada, também não é editada; correções entram em versões novas (V3)
    @Test
    void v2IsUnchangedSinceCommit06577f6() throws IOException, NoSuchAlgorithmException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(read(V2).getBytes(StandardCharsets.UTF_8));

        assertThat(HexFormat.of().formatHex(digest)).isEqualTo(V2_SHA256_AT_06577F6);
    }

    // R002-04: a V3 só corrige a restrição; não cria contas nem copia funcionários
    @Test
    void v3HasNoInsert() throws IOException {
        String withoutComments = withoutComments(read(V3));

        assertThat(withoutComments).contains("ck_accounts_employee_link", "employee_id IS NOT NULL");
        assertThat(INSERT.matcher(withoutComments.toLowerCase(Locale.ROOT)).find()).isFalse();
    }

    // Spec 003, regra das migrations: a V3, já commitada, não é editada; a mudança do motivo de revogação entra na V4
    @Test
    void v3IsUnchangedSince865e3c0() throws IOException, NoSuchAlgorithmException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(read(V3).getBytes(StandardCharsets.UTF_8));

        assertThat(HexFormat.of().formatHex(digest)).isEqualTo(V3_SHA256_AT_865E3C0);
    }

    // Spec 003 (R003-13): a V4 só recria a restrição do motivo de revogação; não insere nem altera dados
    @Test
    void v4HasNoInsert() throws IOException {
        String withoutComments = withoutComments(read(V4));
        String lower = withoutComments.toLowerCase(Locale.ROOT);

        assertThat(withoutComments).contains("ck_sessions_revocation_reason", "'PASSWORD_RESET'", "'EMPLOYEE_DEACTIVATED'");
        assertThat(INSERT.matcher(lower).find()).isFalse();
        assertThat(Pattern.compile("\\b(update|delete)\\b").matcher(lower).find()).isFalse();
    }

    // Spec 004 (R004-05 CA-01): a V4, já commitada, não é editada; a auditoria entra na V5
    @Test
    void v4IsUnchangedSince02d4575() throws IOException, NoSuchAlgorithmException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(read(V4).getBytes(StandardCharsets.UTF_8));

        assertThat(HexFormat.of().formatHex(digest)).isEqualTo(V4_SHA256_AT_02D4575);
    }

    // Spec 004 (R004-05 CA-01, R004-10 CA-01): a V5 só cria as tabelas de auditoria; não insere nem altera dados
    @Test
    void v5HasNoInsert() throws IOException {
        String withoutComments = withoutComments(read(V5));
        String lower = withoutComments.toLowerCase(Locale.ROOT);

        assertThat(withoutComments).contains("CREATE TABLE audit_records", "CREATE TABLE audit_record_changes",
            "ck_audit_record_changes_password_without_values");
        assertThat(INSERT.matcher(lower).find()).isFalse();
        assertThat(Pattern.compile("\\b(update|delete)\\b").matcher(lower).find()).isFalse();
    }

    /**
     * Spec 004 (R004-10 CA-01): nenhuma migration, atual ou futura, insere ou copia funcionários, contas, sessões ou
     * tokens; dados de demonstração só vêm da carga do perfil {@code demo}. O único {@code INSERT} permitido é o da
     * lista fixa de departamentos (V1). Lê todos os arquivos da pasta, não só os conhecidos.
     */
    @Test
    void noMigrationInsertsEmployeesOrAccounts() throws IOException {
        Path folder = Path.of("src", "main", "resources", "db", "migration");
        List<Path> migrations;
        try (Stream<Path> files = Files.list(folder)) {
            migrations = files.filter(file -> file.getFileName().toString().endsWith(".sql")).sorted().toList();
        }
        assertThat(migrations).as("migrations V1 a V5 na pasta").hasSizeGreaterThanOrEqualTo(5);

        Pattern insertInto = Pattern.compile("\\binsert\\s+into\\s+([a-z_][a-z0-9_.\"]*)");
        Pattern copyInto = Pattern.compile("\\bcopy\\s+([a-z_][a-z0-9_.\"]*)");
        Pattern protectedTables = Pattern.compile(
            "\\b(employees|accounts|sessions|refresh_tokens|audit_records|audit_record_changes)\\b");
        for (Path migration : migrations) {
            String lower = withoutComments(Files.readString(migration, StandardCharsets.UTF_8).replace("\r\n", "\n"))
                .toLowerCase(Locale.ROOT);
            Matcher insert = insertInto.matcher(lower);
            while (insert.find()) {
                assertThat(insert.group(1)).as("tabela do INSERT em %s", migration.getFileName())
                    .isEqualTo("departments");
            }
            assertThat(copyInto.matcher(lower).find()).as("COPY em %s", migration.getFileName()).isFalse();
            // Nem INSERT ... SELECT disfarçado: nenhuma tabela protegida aparece depois de um INSERT
            Matcher anyInsert = INSERT.matcher(lower);
            while (anyInsert.find()) {
                int end = lower.indexOf(';', anyInsert.start());
                String statement = lower.substring(anyInsert.start(), end < 0 ? lower.length() : end);
                assertThat(protectedTables.matcher(statement).find())
                    .as("INSERT com tabela protegida em %s", migration.getFileName()).isFalse();
            }
        }
    }

    private static String withoutComments(String sql) {
        return LINE_COMMENT.matcher(BLOCK_COMMENT.matcher(sql).replaceAll(" ")).replaceAll(" ");
    }
}
