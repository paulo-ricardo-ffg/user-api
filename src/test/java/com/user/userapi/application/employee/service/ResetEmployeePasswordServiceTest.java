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
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.application.employee.EmployeeAccountMissingException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.EmployeeOperationForbiddenException;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.audit.AuditAction;
import com.user.userapi.domain.audit.AuditActor;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.audit.FieldChange;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;
import com.user.userapi.support.RecordingAuditTrail;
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

    /** Spec 004: dublê sem efeito nos testes anteriores (não altera a lista de eventos da transação). */
    @Mock
    private AuditTrail auditTrail;

    private RecordingTransactionRunner transactionRunner;

    private ResetEmployeePasswordService service;

    @BeforeEach
    void setUp() {
        transactionRunner = new RecordingTransactionRunner();
        service = new ResetEmployeePasswordService(employeeRepository, accountRepository, sessionRepository,
            temporaryPasswordGenerator, passwordHasher, transactionRunner, auditTrail,
            Clock.fixed(NOW, ZoneOffset.UTC));
        lenient().when(temporaryPasswordGenerator.generate()).thenReturn(TEMPORARY);
        lenient().when(passwordHasher.hash(TEMPORARY.value())).thenReturn(TEMPORARY_HASH);
    }

    /** O serviço lê o alvo com lock de linha (design 003, "Trava do alvo na redefinição"). */
    private Employee stored(Employee employee) {
        when(employeeRepository.findByIdForUpdate(employee.id())).thenReturn(Optional.of(employee));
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
        when(employeeRepository.findByIdForUpdate(any())).thenReturn(Optional.empty());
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
        order.verify(employeeRepository).findByIdForUpdate(target.id());
        order.verify(accountRepository).findByIdForUpdate(target.id());
        order.verify(temporaryPasswordGenerator).generate();
        order.verify(passwordHasher).hash(TEMPORARY.value());
        order.verify(accountRepository).update(any());
        order.verify(sessionRepository).revokeAllActiveByAccount(target.id(), RevocationReason.PASSWORD_RESET, NOW);
    }

    // Design 003, "Trava do alvo na redefinição" (revisão de segurança A1): o alvo é lido com lock de linha, dentro
    // da transação, antes da política; a leitura sem trava não é usada (um PATCH ou DELETE concorrente espera o commit)
    @Test
    void readsTargetWithLockInsideTransaction() {
        Employee target = active("100000002", Role.TEAM_MEMBER, TECNOLOGIA);
        when(employeeRepository.findByIdForUpdate(target.id())).thenAnswer(invocation -> {
            transactionRunner.record("employee.findByIdForUpdate");
            return Optional.of(target);
        });
        Account account = Account.restore(target.id(), AccountType.EMPLOYEE, OLD_HASH, false, 0, null, CREATED,
            CREATED);
        when(accountRepository.findByIdForUpdate(target.id())).thenAnswer(invocation -> {
            transactionRunner.record("account.findByIdForUpdate");
            return Optional.of(account);
        });
        recordWrites();

        service.resetPassword(COORD_T, "100000002");

        assertThat(transactionRunner.events()).containsExactly("begin", "employee.findByIdForUpdate@tx",
            "account.findByIdForUpdate@tx", "account.update@tx", "sessions.revokeAll@tx", "commit");
        verify(employeeRepository, never()).findById(any());
        verify(employeeRepository, never()).update(any());
    }

    // Design 003: a política decide sobre o registro travado; alvo travado fora do alcance -> 403, nada gravado
    @Test
    void policyDecidesOnLockedTarget() {
        Employee promoted = active("100000002", Role.MANAGER, TECNOLOGIA);
        when(employeeRepository.findByIdForUpdate(promoted.id())).thenReturn(Optional.of(promoted));

        assertThatThrownBy(() -> service.resetPassword(MGR_T, "100000002"))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        verify(employeeRepository, never()).findById(any());
        verify(accountRepository, never()).findByIdForUpdate(any());
        assertNothingWritten();
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }

    // ---- Spec 004: auditoria (R004-01 a R004-03, R004-06) ----

    private RecordingAuditTrail recordingAudit;

    /** Serviço com o dublê que anota {@code audit@tx} na transação falsa. */
    private ResetEmployeePasswordService auditedService() {
        recordingAudit = new RecordingAuditTrail(transactionRunner);
        return new ResetEmployeePasswordService(employeeRepository, accountRepository, sessionRepository,
            temporaryPasswordGenerator, passwordHasher, transactionRunner, recordingAudit,
            Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // R004-02 CA-05, R004-03, R004-04: só a indicação PASSWORD, depois da revogação, sem senha nem hash
    @Test
    void auditsPasswordResetAfterRevocation() {
        ResetEmployeePasswordService audited = auditedService();
        Employee target = stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        storedAccount(target.id(), OLD_HASH, 0, null);
        recordWrites();

        audited.resetPassword(COORD_T, "100000002");

        assertThat(transactionRunner.events())
            .containsExactly("begin", "account.update@tx", "sessions.revokeAll@tx", "audit@tx", "commit");
        AuditRecord record = recordingAudit.single();
        assertThat(record.action()).isEqualTo(AuditAction.EMPLOYEE_PASSWORD_RESET);
        assertThat(record.actor()).isEqualTo(new AuditActor(EmployeeId.of("200000001"), AccountType.EMPLOYEE));
        assertThat(record.target()).isEqualTo(target.id());
        assertThat(record.occurredAt()).isEqualTo(NOW);
        assertThat(record.changes()).containsExactly(FieldChange.passwordReset());
        assertThat(record.changes().get(0).oldValue()).isNull();
        assertThat(record.changes().get(0).newValue()).isNull();
        assertThat(record.toString())
            .doesNotContain(TEMPORARY.value(), TEMPORARY_HASH.value(), OLD_HASH.value());
    }

    // R004-02 CA-06: o ADMIN é registrado com a própria funcional e o tipo ADMIN
    @Test
    void adminActorIsRecordedAsAdmin() {
        ResetEmployeePasswordService audited = auditedService();
        Employee target = stored(active("300000002", Role.MANAGER, ARQUITETURA));
        storedAccount(target.id(), OLD_HASH, 0, null);
        recordWrites();

        audited.resetPassword(admin(), "300000002");

        assertThat(recordingAudit.single().actor()).isEqualTo(new AuditActor(ADMIN_ID, AccountType.ADMIN));
    }

    // R004-06 CA-01: 403, 404 e funcionário sem conta não geram registro
    @Test
    void deniedWritesNoAudit() {
        ResetEmployeePasswordService audited = auditedService();
        stored(active("300000002", Role.MANAGER, ARQUITETURA));
        stored(active("100000003", Role.TEAM_MEMBER, ARQUITETURA));
        Employee noAccount = stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        when(accountRepository.findByIdForUpdate(noAccount.id())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> audited.resetPassword(MGR_T, "300000002"))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertThatThrownBy(() -> audited.resetPassword(COORD_T, "100000003"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> audited.resetPassword(admin(), "100000002"))
            .isExactlyInstanceOf(EmployeeAccountMissingException.class);

        assertThat(recordingAudit.records()).isEmpty();
        assertNothingWritten();
    }
}
