package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Conteúdo dos arquivos de migration, lidos do classpath (R002-04).
 */
class MigrationFilesTest {

    private static final String V1 = "/db/migration/V1__create_departments_and_employees.sql";
    private static final String V2 = "/db/migration/V2__create_accounts_and_sessions.sql";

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
        String sql = read(V2);
        String withoutComments = LINE_COMMENT.matcher(BLOCK_COMMENT.matcher(sql).replaceAll(" ")).replaceAll(" ");

        assertThat(withoutComments).contains("CREATE TABLE accounts");
        assertThat(INSERT.matcher(withoutComments.toLowerCase(Locale.ROOT)).find()).isFalse();
    }
}
