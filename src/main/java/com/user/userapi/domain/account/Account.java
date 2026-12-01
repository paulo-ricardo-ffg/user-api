package com.user.userapi.domain.account;

import com.user.userapi.domain.employee.EmployeeId;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Raiz do agregado conta de acesso (R002-01). Separada do {@code Employee}: guarda só o que a autenticação precisa.
 * O estado muda apenas por métodos com intenção; o tempo é sempre recebido como parâmetro.
 * <p>
 * A situação ativa/inativa não fica aqui: para {@code EMPLOYEE}, vem do funcionário; o {@code ADMIN} é sempre ativo.
 */
public final class Account {

    public static final int MAX_FAILED_ATTEMPTS = 5;
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private final EmployeeId id;
    private final AccountType type;
    private final Instant createdAt;
    private PasswordHash passwordHash;
    private boolean passwordChangeRequired;
    private int failedAttempts;
    private Instant lockedUntil;
    private Instant updatedAt;

    private Account(EmployeeId id, AccountType type, PasswordHash passwordHash, boolean passwordChangeRequired,
                    int failedAttempts, Instant lockedUntil, Instant createdAt, Instant updatedAt) {
        this.id = required(id, "id");
        this.type = required(type, "type");
        this.createdAt = required(createdAt, "createdAt");
        this.updatedAt = required(updatedAt, "updatedAt");
        if (failedAttempts < 0 || failedAttempts >= MAX_FAILED_ATTEMPTS) {
            throw new InvalidAccountDataException("failedAttempts",
                "A contagem de tentativas erradas deve estar entre 0 e 4.");
        }
        if (passwordHash == null && !passwordChangeRequired) {
            throw new InvalidAccountDataException("passwordChangeRequired",
                "Conta sem senha utilizável exige troca de senha obrigatória.");
        }
        this.passwordHash = passwordHash;
        this.passwordChangeRequired = passwordChangeRequired;
        this.failedAttempts = failedAttempts;
        this.lockedUntil = lockedUntil;
    }

    /**
     * Conta de um funcionário recém-cadastrado: hash da senha temporária, troca obrigatória e nenhuma tentativa
     * errada (R003-07 CA-05). Contas sem senha utilizável (criadas na spec 002) só existem via {@link #restore}.
     */
    public static Account newEmployeeAccount(EmployeeId id, PasswordHash temporaryHash, Instant now) {
        return new Account(id, AccountType.EMPLOYEE, required(temporaryHash, "passwordHash"), true, 0, null, now,
            now);
    }

    /**
     * Primeiro ADMIN: senha inicial já convertida em hash e troca obrigatória ligada (R002-21 CA-01).
     */
    public static Account newAdmin(EmployeeId id, PasswordHash initialHash, Instant now) {
        return new Account(id, AccountType.ADMIN, required(initialHash, "passwordHash"), true, 0, null, now, now);
    }

    /**
     * Conta do perfil {@code demo} (R004-08 CA-02): hash obrigatório, <b>sem</b> troca obrigatória, nenhuma tentativa
     * errada e sem bloqueio. Única fábrica que cria conta sem troca obrigatória; usada só pela carga de demonstração,
     * cujas senhas são públicas por definição. Serve para {@code EMPLOYEE} e para {@code ADMIN}.
     */
    public static Account newDemoAccount(EmployeeId id, AccountType type, PasswordHash hash, Instant now) {
        return new Account(id, type, required(hash, "passwordHash"), false, 0, null, now, now);
    }

    /**
     * Reconstrói uma conta persistida, revalidando as invariantes sem alterar nenhum atributo.
     * {@code passwordHash} e {@code lockedUntil} podem ser nulos.
     */
    public static Account restore(EmployeeId id, AccountType type, PasswordHash passwordHash,
                                  boolean passwordChangeRequired, int failedAttempts, Instant lockedUntil,
                                  Instant createdAt, Instant updatedAt) {
        return new Account(id, type, passwordHash, passwordChangeRequired, failedAttempts, lockedUntil,
            createdAt, updatedAt);
    }

