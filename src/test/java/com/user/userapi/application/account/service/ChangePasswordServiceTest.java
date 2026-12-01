package com.user.userapi.application.account.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.ChangePasswordCommand;
import com.user.userapi.application.account.CurrentPasswordMismatchException;
import com.user.userapi.application.account.InvalidNewPasswordException;
import com.user.userapi.application.account.SessionNoLongerValidException;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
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
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Testes da troca de senha (R002-16, R002-18, R002-20) sem Spring: repositórios e hasher dublês, transação
 * {@link RecordingTransactionRunner} e relógio fixo. Senhas e hashes são fictícios.
 */
@ExtendWith(MockitoExtension.class)
class ChangePasswordServiceTest {

    private static final Instant CREATED = Instant.parse("2026-11-01T09:00:00Z");
    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final EmployeeId ID = EmployeeId.of("123456789");
    private static final SessionId SESSION_ID = SessionId.newRandom();
    private static final PasswordHash HASH = new PasswordHash("hash-atual-ficticio");
    private static final PasswordHash NEW_HASH = new PasswordHash("hash-novo-ficticio");
    private static final String CURRENT = "senha-atual-ficticia";
    private static final String WRONG = "senha-errada-ficticia";
    private static final String NEW = "senha-nova-ficticia";

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private SessionRepository sessionRepository;
    @Mock
    private PasswordHasher passwordHasher;
    @Mock
    private EmployeeRepository employeeRepository;

    private RecordingTransactionRunner transactionRunner;
    private ChangePasswordService service;

