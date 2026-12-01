package com.user.userapi.application.account.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.InvalidCredentialsException;
import com.user.userapi.application.account.IssuedTokens;
import com.user.userapi.application.account.LoginCommand;
import com.user.userapi.application.account.port.out.AccessTokenIssuer;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.account.port.out.RefreshTokenGenerator;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.account.RefreshTokenHash;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.account.Session;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Testes do login (R002-05, R002-06, R002-07, R002-09, R002-20) sem Spring: repositórios e adaptadores são dublês,
 * a transação é um {@link RecordingTransactionRunner} e o relógio é fixo. Senhas e tokens são fictícios.
 */
@ExtendWith(MockitoExtension.class)
class LoginServiceTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant CREATED = Instant.parse("2026-11-01T09:00:00Z");
    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final String ID_TEXT = "123456789";
    private static final EmployeeId ID = EmployeeId.of(ID_TEXT);
    private static final PasswordHash HASH = new PasswordHash("hash-ficticio-de-teste");
    private static final String CORRECT = "senha-correta-ficticia";
    private static final String WRONG = "senha-errada-ficticia";
    /** 40 caracteres e 80 bytes em UTF-8: dentro do limite de caracteres, acima do de bytes. */
    private static final String OVER_72_BYTES = "é".repeat(40);
    private static final String REFRESH_RAW = "refresh-token-ficticio";
    private static final String ACCESS = "access-token-ficticio";
    private static final String FAILURE_MESSAGE = "Funcional ou senha inválidos.";

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private EmployeeRepository employeeRepository;
    @Mock
    private SessionRepository sessionRepository;
    @Mock
    private PasswordHasher passwordHasher;
    @Mock
    private RefreshTokenGenerator refreshTokenGenerator;
    @Mock
    private AccessTokenIssuer accessTokenIssuer;

    private RecordingTransactionRunner transactionRunner;
    private LoginService service;

    @BeforeEach
    void setUp() {
        transactionRunner = new RecordingTransactionRunner();
        service = new LoginService(accountRepository, employeeRepository, sessionRepository, passwordHasher,
            refreshTokenGenerator, accessTokenIssuer, transactionRunner, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Account employeeAccount(int failedAttempts, Instant lockedUntil) {
        return Account.restore(ID, AccountType.EMPLOYEE, HASH, false, failedAttempts, lockedUntil, CREATED, CREATED);
    }

    private static Employee employee(EmployeeStatus status) {
        return Employee.restore(ID, "Ana Souza", Email.of("ana@itau-unibanco.com.br", DOMAIN),
            new Department("Tecnologia"), Role.TEAM_MEMBER, status, CREATED, CREATED, 0L);
    }

    private void givenAccount(Account account) {
        when(accountRepository.findByIdForUpdate(ID)).thenReturn(Optional.of(account));
    }

    private void givenEmployee(EmployeeStatus status) {
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(employee(status)));
    }

    private void givenSuccessfulIssuance() {
        when(refreshTokenGenerator.generate()).thenReturn(REFRESH_RAW);
        when(accessTokenIssuer.issue(any(), any(), any(), any())).thenReturn(ACCESS);
    }

    /** Cenários de falha do R002-06 CA-01 e CA-04 (e os demais casos sem verificação real). */
    enum Failure {
        INVALID_ID, UNKNOWN_ID, INACTIVE_EMPLOYEE, MISSING_EMPLOYEE, NO_USABLE_PASSWORD, LOCKED_CORRECT,
        LOCKED_WRONG, WRONG_PASSWORD, OVER_72_BYTES, TOO_SHORT, TOO_LONG, NULL_PASSWORD
    }

    /** Prepara os dublês do cenário e devolve o comando a enviar. */
    private LoginCommand arrange(Failure scenario) {
        Account active = employeeAccount(0, null);
        Account locked = employeeAccount(0, NOW.plus(Duration.ofMinutes(5)));
        switch (scenario) {
            case INVALID_ID -> {
                return new LoginCommand("12345678a", CORRECT);
            }
            case UNKNOWN_ID -> when(accountRepository.findByIdForUpdate(ID)).thenReturn(Optional.empty());
            case INACTIVE_EMPLOYEE -> {
                givenAccount(active);
                givenEmployee(EmployeeStatus.INACTIVE);
            }
            case MISSING_EMPLOYEE -> {
                givenAccount(active);
                when(employeeRepository.findById(ID)).thenReturn(Optional.empty());
            }
            case NO_USABLE_PASSWORD -> {
                givenAccount(Account.restore(ID, AccountType.EMPLOYEE, null, true, 0, null, CREATED, CREATED));
                givenEmployee(EmployeeStatus.ACTIVE);
            }
            case LOCKED_CORRECT, LOCKED_WRONG -> {
                givenAccount(locked);
                givenEmployee(EmployeeStatus.ACTIVE);
                return new LoginCommand(ID_TEXT, scenario == Failure.LOCKED_CORRECT ? CORRECT : WRONG);
            }
            case WRONG_PASSWORD -> {
                givenAccount(active);
                givenEmployee(EmployeeStatus.ACTIVE);
                when(passwordHasher.matches(WRONG, HASH)).thenReturn(false);
                return new LoginCommand(ID_TEXT, WRONG);
            }
            case OVER_72_BYTES, TOO_SHORT, TOO_LONG, NULL_PASSWORD -> {
                givenAccount(active);
                givenEmployee(EmployeeStatus.ACTIVE);
                String password = switch (scenario) {
                    case OVER_72_BYTES -> OVER_72_BYTES;
                    case TOO_SHORT -> "curta";
                    case TOO_LONG -> "a".repeat(65);
                    default -> null;
                };
                return new LoginCommand(ID_TEXT, password);
            }
        }
        return new LoginCommand(ID_TEXT, CORRECT);
    }

    // R002-05 CA-01, CA-04: senha certa abre sessão de 4 h, emite tokens e zera a contagem de tentativas
    @Test
    void successOpensSessionAndResetsAttempts() {
        Account account = employeeAccount(3, null);
        givenAccount(account);
        givenEmployee(EmployeeStatus.ACTIVE);
        when(passwordHasher.matches(CORRECT, HASH)).thenReturn(true);
        givenSuccessfulIssuance();
        doAnswer(invocation -> {
            transactionRunner.record("account.update");
            return null;
        }).when(accountRepository).update(any());
        doAnswer(invocation -> {
            transactionRunner.record("session.insert");
            return null;
        }).when(sessionRepository).insert(any());

        IssuedTokens tokens = service.login(new LoginCommand(ID_TEXT, CORRECT));

        assertThat(tokens.accessToken()).isEqualTo(ACCESS);
        assertThat(tokens.refreshToken()).isEqualTo(REFRESH_RAW);
        assertThat(tokens.sessionExpiresAt()).isEqualTo(NOW.plus(Duration.ofHours(4)));
        assertThat(tokens.passwordChangeRequired()).isFalse();

        assertThat(account.failedAttempts()).isZero();
        assertThat(account.lockedUntil()).isEmpty();
        verify(accountRepository).update(account);

        ArgumentCaptor<Session> session = ArgumentCaptor.forClass(Session.class);
        verify(sessionRepository).insert(session.capture());
        assertThat(session.getValue().accountId()).isEqualTo(ID);
        assertThat(session.getValue().startedAt()).isEqualTo(NOW);
        assertThat(session.getValue().expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(4)));
        assertThat(session.getValue().isRevoked()).isFalse();
        // R002-09 CA-02: só o hash do refresh token vai para o repositório
        verify(sessionRepository).addRefreshToken(session.getValue().id(), RefreshTokenHash.of(REFRESH_RAW), NOW);
        verify(passwordHasher, never()).verifyAgainstDummy(anyString());
        verify(sessionRepository, never()).revokeAllActiveByAccount(any(), any(), any());

        assertThat(transactionRunner.events())
            .containsExactly("begin", "account.update@tx", "session.insert@tx", "commit");
    }

    // R002-06 CA-01, CA-02, CA-04: todo caso de falha lança a mesma exceção, com a mesma mensagem, sem tokens
    @ParameterizedTest
    @EnumSource(Failure.class)
    void everyFailureCaseThrowsSameException(Failure scenario) {
        LoginCommand command = arrange(scenario);

        assertThatThrownBy(() -> service.login(command))
            .isExactlyInstanceOf(InvalidCredentialsException.class)
            .hasMessage(FAILURE_MESSAGE)
            .hasNoCause();

        verify(sessionRepository, never()).insert(any());
        verify(sessionRepository, never()).addRefreshToken(any(), any(), any());
        verifyNoInteractions(refreshTokenGenerator, accessTokenIssuer);
    }

    // R002-06 CA-03: funcional inexistente ou com formato inválido também passa por uma verificação de hash
    @Test
    void unknownOrInvalidIdRunsDummyVerification() {
        String[] invalidIds = {null, "", "12345678", "1234567890", "012345678", "abcdefghi"};
        for (String invalidId : invalidIds) {
            assertThatThrownBy(() -> service.login(new LoginCommand(invalidId, CORRECT)))
                .isExactlyInstanceOf(InvalidCredentialsException.class);
        }
        verify(passwordHasher, times(invalidIds.length)).verifyAgainstDummy(CORRECT);
        verifyNoInteractions(accountRepository);
        // Formato inválido não abre transação
        assertThat(transactionRunner.events()).isEmpty();

        when(accountRepository.findByIdForUpdate(ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.login(new LoginCommand(ID_TEXT, CORRECT)))
            .isExactlyInstanceOf(InvalidCredentialsException.class);

        verify(passwordHasher, times(invalidIds.length + 1)).verifyAgainstDummy(CORRECT);
        verify(passwordHasher, never()).matches(any(), any());
        verify(accountRepository, never()).update(any());
    }

    // R002-06 CA-03, R002-20 CA-07: conta bloqueada, inativa ou sem senha utilizável -> só verificação fictícia,
    // sem contar tentativa e sem alterar a conta
    @ParameterizedTest
    @EnumSource(value = Failure.class,
        names = {"INACTIVE_EMPLOYEE", "MISSING_EMPLOYEE", "NO_USABLE_PASSWORD", "LOCKED_CORRECT", "LOCKED_WRONG"})
    void lockedInactiveOrPasswordlessRunsDummyVerification(Failure scenario) {
        LoginCommand command = arrange(scenario);

        assertThatThrownBy(() -> service.login(command)).isExactlyInstanceOf(InvalidCredentialsException.class);

        verify(passwordHasher).verifyAgainstDummy(command.password());
        verify(passwordHasher, never()).matches(any(), any());
        verify(accountRepository, never()).update(any());
        verify(sessionRepository, never()).revokeAllActiveByAccount(any(), any(), any());
    }

    // R002-20 CA-02, CA-07 e Dúvida 14 = A: durante o bloqueio a senha não é verificada, a tentativa não conta e o
    // bloqueio não é prolongado, com senha certa ou errada
    @Test
    void lockedAccountIsNotVerifiedNorCounted() {
        Instant lockEnd = NOW.plus(Duration.ofMinutes(10));
        Account account = employeeAccount(2, lockEnd);
        givenAccount(account);
        givenEmployee(EmployeeStatus.ACTIVE);

        for (String password : new String[] {CORRECT, WRONG, WRONG}) {
            assertThatThrownBy(() -> service.login(new LoginCommand(ID_TEXT, password)))
                .isExactlyInstanceOf(InvalidCredentialsException.class);
        }

        assertThat(account.failedAttempts()).isEqualTo(2);
        assertThat(account.lockedUntil()).contains(lockEnd);
        verify(passwordHasher, never()).matches(any(), any());
        verify(accountRepository, never()).update(any());
        verify(sessionRepository, never()).insert(any());
        verify(sessionRepository, never()).revokeAllActiveByAccount(any(), any(), any());
    }

    // R002-06 CA-04: senha fora da política no login não chega ao hasher real e conta como tentativa errada
    @Test
    void passwordOutsidePolicyCountsAsWrong() {
        // 11 caracteres, 65 caracteres e 40 caracteres com 80 bytes
        String[] outside = {"onze-chars!", "a".repeat(65), OVER_72_BYTES};
        Account account = employeeAccount(0, null);
        givenAccount(account);
        givenEmployee(EmployeeStatus.ACTIVE);

        for (String password : outside) {
            assertThatThrownBy(() -> service.login(new LoginCommand(ID_TEXT, password)))
                .isExactlyInstanceOf(InvalidCredentialsException.class);
            verify(passwordHasher).verifyAgainstDummy(password);
        }

        assertThat(account.failedAttempts()).isEqualTo(outside.length);
        assertThat(account.lockedUntil()).isEmpty();
        verify(accountRepository, times(outside.length)).update(account);
        verify(passwordHasher, never()).matches(any(), any());
        verify(sessionRepository, never()).revokeAllActiveByAccount(any(), any(), any());
    }

    // R002-20 CA-01 e Dúvida 5 = B: a 5ª falha bloqueia por 15 min, zera a contagem e revoga todas as sessões
    @Test
    void fifthFailureLocksAndRevokesAllSessions() {
        Account account = employeeAccount(4, null);
        givenAccount(account);
        givenEmployee(EmployeeStatus.ACTIVE);
        when(passwordHasher.matches(WRONG, HASH)).thenReturn(false);

        assertThatThrownBy(() -> service.login(new LoginCommand(ID_TEXT, WRONG)))
            .isExactlyInstanceOf(InvalidCredentialsException.class)
            .hasMessage(FAILURE_MESSAGE);

        assertThat(account.lockedUntil()).contains(NOW.plus(Duration.ofMinutes(15)));
        assertThat(account.failedAttempts()).isZero();
        verify(accountRepository).update(account);
        verify(sessionRepository).revokeAllActiveByAccount(ID, RevocationReason.ACCOUNT_LOCKED, NOW);
        verify(sessionRepository, never()).insert(any());
    }

    // Padrão "grava e depois lança": contagem, bloqueio e revogação são confirmados antes da exceção
    @Test
    void failureIsPersistedBeforeException() {
        givenAccount(employeeAccount(4, null));
        givenEmployee(EmployeeStatus.ACTIVE);
        when(passwordHasher.matches(WRONG, HASH)).thenReturn(false);
        doAnswer(invocation -> {
            transactionRunner.record("account.update");
            return null;
        }).when(accountRepository).update(any());
        doAnswer(invocation -> {
            transactionRunner.record("sessions.revokeAll");
            return 2;
        }).when(sessionRepository).revokeAllActiveByAccount(any(), any(), any());

        assertThatThrownBy(() -> service.login(new LoginCommand(ID_TEXT, WRONG)))
            .isExactlyInstanceOf(InvalidCredentialsException.class);

        // A exceção só sai depois do commit: nenhuma gravação foi desfeita
        assertThat(transactionRunner.events())
            .containsExactly("begin", "account.update@tx", "sessions.revokeAll@tx", "commit")
            .doesNotContain("rollback");
    }

    // R002-07 CA-01, CA-02: a expiração do access token vem da sessão (15 min, limitada ao fim da sessão);
    // ADMIN não consulta funcionário e recebe o indicador de troca obrigatória
    @Test
    void accessTokenExpiryComesFromSession() {
        Account admin = Account.newAdmin(ID, HASH, CREATED);
        givenAccount(admin);
        when(passwordHasher.matches(CORRECT, HASH)).thenReturn(true);
        givenSuccessfulIssuance();

        IssuedTokens tokens = service.login(new LoginCommand(ID_TEXT, CORRECT));

        ArgumentCaptor<Session> session = ArgumentCaptor.forClass(Session.class);
        verify(sessionRepository).insert(session.capture());
        Instant expected = session.getValue().accessTokenExpiry(NOW);
        assertThat(expected).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        verify(accessTokenIssuer).issue(ID, session.getValue().id(), NOW, expected);
        assertThat(tokens.accessTokenExpiresAt()).isEqualTo(expected);
        assertThat(tokens.sessionExpiresAt()).isEqualTo(session.getValue().expiresAt());
        assertThat(tokens.passwordChangeRequired()).isTrue();
        verifyNoInteractions(employeeRepository);
    }
}
