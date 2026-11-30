package com.user.userapi.support;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Prepara e consulta contas de teste direto no banco, com {@link JdbcTemplate} (design 002, "Estratégia de testes").
 *
 * <p><b>Por que SQL de teste:</b> até a spec 003, o {@code POST /employees} cria a conta {@code EMPLOYEE} sem senha
 * utilizável (R002-02 CA-02), e a API não cria contas {@code ADMIN} (só o primeiro, na subida). Para exercitar login,
 * bloqueio, troca de senha e exclusão ponta a ponta, as contas são gravadas aqui, respeitando as restrições da
 * {@code V2}/{@code V3} (funcional de 9 dígitos, vínculo {@code EMPLOYEE} ↔ funcionário, hash de 60 caracteres).
 *
 * <p>O hash é BCrypt de custo 4, calculado no teste, para não deixar os testes lentos; o BCrypt confere o custo gravado
 * no próprio hash, então a aplicação o verifica normalmente. Cada senha e cada hash criados são registrados em
 * {@code secrets}, para a verificação de logs (R002-24 CA-02).
 *
 * <p>Cada teste cria suas próprias contas (funcional sorteada e livre), sem depender de limpeza entre testes.
 */
public final class AuthFixtures {

    /** Conta de teste: funcional e senha em texto (só em memória do teste). */
    public record TestAccount(String id, String password) {

        @Override
        public String toString() {
            return "TestAccount[id=" + id + ", password=***]";
        }
    }

    private static final BCryptPasswordEncoder FAST_BCRYPT = new BCryptPasswordEncoder(4);

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final Set<String> secrets;

    public AuthFixtures(JdbcTemplate jdbc, Clock clock, Set<String> secrets) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.secrets = Objects.requireNonNull(secrets, "secrets");
    }

    /** Senha fictícia válida pelo R002-18 (51 caracteres ASCII), registrada como segredo. */
    public String newPassword() {
        String password = "Senha-Ficticia-" + UUID.randomUUID();
        secrets.add(password);
        return password;
    }

    /** Funcional de 9 dígitos ainda livre em {@code accounts} e em {@code employees}. */
    public String newId() {
        while (true) {
            String id = Long.toString(ThreadLocalRandom.current().nextLong(100_000_000L, 1_000_000_000L));
            Integer used = jdbc.queryForObject(
                "SELECT (SELECT count(*) FROM accounts WHERE id = ?) + (SELECT count(*) FROM employees WHERE id = ?)",
                Integer.class, id, id);
            if (used != null && used == 0) {
                return id;
            }
        }
    }

    /** Conta {@code ADMIN} com senha conhecida. */
    public TestAccount admin(boolean passwordChangeRequired) {
        String id = newId();
        String password = newPassword();
        insertAccount(id, "ADMIN", null, password, passwordChangeRequired);
        return new TestAccount(id, password);
    }

    /** Funcionário ativo com conta {@code EMPLOYEE} e senha conhecida. */
    public TestAccount employee(boolean passwordChangeRequired, String role, String department) {
        String id = newId();
        String password = newPassword();
        Instant now = Instant.now(clock);
        jdbc.update("""
            INSERT INTO employees (id, name, email, department, role, status, created_at, updated_at, version)
            VALUES (?, 'Pessoa Ficticia', ?, ?, ?, 'ACTIVE', ?, ?, 0)
            """, id, "pessoa.ficticia." + id + "@itau-unibanco.com.br", department, role, utc(now), utc(now));
        insertAccount(id, "EMPLOYEE", id, password, passwordChangeRequired);
        return new TestAccount(id, password);
    }

    /** Funcionário ativo, cargo {@code TEAM_MEMBER}, departamento Tecnologia, sem troca obrigatória. */
    public TestAccount employee() {
        return employee(false, "TEAM_MEMBER", "Tecnologia");
    }

    /** Conta bloqueada até {@code lockedUntil}, com a contagem já zerada (estado logo após o bloqueio). */
    public void lockUntil(String id, Instant lockedUntil) {
        jdbc.update("UPDATE accounts SET locked_until = ?, failed_attempts = 0 WHERE id = ?", utc(lockedUntil), id);
    }

    /** Deixa o funcionário inativo direto no banco, sem passar pelo DELETE (que também revogaria as sessões). */
    public void markEmployeeInactive(String id) {
        jdbc.update("UPDATE employees SET status = 'INACTIVE' WHERE id = ?", id);
    }

    /** Muda cargo e departamento direto no banco (R002-14 CA-03). */
    public void changeRoleAndDepartment(String id, String role, String department) {
        jdbc.update("UPDATE employees SET role = ?, department = ? WHERE id = ?", role, department, id);
    }

    public int failedAttempts(String id) {
        return jdbc.queryForObject("SELECT failed_attempts FROM accounts WHERE id = ?", Integer.class, id);
    }

    public Optional<Instant> lockedUntil(String id) {
        OffsetDateTime value = jdbc.queryForObject("SELECT locked_until FROM accounts WHERE id = ?",
            OffsetDateTime.class, id);
        return Optional.ofNullable(value).map(OffsetDateTime::toInstant);
    }

    public String passwordHash(String id) {
        String hash = jdbc.queryForObject("SELECT password_hash FROM accounts WHERE id = ?", String.class, id);
        if (hash != null) {
            secrets.add(hash);
        }
        return hash;
    }

    public boolean passwordChangeRequired(String id) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
            "SELECT password_change_required FROM accounts WHERE id = ?", Boolean.class, id));
    }

    /** Sessões da conta (todas as colunas), da mais antiga para a mais nova. */
    public List<Map<String, Object>> sessions(String id) {
        return jdbc.queryForList("SELECT * FROM sessions WHERE account_id = ? ORDER BY started_at, id", id);
    }

    public int sessionCount(String id) {
        return jdbc.queryForObject("SELECT count(*) FROM sessions WHERE account_id = ?", Integer.class, id);
    }

    /** Motivos de revogação de todas as sessões da conta ({@code null} = sessão não revogada). */
    public List<String> revocationReasons(String id) {
        return jdbc.queryForList(
            "SELECT revocation_reason FROM sessions WHERE account_id = ? ORDER BY started_at, id", String.class, id);
    }

    /** Motivo de revogação de uma sessão ({@code null} = não revogada). */
    public String revocationReasonOf(String sessionId) {
        return jdbc.queryForObject("SELECT revocation_reason FROM sessions WHERE id = ?::uuid", String.class,
            sessionId);
    }

    /** Todos os hashes de senha e de refresh token gravados no banco, registrados como segredos. */
    public void registerAllStoredHashes() {
        secrets.addAll(jdbc.queryForList(
            "SELECT password_hash FROM accounts WHERE password_hash IS NOT NULL", String.class));
        secrets.addAll(jdbc.queryForList("SELECT token_hash FROM refresh_tokens", String.class));
    }

    private void insertAccount(String id, String type, String employeeId, String password,
                               boolean passwordChangeRequired) {
        Instant now = Instant.now(clock);
        String hash = FAST_BCRYPT.encode(password);
        secrets.add(hash);
        jdbc.update("""
            INSERT INTO accounts (id, type, employee_id, password_hash, password_change_required, failed_attempts,
                                  locked_until, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, 0, NULL, ?, ?)
            """, id, type, employeeId, hash, passwordChangeRequired, utc(now), utc(now));
    }

    private static OffsetDateTime utc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