    @BeforeEach
    void setUp() {
        transactionRunner = new RecordingTransactionRunner();
        service = new ChangePasswordService(accountRepository, employeeRepository, sessionRepository, passwordHasher,
            transactionRunner, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Account account(AccountType type, boolean changeRequired, int failedAttempts) {
        return Account.restore(ID, type, HASH, changeRequired, failedAttempts, null, CREATED, CREATED);
    }

    private static AuthenticatedUser employeeUser() {
        return new AuthenticatedUser(ID, SESSION_ID, AccountType.EMPLOYEE, Role.TEAM_MEMBER,
            new Department("Tecnologia"), false);
    }

    private static Session activeSession() {
        return Session.open(SESSION_ID, ID, NOW.minus(Duration.ofHours(1)));
    }

    private static Employee employee(EmployeeStatus status) {
        return Employee.restore(ID, "Ana Souza", Email.of("ana@itau-unibanco.com.br", "itau-unibanco.com.br"),
            new Department("Tecnologia"), Role.TEAM_MEMBER, status, CREATED, CREATED, 0L);
    }

    /** Conta e sessão ativa; para conta EMPLOYEE, também o funcionário ativo (R002-16 CA-08). */
    private void given(Account account) {
        givenSessionAndAccount(account);
        if (account.type() == AccountType.EMPLOYEE) {
            when(employeeRepository.findById(ID)).thenReturn(Optional.of(employee(EmployeeStatus.ACTIVE)));
        }
    }

    private void givenSessionAndAccount(Account account) {
        when(accountRepository.findByIdForUpdate(ID)).thenReturn(Optional.of(account));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(activeSession()));
    }

    private void recordAccountUpdate() {
        doAnswer(invocation -> {
            transactionRunner.record("account.update");
            return null;
        }).when(accountRepository).update(any());
    }

    private void recordWrites() {
        recordAccountUpdate();
        doAnswer(invocation -> {
            transactionRunner.record("sessions.revokeAll:" + invocation.getArgument(1));
            return 2;
        }).when(sessionRepository).revokeAllActiveByAccount(any(), any(), any());
    }

    // R002-16 CA-01, CA-02; R002-20 CA-05: novo hash, troca obrigatória desligada, contagem zerada, todas as sessões
    // revogadas
    @Test
    void changesHashClearsFlagAndRevokesAllSessions() {
        Account account = account(AccountType.EMPLOYEE, true, 3);
        given(account);
        when(passwordHasher.matches(CURRENT, HASH)).thenReturn(true);
        when(passwordHasher.matches(NEW, HASH)).thenReturn(false);
        when(passwordHasher.hash(NEW)).thenReturn(NEW_HASH);
        recordWrites();

        service.changePassword(employeeUser(), new ChangePasswordCommand(CURRENT, NEW));

        assertThat(account.passwordHash()).contains(NEW_HASH);
        assertThat(account.passwordChangeRequired()).isFalse();
        assertThat(account.failedAttempts()).isZero();
        verify(accountRepository).update(account);
        verify(sessionRepository).revokeAllActiveByAccount(ID, RevocationReason.PASSWORD_CHANGED, NOW);
        verify(sessionRepository, never()).revoke(any(), any(), any());
        assertThat(transactionRunner.events()).containsExactly("begin", "account.update@tx",
            "sessions.revokeAll:PASSWORD_CHANGED@tx", "commit");
    }

    // R002-16 CA-04, R002-20 CA-04: senha atual errada conta tentativa, senha não muda, sessões continuam
    @Test
    void wrongCurrentPasswordCountsAndCanLock() {
        Account account = account(AccountType.EMPLOYEE, false, 2);
        given(account);
        when(passwordHasher.matches(WRONG, HASH)).thenReturn(false);

        assertThatThrownBy(() -> service.changePassword(employeeUser(), new ChangePasswordCommand(WRONG, NEW)))
            .isInstanceOf(CurrentPasswordMismatchException.class)
            .hasMessage("Senha atual incorreta.");

        assertThat(account.failedAttempts()).isEqualTo(3);
        assertThat(account.lockedUntil()).isEmpty();
        assertThat(account.passwordHash()).contains(HASH);
        verify(accountRepository).update(account);
        verify(passwordHasher, never()).hash(anyString());
        verify(sessionRepository, never()).revokeAllActiveByAccount(any(), any(), any());
    }

    // R002-20 CA-04, CA-09, CA-10: o 5º erro (somado a erros de login) bloqueia, revoga todas as sessões e a
    // resposta continua o mesmo 400
    @Test
    void lockFromChangeRevokesAllSessions() {
        Account account = account(AccountType.EMPLOYEE, false, 4);
        given(account);
        when(passwordHasher.matches(WRONG, HASH)).thenReturn(false);
        recordWrites();

        assertThatThrownBy(() -> service.changePassword(employeeUser(), new ChangePasswordCommand(WRONG, NEW)))
            .isExactlyInstanceOf(CurrentPasswordMismatchException.class)
            .hasMessage("Senha atual incorreta.");

        assertThat(account.lockedUntil()).contains(NOW.plus(Account.LOCK_DURATION));
        assertThat(account.failedAttempts()).isZero();
        verify(sessionRepository).revokeAllActiveByAccount(ID, RevocationReason.ACCOUNT_LOCKED, NOW);
        assertThat(transactionRunner.events()).containsExactly("begin", "account.update@tx",
            "sessions.revokeAll:ACCOUNT_LOCKED@tx", "commit");
    }

    // Senha atual fora da política não chega ao hasher real, mas conta como tentativa errada
    @Test
    void currentPasswordOutsidePolicyCountsWithoutRealVerification() {
        Account account = account(AccountType.EMPLOYEE, false, 0);
        given(account);

        assertThatThrownBy(() -> service.changePassword(employeeUser(), new ChangePasswordCommand(null, NEW)))
            .isInstanceOf(CurrentPasswordMismatchException.class);

        assertThat(account.failedAttempts()).isEqualTo(1);
        verify(passwordHasher).verifyAgainstDummy("");
        verify(passwordHasher, never()).matches(any(), any());
    }

    // R002-16 CA-05; R002-18 CA-01, CA-03: nova senha fora das regras é recusada no campo da nova senha
    @ParameterizedTest
    @MethodSource("newPasswordsOutsidePolicy")
    void rejectsNewPasswordOutsidePolicy(String newPassword) {
        Account account = account(AccountType.EMPLOYEE, true, 2);
        given(account);
        when(passwordHasher.matches(CURRENT, HASH)).thenReturn(true);

        assertThatThrownBy(() -> service.changePassword(employeeUser(), new ChangePasswordCommand(CURRENT, newPassword)))
            .isInstanceOfSatisfying(InvalidNewPasswordException.class, e -> {
                assertThat(e.messages()).isNotEmpty();
                assertThat(e.messages()).allSatisfy(message -> assertThat(message).doesNotContain(newPassword));
                assertThat(e.getMessage()).doesNotContain(newPassword).doesNotContain(CURRENT);
            });

        assertThat(account.passwordHash()).contains(HASH);
        assertThat(account.passwordChangeRequired()).isTrue();
        assertThat(account.failedAttempts()).isEqualTo(2);
        verify(accountRepository, never()).update(any());
        verify(passwordHasher, never()).hash(anyString());
        verify(sessionRepository, never()).revokeAllActiveByAccount(any(), any(), any());
    }

    /** 11 caracteres, 65 caracteres e 40 caracteres com 80 bytes em UTF-8 (R002-18 CA-01, CA-03). */
    static Stream<String> newPasswordsOutsidePolicy() {
        return Stream.of("n".repeat(11), "n".repeat(65), "é".repeat(40));
    }

    // R002-18 CA-04: nova igual à atual → 400 no campo da nova senha; não conta tentativa nem zera a contagem
    @Test
    void rejectsNewPasswordEqualToCurrent() {
        Account account = account(AccountType.EMPLOYEE, false, 2);
        given(account);
        when(passwordHasher.matches(CURRENT, HASH)).thenReturn(true);

        assertThatThrownBy(() -> service.changePassword(employeeUser(), new ChangePasswordCommand(CURRENT, CURRENT)))
            .isInstanceOfSatisfying(InvalidNewPasswordException.class, e ->
                assertThat(e.messages()).containsExactly("A nova senha deve ser diferente da atual."));

        assertThat(account.passwordHash()).contains(HASH);
        assertThat(account.failedAttempts()).isEqualTo(2);
        verify(accountRepository, never()).update(any());
        verify(passwordHasher, never()).hash(anyString());
        verify(sessionRepository, never()).revokeAllActiveByAccount(any(), any(), any());
    }

    // Sessão revogada, expirada, ausente ou de outra conta, ou conta ausente, entre o filtro e o caso de uso → 401,
    // sem verificar senha nem contar tentativa
    @Test
    void invalidSessionIsRejected() {
        Account account = account(AccountType.EMPLOYEE, false, 0);
        when(accountRepository.findByIdForUpdate(ID)).thenReturn(Optional.of(account));
        ChangePasswordCommand command = new ChangePasswordCommand(CURRENT, NEW);

        Session revoked = activeSession();
        revoked.revoke(RevocationReason.LOGOUT, NOW.minus(Duration.ofMinutes(1)));
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(revoked));
        assertThatThrownBy(() -> service.changePassword(employeeUser(), command))
            .isInstanceOf(SessionNoLongerValidException.class);

        when(sessionRepository.findById(SESSION_ID)).thenReturn(
            Optional.of(Session.open(SESSION_ID, ID, NOW.minus(Session.DURATION))));
        assertThatThrownBy(() -> service.changePassword(employeeUser(), command))
            .isInstanceOf(SessionNoLongerValidException.class);

        when(sessionRepository.findById(SESSION_ID)).thenReturn(
            Optional.of(Session.open(SESSION_ID, EmployeeId.of("987654321"), NOW.minus(Duration.ofHours(1)))));
        assertThatThrownBy(() -> service.changePassword(employeeUser(), command))
            .isInstanceOf(SessionNoLongerValidException.class);

        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.changePassword(employeeUser(), command))
            .isInstanceOf(SessionNoLongerValidException.class);