    /** Bloqueada enquanto {@code now} for anterior ao fim do bloqueio; no instante final já não está. */
    public boolean isLockedAt(Instant now) {
        required(now, "now");
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    public boolean hasUsablePassword() {
        return passwordHash != null;
    }

    /**
     * Diz se a conta pode ter a senha verificada (R002-20 CA-07). {@code holderActive} é a situação do funcionário
     * titular; é ignorado para o ADMIN, que é sempre ativo.
     */
    public LoginEligibility loginEligibility(boolean holderActive, Instant now) {
        if (isLockedAt(now)) {
            return LoginEligibility.LOCKED;
        }
        if (type == AccountType.EMPLOYEE && !holderActive) {
            return LoginEligibility.INACTIVE;
        }
        if (!hasUsablePassword()) {
            return LoginEligibility.NO_USABLE_PASSWORD;
        }
        return LoginEligibility.ELIGIBLE;
    }

    /**
     * Conta uma senha errada (R002-20 CA-01, CA-08). Na 5ª falha, bloqueia por 15 minutos a partir de {@code now}
     * e zera a contagem. Durante o bloqueio, nenhuma tentativa pode ser contada.
     */
    public FailedAttemptOutcome registerFailedAttempt(Instant now) {
        if (isLockedAt(now)) {
            throw new InvalidAccountDataException("lockedUntil",
                "A conta está bloqueada; a tentativa não pode ser contada.");
        }
        this.lockedUntil = null;
        this.updatedAt = now;
        this.failedAttempts++;
        if (failedAttempts >= MAX_FAILED_ATTEMPTS) {
            this.failedAttempts = 0;
            this.lockedUntil = now.plus(LOCK_DURATION);
            return FailedAttemptOutcome.LOCKED;
        }
        return FailedAttemptOutcome.COUNTED;
    }

    /** Autenticação bem-sucedida: zera a contagem e limpa o bloqueio (R002-05 CA-04, R002-20 CA-05). */
    public void registerSuccessfulAuthentication(Instant now) {
        required(now, "now");
        this.failedAttempts = 0;
        this.lockedUntil = null;
        this.updatedAt = now;
    }

    /**
     * Grava o novo hash, desliga a troca obrigatória e zera contagem e bloqueio (R002-16 CA-01, R002-20 CA-05).
     * A regra "nova diferente da atual" é conferida pela application, que tem o texto da senha e o hasher.
     */
    public void changePassword(PasswordHash newHash, Instant now) {
        required(newHash, "passwordHash");
        required(now, "now");
        this.passwordHash = newHash;
        this.passwordChangeRequired = false;
        this.failedAttempts = 0;
        this.lockedUntil = null;
        this.updatedAt = now;
    }

    /**
     * Redefinição por quem gerencia o titular, ou reativação (R003-12, R003-13): grava o hash da senha temporária,
     * liga a troca obrigatória, zera a contagem e remove o bloqueio (Dúvida 6 da spec 003). Também dá senha
     * utilizável a contas que não tinham (R003-14 CA-03).
     */
    public void resetPassword(PasswordHash temporaryHash, Instant now) {
        required(temporaryHash, "passwordHash");
        required(now, "now");
        this.passwordHash = temporaryHash;
        this.passwordChangeRequired = true;
        this.failedAttempts = 0;
        this.lockedUntil = null;
        this.updatedAt = now;
    }

    private static <T> T required(T value, String field) {
        if (value == null) {
            throw new InvalidAccountDataException(field, "Campo obrigatório.");
        }
        return value;
    }

    public EmployeeId id() {
        return id;
    }

    public AccountType type() {
        return type;
    }

    public Optional<PasswordHash> passwordHash() {
        return Optional.ofNullable(passwordHash);
    }

    public boolean passwordChangeRequired() {
        return passwordChangeRequired;
    }

    public int failedAttempts() {
        return failedAttempts;
    }

    public Optional<Instant> lockedUntil() {
        return Optional.ofNullable(lockedUntil);
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof Account that && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    /** Nunca mostra o hash da senha (R002-24 CA-03). */
    @Override
    public String toString() {
        return "Account[id=" + id.value() + ", type=" + type + ", passwordChangeRequired=" + passwordChangeRequired
            + "]";
    }
}
