package com.user.userapi.application.account.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.InvalidRefreshTokenException;
import com.user.userapi.application.account.IssuedTokens;
import com.user.userapi.application.account.PasswordChangeRequiredException;
import com.user.userapi.application.account.port.out.AccessTokenIssuer;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.RefreshTokenGenerator;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.account.RefreshTokenEntry;
import com.user.userapi.domain.account.RefreshTokenHash;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.account.Session;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import com.user.userapi.support.RecordingTransactionRunner;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Testes da rotação do refresh token (R002-10 a R002-13, R002-19 CA-04) sem Spring. Sessão iniciada às 10:00:00
 * (fim às 14:00:00); o relógio padrão marca 12:00:00. Tokens e hashes são fictícios.
 */
@ExtendWith(MockitoExtension.class)
class RefreshSessionServiceTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant CREATED = Instant.parse("2026-11-01T09:00:00Z");
    private static final Instant START = Instant.parse("2026-11-30T10:00:00Z");
    private static final Instant SESSION_END = Instant.parse("2026-11-30T14:00:00Z");
    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final EmployeeId ID = EmployeeId.of("123456789");
    private static final SessionId SID = new SessionId(UUID.fromString("3f2b8c1e-5a4d-4e6f-9b7a-1c2d3e4f5a6b"));
    private static final PasswordHash PASSWORD_HASH = new PasswordHash("hash-ficticio-de-teste");
    private static final String RAW = "refresh-token-atual-ficticio";
    private static final RefreshTokenHash HASH = RefreshTokenHash.of(RAW);
    private static final String NEW_RAW = "refresh-token-novo-ficticio";
    private static final String ACCESS = "access-token-ficticio";

    @Mock
    private SessionRepository sessionRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private EmployeeRepository employeeRepository;
    @Mock
    private RefreshTokenGenerator refreshTokenGenerator;
    @Mock
    private AccessTokenIssuer accessTokenIssuer;

    private RecordingTransactionRunner transactionRunner;
    private RefreshSessionService service;

    @BeforeEach
    void setUp() {
        transactionRunner = new RecordingTransactionRunner();
        service = serviceAt(NOW);
    }

    private RefreshSessionService serviceAt(Instant instant) {
        return new RefreshSessionService(sessionRepository, accountRepository, employeeRepository,
            refreshTokenGenerator, accessTokenIssuer, transactionRunner, Clock.fixed(instant, ZoneOffset.UTC));
    }

    private static Session activeSession() {
        return Session.open(SID, ID, START);
    }

    private static RefreshTokenEntry currentEntry() {
        return new RefreshTokenEntry(HASH, SID, START, null);
    }

    private static Account employeeAccount(boolean passwordChangeRequired) {
        return Account.restore(ID, AccountType.EMPLOYEE, PASSWORD_HASH, passwordChangeRequired, 0, null, CREATED,
            CREATED);
    }

    private static Employee employee(EmployeeStatus status) {
        return Employee.restore(ID, "Ana Souza", Email.of("ana@itau-unibanco.com.br", DOMAIN),
            new Department("Tecnologia"), Role.TEAM_MEMBER, status, CREATED, CREATED, 0L);
    }

    private void givenTokenAndSession(RefreshTokenEntry entry, Session session) {
        when(sessionRepository.findRefreshToken(HASH)).thenReturn(Optional.of(entry));
        when(sessionRepository.findById(SID)).thenReturn(Optional.of(session));
    }

    private void givenActiveEmployeeAccount(boolean passwordChangeRequired) {
        when(accountRepository.findById(ID)).thenReturn(Optional.of(employeeAccount(passwordChangeRequired)));
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(employee(EmployeeStatus.ACTIVE)));
    }

    private void givenSuccessfulIssuance() {
        when(refreshTokenGenerator.generate()).thenReturn(NEW_RAW);
        when(accessTokenIssuer.issue(any(), any(), any(), any())).thenReturn(ACCESS);
    }

    private void assertNoRotation() {
        verify(sessionRepository, never()).markRefreshTokenUsed(any(), any());
        verify(sessionRepository, never()).addRefreshToken(any(), any(), any());
        verifyNoInteractions(refreshTokenGenerator, accessTokenIssuer);
    }

    // R002-10 CA-01, CA-04: token válido é marcado como usado antes de o novo ser gravado; novos tokens diferentes
    @Test
    void rotatesAndMarksOldTokenUsed() {
        givenTokenAndSession(currentEntry(), activeSession());
        givenActiveEmployeeAccount(false);
        when(sessionRepository.markRefreshTokenUsed(HASH, NOW)).thenReturn(true);
        givenSuccessfulIssuance();

        IssuedTokens tokens = service.refresh(RAW);

        assertThat(tokens.accessToken()).isEqualTo(ACCESS);
        assertThat(tokens.refreshToken()).isEqualTo(NEW_RAW).isNotEqualTo(RAW);
        assertThat(tokens.accessTokenExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(tokens.sessionExpiresAt()).isEqualTo(SESSION_END);
        assertThat(tokens.passwordChangeRequired()).isFalse();

        InOrder order = inOrder(sessionRepository);
        order.verify(sessionRepository).markRefreshTokenUsed(HASH, NOW);
        order.verify(sessionRepository).addRefreshToken(SID, RefreshTokenHash.of(NEW_RAW), NOW);
        verify(accessTokenIssuer).issue(ID, SID, NOW, NOW.plus(Duration.ofMinutes(15)));
        verify(sessionRepository, never()).revoke(any(), any(), any());
        assertThat(transactionRunner.events()).containsExactly("begin", "commit");
    }

    // R002-10 CA-02: token inexistente, malformado ou ausente -> inválido, sem revogar nada
    @Test
    void unknownTokenIsInvalid() {
        assertThatThrownBy(() -> service.refresh(null)).isExactlyInstanceOf(InvalidRefreshTokenException.class);
        verifyNoInteractions(sessionRepository);

        when(sessionRepository.findRefreshToken(HASH)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.refresh(RAW))
            .isExactlyInstanceOf(InvalidRefreshTokenException.class)
            .hasNoCause();

        verify(sessionRepository, never()).revoke(any(), any(), any());
        verifyNoInteractions(accountRepository, employeeRepository);
        assertNoRotation();
    }

    // R002-12 CA-01: token já trocado -> inválido e a sessão inteira é revogada
    @Test
    void reusedTokenRevokesSession() {
        RefreshTokenEntry used = new RefreshTokenEntry(HASH, SID, START, START.plus(Duration.ofMinutes(10)));
        givenTokenAndSession(used, activeSession());

        assertThatThrownBy(() -> service.refresh(RAW)).isExactlyInstanceOf(InvalidRefreshTokenException.class);

        verify(sessionRepository).revoke(SID, RevocationReason.REFRESH_REUSE, NOW);
        verifyNoInteractions(accountRepository, employeeRepository);
        assertNoRotation();
    }

    // R002-10 CA-02, R002-11 CA-01: sessão revogada ou que chegou às 4 h (14:00:00 em ponto) -> inválido
    @Test
    void expiredOrRevokedSessionIsInvalid() {
        Session revoked = Session.restore(SID, ID, START, SESSION_END, START.plus(Duration.ofMinutes(30)),
            RevocationReason.LOGOUT);
        givenTokenAndSession(currentEntry(), revoked);

        assertThatThrownBy(() -> service.refresh(RAW)).isExactlyInstanceOf(InvalidRefreshTokenException.class);

        when(sessionRepository.findById(SID)).thenReturn(Optional.of(activeSession()));
        assertThatThrownBy(() -> serviceAt(SESSION_END).refresh(RAW))
            .isExactlyInstanceOf(InvalidRefreshTokenException.class);

        verify(sessionRepository, never()).revoke(any(), any(), any());
        verifyNoInteractions(accountRepository, employeeRepository);
        assertNoRotation();
    }

    /** Situações em que a conta da sessão não está mais ativa. */
    enum InactiveHolder { EMPLOYEE_INACTIVE, EMPLOYEE_MISSING, ACCOUNT_MISSING }

    // R002-10 CA-03: conta de funcionário inativo (ou registros ausentes) -> inválido, sem girar
    @ParameterizedTest
    @EnumSource(InactiveHolder.class)
    void inactiveAccountIsInvalid(InactiveHolder holder) {
        givenTokenAndSession(currentEntry(), activeSession());
        switch (holder) {
            case EMPLOYEE_INACTIVE -> {
                when(accountRepository.findById(ID)).thenReturn(Optional.of(employeeAccount(false)));
                when(employeeRepository.findById(ID)).thenReturn(Optional.of(employee(EmployeeStatus.INACTIVE)));
            }
            case EMPLOYEE_MISSING -> {
                when(accountRepository.findById(ID)).thenReturn(Optional.of(employeeAccount(false)));
                when(employeeRepository.findById(ID)).thenReturn(Optional.empty());
            }
            case ACCOUNT_MISSING -> when(accountRepository.findById(ID)).thenReturn(Optional.empty());
        }

        assertThatThrownBy(() -> service.refresh(RAW)).isExactlyInstanceOf(InvalidRefreshTokenException.class);

        verify(sessionRepository, never()).revoke(any(), any(), any());
        assertNoRotation();
    }

    // R002-19 CA-04 e Dúvida 7 = B: troca obrigatória -> 403, sem girar o token e sem revogar a sessão
    @Test
    void refreshWithRequiredChangeIsForbiddenWithoutRotation() {
        givenTokenAndSession(currentEntry(), activeSession());
        givenActiveEmployeeAccount(true);

        assertThatThrownBy(() -> service.refresh(RAW))
            .isExactlyInstanceOf(PasswordChangeRequiredException.class)
            .hasNoCause();

        verify(sessionRepository, never()).revoke(any(), any(), any());
        assertNoRotation();
    }

    // R002-13 CA-02 e Dúvida 3 = A: quem perde a atualização condicional trata como reutilização e revoga a sessão
    @Test
    void losingConcurrentRotationRevokesSession() {
        givenTokenAndSession(currentEntry(), activeSession());
        givenActiveEmployeeAccount(false);
        when(sessionRepository.markRefreshTokenUsed(HASH, NOW)).thenReturn(false);

        assertThatThrownBy(() -> service.refresh(RAW)).isExactlyInstanceOf(InvalidRefreshTokenException.class);

        verify(sessionRepository).revoke(SID, RevocationReason.REFRESH_REUSE, NOW);
        verify(sessionRepository, never()).addRefreshToken(any(), any(), any());
        verifyNoInteractions(refreshTokenGenerator, accessTokenIssuer);
    }

    // R002-07 CA-02, R002-11: refresh às 13:50:00 de sessão iniciada às 10:00:00 -> access token expira às 14:00:00;
    // a rotação não estende a sessão (ADMIN, sem consulta a funcionário)
    @Test
    void newAccessTokenNeverExceedsSessionEnd() {
        Instant at1350 = Instant.parse("2026-11-30T13:50:00Z");
        givenTokenAndSession(currentEntry(), activeSession());
        when(accountRepository.findById(ID)).thenReturn(Optional.of(
            Account.restore(ID, AccountType.ADMIN, PASSWORD_HASH, false, 0, null, CREATED, CREATED)));
        when(sessionRepository.markRefreshTokenUsed(HASH, at1350)).thenReturn(true);
        givenSuccessfulIssuance();

        IssuedTokens tokens = serviceAt(at1350).refresh(RAW);

        assertThat(tokens.accessTokenExpiresAt()).isEqualTo(SESSION_END);
        assertThat(tokens.sessionExpiresAt()).isEqualTo(SESSION_END);
        verify(accessTokenIssuer).issue(ID, SID, at1350, SESSION_END);
        verifyNoInteractions(employeeRepository);
    }

    // Padrão "grava e depois lança": a revogação por reutilização é confirmada antes da exceção
    @Test
    void revocationIsPersistedBeforeException() {
        givenTokenAndSession(currentEntry(), activeSession());
        givenActiveEmployeeAccount(false);
        when(sessionRepository.markRefreshTokenUsed(HASH, NOW)).thenReturn(false);
        doAnswer(invocation -> {
            transactionRunner.record("sessions.revoke");
            return true;
        }).when(sessionRepository).revoke(any(), any(), any());

        assertThatThrownBy(() -> service.refresh(RAW)).isExactlyInstanceOf(InvalidRefreshTokenException.class);

        assertThat(transactionRunner.events())
            .containsExactly("begin", "sessions.revoke@tx", "commit")
            .doesNotContain("rollback");
    }
}
