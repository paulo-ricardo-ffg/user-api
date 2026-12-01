package com.user.userapi.application.employee.service;

import static com.user.userapi.support.TestActors.ARQUITETURA;
import static com.user.userapi.support.TestActors.CREATED;
import static com.user.userapi.support.TestActors.DOMAIN;
import static com.user.userapi.support.TestActors.TECNOLOGIA;
import static com.user.userapi.support.TestActors.active;
import static com.user.userapi.support.TestActors.admin;
import static com.user.userapi.support.TestActors.employee;
import static com.user.userapi.support.TestActors.inactive;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeConcurrentUpdateException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.EmployeeOperationForbiddenException;
import com.user.userapi.application.employee.UpdateEmployeeCommand;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.audit.AuditAction;
import com.user.userapi.domain.audit.AuditActor;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.audit.AuditedField;
import com.user.userapi.domain.audit.FieldChange;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.InvalidEmployeeDataException;
import com.user.userapi.domain.employee.Role;
import com.user.userapi.support.RecordingAuditTrail;
import com.user.userapi.support.RecordingTransactionRunner;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** T09: alteração parcial (R003-03, R003-08 a R003-10, R003-15 CA-04), sem Spring e com a política real. */
@ExtendWith(MockitoExtension.class)
class UpdateEmployeeServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final AuthenticatedUser TM_T = employee("100000001", Role.TEAM_MEMBER, TECNOLOGIA);
    private static final AuthenticatedUser COORD_T = employee("200000001", Role.COORD, TECNOLOGIA);
    private static final AuthenticatedUser MGR_T = employee("300000001", Role.MANAGER, TECNOLOGIA);

    @Mock
    private EmployeeRepository employeeRepository;

    @Mock
    private DepartmentRepository departmentRepository;

    /** Spec 004: dublê sem efeito nos testes anteriores (não altera a lista de eventos da transação). */
    @Mock
    private AuditTrail auditTrail;

    private RecordingTransactionRunner transactionRunner;

    private UpdateEmployeeService service;

    @BeforeEach
    void setUp() {
        transactionRunner = new RecordingTransactionRunner();
        service = new UpdateEmployeeService(employeeRepository, departmentRepository, transactionRunner, auditTrail,
            Clock.fixed(NOW, ZoneOffset.UTC), DOMAIN);
    }

    private Employee stored(Employee employee) {
        when(employeeRepository.findById(employee.id())).thenReturn(Optional.of(employee));
        return employee;
    }

    private void updateReturnsItsArgument() {
        when(employeeRepository.update(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static UpdateEmployeeCommand name(String name) {
        return new UpdateEmployeeCommand(name, null, null, null);
    }

    // R003-03 CA-02: inexistente, inativo, formato inválido ou não visível -> 404, antes de política e de conflito
    @Test
    void notFoundBeforePolicy() {
        UpdateEmployeeCommand command = new UpdateEmployeeCommand("Novo Nome", "tomado@" + DOMAIN, null, null);
        when(employeeRepository.findById(any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.update(admin(), "999999999", command))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);

        stored(inactive("100000009", Role.TEAM_MEMBER, TECNOLOGIA));
        assertThatThrownBy(() -> service.update(admin(), "100000009", command))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);

        stored(active("100000002", Role.TEAM_MEMBER, ARQUITETURA));
        assertThatThrownBy(() -> service.update(COORD_T, "100000002", command))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);

        assertThatThrownBy(() -> service.update(admin(), "0123", command))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);

        verify(employeeRepository, never()).existsByEmail(any());
        verify(employeeRepository, never()).update(any());
    }

    // R003-03 CA-03: alvo visível, ação proibida e e-mail já usado -> 403, sem consultar o e-mail
    @Test
    void forbiddenBeforeEmailConflict() {
        Employee managerA = stored(active("300000002", Role.MANAGER, ARQUITETURA));

        assertThatThrownBy(() -> service.update(MGR_T, managerA.id().value(),
            new UpdateEmployeeCommand(null, "tomado@" + DOMAIN, null, null)))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);

        verify(employeeRepository, never()).existsByEmail(any());
        verify(employeeRepository, never()).update(any());
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }

    // R003-03 CA-05, R003-19 CA-03: alteração permitida com e-mail de outro registro -> 409, nada gravado
    @Test
    void emailConflictAfterPolicy() {
        Employee target = stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        Email taken = Email.of("tomado@" + DOMAIN, DOMAIN);
        when(employeeRepository.existsByEmail(taken)).thenReturn(true);

        assertThatThrownBy(() -> service.update(COORD_T, target.id().value(),
            new UpdateEmployeeCommand(null, "TOMADO@" + DOMAIN, null, null)))
            .isExactlyInstanceOf(EmailAlreadyInUseException.class);

        verify(employeeRepository, never()).update(any());
        assertThat(target.email().value()).isEqualTo("p100000002@" + DOMAIN);
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }

    // R003-08 CA-01, R003-10 CA-02: só os campos que mudam são gravados; valor igual não conta
    @Test
    void appliesOnlyChangedFields() {
        Employee self = stored(active("200000001", Role.COORD, TECNOLOGIA));
        updateReturnsItsArgument();

        Employee result = service.update(COORD_T, "200000001",
            new UpdateEmployeeCommand("  Nome Novo  ", null, "Tecnologia", Role.COORD));

        ArgumentCaptor<Employee> saved = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository).update(saved.capture());
        assertThat(result).isSameAs(saved.getValue()).isSameAs(self);
        assertThat(result.name()).isEqualTo("Nome Novo");
        assertThat(result.email().value()).isEqualTo("p200000001@" + DOMAIN);
        assertThat(result.department()).isEqualTo(TECNOLOGIA);
        assertThat(result.role()).isEqualTo(Role.COORD);
        assertThat(result.updatedAt()).isEqualTo(NOW);
        assertThat(result.createdAt()).isEqualTo(CREATED);
        verify(departmentRepository, never()).existsByName(any());
        verify(employeeRepository, never()).existsByEmail(any());
        assertThat(transactionRunner.events()).containsExactly("begin", "commit");
    }

    // R003-10 CA-05 (Dúvida 4 = A): tudo igual e ator pode editar -> devolve sem gravar (data e versão intactas)
    @Test
    void noChangesKeepsVersionAndTimestamp() {
        Employee target = stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));

        Employee result = service.update(MGR_T, "100000002", new UpdateEmployeeCommand(
            "Pessoa 100000002", "P100000002@ITAU-UNIBANCO.COM.BR", "Tecnologia", Role.TEAM_MEMBER));

        assertThat(result).isSameAs(target);
        assertThat(result.updatedAt()).isEqualTo(CREATED);
        assertThat(result.version()).isZero();
        verify(employeeRepository, never()).update(any());
        verify(employeeRepository, never()).existsByEmail(any());
    }

    // Dúvida 4 = A: mesmo sem mudança, quem não pode editar o alvo recebe 403
    @Test
    void noChangesStillRequiresEditPermission() {
        stored(active("100000001", Role.TEAM_MEMBER, TECNOLOGIA));
        stored(active("300000002", Role.MANAGER, ARQUITETURA));

        assertThatThrownBy(() -> service.update(TM_T, "100000001", name("Pessoa 100000001")))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertThatThrownBy(() -> service.update(MGR_T, "300000002", name("Pessoa 300000002")))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        verify(employeeRepository, never()).update(any());
    }

    // R003-10 CA-01: COORD muda o próprio nome e o próprio departamento -> 403 e nada muda (nem data, nem versão)
    @Test
    void forbiddenFieldLeavesRecordUnchanged() {
        Employee self = stored(active("200000001", Role.COORD, TECNOLOGIA));

        assertThatThrownBy(() -> service.update(COORD_T, "200000001",
            new UpdateEmployeeCommand("Nome Novo", null, "Arquitetura", null)))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);

        assertThat(self.name()).isEqualTo("Pessoa 200000001");
        assertThat(self.department()).isEqualTo(TECNOLOGIA);
        assertThat(self.updatedAt()).isEqualTo(CREATED);
        assertThat(self.version()).isZero();
        verify(employeeRepository, never()).update(any());
        verifyNoInteractions(departmentRepository);
    }

    // Design 003 (defesa): departamento novo fora da lista -> 400 no campo, nada gravado
    @Test
    void unknownDepartmentIsRejected() {
        Employee target = stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        when(departmentRepository.existsByName("Financeiro")).thenReturn(false);

        assertThatThrownBy(() -> service.update(admin(), "100000002",
            new UpdateEmployeeCommand(null, null, "Financeiro", null)))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("department"));

        assertThat(target.department()).isEqualTo(TECNOLOGIA);
        verify(employeeRepository, never()).update(any());
    }

    // R003-08 CA-07: colisão de versão na gravação -> 409 (propagada) e transação desfeita
    @Test
    void versionConflictBecomesConcurrentUpdate() {
        stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        when(employeeRepository.update(any())).thenThrow(new EmployeeConcurrentUpdateException());

        assertThatThrownBy(() -> service.update(admin(), "100000002", name("Outro Nome")))
            .isExactlyInstanceOf(EmployeeConcurrentUpdateException.class);
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }

    // R003-08 CA-06, R003-10 CA-03: e-mail normalizado antes de comparar e de gravar
    @Test
    void normalizesEmailBeforeComparing() {
        Employee target = stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        updateReturnsItsArgument();

        // só a caixa muda: não é mudança de e-mail
        service.update(admin(), "100000002", new UpdateEmployeeCommand(null, " P100000002@Itau-Unibanco.com.br ",
            null, null));
        verify(employeeRepository, never()).existsByEmail(any());
        verify(employeeRepository, never()).update(any());

        Email expected = Email.of("ana.nova@" + DOMAIN, DOMAIN);
        when(employeeRepository.existsByEmail(expected)).thenReturn(false);
        Employee result = service.update(admin(), "100000002",
            new UpdateEmployeeCommand(null, " Ana.Nova@ITAU-UNIBANCO.COM.BR ", null, null));

        assertThat(result.email().value()).isEqualTo("ana.nova@itau-unibanco.com.br");
        assertThat(target.email()).isEqualTo(expected);
        verify(employeeRepository).existsByEmail(expected);
    }

    // R003-15 CA-04 (Dúvida 5 = A): mudar cargo e departamento não revoga sessões; o serviço nem tem essa porta
    @Test
    void neverRevokesSessions() {
        Employee coordT = stored(active("200000002", Role.COORD, TECNOLOGIA));
        when(departmentRepository.existsByName("Arquitetura")).thenReturn(true);
        updateReturnsItsArgument();

        service.update(MGR_T, "200000002", new UpdateEmployeeCommand(null, null, "Arquitetura", Role.TEAM_MEMBER));

        assertThat(coordT.role()).isEqualTo(Role.TEAM_MEMBER);
        assertThat(coordT.department()).isEqualTo(new Department("Arquitetura"));
        assertThat(Arrays.stream(UpdateEmployeeService.class.getDeclaredFields()).map(Field::getType))
            .doesNotContain(SessionRepository.class);
        assertThat(transactionRunner.events()).containsExactly("begin", "commit");
    }

    // ---- Spec 004: auditoria (R004-01 a R004-03, R004-06) ----

    private RecordingAuditTrail recordingAudit;

    /** Serviço com o dublê que anota {@code audit@tx} na transação falsa. */
    private UpdateEmployeeService auditedService() {
        recordingAudit = new RecordingAuditTrail(transactionRunner);
        return new UpdateEmployeeService(employeeRepository, departmentRepository, transactionRunner, recordingAudit,
            Clock.fixed(NOW, ZoneOffset.UTC), DOMAIN);
    }

    // R004-02 CA-02, R004-03: só nome e departamento (cargo igual não aparece), com anterior e novo, depois do update
    @Test
    void auditsChangedFieldsInsideTransactionAfterUpdate() {
        UpdateEmployeeService audited = auditedService();
        stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        when(departmentRepository.existsByName("Arquitetura")).thenReturn(true);
        when(employeeRepository.update(any())).thenAnswer(invocation -> {
            transactionRunner.record("employee.update");
            return invocation.getArgument(0);
        });

        audited.update(MGR_T, "100000002",
            new UpdateEmployeeCommand("Nome Novo", null, "Arquitetura", Role.TEAM_MEMBER));

        assertThat(transactionRunner.events()).containsExactly("begin", "employee.update@tx", "audit@tx", "commit");
        AuditRecord record = recordingAudit.single();
        assertThat(record.action()).isEqualTo(AuditAction.EMPLOYEE_UPDATED);
        assertThat(record.actor()).isEqualTo(new AuditActor(EmployeeId.of("300000001"), AccountType.EMPLOYEE));
        assertThat(record.target()).isEqualTo(EmployeeId.of("100000002"));
        assertThat(record.occurredAt()).isEqualTo(NOW);
        assertThat(record.changes()).containsExactly(
            FieldChange.of(AuditedField.NAME, "Pessoa 100000002", "Nome Novo"),
            FieldChange.of(AuditedField.DEPARTMENT, "Tecnologia", "Arquitetura"));
    }

    // R004-06 CA-03 (Dúvida 5 = A): PATCH permitido sem mudança efetiva não grava auditoria
    @Test
    void noChangesWritesNoAudit() {
        UpdateEmployeeService audited = auditedService();
        stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));

        audited.update(MGR_T, "100000002", new UpdateEmployeeCommand(
            "Pessoa 100000002", "P100000002@ITAU-UNIBANCO.COM.BR", "Tecnologia", Role.TEAM_MEMBER));

        assertThat(recordingAudit.records()).isEmpty();
        assertThat(transactionRunner.events()).containsExactly("begin", "commit");
    }

    // R004-06 CA-01: 404, 403 e 409 de e-mail não geram registro
    @Test
    void deniedOrConflictWritesNoAudit() {
        UpdateEmployeeService audited = auditedService();
        stored(active("100000003", Role.TEAM_MEMBER, ARQUITETURA));
        stored(active("300000002", Role.MANAGER, ARQUITETURA));
        stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        when(employeeRepository.existsByEmail(Email.of("tomado@" + DOMAIN, DOMAIN))).thenReturn(true);

        assertThatThrownBy(() -> audited.update(COORD_T, "100000003", name("Outro Nome")))
            .isExactlyInstanceOf(EmployeeNotFoundException.class);
        assertThatThrownBy(() -> audited.update(MGR_T, "300000002", name("Outro Nome")))
            .isExactlyInstanceOf(EmployeeOperationForbiddenException.class);
        assertThatThrownBy(() -> audited.update(MGR_T, "100000002",
            new UpdateEmployeeCommand(null, "tomado@" + DOMAIN, null, null)))
            .isExactlyInstanceOf(EmailAlreadyInUseException.class);

        assertThat(recordingAudit.records()).isEmpty();
        verify(employeeRepository, never()).update(any());
    }

    // R004-03 CA-03: colisão de versão (ou de e-mail) na gravação desfaz tudo antes da auditoria
    @Test
    void versionConflictWritesNoAudit() {
        UpdateEmployeeService audited = auditedService();
        stored(active("100000002", Role.TEAM_MEMBER, TECNOLOGIA));
        when(employeeRepository.update(any()))
            .thenThrow(new EmployeeConcurrentUpdateException())
            .thenThrow(new EmailAlreadyInUseException());

        assertThatThrownBy(() -> audited.update(admin(), "100000002", name("Outro Nome")))
            .isExactlyInstanceOf(EmployeeConcurrentUpdateException.class);
        assertThatThrownBy(() -> audited.update(admin(), "100000002", name("Mais Um Nome")))
            .isExactlyInstanceOf(EmailAlreadyInUseException.class);

        assertThat(recordingAudit.records()).isEmpty();
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback", "begin", "rollback");
    }
}
