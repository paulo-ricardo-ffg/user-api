package com.user.userapi.domain.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.domain.employee.EmployeeId;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class SessionTest {

    private static final SessionId SESSION_ID = new SessionId(UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e"));
    private static final EmployeeId ACCOUNT_ID = EmployeeId.of("123456789");
    private static final Instant T10_00 = Instant.parse("2026-11-30T10:00:00Z");
    private static final Instant T14_00 = Instant.parse("2026-11-30T14:00:00Z");

    private static Session openAtTen() {
        return Session.open(SESSION_ID, ACCOUNT_ID, T10_00);
    }

    // R002-11 e R002-05 CA-04: sessão começa no login e termina 4 horas depois
    @Test
    void expiresFourHoursAfterLogin() {
        Session session = openAtTen();

        assertThat(session.id()).isEqualTo(SESSION_ID);
        assertThat(session.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(session.startedAt()).isEqualTo(T10_00);
        assertThat(session.expiresAt()).isEqualTo(T14_00);
        assertThat(session.isRevoked()).isFalse();
        assertThat(session.revokedAt()).isEmpty();
        assertThat(session.revocationReason()).isEmpty();
        assertThat(Session.DURATION).isEqualTo(Duration.ofHours(4));
        assertThat(Session.ACCESS_TOKEN_MAX_TTL).isEqualTo(Duration.ofMinutes(15));
    }

    // R002-11 CA-01, CA-02: ativa às 13:59:59, inativa às 14:00:00 e depois
    @Test
    void activeAt135959AndNotAt140000() {
        Session session = openAtTen();

        assertThat(session.isActiveAt(T10_00)).isTrue();
        assertThat(session.isActiveAt(Instant.parse("2026-11-30T13:59:59Z"))).isTrue();
        assertThat(session.isActiveAt(T14_00)).isFalse();
        assertThat(session.isActiveAt(T14_00.plusSeconds(1))).isFalse();
    }

    // R002-07 CA-01, CA-02: 15 minutos em geral, mas nunca além do fim da sessão
    @Test
    void accessTokenExpiryNeverExceedsSessionEnd() {
        Session session = openAtTen();

        assertThat(session.accessTokenExpiry(T10_00)).isEqualTo(Instant.parse("2026-11-30T10:15:00Z"));
        assertThat(session.accessTokenExpiry(Instant.parse("2026-11-30T13:45:00Z"))).isEqualTo(T14_00);
        assertThat(session.accessTokenExpiry(Instant.parse("2026-11-30T13:50:00Z"))).isEqualTo(T14_00);
        assertThat(session.accessTokenExpiry(Instant.parse("2026-11-30T13:59:59Z"))).isEqualTo(T14_00);
    }

    // R002-15: revogar sessão já revogada não muda nada
    @Test
    void revokeIsIdempotent() {
        Session session = openAtTen();
        Instant t11_00 = Instant.parse("2026-11-30T11:00:00Z");

        session.revoke(RevocationReason.LOGOUT, t11_00);
        session.revoke(RevocationReason.PASSWORD_CHANGED, t11_00.plusSeconds(60));

        assertThat(session.isRevoked()).isTrue();
        assertThat(session.revokedAt()).contains(t11_00);
        assertThat(session.revocationReason()).contains(RevocationReason.LOGOUT);
        assertThat(session.isActiveAt(t11_00)).isFalse();
        assertThat(session.isActiveAt(t11_00.minusSeconds(1))).isFalse();
    }

    // Design: restore mantém todos os atributos, inclusive a revogação
    @Test
    void restoreKeepsState() {
        Instant revokedAt = Instant.parse("2026-11-30T12:00:00Z");
        Session session = Session.restore(SESSION_ID, ACCOUNT_ID, T10_00, T14_00, revokedAt,
            RevocationReason.REFRESH_REUSE);

        assertThat(session.startedAt()).isEqualTo(T10_00);
        assertThat(session.expiresAt()).isEqualTo(T14_00);
        assertThat(session.revokedAt()).contains(revokedAt);
        assertThat(session.revocationReason()).contains(RevocationReason.REFRESH_REUSE);
        assertThat(Session.restore(SESSION_ID, ACCOUNT_ID, T10_00, T14_00, null, null).isActiveAt(T10_00)).isTrue();
    }

    // Design: invariantes da sessão (obrigatórios, fim depois do início, revogação completa ou ausente)
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSessions")
    void rejectsInvalidState(String description, Runnable call) {
        assertThatThrownBy(call::run).isInstanceOf(InvalidAccountDataException.class);
    }

    static Stream<Arguments> invalidSessions() {
        return Stream.of(
            Arguments.of("id nulo", (Runnable) () -> Session.open(null, ACCOUNT_ID, T10_00)),
            Arguments.of("conta nula", (Runnable) () -> Session.open(SESSION_ID, null, T10_00)),
            Arguments.of("início nulo", (Runnable) () -> Session.open(SESSION_ID, ACCOUNT_ID, null)),
            Arguments.of("fim nulo", (Runnable) () ->
                Session.restore(SESSION_ID, ACCOUNT_ID, T10_00, null, null, null)),
            Arguments.of("fim igual ao início", (Runnable) () ->
                Session.restore(SESSION_ID, ACCOUNT_ID, T10_00, T10_00, null, null)),
            Arguments.of("revogada sem motivo", (Runnable) () ->
                Session.restore(SESSION_ID, ACCOUNT_ID, T10_00, T14_00, T10_00, null)),
            Arguments.of("motivo sem revogação", (Runnable) () ->
                Session.restore(SESSION_ID, ACCOUNT_ID, T10_00, T14_00, null, RevocationReason.LOGOUT)),
            Arguments.of("revogar sem motivo", (Runnable) () -> openAtTen().revoke(null, T10_00)),
            Arguments.of("revogar sem instante", (Runnable) () -> openAtTen().revoke(RevocationReason.LOGOUT, null)),
            Arguments.of("ativa sem instante", (Runnable) () -> openAtTen().isActiveAt(null)),
            Arguments.of("expiração sem instante", (Runnable) () -> openAtTen().accessTokenExpiry(null)));
    }

    // R002-15: os motivos de revogação da spec 002, mais o PASSWORD_RESET da spec 003 (R003-13)
    @Test
    void revocationReasonsOfThisSpec() {
        assertThat(RevocationReason.values()).containsExactly(RevocationReason.LOGOUT,
            RevocationReason.PASSWORD_CHANGED, RevocationReason.REFRESH_REUSE, RevocationReason.ACCOUNT_LOCKED,
            RevocationReason.EMPLOYEE_DEACTIVATED, RevocationReason.PASSWORD_RESET);
    }

    // Design: sem setters públicos genéricos
    @Test
    void hasNoPublicSetters() {
        List<String> setters = Arrays.stream(Session.class.getMethods())
            .filter(method -> Modifier.isPublic(method.getModifiers()))
            .map(Method::getName)
            .filter(name -> name.startsWith("set"))
            .toList();

        assertThat(setters).isEmpty();
    }

    // Design: igualdade só pelo id da sessão
    @Test
    void equalityIsById() {
        Session first = openAtTen();
        Session sameId = Session.restore(SESSION_ID, EmployeeId.of("987654321"), T10_00, T14_00, null, null);
        Session otherId = Session.open(SessionId.newRandom(), ACCOUNT_ID, T10_00);

        assertThat(first).isEqualTo(sameId).hasSameHashCodeAs(sameId);
        assertThat(first).isNotEqualTo(otherId);
        assertThat(first.toString()).contains("0f8fad5b-d9cb-469f-a165-70867728950e").contains("123456789");
    }
}
