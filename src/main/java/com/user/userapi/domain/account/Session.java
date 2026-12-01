package com.user.userapi.domain.account;

import com.user.userapi.domain.employee.EmployeeId;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Agregado sessão (R002-07, R002-11, R002-15): aberta no login, dura 4 horas a partir dele e nunca é estendida.
 * Separada da conta, que é referenciada pela funcional. Os refresh tokens da sessão ficam em tabela própria.
 */
public final class Session {

    public static final Duration DURATION = Duration.ofHours(4);
    public static final Duration ACCESS_TOKEN_MAX_TTL = Duration.ofMinutes(15);

    private final SessionId id;
    private final EmployeeId accountId;
    private final Instant startedAt;
    private final Instant expiresAt;
    private Instant revokedAt;
    private RevocationReason revocationReason;

    private Session(SessionId id, EmployeeId accountId, Instant startedAt, Instant expiresAt, Instant revokedAt,
                    RevocationReason revocationReason) {
        this.id = required(id, "id");
        this.accountId = required(accountId, "accountId");
        this.startedAt = required(startedAt, "startedAt");
        this.expiresAt = required(expiresAt, "expiresAt");
        if (!expiresAt.isAfter(startedAt)) {
            throw new InvalidAccountDataException("expiresAt", "O fim da sessão deve ser posterior ao início.");
        }
        if ((revokedAt == null) != (revocationReason == null)) {
            throw new InvalidAccountDataException("revocationReason",
                "Data e motivo da revogação devem estar ambos preenchidos ou ambos vazios.");
        }
        this.revokedAt = revokedAt;
        this.revocationReason = revocationReason;
    }

    /** Abre uma sessão no instante do login, com fim 4 horas depois. */
    public static Session open(SessionId id, EmployeeId accountId, Instant now) {
        required(now, "startedAt");
        return new Session(id, accountId, now, now.plus(DURATION), null, null);
    }

    /** Reconstrói uma sessão persistida, revalidando as invariantes. */
    public static Session restore(SessionId id, EmployeeId accountId, Instant startedAt, Instant expiresAt,
                                  Instant revokedAt, RevocationReason revocationReason) {
        return new Session(id, accountId, startedAt, expiresAt, revokedAt, revocationReason);
    }

    /** Ativa se não foi revogada e {@code now} é anterior ao fim (no instante final já não está). */
    public boolean isActiveAt(Instant now) {
        required(now, "now");
        return revokedAt == null && now.isBefore(expiresAt);
    }

    /** Expiração do access token emitido em {@code now}: 15 minutos, limitada ao fim da sessão (R002-07 CA-02). */
    public Instant accessTokenExpiry(Instant now) {
        required(now, "now");
        Instant candidate = now.plus(ACCESS_TOKEN_MAX_TTL);
        return candidate.isAfter(expiresAt) ? expiresAt : candidate;
    }

    /** Revoga a sessão; se já estiver revogada, nada muda (idempotente). */
    public void revoke(RevocationReason reason, Instant now) {
        required(reason, "revocationReason");
        required(now, "revokedAt");
        if (revokedAt != null) {
            return;
        }
        this.revokedAt = now;
        this.revocationReason = reason;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    private static <T> T required(T value, String field) {
        if (value == null) {
            throw new InvalidAccountDataException(field, "Campo obrigatório.");
        }
        return value;
    }

    public SessionId id() {
        return id;
    }

    public EmployeeId accountId() {
        return accountId;
    }

    public Instant startedAt() {
        return startedAt;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public Optional<Instant> revokedAt() {
        return Optional.ofNullable(revokedAt);
    }

    public Optional<RevocationReason> revocationReason() {
        return Optional.ofNullable(revocationReason);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof Session that && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "Session[id=" + id.value() + ", accountId=" + accountId.value() + ", revoked=" + isRevoked() + "]";
    }
}
