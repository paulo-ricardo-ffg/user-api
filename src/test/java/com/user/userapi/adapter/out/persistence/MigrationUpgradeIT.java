package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.UserApiApplication;
import com.user.userapi.support.TestJwtKeys;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T14, R002-04 CA-02: atualização de um banco que já estava na V1 (com funcionários da Fase 2) para a versão desta
 * spec. O Flyway é usado de forma programática: primeiro só até a V1 ({@code target("1")}), depois sem alvo, como faz
 * a aplicação ao subir. Por fim, a aplicação real sobe sobre o banco atualizado, para provar que não há migration
 * pendente e que o Hibernate valida o schema ({@code ddl-auto=validate}).
 */
@Testcontainers
class MigrationUpgradeIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    /** Mesmo local padrão usado pelo Spring Boot. */
    private static final String LOCATION = "classpath:db/migration";

    private static Flyway flyway(String target) {
        var configuration = Flyway.configure()
            .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
            .locations(LOCATION);
        if (target != null) {
            configuration.target(target);
        }
        return configuration.load();
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }

    private static long count(String sql) throws SQLException {
        try (Connection connection = connect(); Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static void execute(String sql) throws SQLException {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    // R002-04 CA-02: sobre um banco só com a V1 e dados, apenas as migrations novas da spec (V2 e a correção V3) rodam;
    // nenhuma conta é criada; o schema valida. O nome do método vem do tasks.md (escrito antes da V3).
    @Test
    void appliesOnlyV2OverExistingV1AndCreatesNoAccounts() throws Exception {
        MigrateResult v1Only = flyway("1").migrate();
        assertThat(v1Only.migrations).extracting(m -> m.version).containsExactly("1");
        assertThat(count("SELECT count(*) FROM pg_tables WHERE schemaname = 'public' AND tablename = 'accounts'"))
            .as("antes da atualização não há tabela de contas").isZero();

        // Funcionários de sandbox, como os que existiam no fim da Fase 2 (dados fictícios).
        execute("""
            INSERT INTO employees (id, name, email, department, role, status, created_at, updated_at)
            VALUES ('123456789', 'Ana Souza', 'ana.souza@itau-unibanco.com.br', 'Tecnologia', 'COORD', 'ACTIVE',
                    now(), now()),
                   ('987654321', 'Bruno Lima', 'bruno.lima@itau-unibanco.com.br', 'Arquitetura', 'MANAGER',
                    'INACTIVE', now(), now())
            """);

        // Alvo fixado na V3 (fim da spec 002): sem alvo, o Flyway aplicaria também as versões das specs seguintes
        // (V4 da spec 003), e este teste deixaria de provar a atualização da spec 002 (design 003, "Impacto").
        MigrateResult upgrade = flyway("3").migrate();

        assertThat(upgrade.success).isTrue();
        assertThat(upgrade.initialSchemaVersion).isEqualTo("1");
        assertThat(upgrade.migrationsExecuted).isEqualTo(2);
        assertThat(upgrade.migrations).extracting(m -> m.version).containsExactly("2", "3");
        assertThat(upgrade.targetSchemaVersion).isEqualTo("3");

        MigrationInfo[] applied = flyway("3").info().applied();
        assertThat(applied).extracting(info -> info.getVersion().getVersion()).containsExactly("1", "2", "3");
        assertThat(Arrays.stream(applied)).allSatisfy(info -> assertThat(info.getState().isFailed()).isFalse());

        assertThat(count("SELECT count(*) FROM accounts")).as("nenhuma conta criada pela migration").isZero();
        assertThat(count("SELECT count(*) FROM sessions")).isZero();
        assertThat(count("SELECT count(*) FROM refresh_tokens")).isZero();
        assertThat(count("SELECT count(*) FROM employees")).as("funcionários existentes preservados").isEqualTo(2);
        assertThat(count("SELECT count(*) FROM departments")).isEqualTo(4);

        // A aplicação sobe sobre o banco atualizado: aplica as versões seguintes (V4 da spec 003 e V5 da spec 004),
        // nada fica pendente e o Hibernate valida o schema.
        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(UserApiApplication.class)
            .web(WebApplicationType.NONE)
            .run("--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                // Spec 002: a aplicação não sobe sem a chave do JWT; chave gerada em memória (R002-08 CA-02).
                "--app.security.jwt.private-key=" + TestJwtKeys.privateKeyBase64(),
                // Spec 002 (T18): sem ADMIN no banco, a subida cria o primeiro e exige a senha inicial (R002-21);
                // senha fictícia sorteada no teste, dentro das regras do R002-18.
                "--app.security.admin.initial-password=Senha-Ficticia-Teste-" + UUID.randomUUID())) {
            Flyway applicationFlyway = context.getBean(Flyway.class);
            assertThat(applicationFlyway.info().pending()).isEmpty();
            assertThat(applicationFlyway.info().applied()).hasSize(5);
            assertThat(applicationFlyway.info().applied()).extracting(info -> info.getVersion().getVersion())
                .containsExactly("1", "2", "3", "4", "5");
            assertThat(context.getBean(Environment.class).getProperty("spring.jpa.hibernate.ddl-auto"))
                .isEqualTo("validate");
        }
        // A única conta existente é o ADMIN criado na subida; os funcionários de sandbox continuam sem conta.
        assertThat(count("SELECT count(*) FROM accounts WHERE type = 'EMPLOYEE'")).isZero();
        assertThat(count("SELECT count(*) FROM accounts WHERE type = 'ADMIN'")).isEqualTo(1);
    }
}
