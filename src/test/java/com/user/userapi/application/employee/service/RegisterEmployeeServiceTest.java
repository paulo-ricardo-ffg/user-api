package com.user.userapi.application.employee.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.AccountIdAlreadyExistsException;
import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.TemporaryPassword;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.account.port.out.TemporaryPasswordGenerator;
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeIdAlreadyExistsException;
import com.user.userapi.application.employee.EmployeeIdGenerationException;
import com.user.userapi.application.employee.EmployeeOperationForbiddenException;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.application.employee.RegisterEmployeeCommand;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.audit.AuditAction;
import com.user.userapi.domain.audit.AuditActor;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.audit.AuditedField;
import com.user.userapi.domain.audit.FieldChange;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.InvalidEmployeeDataException;
import com.user.userapi.domain.employee.Role;
import com.user.userapi.support.RecordingAuditTrail;
import com.user.userapi.support.RecordingTransactionRunner;
import com.user.userapi.support.TestActors;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class RegisterEmployeeServiceTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");
    private static final EmployeeId ID_1 = EmployeeId.of("123456789");
    private static final EmployeeId ID_2 = EmployeeId.of("987654321");
    private static final AuthenticatedUser ADMIN = TestActors.admin();
    private static final TemporaryPassword TEMPORARY = new TemporaryPassword("TemporariaFicticia20");
    private static final PasswordHash TEMPORARY_HASH =
        new PasswordHash("$2a$10$hashficticiodasenhatemporariaparaostestesunitarios00");

    @Mock
    private EmployeeRepository employeeRepository;

    @Mock
    private DepartmentRepository departmentRepository;

    @Mock
    private EmployeeIdGenerator idGenerator;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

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

    private RegisterEmployeeService service;

    @BeforeEach
    void setUp() {
        transactionRunner = new RecordingTransactionRunner();
        service = new RegisterEmployeeService(employeeRepository, accountRepository, departmentRepository, idGenerator,
            temporaryPasswordGenerator, passwordHasher, transactionRunner, auditTrail, clock, DOMAIN);
        // A senha temporária é sorteada e convertida em hash só quando o cadastro chega a gravar.
        lenient().when(temporaryPasswordGenerator.generate()).thenReturn(TEMPORARY);
        lenient().when(passwordHasher.hash(TEMPORARY.value())).thenReturn(TEMPORARY_HASH);
    }

    private static RegisterEmployeeCommand validCommand() {
        return new RegisterEmployeeCommand("  Ana Souza  ", " Ana.Souza@ITAU-UNIBANCO.COM.BR ", "Tecnologia", Role.TEAM_MEMBER);
    }

    private void departmentAndEmailAreFree() {
        when(departmentRepository.existsByName("Tecnologia")).thenReturn(true);
        when(employeeRepository.existsByEmail(any())).thenReturn(false);
    }

    private void saveNewReturnsItsArgument() {
        when(employeeRepository.saveNew(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    // R001-01 CA-01, R001-03 CA-03, R001-04 CA-02, R001-06 CA-01, R001-07 CA-01, R001-08 CA-01
    @Test
    void registersActiveEmployeeWithClockTime() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        when(employeeRepository.existsById(ID_1)).thenReturn(false);
        saveNewReturnsItsArgument();

        Employee result = service.register(ADMIN, validCommand()).employee();

        ArgumentCaptor<Employee> saved = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository).saveNew(saved.capture());
        assertThat(result).isSameAs(saved.getValue());
        assertThat(result.id()).isEqualTo(ID_1);
        assertThat(result.name()).isEqualTo("Ana Souza");
        assertThat(result.email().value()).isEqualTo("ana.souza@itau-unibanco.com.br");
        assertThat(result.department().name()).isEqualTo("Tecnologia");
        assertThat(result.role()).isEqualTo(Role.TEAM_MEMBER);
        assertThat(result.status()).isEqualTo(EmployeeStatus.ACTIVE);
        assertThat(result.createdAt()).isEqualTo(NOW);
        assertThat(result.updatedAt()).isEqualTo(NOW);
        assertThat(result.version()).isNull();
    }

    // Design, fluxo de cadastro: departamento e e-mail são validados antes de gerar qualquer id
    @Test
    void validatesDepartmentAndEmailBeforeGeneratingId() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        when(employeeRepository.existsById(ID_1)).thenReturn(false);
        saveNewReturnsItsArgument();

        service.register(ADMIN, validCommand());

        InOrder order = inOrder(departmentRepository, employeeRepository, idGenerator);
        order.verify(departmentRepository).existsByName("Tecnologia");
        order.verify(employeeRepository).existsByEmail(Email.of("ana.souza@itau-unibanco.com.br", DOMAIN));
        order.verify(idGenerator).next();
        order.verify(employeeRepository).existsById(ID_1);
        order.verify(employeeRepository).saveNew(any());
    }

    // R001-02 CA-02: id gerado já existe -> outro é gerado
    @Test
    void retriesWhenGeneratedIdExists() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1, ID_2);
        when(employeeRepository.existsById(ID_1)).thenReturn(true);
        when(employeeRepository.existsById(ID_2)).thenReturn(false);
        saveNewReturnsItsArgument();

        Employee result = service.register(ADMIN, validCommand()).employee();

        assertThat(result.id()).isEqualTo(ID_2);
        verify(idGenerator, times(2)).next();
        verify(employeeRepository, times(1)).saveNew(any());
    }

    // R001-02 CA-02: corrida detectada pela chave primária ao salvar -> outro id é gerado
    @Test
    void retriesWhenSaveReportsIdConflict() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1, ID_2);
        when(employeeRepository.existsById(any())).thenReturn(false);
        when(employeeRepository.saveNew(any()))
            .thenThrow(new EmployeeIdAlreadyExistsException())
            .thenAnswer(invocation -> invocation.getArgument(0));

        Employee result = service.register(ADMIN, validCommand()).employee();

        assertThat(result.id()).isEqualTo(ID_2);
        verify(idGenerator, times(2)).next();
        verify(employeeRepository, times(2)).saveNew(any());
    }

    // R001-02 CA-03: as 10 tentativas colidem -> falha genérica e nada é salvo
    @Test
    void failsAfterTenCollisionsWithoutSaving() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        when(employeeRepository.existsById(ID_1)).thenReturn(true);

        assertThatThrownBy(() -> service.register(ADMIN, validCommand()))
            .isInstanceOf(EmployeeIdGenerationException.class);

        verify(idGenerator, times(10)).next();
        verify(employeeRepository, never()).saveNew(any());
    }

    // R001-02 CA-03 + decisão do design: colisões na pré-checagem e na PK contam para o limite de 10
    @Test
    void failsAfterTenMixedCollisions() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        when(employeeRepository.existsById(ID_1)).thenReturn(true, false, true, false, true, false, true, false, true, false);
        when(employeeRepository.saveNew(any())).thenThrow(new EmployeeIdAlreadyExistsException());

        assertThatThrownBy(() -> service.register(ADMIN, validCommand()))
            .isInstanceOf(EmployeeIdGenerationException.class);

        verify(idGenerator, times(10)).next();
        verify(employeeRepository, times(5)).saveNew(any());
    }

    // R001-05 CA-01, CA-02: e-mail já usado (a porta verifica funcionários ativos e inativos),
    // comparado após a normalização (entrada em maiúsculas)
    @Test
    void rejectsEmailAlreadyUsedByActiveOrInactive() {
        when(departmentRepository.existsByName("Tecnologia")).thenReturn(true);
        when(employeeRepository.existsByEmail(Email.of("ana@itau-unibanco.com.br", DOMAIN))).thenReturn(true);
        RegisterEmployeeCommand command =
            new RegisterEmployeeCommand("Ana Souza", "ANA@itau-unibanco.com.br", "Tecnologia", Role.TEAM_MEMBER);

        assertThatThrownBy(() -> service.register(ADMIN, command))
            .isInstanceOf(EmailAlreadyInUseException.class);

        verifyNoInteractions(idGenerator);
        verify(employeeRepository, never()).saveNew(any());
    }

    // R001-06 CA-02: departamento fora da lista -> 400 no campo "department", nada é salvo
    @Test
    void rejectsUnknownDepartment() {
        when(departmentRepository.existsByName("tecnologia")).thenReturn(false);
        RegisterEmployeeCommand command =
            new RegisterEmployeeCommand("Ana Souza", "ana@itau-unibanco.com.br", "tecnologia", Role.TEAM_MEMBER);

        assertThatThrownBy(() -> service.register(ADMIN, command))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("department"));

        verify(employeeRepository, never()).existsByEmail(any());
        verifyNoInteractions(idGenerator);
        verify(employeeRepository, never()).saveNew(any());
    }

    // R001-04 CA-03: e-mail fora do domínio exato é rejeitado antes de tocar em qualquer porta
    @Test
    void rejectsEmailFromSubdomainWithoutTouchingPorts() {
        RegisterEmployeeCommand command =
            new RegisterEmployeeCommand("Ana Souza", "ana@rh.itau-unibanco.com.br", "Tecnologia", Role.TEAM_MEMBER);

        assertThatThrownBy(() -> service.register(ADMIN, command))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("email"));

        verifyNoInteractions(departmentRepository, employeeRepository, idGenerator);
    }

    // R001-04 CA-04: o domínio configurado é respeitado pelo serviço
    @Test
    void acceptsEmailFromConfiguredDomain() {
        RegisterEmployeeService otherDomainService =
            new RegisterEmployeeService(employeeRepository, accountRepository, departmentRepository, idGenerator,
                temporaryPasswordGenerator, passwordHasher, transactionRunner, auditTrail, clock, "example.com");
        when(departmentRepository.existsByName("Tecnologia")).thenReturn(true);
        when(employeeRepository.existsByEmail(any())).thenReturn(false);
        when(idGenerator.next()).thenReturn(ID_1);
        when(employeeRepository.existsById(ID_1)).thenReturn(false);
        saveNewReturnsItsArgument();
        RegisterEmployeeCommand command =
            new RegisterEmployeeCommand("Ana Souza", "ana@example.com", "Tecnologia", Role.MANAGER);

        Employee result = otherDomainService.register(ADMIN, command).employee();

        assertThat(result.email().value()).isEqualTo("ana@example.com");
        assertThat(result.role()).isEqualTo(Role.MANAGER);
    }

    // R001-03 CA-02: nome inválido é rejeitado pelo agregado e nada é salvo
    @Test
    void rejectsInvalidNameWithoutSaving() {
        when(departmentRepository.existsByName("Tecnologia")).thenReturn(true);
        when(employeeRepository.existsByEmail(any())).thenReturn(false);
        // o nome é validado dentro de Employee.register, que acontece depois de gerar um id
        lenient().when(idGenerator.next()).thenReturn(ID_1);
        lenient().when(employeeRepository.existsById(ID_1)).thenReturn(false);
        RegisterEmployeeCommand command =
            new RegisterEmployeeCommand(" A ", "ana@itau-unibanco.com.br", "Tecnologia", Role.TEAM_MEMBER);

        assertThatThrownBy(() -> service.register(ADMIN, command))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("name"));

        verify(employeeRepository, never()).saveNew(any());
    }

    /** Registra as gravações na lista de eventos da transação falsa. */
    private void recordWrites() {
        recordEmployeeSave();
        doAnswer(invocation -> {
            transactionRunner.record("account.insert");
            return null;
        }).when(accountRepository).insert(any());
    }

    private void recordEmployeeSave() {
        when(employeeRepository.saveNew(any())).thenAnswer(invocation -> {
            transactionRunner.record("employee.saveNew");
            return invocation.getArgument(0);
        });
    }

    // R002-02 CA-02, R003-07 CA-05: funcionário e conta EMPLOYEE (hash da senha temporária, troca obrigatória) na mesma
    // transação
    @Test
    void savesEmployeeAndAccountInSameTransaction() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        recordWrites();

        Employee result = service.register(ADMIN, validCommand()).employee();

        assertThat(result.id()).isEqualTo(ID_1);
        ArgumentCaptor<Account> account = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).insert(account.capture());
        assertThat(account.getValue().id()).isEqualTo(ID_1);
        assertThat(account.getValue().type()).isEqualTo(AccountType.EMPLOYEE);
        assertThat(account.getValue().passwordHash()).contains(TEMPORARY_HASH);
        assertThat(account.getValue().passwordChangeRequired()).isTrue();
        assertThat(account.getValue().createdAt()).isEqualTo(NOW);
        assertThat(transactionRunner.events())
            .containsExactly("begin", "employee.saveNew@tx", "account.insert@tx", "commit");
    }

    // Falha na conta desfaz o funcionário: a exceção atravessa a transação (rollback) e é propagada
    @Test
    void accountInsertFailureRollsBackEmployee() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        recordEmployeeSave();
        IllegalStateException failure = new IllegalStateException("falha simulada");
        doThrow(failure).when(accountRepository).insert(any());

        assertThatThrownBy(() -> service.register(ADMIN, validCommand())).isSameAs(failure);

        assertThat(transactionRunner.events()).containsExactly("begin", "employee.saveNew@tx", "rollback");
        verify(idGenerator, times(1)).next();
    }

    // R002-03 CA-01: funcional que já pertence a qualquer conta (inclusive ADMIN, sem funcionário) é pulada
    @Test
    void retriesWhenGeneratedIdBelongsToAnyAccount() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1, ID_2);
        when(employeeRepository.existsById(ID_1)).thenReturn(false);
        when(accountRepository.existsById(ID_1)).thenReturn(true);
        when(employeeRepository.existsById(ID_2)).thenReturn(false);
        when(accountRepository.existsById(ID_2)).thenReturn(false);
        saveNewReturnsItsArgument();

        Employee result = service.register(ADMIN, validCommand()).employee();

        assertThat(result.id()).isEqualTo(ID_2);
        verify(idGenerator, times(2)).next();
        verify(employeeRepository, times(1)).saveNew(any());
        verify(accountRepository, times(1)).insert(any());
        assertThat(transactionRunner.events()).containsExactly("begin", "commit");
    }

    // R002-03 CA-03: colisão na PK de contas desfaz a transação inteira e conta como tentativa; a seguinte grava
    @Test
    void retriesWhenAccountPrimaryKeyCollides() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1, ID_2);
        recordEmployeeSave();
        doThrow(new AccountIdAlreadyExistsException()).doAnswer(invocation -> {
            transactionRunner.record("account.insert");
            return null;
        }).when(accountRepository).insert(any());

        Employee result = service.register(ADMIN, validCommand()).employee();

        assertThat(result.id()).isEqualTo(ID_2);
        verify(idGenerator, times(2)).next();
        verify(employeeRepository, times(2)).saveNew(any());
        assertThat(transactionRunner.events()).containsExactly(
            "begin", "employee.saveNew@tx", "rollback",
            "begin", "employee.saveNew@tx", "account.insert@tx", "commit");
    }

    // R002-03 CA-03: colisões na PK de contas também contam para o limite de 10
    @Test
    void failsAfterTenAccountPrimaryKeyCollisions() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        saveNewReturnsItsArgument();
        doThrow(new AccountIdAlreadyExistsException()).when(accountRepository).insert(any());

        assertThatThrownBy(() -> service.register(ADMIN, validCommand()))
            .isInstanceOf(EmployeeIdGenerationException.class);

        verify(idGenerator, times(10)).next();
        verify(accountRepository, times(10)).insert(any());
    }

    // E-mail repetido detectado na gravação (corrida) não é tentativa: desfaz e propaga (-> 409)
    @Test
    void emailConflictOnSaveIsNotRetried() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        when(employeeRepository.saveNew(any())).thenThrow(new EmailAlreadyInUseException());

        assertThatThrownBy(() -> service.register(ADMIN, validCommand())).isInstanceOf(EmailAlreadyInUseException.class);

        verify(idGenerator, times(1)).next();
        verify(accountRepository, never()).insert(any());
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }

    // ---- Spec 003: autorização (R003-06) e senha temporária (R003-07) ----

    private static RegisterEmployeeCommand command(String department, Role role) {
        return new RegisterEmployeeCommand("Ana Souza", "ana.souza@itau-unibanco.com.br", department, role);
    }

    // R003-03 CA-04, R003-06 CA-01, CA-03: criação proibida -> 403 antes de consultar o e-mail; nada é gerado nem gravado
    @Test
    void forbiddenCreationThrowsBeforeEmailCheck() {
        when(departmentRepository.existsByName(any())).thenReturn(true);
        AuthenticatedUser teamMember = TestActors.employee("100000001", Role.TEAM_MEMBER, TestActors.TECNOLOGIA);
        AuthenticatedUser coord = TestActors.employee("200000001", Role.COORD, TestActors.TECNOLOGIA);
        AuthenticatedUser manager = TestActors.employee("300000001", Role.MANAGER, TestActors.TECNOLOGIA);

        assertThatThrownBy(() -> service.register(teamMember, command("Tecnologia", Role.TEAM_MEMBER)))
            .isInstanceOf(EmployeeOperationForbiddenException.class);
        assertThatThrownBy(() -> service.register(coord, command("Tecnologia", Role.COORD)))
            .isInstanceOf(EmployeeOperationForbiddenException.class);
        assertThatThrownBy(() -> service.register(manager, command("Arquitetura", Role.MANAGER)))
            .isInstanceOf(EmployeeOperationForbiddenException.class);

        verify(employeeRepository, never()).existsByEmail(any());
        verifyNoInteractions(idGenerator, temporaryPasswordGenerator, passwordHasher, accountRepository);
        verify(employeeRepository, never()).saveNew(any());
        assertThat(transactionRunner.events()).isEmpty();
    }

    // R003-06 CA-02, CA-03: COORD cria só TEAM_MEMBER no próprio departamento
    @Test
    void coordCreatesTeamMemberOnlyInOwnDepartment() {
        when(departmentRepository.existsByName(any())).thenReturn(true);
        when(employeeRepository.existsByEmail(any())).thenReturn(false);
        when(idGenerator.next()).thenReturn(ID_1);
        saveNewReturnsItsArgument();
        AuthenticatedUser coord = TestActors.employee("200000001", Role.COORD, TestActors.TECNOLOGIA);

        Employee created = service.register(coord, command("Tecnologia", Role.TEAM_MEMBER)).employee();
        assertThat(created.role()).isEqualTo(Role.TEAM_MEMBER);
        assertThat(created.department()).isEqualTo(TestActors.TECNOLOGIA);

        assertThatThrownBy(() -> service.register(coord, command("Arquitetura", Role.TEAM_MEMBER)))
            .isInstanceOf(EmployeeOperationForbiddenException.class);
        assertThatThrownBy(() -> service.register(coord, command("Tecnologia", Role.MANAGER)))
            .isInstanceOf(EmployeeOperationForbiddenException.class);
        verify(employeeRepository, times(1)).saveNew(any());
    }

    // R003-07 CA-05: a conta nasce com o hash da senha temporária, troca obrigatória e sem tentativas
    @Test
    void savesAccountWithTemporaryPasswordHashAndRequiredChange() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        recordWrites();

        service.register(ADMIN, validCommand());

        ArgumentCaptor<Account> account = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).insert(account.capture());
        assertThat(account.getValue().id()).isEqualTo(ID_1);
        assertThat(account.getValue().type()).isEqualTo(AccountType.EMPLOYEE);
        assertThat(account.getValue().passwordHash()).contains(TEMPORARY_HASH);
        assertThat(account.getValue().passwordChangeRequired()).isTrue();
        assertThat(account.getValue().failedAttempts()).isZero();
        assertThat(account.getValue().lockedUntil()).isEmpty();
        verify(passwordHasher).hash(TEMPORARY.value());
        assertThat(transactionRunner.events())
            .containsExactly("begin", "employee.saveNew@tx", "account.insert@tx", "commit");
    }

    // R003-07 CA-01: o resultado traz o registro gravado e a senha temporária gerada (em texto, só aqui)
    @Test
    void returnsGeneratedTemporaryPassword() {
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        saveNewReturnsItsArgument();

        EmployeeWithTemporaryPassword result = service.register(ADMIN, validCommand());

        assertThat(result.temporaryPassword()).isSameAs(TEMPORARY);
        assertThat(result.employee().id()).isEqualTo(ID_1);
        assertThat(result.toString()).doesNotContain(TEMPORARY.value());
    }

    // Design 003: senha gerada e com hash uma única vez, depois da política e do e-mail, mesmo com novas tentativas
    @Test
    void generatesAndHashesOnlyAfterAuthorizationAndEmailCheck() {
        when(departmentRepository.existsByName("Tecnologia")).thenReturn(true);
        when(employeeRepository.existsByEmail(any())).thenReturn(true);

        assertThatThrownBy(() -> service.register(ADMIN, validCommand()))
            .isInstanceOf(EmailAlreadyInUseException.class);
        verifyNoInteractions(temporaryPasswordGenerator, passwordHasher);
        clearInvocations(employeeRepository);

        when(employeeRepository.existsByEmail(any())).thenReturn(false);
        when(idGenerator.next()).thenReturn(ID_1, ID_2);
        when(employeeRepository.existsById(ID_1)).thenReturn(true);
        saveNewReturnsItsArgument();

        service.register(ADMIN, validCommand());

        verify(temporaryPasswordGenerator, times(1)).generate();
        verify(passwordHasher, times(1)).hash(TEMPORARY.value());
        verify(idGenerator, times(2)).next();
        InOrder order = inOrder(employeeRepository, temporaryPasswordGenerator, passwordHasher, idGenerator);
        order.verify(employeeRepository).existsByEmail(any());
        order.verify(temporaryPasswordGenerator).generate();
        order.verify(passwordHasher).hash(TEMPORARY.value());
        order.verify(idGenerator).next();
        assertThat(transactionRunner.events()).containsExactly("begin", "commit");
    }

    // ---- Spec 004: auditoria (R004-01 a R004-03, R004-06) ----

    private RecordingAuditTrail recordingAudit;

    /** Serviço com o dublê que anota {@code audit@tx} na transação falsa. */
    private RegisterEmployeeService auditedService() {
        recordingAudit = new RecordingAuditTrail(transactionRunner);
        return new RegisterEmployeeService(employeeRepository, accountRepository, departmentRepository, idGenerator,
            temporaryPasswordGenerator, passwordHasher, transactionRunner, recordingAudit, clock, DOMAIN);
    }

    // R004-01 CA-01, CA-02, R004-02 CA-03, R004-03: um registro, dentro da transação, depois das duas inserções
    @Test
    void auditsCreationInsideTransactionAfterInserts() {
        RegisterEmployeeService audited = auditedService();
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1);
        recordWrites();
        AuthenticatedUser coord = TestActors.employee("200000001", Role.COORD, TestActors.TECNOLOGIA);

        EmployeeWithTemporaryPassword result = audited.register(coord, validCommand());

        assertThat(transactionRunner.events())
            .containsExactly("begin", "employee.saveNew@tx", "account.insert@tx", "audit@tx", "commit");
        AuditRecord record = recordingAudit.single();
        assertThat(record.action()).isEqualTo(AuditAction.EMPLOYEE_CREATED);
        assertThat(record.actor()).isEqualTo(new AuditActor(EmployeeId.of("200000001"), AccountType.EMPLOYEE));
        assertThat(record.target()).isEqualTo(result.employee().id()).isEqualTo(ID_1);
        assertThat(record.occurredAt()).isEqualTo(NOW);
        assertThat(record.changes()).containsExactly(
            FieldChange.initial(AuditedField.NAME, "Ana Souza"),
            FieldChange.initial(AuditedField.EMAIL, "ana.souza@itau-unibanco.com.br"),
            FieldChange.initial(AuditedField.DEPARTMENT, "Tecnologia"),
            FieldChange.initial(AuditedField.ROLE, "TEAM_MEMBER"),
            FieldChange.initial(AuditedField.STATUS, "ACTIVE"));
        // Sem senha temporária nem hash no registro (R004-04).
        assertThat(record.changes()).extracting(FieldChange::newValue)
            .doesNotContain(TEMPORARY.value(), TEMPORARY_HASH.value());
    }

    // R004-06 CA-01, R004-03 CA-03: 403, 409 na pré-checagem e 409 na gravação não geram registro
    @Test
    void forbiddenOrConflictWritesNoAudit() {
        RegisterEmployeeService audited = auditedService();
        when(departmentRepository.existsByName(any())).thenReturn(true);
        AuthenticatedUser coord = TestActors.employee("200000001", Role.COORD, TestActors.TECNOLOGIA);

        assertThatThrownBy(() -> audited.register(coord, command("Tecnologia", Role.COORD)))
            .isInstanceOf(EmployeeOperationForbiddenException.class);

        when(employeeRepository.existsByEmail(any())).thenReturn(true);
        assertThatThrownBy(() -> audited.register(ADMIN, validCommand()))
            .isInstanceOf(EmailAlreadyInUseException.class);

        when(employeeRepository.existsByEmail(any())).thenReturn(false);
        when(idGenerator.next()).thenReturn(ID_1);
        when(employeeRepository.saveNew(any())).thenThrow(new EmailAlreadyInUseException());
        assertThatThrownBy(() -> audited.register(ADMIN, validCommand()))
            .isInstanceOf(EmailAlreadyInUseException.class);

        assertThat(recordingAudit.records()).isEmpty();
        assertThat(transactionRunner.events()).doesNotContain("audit@tx", "audit@no-tx");
    }

    // R004-03: a tentativa desfeita por colisão de funcional não chega à auditoria; só a tentativa gravada registra
    @Test
    void idCollisionAttemptWritesNoAudit() {
        RegisterEmployeeService audited = auditedService();
        departmentAndEmailAreFree();
        when(idGenerator.next()).thenReturn(ID_1, ID_2);
        recordEmployeeSave();
        doThrow(new AccountIdAlreadyExistsException()).doAnswer(invocation -> {
            transactionRunner.record("account.insert");
            return null;
        }).when(accountRepository).insert(any());

        audited.register(ADMIN, validCommand());

        assertThat(transactionRunner.events()).containsExactly(
            "begin", "employee.saveNew@tx", "rollback",
            "begin", "employee.saveNew@tx", "account.insert@tx", "audit@tx", "commit");
        assertThat(recordingAudit.single().target()).isEqualTo(ID_2);
        assertThat(recordingAudit.single().actor()).isEqualTo(new AuditActor(TestActors.ADMIN_ID, AccountType.ADMIN));
    }
}