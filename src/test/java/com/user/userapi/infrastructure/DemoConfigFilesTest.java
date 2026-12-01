package com.user.userapi.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

/**
 * T14: a configuração padrão (aplicação e Compose) não ativa o perfil {@code demo} nem contém as senhas de
 * demonstração (R004-07 CA-02, R004-10 CA-03). Os arquivos são lidos da raiz do projeto (diretório de trabalho do
 * Maven). Comentários podem citar o perfil (por exemplo, para orientar o uso da sobreposição do Compose); valores e
 * chaves, não.
 */
class DemoConfigFilesTest {

    private static final List<Path> DEFAULT_FILES = List.of(
        Path.of("src", "main", "resources", "application.yaml"),
        Path.of("docker-compose.yml"),
        Path.of(".env.example"));

    /** Comentário de YAML e de {@code .env}: do {@code #} (início de linha ou depois de espaço) até o fim da linha. */
    private static final Pattern COMMENT = Pattern.compile("(?m)(^|\\s)#.*$");

    private static String read(Path file) throws IOException {
        assertThat(file).as("arquivo de configuração padrão %s", file).isRegularFile();
        return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    // R004-07 CA-02, R004-10 CA-03: nenhum valor ou chave fora de comentário cita o perfil demo
    @Test
    void defaultConfigurationDoesNotActivateDemo() throws IOException {
        for (Path file : DEFAULT_FILES) {
            String content = COMMENT.matcher(read(file)).replaceAll("$1").toLowerCase(Locale.ROOT);

            assertThat(content).as("%s sem 'demo' fora de comentários", file).doesNotContain("demo");
            // Nenhuma ativação de perfil na configuração padrão (nem de outro perfil que pudesse incluir o demo)
            assertThat(content).as("%s sem ativação de perfil", file)
                .doesNotContain("spring_profiles_active")
                .doesNotContain("profiles.active")
                .doesNotContain("profiles:");
        }
    }

    // R004-10 CA-03: as senhas de demonstração e as chaves app.demo só existem em application-demo.yaml
    @Test
    void defaultConfigurationHasNoDemoPassword() throws IOException {
        List<PropertySource<?>> demo = new YamlPropertySourceLoader()
            .load("application-demo", new ClassPathResource("application-demo.yaml"));
        Map<?, ?> demoValues = (Map<?, ?>) demo.get(0).getSource();
        String employeePassword = String.valueOf(demoValues.get("app.demo.employee-password"));
        String adminPassword = String.valueOf(demoValues.get("app.demo.admin-password"));
        assertThat(employeePassword).startsWith("Demo-");
        assertThat(adminPassword).startsWith("Demo-");

        for (Path file : DEFAULT_FILES) {
            String content = read(file);

            assertThat(content).as("%s sem as senhas de demonstração (valores omitidos)", file)
                .doesNotContain(employeePassword)
                .doesNotContain(adminPassword);
            assertThat(content.toLowerCase(Locale.ROOT)).as("%s sem chaves de senha do demo", file)
                .doesNotContain("employee-password")
                .doesNotContain("admin-password")
                .doesNotContain("app_demo");
        }
    }
}