        when(accountRepository.findByIdForUpdate(ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.changePassword(employeeUser(), command))
            .isInstanceOf(SessionNoLongerValidException.class);

        assertThat(account.failedAttempts()).isZero();
        verify(accountRepository, never()).update(any());
        verify(passwordHasher, never()).matches(any(), any());
        verify(sessionRepository, never()).revokeAllActiveByAccount(any(), any(), any());
    }

    // Defesa: conta bloqueada ou sem senha utilizável com sessão ativa (estado que não deveria existir) → 401
    @Test
    void lockedOrPasswordlessAccountIsRejectedAsInvalidSession() {
        Account locked = Account.restore(ID, AccountType.EMPLOYEE, HASH, false, 0,
            NOW.plus(Duration.ofMinutes(5)), CREATED, CREATED);
        given(locked);
        assertThatThrownBy(() -> service.changePassword(employeeUser(), new ChangePasswordCommand(CURRENT, NEW)))
            .isInstanceOf(SessionNoLongerValidException.class);

        when(accountRepository.findByIdForUpdate(ID)).thenReturn(Optional.of(Account.restore(ID, AccountType.EMPLOYEE, null, true, 0, null, CREATED, CREATED)));
        assertThatThrownBy(() -> service.changePassword(employeeUser(), new ChangePasswordCommand(CURRENT, NEW)))
            .isInstanceOf(SessionNoLongerValidException.class);

        verify(accountRepository, never()).update(any());
        verify(passwordHasher, never()).matches(any(), any());
    }

