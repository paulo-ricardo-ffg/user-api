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
import com.user.userapi.application.account.port.out.TemporaryPasswordGenerator;
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.application.employee.EmployeeAccountMissingException;
import com.user.userapi.application.employee.EmployeeConcurrentUpdateException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.EmployeeOperationForbiddenException;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.audit.AuditAction;
import com.user.userapi.domain.audit.AuditActor;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.audit.AuditedField;
import com.user.userapi.domain.audit.FieldChange;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeAlreadyActiveException;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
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
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** T11: reativação (R003-12, R003-14 CA-01), sem Spring e com a política real. */
@ExtendWith(MockitoExtension.class)
class ReactivateEmployeeServiceTest {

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
    private TemporaryPasswordGenerator temporaryPasswordGenerator;

    @Mock
    private PasswordHasher passwordHasher;

    /** Spec 004: dublê sem efeito nos testes anteriores (não altera a lista de eventos da transação). */
    @Mock
    private AuditTrail auditTrail;

    private RecordingTransactionRunner transactionRunner;

    private ReactivateEmployeeService service;

    @BeforeEach
    void setUp() {
        transactionRunner = new RecordingTransactionRunner();
        service = new ReactivateEmployeeService(employeeRepository, accountRepository, temporaryPasswordGenerator,
            passwordHasher, transactionRunner, auditTrail, Clock.fixed(NOW, ZoneOffset.UTC));
        lenient().when(temporaryPasswordGenerator.generate()).thenReturn(TEMPORARY);
        lenient().when(passwordHasher.hash(TEMPORARY.value())).thenReturn(TEMPORARY_HASH);
    }

    private Employee stored(Employee employee) {
        when(employeeRepository.findByIdForUpdate(employee.id())).thenReturn(Optional.of(employee));
        return employee;
    }

    /** Conta com tentativas erradas e bloqueio ativo (para conferir que a reativação os zera). */
    private Account storedLockedAccount(EmployeeId id) {
        Account account = Account.restore(id, AccountType.EMPLOYEE, OLD_HASH, false, 3, NOW.plusSeconds(600),
            CREATED, CREATED);
        when(accountRepository.findByIdForUpdate(id)).thenReturn(Optional.of(account));
        return account;
    }

    private void updateReturnsItsArgument() {
        when(employeeRepository.update(any())).thenAnswer(invocation -> {
            transactionRunner.record("employee.update");
            return invocation.getArgument(0);
        });
        doAnswer(invocation -> {
            transactionRunner.record("account.update");
            return null;
        }).when(accountRepository).update(any());
    }

    private void assertNothingWritten() {
        verify(employeeRepository, never()).update(any());
        verify(accountRepository, never()).update(any());
        verifyNoInteractions(temporaryPasswordGenerator, passwordHasher);
    }

    // R003-12 CA-01, CA-02, R003-14 CA-01: ACTIVE, mesma funcional e dados, nova senha temporária e troca obrigatória
    @Test
    void reactivatesKeepsIdAndIssuesTemporaryPassword() {
        Employee target = stored(inactive("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        Account account = storedLockedAccount(target.id());
        updateReturnsItsArgument();

        EmployeeWithTemporaryPassword result = service.reactivate(COORD_T, "100000002");

        assertThat(result.temporaryPassword()).isSameAs(TEMPORARY);
        Employee employee = result.employee();
        assertThat(employee.id()).isEqualTo(EmployeeId.of("100000002"));
        assertThat(employee.status()).isEqualTo(EmployeeStatus.ACTIVE);
        assertThat(employee.name()).isEqualTo("Pessoa 100000002");
        assertThat(employee.email().value()).isEqualTo("p100000002@itau-unibanco.com.br");
        assertThat(employee.department()).isEqualTo(TECNOLOGIA);
        assertThat(employee.role()).isEqualTo(Role.TEAM_MEMBER);
        assertThat(employee.updatedAt()).isEqualTo(NOW);
        assertThat(account.passwordHash()).contains(TEMPORARY_HASH);
        assertThat(account.passwordChangeRequired()).isTrue();
        assertThat(transactionRunner.events())
            .containsExactly("begin", "employee.update@tx", "account.update@tx", "commit");
    }

    // R003-12 CA-03: alvo ativo que o ator gerencia -> 409, nada muda
    @Test
    void activeManageableTargetIsConflict() {
        stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));

        assertThatThrownBy(() -> service.reactivate(MGR_T, "100000002"))
            .isExactlyInstanceOf(EmployeeAlreadyActiveException.class);
        assertNothingWritten();
        verify(accountRepository, never()).findByIdForUpdate(any());
    }

