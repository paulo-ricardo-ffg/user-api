package com.user.userapi.support;

import com.user.userapi.UserApiApplication;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Sobe a aplicação real de forma programática ({@link SpringApplicationBuilder}), como o {@code MigrationUpgradeIT},
 * para os testes que precisam controlar a subida: várias subidas no mesmo banco, subidas simultâneas e subidas que
 * devem falhar (T22).
 *
 * <p>Cada teste pode pedir um banco novo e vazio no mesmo contêiner ({@link #newDatabase()}), para começar sem ADMIN.
 * As propriedades sensíveis (chave e senha inicial) só entram se o teste as passar; nada é impresso aqui.
 */
public final class ProgrammaticStartup {

    private static final int POSTGRES_PORT = 5432;

    private final PostgreSQLContainer<?> postgres;

    public ProgrammaticStartup(PostgreSQLContainer<?> postgres) {
        this.postgres = Objects.requireNonNull(postgres, "postgres");
    }

    /** Cria um banco vazio no contêiner e devolve a URL JDBC dele. */
    public String newDatabase() {
        String name = "startup_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection connection = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
            postgres.getPassword()); Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE " + name);
        } catch (SQLException e) {
            throw new IllegalStateException("Não foi possível criar o banco de teste.", e);
        }
        return "jdbc:postgresql://" + postgres.getHost() + ":" + postgres.getMappedPort(POSTGRES_PORT) + "/" + name;
    }

    public Connection connect(String jdbcUrl) throws SQLException {
        return DriverManager.getConnection(jdbcUrl, postgres.getUsername(), postgres.getPassword());
    }

    /** Argumentos de banco para a URL informada (sem nada de segurança). */
    public List<String> databaseArgs(String jdbcUrl) {
        List<String> args = new ArrayList<>();
        args.add("--spring.datasource.url=" + jdbcUrl);
        args.add("--spring.datasource.username=" + postgres.getUsername());
        args.add("--spring.datasource.password=" + postgres.getPassword());
        args.add("--spring.main.banner-mode=off");
        return args;
    }

    /** Sobe a aplicação com os argumentos informados. Quem chama fecha o contexto. */
    public static ConfigurableApplicationContext run(WebApplicationType type, List<String> args) {
        List<String> all = new ArrayList<>(args);
        if (type == WebApplicationType.SERVLET) {
            all.add("--server.port=0");
        }
        return new SpringApplicationBuilder(UserApiApplication.class)
            .web(type)
            .run(all.toArray(String[]::new));
    }

    /** Porta HTTP local de um contexto web subido com {@code server.port=0}. */
    public static int localPort(ConfigurableApplicationContext context) {
        return Integer.parseInt(Objects.requireNonNull(context.getEnvironment().getProperty("local.server.port")));
    }
}