    // R002-16 CA-08: funcionário excluído (inativo) ou ausente com sessão ainda não revogada → 401, sem contar
    // tentativa, sem verificar senha e sem gravar nada
    @Test
    void deletedEmployeeIsRejectedAsInvalidSession() {
        Account account = account(AccountType.EMPLOYEE, false, 2);
        givenSessionAndAccount(account);
        ChangePasswordCommand command = new ChangePasswordCommand(WRONG, NEW);

        when(employeeRepository.findById(ID)).thenReturn(Optional.of(employee(EmployeeStatus.INACTIVE)));
        assertThatThrownBy(() -> service.changePassword(employeeUser(), command))
            .isExactlyInstanceOf(SessionNoLongerValidException.class);

        when(employeeRepository.findById(ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.changePassword(employeeUser(), command))
            .isExactlyInstanceOf(SessionNoLongerValidException.class);

        assertThat(account.failedAttempts()).isEqualTo(2);
        assertThat(account.passwordHash()).contains(HASH);
        verify(accountRepository, never()).update(any());
        verify(sessionRepository, never()).revokeAllActiveByAccount(any(), any(), any());
        verifyNoInteractions(passwordHasher);
        assertThat(transactionRunner.events()).containsExactly("begin", "commit", "begin", "commit");
    }

    // O ADMIN não tem registro de funcionário: a checagem de exclusão não se aplica a ele
    @Test
    void adminSkipsEmployeeCheck() {
        Account admin = account(AccountType.ADMIN, false, 0);
        given(admin);
        when(passwordHasher.matches(CURRENT, HASH)).thenReturn(true);
        when(passwordHasher.matches(NEW, HASH)).thenReturn(false);
        when(passwordHasher.hash(NEW)).thenReturn(NEW_HASH);

        service.changePassword(new AuthenticatedUser(ID, SESSION_ID, AccountType.ADMIN, null, null, false),
            new ChangePasswordCommand(CURRENT, NEW));

        assertThat(admin.passwordHash()).contains(NEW_HASH);
        verifyNoInteractions(employeeRepository);
    }

    // R002-16 CA-06: o ADMIN troca a senha do mesmo jeito
    @Test
    void worksForAdmin() {
        Account admin = account(AccountType.ADMIN, true, 0);
        given(admin);
        when(passwordHasher.matches(CURRENT, HASH)).thenReturn(true);
        when(passwordHasher.matches(NEW, HASH)).thenReturn(false);
        when(passwordHasher.hash(NEW)).thenReturn(NEW_HASH);

        service.changePassword(new AuthenticatedUser(ID, SESSION_ID, AccountType.ADMIN, null, null, true),
            new ChangePasswordCommand(CURRENT, NEW));

        assertThat(admin.passwordHash()).contains(NEW_HASH);
        assertThat(admin.passwordChangeRequired()).isFalse();
        verify(accountRepository).update(admin);
        verify(sessionRepository).revokeAllActiveByAccount(ID, RevocationReason.PASSWORD_CHANGED, NOW);
    }

    // Padrão "grava e depois lança": a contagem da tentativa é confirmada antes de a exceção sair do caso de uso
    @Test
    void failureIsPersistedBeforeException() {
        Account account = account(AccountType.EMPLOYEE, false, 0);
        given(account);
        when(passwordHasher.matches(WRONG, HASH)).thenReturn(false);
        recordAccountUpdate();

        assertThatThrownBy(() -> service.changePassword(employeeUser(), new ChangePasswordCommand(WRONG, NEW)))
            .isInstanceOf(CurrentPasswordMismatchException.class);

        assertThat(transactionRunner.events()).containsExactly("begin", "account.update@tx", "commit");
        assertThat(transactionRunner.isActive()).isFalse();
    }
}