    // R003-12 CA-05: alvo ativo visível que o ator não gerencia -> 403 (não 409)
    @Test
    void activeVisibleUnmanageableIsForbidden() {
        stored(active("300000002", Role.MANAGER, ARQUITETURA));

        assertThatThrownBy(() -> service.reactivate(MGR_T, "300000002"))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertNothingWritten();
    }

    // R003-12 CA-04: reativar a própria funcional -> 403, não 409
    @Test
    void selfIsForbidden() {
        stored(active("300000001", Role.MANAGER, TECNOLOGIA));
        stored(active("200000001", Role.COORD, TECNOLOGIA));

        assertThatThrownBy(() -> service.reactivate(MGR_T, "300000001"))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertThatThrownBy(() -> service.reactivate(COORD_T, "200000001"))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertNothingWritten();
    }

    // R003-12 CA-05, CA-06: inativo que o ator não gerencia, ou ativo não visível -> 404
    @Test
    void inactiveUnmanageableIsNotFound() {
        stored(inactive("100000003", Role.TEAM_MEMBER, ARQUITETURA));
        stored(inactive("300000003", Role.MANAGER, TECNOLOGIA));
        stored(active("200000002", Role.COORD, TECNOLOGIA));

        assertThatThrownBy(() -> service.reactivate(COORD_T, "100000003"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> service.reactivate(MGR_T, "300000003"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> service.reactivate(employee("100000001", Role.TEAM_MEMBER, TECNOLOGIA),
            "100000003")).isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> service.reactivate(COORD_T, "200000002"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertNothingWritten();
    }

    // R003-12 CA-07: inexistente, formato inválido ou funcional do ADMIN -> 404
    @Test
    void missingIsNotFound() {
        when(employeeRepository.findByIdForUpdate(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reactivate(admin(), "999999999"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> service.reactivate(admin(), ADMIN_ID.value()))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> service.reactivate(admin(), "12a"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertNothingWritten();
    }

    // Dúvida 6 = A: a reativação zera tentativas erradas e remove o bloqueio
    @Test
    void clearsLockAndAttempts() {
        Employee target = stored(inactive("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        Account account = storedLockedAccount(target.id());
        updateReturnsItsArgument();

        service.reactivate(admin(), "100000002");

        ArgumentCaptor<Account> saved = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).update(saved.capture());
        assertThat(saved.getValue()).isSameAs(account);
        assertThat(account.failedAttempts()).isZero();
        assertThat(account.lockedUntil()).isEmpty();
        assertThat(account.isLockedAt(NOW)).isFalse();
    }

    // Dúvida 8 = A: funcionário sem conta -> inconsistência (500), sem gravar nada nem gastar o BCrypt
    @Test
    void missingAccountFailsWithoutWriting() {
        Employee target = stored(inactive("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        when(accountRepository.findByIdForUpdate(target.id())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.reactivate(admin(), "100000002"))
            .isExactlyInstanceOf(EmployeeAccountMissingException.class);
        assertNothingWritten();
        assertThat(target.status()).isEqualTo(EmployeeStatus.INACTIVE);
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }

    // R003-12 CA-09: colisão de versão (reativação concorrente) -> 409 e a transação, inclusive a senha, é desfeita
    @Test
    void versionConflictBecomesConcurrentUpdate() {
        Employee target = stored(inactive("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        storedLockedAccount(target.id());
        when(employeeRepository.update(any())).thenThrow(new EmployeeConcurrentUpdateException());

        assertThatThrownBy(() -> service.reactivate(admin(), "100000002"))
            .isExactlyInstanceOf(EmployeeConcurrentUpdateException.class);
        verify(accountRepository, never()).update(any());
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }

    // Design 003: o hash (BCrypt) só é calculado depois da autorização, com a conta já travada
    @Test
    void hashesOnlyAfterAuthorization() {
        Employee target = stored(inactive("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        storedLockedAccount(target.id());
        updateReturnsItsArgument();

        service.reactivate(admin(), "100000002");

        InOrder order = inOrder(employeeRepository, accountRepository, temporaryPasswordGenerator, passwordHasher);
        order.verify(employeeRepository).findByIdForUpdate(target.id());
        order.verify(accountRepository).findByIdForUpdate(target.id());
        order.verify(temporaryPasswordGenerator).generate();
        order.verify(passwordHasher).hash(TEMPORARY.value());
        order.verify(employeeRepository).update(target);
        order.verify(accountRepository).update(any());
    }

    // Design 003 (achado E1, decisão do usuário em 01/12/2026): o alvo é lido com lock de linha, dentro da
    // transação, antes da conta (mesma ordem de travas da redefinição: funcionário -> conta, sem deadlock)
    @Test
    void readsTargetWithLockInsideTransaction() {
        Employee target = inactive("100000002", Role.TEAM_MEMBER, TECNOLOGIA);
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
        updateReturnsItsArgument();

        service.reactivate(COORD_T, "100000002");

        assertThat(transactionRunner.events()).containsExactly("begin", "employee.findByIdForUpdate@tx",
            "account.findByIdForUpdate@tx", "employee.update@tx", "account.update@tx", "commit");
        verify(employeeRepository, never()).findById(any());
    }

    // ---- Spec 004: auditoria (R004-01 a R004-03, R004-06) ----

    private RecordingAuditTrail recordingAudit;

    /** Serviço com o dublê que anota {@code audit@tx} na transação falsa. */
    private ReactivateEmployeeService auditedService() {
        recordingAudit = new RecordingAuditTrail(transactionRunner);
        return new ReactivateEmployeeService(employeeRepository, accountRepository, temporaryPasswordGenerator,
            passwordHasher, transactionRunner, recordingAudit, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // R004-02 CA-04 (Dúvida 2 do design = A), R004-03: só STATUS, depois das duas escritas, sem a senha temporária
    @Test
    void auditsReactivationAfterWrites() {
        ReactivateEmployeeService audited = auditedService();
        Employee target = stored(inactive("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        storedLockedAccount(target.id());
        updateReturnsItsArgument();

        audited.reactivate(COORD_T, "100000002");

        assertThat(transactionRunner.events())
            .containsExactly("begin", "employee.update@tx", "account.update@tx", "audit@tx", "commit");
        AuditRecord record = recordingAudit.single();
        assertThat(record.action()).isEqualTo(AuditAction.EMPLOYEE_REACTIVATED);
        assertThat(record.actor()).isEqualTo(new AuditActor(EmployeeId.of("200000001"), AccountType.EMPLOYEE));
        assertThat(record.target()).isEqualTo(target.id());
        assertThat(record.occurredAt()).isEqualTo(NOW);
        assertThat(record.changes()).containsExactly(FieldChange.of(AuditedField.STATUS, "INACTIVE", "ACTIVE"));
        assertThat(record.changes()).extracting(FieldChange::newValue)
            .doesNotContain(TEMPORARY.value(), TEMPORARY_HASH.value());
    }

    // R004-06 CA-02: reativar registro já ativo (409) não grava; nem 403/404
    @Test
    void alreadyActiveWritesNoAudit() {
        ReactivateEmployeeService audited = auditedService();
        stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        stored(active("300000002", Role.MANAGER, ARQUITETURA));
        stored(inactive("100000003", Role.TEAM_MEMBER, ARQUITETURA));

        assertThatThrownBy(() -> audited.reactivate(MGR_T, "100000002"))
            .isExactlyInstanceOf(EmployeeAlreadyActiveException.class);
        assertThatThrownBy(() -> audited.reactivate(MGR_T, "300000002"))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertThatThrownBy(() -> audited.reactivate(COORD_T, "100000003"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);

        assertThat(recordingAudit.records()).isEmpty();
    }

    // Dúvida 8 da 003: funcionário sem conta (500) não grava auditoria
    @Test
    void missingAccountWritesNoAudit() {
        ReactivateEmployeeService audited = auditedService();
        Employee target = stored(inactive("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        when(accountRepository.findByIdForUpdate(target.id())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> audited.reactivate(admin(), "100000002"))
            .isExactlyInstanceOf(EmployeeAccountMissingException.class);

        assertThat(recordingAudit.records()).isEmpty();
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }
}
