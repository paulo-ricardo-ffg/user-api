package com.user.userapi.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * T15 da spec 006: as credenciais do Actuator e do painel do Admin não têm valor padrão em nenhum arquivo versionado
 * (R006-05 CA-01, R006-09 CA-02, CA-03) e o painel só é publicado na interface local do host (R006-09 CA-01, Dúvida
 * 5 = A). Os arquivos são lidos da raiz do projeto (diretório de trabalho do Maven); nenhum valor é impresso.
 */
class ActuatorConfigFilesTest {

    /** As quatro variáveis de credencial da spec 006. */
    private static final List<String> CREDENTIAL_VARIABLES = List.of(
        "APP_SECURITY_ACTUATOR_USERNAME",
        "APP_SECURITY_ACTUATOR_PASSWORD",
        "ADMIN_SERVER_USERNAME",
        "ADMIN_SERVER_PASSWORD");

    /** Comentário de YAML e de {@code .env}: do {@code #} (início de linha ou depois de espaço) até o fim da linha. */
    private static final Pattern COMMENT = Pattern.compile("(?m)(^|\\s)#.*$");

    private static String read(Path file) throws IOException {
        assertThat(file).as("arquivo de configuração %s", file).isRegularFile();
        return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static String withoutComments(Path file) throws IOException {
        return COMMENT.matcher(read(file)).replaceAll("$1");
    }

    /** Todas as referências {@code ${VARIAVEL...}} da variável, com o que vem depois do nome (sem o nome). */
    private static List<String> references(String content, String variable) {
        Matcher m = Pattern.compile("\\$\\{" + Pattern.quote(variable) + "([^}]*)}").matcher(content);
        List<String> found = new ArrayList<>();
        while (m.find()) {
            found.add(m.group(1));
        }
        return found;
    }

    // R006-05 CA-01, R006-09 CA-02, CA-03: nenhum arquivo versionado dá valor padrão às credenciais
    @Test
    void noDefaultTechnicalCredential() throws IOException {
        // API: só a referência com padrão vazio (ausentes, só o status do health fica público; Dúvida 4 = A)
        String api = withoutComments(Path.of("src", "main", "resources", "application.yaml"));
        for (String variable : List.of("APP_SECURITY_ACTUATOR_USERNAME", "APP_SECURITY_ACTUATOR_PASSWORD")) {
            assertThat(references(api, variable)).as("application.yaml: %s sem valor padrão", variable)
                .containsExactly(":");
        }

        // Admin: credencial técnica sem padrão algum; login do painel com padrão vazio (validado na subida)
        String admin = withoutComments(Path.of("admin-server", "src", "main", "resources", "application.yaml"));
        for (String variable : CREDENTIAL_VARIABLES) {
            List<String> refs = references(admin, variable);
            assertThat(refs).as("admin-server application.yaml: %s referenciada", variable).isNotEmpty();
            assertThat(refs).as("admin-server application.yaml: %s sem valor padrão", variable)
                .allMatch(suffix -> suffix.isEmpty() || suffix.equals(":"));
        }

        // Compose: toda referência usa :? (sem a variável, o Compose recusa a configuração citando o nome)
        String compose = withoutComments(Path.of("docker-compose.yml"));
        for (String variable : CREDENTIAL_VARIABLES) {
            List<String> refs = references(compose, variable);
            assertThat(refs).as("docker-compose.yml: %s referenciada", variable).isNotEmpty();
            assertThat(refs).as("docker-compose.yml: %s só com :? e mensagem que cita o nome", variable)
                .allMatch(suffix -> suffix.equals(":?defina " + variable + " no .env"));
        }
        // O admin recebe as quatro e o app recebe as duas técnicas (CA-05): 2 + 2 referências técnicas no Compose
        assertThat(references(compose, "APP_SECURITY_ACTUATOR_USERNAME")).hasSize(2);
        assertThat(references(compose, "APP_SECURITY_ACTUATOR_PASSWORD")).hasSize(2);

        // .env.example: cada variável aparece uma vez e só com marcador <...>
        String example = withoutComments(Path.of(".env.example"));
        for (String variable : CREDENTIAL_VARIABLES) {
            Matcher m = Pattern.compile("(?m)^" + Pattern.quote(variable) + "=(.*)$").matcher(example);
            assertThat(m.find()).as(".env.example: %s presente", variable).isTrue();
            assertThat(m.group(1).strip()).as(".env.example: %s só com marcador", variable).matches("<[^<>]+>");
            assertThat(m.find()).as(".env.example: %s uma única vez", variable).isFalse();
        }
        assertThat(example).as(".env.example com a porta do painel").containsPattern("(?m)^ADMIN_PORT=\\d+$");
    }

    // R006-09 CA-01 (Dúvida 5 = A): o painel só é publicado em 127.0.0.1, na porta configurável ADMIN_PORT
    @Test
    void adminPortBoundToLoopbackOnly() throws IOException {
        List<String> lines = withoutComments(Path.of("docker-compose.yml")).lines().toList();

        int admin = lines.indexOf("  admin:");
        assertThat(admin).as("serviço admin no docker-compose.yml").isNotNegative();
        int ports = -1;
        for (int i = admin + 1; i < lines.size() && !lines.get(i).matches("  \\S.*") && !lines.get(i).matches("\\S.*");
            i++) {
            if (lines.get(i).strip().equals("ports:")) {
                ports = i;
                break;
            }
        }
        assertThat(ports).as("lista de portas do admin").isPositive();

        // Linhas que eram só comentário ficam em branco depois da remoção e são puladas
        List<String> entries = new ArrayList<>();
        for (int i = ports + 1; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            if (line.isEmpty()) {
                continue;
            }
            if (!line.startsWith("- ")) {
                break;
            }
            entries.add(line.substring(2).strip());
        }
        assertThat(entries).as("uma única porta publicada pelo admin")
            .containsExactly("\"127.0.0.1:${ADMIN_PORT:-8081}:8080\"");
    }
}
