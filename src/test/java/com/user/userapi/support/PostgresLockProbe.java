package com.user.userapi.support;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Observa, pelo {@code pg_stat_activity}, conexões do PostgreSQL paradas à espera de um lock. Serve para os testes de
 * concorrência afirmarem de forma determinística que a segunda transação está bloqueada (e não apenas "demorou"),
 * sem {@code Thread.sleep} fixo: a consulta é repetida até encontrar a espera ou estourar o prazo.
 *
 * <p>Deve ser usado com um {@link JdbcTemplate} fora de transação (conexão própria do pool), para não ser ele mesmo
 * uma das conexões observadas.
 */
public final class PostgresLockProbe {

    private static final String WAITING_QUERY = """
        SELECT wait_event, query
          FROM pg_stat_activity
         WHERE datname = current_database()
           AND pid <> pg_backend_pid()
           AND wait_event_type = 'Lock'
        """;

    private final JdbcTemplate jdbcTemplate;

    public PostgresLockProbe(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Conexão observada parada à espera de lock: o tipo de espera e o SQL que ela está executando. */
    public record BlockedBackend(String waitEvent, String query) {
    }

    /**
     * Espera até existir uma conexão bloqueada cujo tipo de espera seja {@code waitEvent} (por exemplo,
     * {@code advisory}, {@code transactionid} ou {@code tuple}); {@code null} aceita qualquer tipo.
     *
     * @return a conexão encontrada, ou vazio se o prazo acabar sem nenhuma
     */
    public Optional<BlockedBackend> awaitBlocked(String waitEvent, Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            List<BlockedBackend> blocked = jdbcTemplate.query(WAITING_QUERY,
                (rs, row) -> new BlockedBackend(rs.getString("wait_event"), rs.getString("query")));
            Optional<BlockedBackend> match = blocked.stream()
                .filter(b -> waitEvent == null || waitEvent.equals(b.waitEvent()))
                .findFirst();
            if (match.isPresent()) {
                return match;
            }
            // Intervalo curto entre consultas (sondagem): o laço termina assim que vê o bloqueio.
            Thread.sleep(20);
        }
        return Optional.empty();
    }
}
