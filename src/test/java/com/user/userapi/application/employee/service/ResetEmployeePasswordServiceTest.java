package com.user.userapi.application.employee.service;

import static com.user.userapi.support.TestActors.ADMIN_ID;
import static com.user.userapi.support.TestActors.ARQUITETURA;
import static com.user.userapi.support.TestActors.CREATED;
import static com.user.userapi.support.TestActors.TECNOLOGIA;
import static com.user.userapi.support.TestActors.active;
import static com.user.userapi.support.TestActors.admin;
import static com.user.userapi.support.TestActors.employee;
import static com.user.userapi.support.TestActors.inactive;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.account.port.out.TemporaryPasswordGenerator;
import com.user.userapi.application.employee.EmployeeAccountMissingException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.EmployeeOperationForbiddenException;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;
import com.user.userapi.support.RecordingTransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** T11: redefinição de senha por quem gerencia o alvo (R003-13, R003-14 CA-03), sem Spring e com a política real. */
@ExtendWith(MockitoExtension.class)
class ResetEmployeePasswordServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final TemporaryPassword TEMPORARY = new TemporaryPassword("TemporariaFicticia20");
    private static final PasswordHash OLD_HASH =
        new PasswordHash("$2a$10$hashficticiodasenhaantigaparaostestesunitarios0000000");
    private static final PasswordHash TEMPORARY_HASH =
        new PasswordHash("$2a$10$hashficticiodasenhatemporariaparaostestesunitarios00");
    private static final AuthenticatedUser COORD_T = employee("200000001", Role.COORD, TECNOLOGIA);
    private static final AuthenticatedUser MGR_T = employee("300000001", Role.MANAGER, TECNOLOGIA);

    @Mock
    private EmployeeRepository employeeRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private SessionRepository sessionRepository;

    @Mock
    private TemporaryPasswordGenerator temporaryPasswordGenerator;

    @Mock
    private PasswordHasher passwordHasher;

    private RecordingTransactionRunner transactionRunner;

    private ResetEmployeePasswordService service;

    @BeforeEach
    void setUp() {
        transactionRunner = new RecordingTransactionRunner();
        service = new ResetEmployeePasswordService(employeeRepository, accountRepository, sessionRepository,
            temporaryPasswordGenerator, passwordHasher, transactionRunner, Clock.fixed(NOW, ZoneOffset.UTC));
        lenient().when(temporaryPasswordGenerator.generate()).thenReturn(TEMPORARY);
        lenient().when(passwordHasher.hash(TEMPORARY.value())).thenReturn(TEMPORARY_HASH);
    }

    private Employee stored(Employee employee) {
        when(employeeRepository.findById(employee.id())).thenReturn(Optional.of(employee));
        return employee;
    }

    private Account storedAccount(EmployeeId id, PasswordHash hash, int failedAttempts, Instant lockedUntil) {
        Account account = Account.restore(id, AccountType.EMPLOYEE, hash, hash == null, failedAttempts, lockedUntil,
            CREATED, CREATED);
        when(accountRepository.findByIdForUpdate(id)).thenReturn(Optional.of(account));
        return account;
    }

    private void recordWrites() {
        doAnswer(invocation -> {
            transactionRunner.record("account.update");
            return null;
        }).when(accountRepository).update(any());
        when(sessionRepository.revokeAllActiveByAccount(any(), any(), any())).thenAnswer(invocation -> {
            transactionRunner.record("sessions.revokeAll");
            return 2;
        });
    }

    private void assertNothingWritten() {
        verify(accountRepository, never()).update(any());
        verifyNoInteractions(sessionRepository, temporaryPasswordGenerator, passwordHasher);
    }

    // R003-13 CA-01 a CA-03: nova senha temporária, troca obrigatória, todas as sessões do alvo revogadas na transação
    @Test
    void resetsPasswordRequiresChangeAndRevokesAllTargetSessions() {
        Employee target = stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        Account account = storedAccount(target.id(), OLD_HASH, 0, null);
        recordWrites();

        EmployeeWithTemporaryPassword result = service.resetPassword(COORD_T, "100000002");

        assertThat(result.employee()).isSameAs(target);
        assertThat(result.temporaryPassword()).isSameAs(TEMPORARY);
        assertThat(account.passwordHash()).contains(TEMPORARY_HASH);
        assertThat(account.passwordChangeRequired()).isTrue();
        assertThat(account.updatedAt()).isEqualTo(NOW);
        verify(accountRepository).update(account);
        verify(sessionRepository).revokeAllActiveByAccount(target.id(), RevocationReason.PASSWORD_RESET, NOW);
        assertThat(transactionRunner.events())
            .containsExactly("begin", "account.update@tx", "sessions.revokeAll@tx", "commit");
        // O registro do funcionário não muda (nem data, nem versão)
        verify(employeeRepository, never()).update(any());
        assertThat(target.updatedAt()).isEqualTo(CREATED);
    }

    // R003-13 CA-04: ninguém redefine a própria senha por esta rota (403)
    @Test
    void selfIsForbidden() {
        stored(active("200000001", Role.COORD, TECNOLOGIA));
        stored(active("300000001", Role.MANAGER, TECNOLOGIA));
        stored(active("100000001", Role.TEAM_MEMBER, TECNOLOGIA));

        assertThatThrownBy(() -> service.resetPassword(COORD_T, "200000001"))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertThatThrownBy(() -> service.resetPassword(MGR_T, "300000001"))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertThatThrownBy(() -> service.resetPassword(employee("100000001", Role.TEAM_MEMBER, TECNOLOGIA),
            "100000001")).isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertNothingWritten();
    }

    // R003-13 CA-05: alvo visível que o ator não gerencia -> 403
    @Test
    void unmanageableVisibleIsForbidden() {
        stored(active("300000002", Role.MANAGER, ARQUITETURA));

        assertThatThrownBy(() -> service.resetPassword(MGR_T, "300000002"))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertNothingWritten();
    }

    // R003-13 CA-05: não visível, inativo, inexistente, formato inválido ou funcional do ADMIN -> 404
    @Test
    void inactiveOrInvisibleIsNotFound() {
        when(employeeRepository.findById(any())).thenReturn(Optional.empty());
        stored(active("100000003", Role.TEAM_MEMBER, ARQUITETURA));
        stored(inactive("100000002", Role.TEAM_MEMBER, TECNOLOGIA));

        assertThatThrownBy(() -> service.resetPassword(COORD_T, "100000003"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> service.resetPassword(admin(), "100000002"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> service.resetPassword(admin(), "999999999"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> service.resetPassword(admin(), ADMIN_ID.value()))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> service.resetPassword(admin(), "abc"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        verify(accountRepository, never()).findByIdForUpdate(any());
        assertNothingWritten();
    }

    // R003-13 CA-06 (Dúvida 6 = A), R003-14 CA-03: zera tentativas, remove bloqueio e dá senha a conta que não tinha
    @Test
    void clearsLockAndAttempts() {
        Employee locked = stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        Account lockedAccount = storedAccount(locked.id(), OLD_HASH, 4, NOW.plusSeconds(300));
        Employee withoutPassword = stored(active("100000004", Role.TEAM_MEMBER, TECNOLOGIA));
        Account noPassword = storedAccount(withoutPassword.id(), null, 0, null);
        recordWrites();

        service.resetPassword(admin(), "100000002");
        service.resetPassword(admin(), "100000004");

        assertThat(lockedAccount.failedAttempts()).isZero();
        assertThat(lockedAccount.lockedUntil()).isEmpty();
        assertThat(lockedAccount.isLockedAt(NOW)).isFalse();
        assertThat(noPassword.hasUsablePassword()).isTrue();
        assertThat(noPassword.passwordHash()).contains(TEMPORARY_HASH);
        assertThat(noPassword.passwordChangeRequired()).isTrue();
    }

    // R003-13 CA-07: só as sessões do alvo são revogadas; as do ator continuam válidas
    @Test
    void doesNotTouchActorSessions() {
        Employee target = stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        storedAccount(target.id(), OLD_HASH, 0, null);
        recordWrites();

        service.resetPassword(MGR_T, "100000002");

        verify(sessionRepository).revokeAllActiveByAccount(eq(target.id()), eq(RevocationReason.PASSWORD_RESET),
            eq(NOW));
        verify(sessionRepository, never()).revokeAllActiveByAccount(eq(MGR_T.accountId()), any(), any());
        verify(sessionRepository, never()).revoke(any(), any(), any());
    }

    // Dúvida 8 = A: funcionário sem conta -> inconsistência (500), sem gravar nada nem gastar o BCrypt
    @Test
    void missingAccountFailsWithoutWriting() {
        Employee target = stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        when(accountRepository.findByIdForUpdate(target.id())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.resetPassword(admin(), "100000002"))
            .isExactlyInstanceOf(EmployeeAccountMissingException.class);
        assertNothingWritten();
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }

    // Design 003: o hash (BCrypt) só é calculado depois da autorização, com a conta já travada
    @Test
    void hashesOnlyAfterAuthorization() {
        Employee target = stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        storedAccount(target.id(), OLD_HASH, 0, null);
        recordWrites();

        service.resetPassword(admin(), "100000002");

        InOrder order = inOrder(employeeRepository, accountRepository, temporaryPasswordGenerator, passwordHasher,
            sessionRepository);
        order.verify(employeeRepository).findById(target.id());
        order.verify(accountRepository).findByIdForUpdate(target.id());
        order.verify(temporaryPasswordGenerator).generate();
        order.verify(passwordHasher).hash(TEMPORARY.value());
        order.verify(accountRepository).update(any());
        order.verify(sessionRepository).revokeAllActiveByAccount(target.id(), RevocationReason.PASSWORD_RESET, NOW);
    }
}
