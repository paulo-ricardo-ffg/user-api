package com.user.userapi.application.employee.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.application.employee.EmployeeConcurrentUpdateException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.EmployeeOperationForbiddenException;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.RevocationReason;
import com.user.userapi.domain.audit.AuditAction;
import com.user.userapi.domain.audit.AuditActor;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.audit.AuditedField;
import com.user.userapi.domain.audit.FieldChange;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import com.user.userapi.support.RecordingAuditTrail;
import com.user.userapi.support.RecordingTransactionRunner;
import com.user.userapi.support.TestActors;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DeactivateEmployeeServiceTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant CREATED = Instant.parse("2026-11-01T09:00:00Z");
    private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");
    private static final EmployeeId ID = EmployeeId.of("123456789");
    private static final AuthenticatedUser ADMIN = TestActors.admin();

    @Mock
    private EmployeeRepository employeeRepository;

    @Mock
    private SessionRepository sessionRepository;

    /** Spec 004: dublê sem efeito nos testes anteriores (não altera a lista de eventos da transação). */
    @Mock
    private AuditTrail auditTrail;

    private RecordingTransactionRunner transactionRunner;

    private DeactivateEmployeeService service;

    @BeforeEach
    void setUp() {
        transactionRunner = new RecordingTransactionRunner();
        service = new DeactivateEmployeeService(employeeRepository, sessionRepository, transactionRunner, auditTrail,
            Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Employee persisted(EmployeeStatus status) {
        return Employee.restore(ID, "Ana Souza", Email.of("ana@itau-unibanco.com.br", DOMAIN),
            new Department("Tecnologia"), Role.TEAM_MEMBER, status, CREATED, CREATED, 0L);
    }

    // R001-11 CA-01: funcionário ativo vira INACTIVE e é salvo com update (nunca apagado, CA-04)
    @Test
    void deactivatesActiveEmployee() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(persisted(EmployeeStatus.ACTIVE)));
        when(employeeRepository.update(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.deactivate(ADMIN, "123456789");

        ArgumentCaptor<Employee> updated = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository).update(updated.capture());
        assertThat(updated.getValue().id()).isEqualTo(ID);
        assertThat(updated.getValue().status()).isEqualTo(EmployeeStatus.INACTIVE);
        assertThat(updated.getValue().updatedAt()).isEqualTo(NOW);
        assertThat(updated.getValue().createdAt()).isEqualTo(CREATED);
        verify(employeeRepository, never()).saveNew(any());
    }

    // R001-11 CA-02: id inexistente -> não encontrado, nada é atualizado
    @Test
    void notFoundWhenMissing() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deactivate(ADMIN, "123456789"))
            .isInstanceOf(EmployeeNotFoundException.class);

        verify(employeeRepository, never()).update(any());
    }

    // R001-11 CA-02: já inativo -> mesma resposta de inexistente, nada é atualizado
    @Test
    void notFoundWhenAlreadyInactive() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(persisted(EmployeeStatus.INACTIVE)));

        assertThatThrownBy(() -> service.deactivate(ADMIN, "123456789"))
            .isInstanceOf(EmployeeNotFoundException.class);

        verify(employeeRepository, never()).update(any());
    }

    // R001-11 CA-03: id que não tem 9 dígitos -> não encontrado, o repositório nunca é consultado
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"12345678", "1234567890", "012345678", "abcdefghi", "12345678a"})
    void notFoundWhenIdFormatInvalid(String rawId) {
        assertThatThrownBy(() -> service.deactivate(ADMIN, rawId))
            .isInstanceOf(EmployeeNotFoundException.class);

        verifyNoInteractions(employeeRepository, sessionRepository);
    }

    // R001-11 CA-05: colisão de version informada pelo repositório é propagada (-> 409)
    @Test
    void propagatesConcurrentUpdate() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(persisted(EmployeeStatus.ACTIVE)));
        when(employeeRepository.update(any())).thenThrow(new EmployeeConcurrentUpdateException());

        assertThatThrownBy(() -> service.deactivate(ADMIN, "123456789"))
            .isInstanceOf(EmployeeConcurrentUpdateException.class);

        // A revogação não acontece, e a transação é desfeita.
        verify(sessionRepository, never()).revokeAllActiveByAccount(any(), any(), any());
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }

    // R002-17 CA-01: exclusão e revogação de todas as sessões da conta na mesma transação, nessa ordem
    @Test
    void revokesAllSessionsInSameTransaction() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(persisted(EmployeeStatus.ACTIVE)));
        when(employeeRepository.update(any())).thenAnswer(invocation -> {
            transactionRunner.record("employee.update");
            return invocation.getArgument(0);
        });
        doAnswer(invocation -> {
            transactionRunner.record("sessions.revokeAll");
            return 2;
        }).when(sessionRepository).revokeAllActiveByAccount(ID, RevocationReason.EMPLOYEE_DEACTIVATED, NOW);

        service.deactivate(ADMIN, "123456789");

        verify(sessionRepository).revokeAllActiveByAccount(ID, RevocationReason.EMPLOYEE_DEACTIVATED, NOW);
        assertThat(transactionRunner.events())
            .containsExactly("begin", "employee.update@tx", "sessions.revokeAll@tx", "commit");
    }

    // Registro sem conta (sandbox): a revogação afeta 0 sessões e a exclusão continua valendo
    @Test
    void employeeWithoutAccountIsDeactivatedNormally() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(persisted(EmployeeStatus.ACTIVE)));
        when(employeeRepository.update(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(sessionRepository.revokeAllActiveByAccount(ID, RevocationReason.EMPLOYEE_DEACTIVATED, NOW))
            .thenReturn(0);

        service.deactivate(ADMIN, "123456789");

        verify(employeeRepository).update(any());
        assertThat(transactionRunner.events()).containsExactly("begin", "commit");
    }

    // Não encontrado: nenhuma sessão é revogada
    @Test
    void notFoundRevokesNothing() {
        when(employeeRepository.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deactivate(ADMIN, "123456789")).isInstanceOf(EmployeeNotFoundException.class);

        verifyNoInteractions(sessionRepository);
    }

    // ---- Spec 003: autorização (R003-11) ----

    private void storedTarget(Employee target) {
        when(employeeRepository.findById(target.id())).thenReturn(Optional.of(target));
    }

    // R003-11 CA-02: ninguém se exclui (403), nada muda
    @Test
    void selfDeletionIsForbidden() {
        for (Role role : Role.values()) {
            String id = "40000000" + (role.ordinal() + 1);
            Employee self = TestActors.active(id, role, TestActors.TECNOLOGIA);
            storedTarget(self);

            assertThatThrownBy(() -> service.deactivate(TestActors.employee(id, role, TestActors.TECNOLOGIA), id))
                .as(role.name())
                .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
            assertThat(self.status()).isEqualTo(EmployeeStatus.ACTIVE);
        }
        verify(employeeRepository, never()).update(any());
        verifyNoInteractions(sessionRepository);
    }

    // R003-11 CA-04: COORD sobre TEAM_MEMBER de outro departamento ou sobre outro COORD -> 404
    @Test
    void invisibleTargetIsNotFound() {
        AuthenticatedUser coordT = TestActors.employee("200000001", Role.COORD, TestActors.TECNOLOGIA);
        storedTarget(TestActors.active("100000002", Role.TEAM_MEMBER, TestActors.ARQUITETURA));
        storedTarget(TestActors.active("200000002", Role.COORD, TestActors.TECNOLOGIA));
        storedTarget(TestActors.active("200000003", Role.COORD, TestActors.ARQUITETURA));

        for (String id : new String[] {"100000002", "200000002", "200000003"}) {
            assertThatThrownBy(() -> service.deactivate(coordT, id))
                .as(id)
                .isExactlyInstanceOf(EmployeeNotFoundException.class);
        }
        verify(employeeRepository, never()).update(any());
        verifyNoInteractions(sessionRepository);
    }

    // R003-11 CA-03: MANAGER vê outro MANAGER, mas não o gerencia -> 403
    @Test
    void visibleUnmanageableTargetIsForbidden() {
        storedTarget(TestActors.active("300000002", Role.MANAGER, TestActors.ARQUITETURA));

        assertThatThrownBy(() -> service.deactivate(
            TestActors.employee("300000001", Role.MANAGER, TestActors.TECNOLOGIA), "300000002"))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        verify(employeeRepository, never()).update(any());
        verifyNoInteractions(sessionRepository);
    }

    // R003-03 CA-06: a política roda entre o carregamento e qualquer escrita; negação desfaz a transação
    @Test
    void policyRunsBeforeAnyWrite() {
        Employee target = TestActors.active("100000002", Role.TEAM_MEMBER, TestActors.TECNOLOGIA);
        storedTarget(target);

        assertThatThrownBy(() -> service.deactivate(
            TestActors.employee("100000003", Role.TEAM_MEMBER, TestActors.TECNOLOGIA), "100000002"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        Employee managerSelf = TestActors.active("300000001", Role.MANAGER, TestActors.TECNOLOGIA);
        storedTarget(managerSelf);
        assertThatThrownBy(() -> service.deactivate(
            TestActors.employee("300000001", Role.MANAGER, TestActors.TECNOLOGIA), "300000001"))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);

        assertThat(target.status()).isEqualTo(EmployeeStatus.ACTIVE);
        assertThat(target.updatedAt()).isEqualTo(TestActors.CREATED);
        assertThat(managerSelf.status()).isEqualTo(EmployeeStatus.ACTIVE);
        verify(employeeRepository, never()).update(any());
        verifyNoInteractions(sessionRepository);
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback", "begin", "rollback");
    }

    // ---- Spec 004: auditoria (R004-01 a R004-03, R004-06) ----

    private RecordingAuditTrail recordingAudit;

    /** Serviço com o dublê que anota {@code audit@tx} na transação falsa. */
    private DeactivateEmployeeService auditedService() {
        recordingAudit = new RecordingAuditTrail(transactionRunner);
        return new DeactivateEmployeeService(employeeRepository, sessionRepository, transactionRunner,
            recordingAudit, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // R004-02 CA-04, R004-03: STATUS ACTIVE -> INACTIVE, depois da exclusão e da revogação, na mesma transação
    @Test
    void auditsDeletionAfterWrites() {
        DeactivateEmployeeService audited = auditedService();
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(persisted(EmployeeStatus.ACTIVE)));
        when(employeeRepository.update(any())).thenAnswer(invocation -> {
            transactionRunner.record("employee.update");
            return invocation.getArgument(0);
        });
        doAnswer(invocation -> {
            transactionRunner.record("sessions.revokeAll");
            return 1;
        }).when(sessionRepository).revokeAllActiveByAccount(ID, RevocationReason.EMPLOYEE_DEACTIVATED, NOW);
        AuthenticatedUser manager = TestActors.employee("300000001", Role.MANAGER, TestActors.TECNOLOGIA);

        audited.deactivate(manager, "123456789");

        assertThat(transactionRunner.events())
            .containsExactly("begin", "employee.update@tx", "sessions.revokeAll@tx", "audit@tx", "commit");
        AuditRecord record = recordingAudit.single();
        assertThat(record.action()).isEqualTo(AuditAction.EMPLOYEE_DELETED);
        assertThat(record.actor()).isEqualTo(new AuditActor(EmployeeId.of("300000001"), AccountType.EMPLOYEE));
        assertThat(record.target()).isEqualTo(ID);
        assertThat(record.occurredAt()).isEqualTo(NOW);
        assertThat(record.changes()).containsExactly(FieldChange.of(AuditedField.STATUS, "ACTIVE", "INACTIVE"));
    }

    // R004-06 CA-01, R004-03 CA-03: 404, 403 e colisão de versão não geram registro
    @Test
    void deniedWritesNoAudit() {
        DeactivateEmployeeService audited = auditedService();
        AuthenticatedUser teamMember = TestActors.employee("100000001", Role.TEAM_MEMBER, TestActors.TECNOLOGIA);
        AuthenticatedUser manager = TestActors.employee("300000001", Role.MANAGER, TestActors.TECNOLOGIA);
        storedTarget(TestActors.active("100000002", Role.TEAM_MEMBER, TestActors.ARQUITETURA));
        storedTarget(TestActors.active("300000002", Role.MANAGER, TestActors.ARQUITETURA));
        when(employeeRepository.findById(ID)).thenReturn(Optional.of(persisted(EmployeeStatus.ACTIVE)));
        when(employeeRepository.update(any())).thenThrow(new EmployeeConcurrentUpdateException());

        assertThatThrownBy(() -> audited.deactivate(teamMember, "100000002"))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> audited.deactivate(manager, "300000002"))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertThatThrownBy(() -> audited.deactivate(ADMIN, "123456789"))
            .isExactlyInstanceOf(EmployeeConcurrentUpdateException.class);

        assertThat(recordingAudit.records()).isEmpty();
        assertThat(transactionRunner.events()).doesNotContain("audit@tx", "audit@no-tx");
    }
}