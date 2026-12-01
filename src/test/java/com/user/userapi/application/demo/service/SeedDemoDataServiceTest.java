package com.user.userapi.application.demo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.application.demo.DemoConfigurationException;
import com.user.userapi.application.demo.DemoPerson;
import com.user.userapi.application.demo.DemoSeedCommand;
import com.user.userapi.application.demo.DemoSeedResult;
import com.user.userapi.application.demo.SeededEmployee;
import com.user.userapi.application.employee.EmployeeIdAlreadyExistsException;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import com.user.userapi.support.RecordingTransactionRunner;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * T11: carga do perfil {@code demo} (R004-08, R004-09) sem Spring: repositórios, gerador e hasher dublês, transação
 * {@link RecordingTransactionRunner} e relógio fixo. Senhas e hashes são fictícios.
 */
@ExtendWith(MockitoExtension.class)
class SeedDemoDataServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final String EMPLOYEE_PASSWORD = "Demo-Senha-Ficticia-Pessoas";
    private static final String ADMIN_PASSWORD = "Demo-Senha-Ficticia-Admin";
    private static final PasswordHash EMPLOYEE_HASH = new PasswordHash("$2a$10$" + "e".repeat(53));
    private static final PasswordHash ADMIN_HASH = new PasswordHash("$2a$10$" + "a".repeat(53));

    private static final List<DemoPerson> SIX_PEOPLE = List.of(
        new DemoPerson("Tiago Moreira", "tiago.moreira", "Tecnologia", Role.TEAM_MEMBER),
        new DemoPerson("Carla Teixeira", "carla.teixeira", "Tecnologia", Role.COORD),
        new DemoPerson("Marcos Tavares", "marcos.tavares", "Tecnologia", Role.MANAGER),
        new DemoPerson("Tânia Azevedo", "tania.azevedo", "Arquitetura", Role.TEAM_MEMBER),
        new DemoPerson("Caio Almeida", "caio.almeida", "Arquitetura", Role.COORD),
        new DemoPerson("Mariana Assis", "mariana.assis", "Arquitetura", Role.MANAGER));

    /** Funcionais distintas para as seis pessoas e o ADMIN, na ordem do sorteio. */
    private static final List<EmployeeId> IDS = List.of(
        EmployeeId.of("111111111"), EmployeeId.of("222222222"), EmployeeId.of("333333333"),
        EmployeeId.of("444444444"), EmployeeId.of("555555555"), EmployeeId.of("666666666"),
        EmployeeId.of("777777777"), EmployeeId.of("888888888"), EmployeeId.of("999999999"));

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private EmployeeRepository employeeRepository;
    @Mock
    private DepartmentRepository departmentRepository;
    @Mock
    private EmployeeIdGenerator idGenerator;
    @Mock
    private PasswordHasher passwordHasher;

    private RecordingTransactionRunner transactionRunner;
    private SeedDemoDataService service;

    @BeforeEach
    void setUp() {
        transactionRunner = new RecordingTransactionRunner();
        service = new SeedDemoDataService(accountRepository, employeeRepository, departmentRepository, idGenerator,
            passwordHasher, transactionRunner, Clock.fixed(NOW, ZoneOffset.UTC), DOMAIN);
    }

    private static DemoSeedCommand command(List<DemoPerson> people) {
        return new DemoSeedCommand(people, EMPLOYEE_PASSWORD, ADMIN_PASSWORD);
    }

    /** Departamentos da V1, hashes fictícios e funcionais sorteadas na ordem de {@link #IDS}. */
    private void validConfiguration() {
        lenient().when(departmentRepository.existsByName(anyString()))
            .thenAnswer(invocation -> List.of("Arquitetura", "E-commerce", "Tecnologia", "Recursos Humanos")
                .contains(invocation.<String>getArgument(0)));
        lenient().when(passwordHasher.hash(EMPLOYEE_PASSWORD)).thenAnswer(invocation -> {
            transactionRunner.record("hash.employee");
            return EMPLOYEE_HASH;
        });
        lenient().when(passwordHasher.hash(ADMIN_PASSWORD)).thenAnswer(invocation -> {
            transactionRunner.record("hash.admin");
            return ADMIN_HASH;
        });
        lenient().when(idGenerator.next()).thenReturn(IDS.get(0), IDS.subList(1, IDS.size()).toArray(EmployeeId[]::new));
    }

    /** Banco vazio; o lock, as verificações e as gravações entram na lista de eventos da transação. */
    private void emptyDatabase() {
        validConfiguration();
        lenient().doAnswer(invocation -> {
            transactionRunner.record("lock");
            return null;
        }).when(accountRepository).acquireAdminCreationLock();
        lenient().when(accountRepository.existsAny()).thenAnswer(invocation -> {
            transactionRunner.record("accounts.existsAny");
            return false;
        });
        lenient().when(employeeRepository.existsAny()).thenAnswer(invocation -> {
            transactionRunner.record("employees.existsAny");
            return false;
        });
        lenient().when(employeeRepository.saveNew(any())).thenAnswer(invocation -> {
            transactionRunner.record("employee.saveNew");
            return invocation.getArgument(0);
        });
        lenient().doAnswer(invocation -> {
            transactionRunner.record("account.insert." + invocation.<Account>getArgument(0).type());
            return null;
        }).when(accountRepository).insert(any());
    }

    private List<Account> insertedAccounts(int times) {
        ArgumentCaptor<Account> accounts = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository, times(times)).insert(accounts.capture());
        return accounts.getAllValues();
    }

    private List<Employee> savedEmployees(int times) {
        ArgumentCaptor<Employee> employees = ArgumentCaptor.forClass(Employee.class);
        verify(employeeRepository, times(times)).saveNew(employees.capture());
        return employees.getAllValues();
    }

    // R004-08 CA-01, R004-09 CA-01: banco vazio → seis pessoas com conta e o ADMIN de demonstração, numa transação
    @Test
    void seedsPeopleAndAdminInOneTransaction() {
        emptyDatabase();

        DemoSeedResult result = service.seedIfEmpty(command(SIX_PEOPLE));

        assertThat(result).isInstanceOf(DemoSeedResult.Seeded.class);
        DemoSeedResult.Seeded seeded = (DemoSeedResult.Seeded) result;
        assertThat(seeded.employees()).containsExactly(
            new SeededEmployee(IDS.get(0), "Tiago Moreira", Role.TEAM_MEMBER, "Tecnologia"),
            new SeededEmployee(IDS.get(1), "Carla Teixeira", Role.COORD, "Tecnologia"),
            new SeededEmployee(IDS.get(2), "Marcos Tavares", Role.MANAGER, "Tecnologia"),
            new SeededEmployee(IDS.get(3), "Tânia Azevedo", Role.TEAM_MEMBER, "Arquitetura"),
            new SeededEmployee(IDS.get(4), "Caio Almeida", Role.COORD, "Arquitetura"),
            new SeededEmployee(IDS.get(5), "Mariana Assis", Role.MANAGER, "Arquitetura"));
        assertThat(seeded.adminId()).isEqualTo(IDS.get(6));

        List<Employee> employees = savedEmployees(6);
        assertThat(employees).allSatisfy(employee -> {
            assertThat(employee.status()).isEqualTo(EmployeeStatus.ACTIVE);
            assertThat(employee.createdAt()).isEqualTo(NOW);
        });
        assertThat(employees).extracting(Employee::id).containsExactlyElementsOf(IDS.subList(0, 6));
        List<Account> accounts = insertedAccounts(7);
        assertThat(accounts).extracting(Account::id).containsExactlyElementsOf(IDS.subList(0, 7));
        assertThat(accounts.subList(0, 6)).extracting(Account::type).containsOnly(AccountType.EMPLOYEE);
        assertThat(accounts.get(6).type()).isEqualTo(AccountType.ADMIN);

        // Uma única transação: tudo entre o mesmo begin e commit; cada conta logo depois do próprio funcionário
        List<String> expected = new java.util.ArrayList<>(List.of("hash.employee@no-tx", "hash.admin@no-tx",
            "begin", "lock@tx", "accounts.existsAny@tx", "employees.existsAny@tx"));
        for (int i = 0; i < 6; i++) {
            expected.add("employee.saveNew@tx");
            expected.add("account.insert.EMPLOYEE@tx");
        }
        expected.add("account.insert.ADMIN@tx");
        expected.add("commit");
        assertThat(transactionRunner.events()).containsExactlyElementsOf(expected);
    }

    // R004-09 CA-04: o lock consultivo do primeiro ADMIN vem antes da verificação de banco vazio, na mesma transação
    @Test
    void checksEmptinessInsideAdminLock() {
        emptyDatabase();

        service.seedIfEmpty(command(SIX_PEOPLE.subList(0, 1)));

        InOrder order = inOrder(accountRepository, employeeRepository);
        order.verify(accountRepository).acquireAdminCreationLock();
        order.verify(accountRepository).existsAny();
        order.verify(employeeRepository).existsAny();
        order.verify(employeeRepository).saveNew(any());
        assertThat(transactionRunner.events()).containsSubsequence("begin", "lock@tx", "accounts.existsAny@tx",
            "employees.existsAny@tx", "commit");
    }

    static Stream<Arguments> nonEmptyDatabases() {
        return Stream.of(
            Arguments.of("conta existente (por exemplo, o primeiro ADMIN)", true, false),
            Arguments.of("funcionário existente sem conta (dados antigos)", false, true));
    }

    // R004-09 CA-02, CA-03 (Dúvida 1 do design): qualquer conta ou qualquer funcionário → nada é criado nem alterado
    @ParameterizedTest(name = "{0}")
    @MethodSource("nonEmptyDatabases")
    void skipsWhenDatabaseIsNotEmpty(String description, boolean anyAccount, boolean anyEmployee) {
        validConfiguration();
        doAnswer(invocation -> {
            transactionRunner.record("lock");
            return null;
        }).when(accountRepository).acquireAdminCreationLock();
        when(accountRepository.existsAny()).thenReturn(anyAccount);
        if (!anyAccount) {
            when(employeeRepository.existsAny()).thenReturn(anyEmployee);
        }

        DemoSeedResult result = service.seedIfEmpty(command(SIX_PEOPLE));

        assertThat(result).isEqualTo(new DemoSeedResult.Skipped());
        verify(employeeRepository, never()).saveNew(any());
        verify(employeeRepository, never()).update(any());
        verify(accountRepository, never()).insert(any());
        verify(accountRepository, never()).update(any());
        verify(idGenerator, never()).next();
        assertThat(transactionRunner.events()).containsSubsequence("begin", "lock@tx", "commit");
    }

    // R004-08 CA-02: todas as contas (funcionários e ADMIN) nascem sem troca obrigatória, com o hash da senha certa
    @Test
    void accountsDoNotRequirePasswordChange() {
        emptyDatabase();

        service.seedIfEmpty(command(SIX_PEOPLE));

        List<Account> accounts = insertedAccounts(7);
        assertThat(accounts).allSatisfy(account -> {
            assertThat(account.passwordChangeRequired()).isFalse();
            assertThat(account.failedAttempts()).isZero();
            assertThat(account.lockedUntil()).isEmpty();
            assertThat(account.createdAt()).isEqualTo(NOW);
        });
        assertThat(accounts.subList(0, 6)).allSatisfy(account ->
            assertThat(account.passwordHash()).contains(EMPLOYEE_HASH));
        assertThat(accounts.get(6).passwordHash()).contains(ADMIN_HASH);
    }

    // R004-08 CA-03: e-mail = parte local configurada + "@" + domínio configurado; nome, cargo e departamento intactos
    @Test
    void emailsUseConfiguredDomain() {
        emptyDatabase();

        service.seedIfEmpty(command(SIX_PEOPLE));

        List<Employee> employees = savedEmployees(6);
        assertThat(employees).extracting(employee -> employee.email().value()).containsExactly(
            "tiago.moreira@itau-unibanco.com.br", "carla.teixeira@itau-unibanco.com.br",
            "marcos.tavares@itau-unibanco.com.br", "tania.azevedo@itau-unibanco.com.br",
            "caio.almeida@itau-unibanco.com.br", "mariana.assis@itau-unibanco.com.br");
        assertThat(employees).extracting(Employee::name, Employee::role, employee -> employee.department().name())
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple("Tiago Moreira", Role.TEAM_MEMBER, "Tecnologia"),
                org.assertj.core.groups.Tuple.tuple("Carla Teixeira", Role.COORD, "Tecnologia"),
                org.assertj.core.groups.Tuple.tuple("Marcos Tavares", Role.MANAGER, "Tecnologia"),
                org.assertj.core.groups.Tuple.tuple("Tânia Azevedo", Role.TEAM_MEMBER, "Arquitetura"),
                org.assertj.core.groups.Tuple.tuple("Caio Almeida", Role.COORD, "Arquitetura"),
                org.assertj.core.groups.Tuple.tuple("Mariana Assis", Role.MANAGER, "Arquitetura"));
    }

    // R004-08 CA-03 (seção 4.3): funcionais do gerador, livres em contas e funcionários, e distintas na mesma carga
    @Test
    void idsAreFreeInBothTablesAndDistinct() {
        emptyDatabase();
        EmployeeId takenByAccount = EmployeeId.of("123000001");
        EmployeeId takenByEmployee = EmployeeId.of("123000002");
        EmployeeId first = EmployeeId.of("123000003");
        EmployeeId second = EmployeeId.of("123000004");
        EmployeeId admin = EmployeeId.of("123000005");
        // O sorteio repete a funcional da 1ª pessoa: não pode ser reaproveitada na mesma carga
        when(idGenerator.next()).thenReturn(takenByAccount, takenByEmployee, first, first, second, first, admin);
        when(accountRepository.existsById(any())).thenAnswer(invocation ->
            takenByAccount.equals(invocation.getArgument(0)));
        when(employeeRepository.existsById(any())).thenAnswer(invocation ->
            takenByEmployee.equals(invocation.getArgument(0)));

        DemoSeedResult.Seeded seeded = (DemoSeedResult.Seeded) service.seedIfEmpty(command(SIX_PEOPLE.subList(0, 2)));

        assertThat(seeded.employees()).extracting(SeededEmployee::id).containsExactly(first, second);
        assertThat(seeded.adminId()).isEqualTo(admin);
        assertThat(insertedAccounts(3)).extracting(Account::id).containsExactly(first, second, admin);
        assertThat(savedEmployees(2)).extracting(Employee::id).containsExactly(first, second);
    }

    // Limite de 10 sorteios por funcional: sem funcional livre a carga falha e a transação é desfeita
    @Test
    void failsWhenNoFreeIdIsFound() {
        emptyDatabase();
        EmployeeId taken = EmployeeId.of("123000001");
        when(idGenerator.next()).thenReturn(taken);
        when(accountRepository.existsById(taken)).thenReturn(true);

        assertThatThrownBy(() -> service.seedIfEmpty(command(SIX_PEOPLE)))
            .isExactlyInstanceOf(DemoConfigurationException.class)
            .hasMessage("Não foi possível gerar uma funcional livre para a carga do perfil demo.");

        verify(idGenerator, times(10)).next();
        verify(employeeRepository, never()).saveNew(any());
        assertThat(transactionRunner.events()).endsWith("rollback");
    }

    // Design 004, passo 2: cada senha passa uma única vez pelo BCrypt, antes da transação (fora do lock)
    @Test
    void hashesEachPasswordOnceOutsideTransaction() {
        emptyDatabase();

        service.seedIfEmpty(command(SIX_PEOPLE));

        verify(passwordHasher, times(1)).hash(EMPLOYEE_PASSWORD);
        verify(passwordHasher, times(1)).hash(ADMIN_PASSWORD);
        verify(passwordHasher, times(2)).hash(anyString());
        List<String> events = transactionRunner.events();
        assertThat(events.subList(0, 3)).containsExactly("hash.employee@no-tx", "hash.admin@no-tx", "begin");
    }

    static Stream<Arguments> passwordsOutsidePolicy() {
        String tooLong = "Demo-" + "s".repeat(60);
        return Stream.of(
            Arguments.of("Demo-curta", ADMIN_PASSWORD, "app.demo.employee-password",
                "A senha deve ter pelo menos 12 caracteres."),
            Arguments.of(EMPLOYEE_PASSWORD, tooLong, "app.demo.admin-password",
                "A senha deve ter no máximo 64 caracteres."),
            Arguments.of("Demo-" + "ç".repeat(40), ADMIN_PASSWORD, "app.demo.employee-password",
                "A senha deve ter no máximo 72 bytes em UTF-8"));
    }

    // R004-08 CA-03, R004-11 CA-02: senha fora do R002-18 → falha que cita a propriedade e a regra, nunca o valor
    @ParameterizedTest
    @MethodSource("passwordsOutsidePolicy")
    void rejectsPasswordOutsidePolicyWithoutEchoingIt(String employeePassword, String adminPassword,
                                                      String property, String rule) {
        String invalid = property.endsWith("employee-password") ? employeePassword : adminPassword;

        assertThatThrownBy(() -> service.seedIfEmpty(new DemoSeedCommand(SIX_PEOPLE, employeePassword,
            adminPassword)))
            .isExactlyInstanceOf(DemoConfigurationException.class)
            .hasMessageContaining(property)
            .hasMessageContaining(rule)
            .satisfies(e -> assertThat(e.getMessage()).doesNotContain(invalid)
                .doesNotContain(EMPLOYEE_PASSWORD).doesNotContain(ADMIN_PASSWORD));

        verifyNoInteractions(passwordHasher, accountRepository, employeeRepository, idGenerator);
        assertThat(transactionRunner.events()).isEmpty();
    }

    // R004-11 CA-02: senha ausente ou em branco também falha citando só a propriedade
    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void rejectsMissingPasswordNamingProperty(String blank) {
        assertThatThrownBy(() -> service.seedIfEmpty(new DemoSeedCommand(SIX_PEOPLE, EMPLOYEE_PASSWORD, blank)))
            .isExactlyInstanceOf(DemoConfigurationException.class)
            .hasMessage("A propriedade app.demo.admin-password é obrigatória no perfil demo.");
        assertThatThrownBy(() -> service.seedIfEmpty(new DemoSeedCommand(SIX_PEOPLE, null, ADMIN_PASSWORD)))
            .isExactlyInstanceOf(DemoConfigurationException.class)
            .hasMessage("A propriedade app.demo.employee-password é obrigatória no perfil demo.")
            .satisfies(e -> assertThat(e.getMessage()).doesNotContain(ADMIN_PASSWORD));

        verifyNoInteractions(passwordHasher, accountRepository, employeeRepository, idGenerator);
    }

    // R004-08: departamento fora da lista permitida → falha na validação, antes do hash e de qualquer gravação
    @Test
    void rejectsUnknownDepartment() {
        validConfiguration();
        List<DemoPerson> people = List.of(SIX_PEOPLE.get(0),
            new DemoPerson("Pessoa Ficticia", "pessoa.ficticia", "Financeiro", Role.TEAM_MEMBER));

        assertThatThrownBy(() -> service.seedIfEmpty(command(people)))
            .isExactlyInstanceOf(DemoConfigurationException.class)
            .hasMessage("A propriedade app.demo.people[1].department não é um departamento permitido: Financeiro.");

        verifyNoInteractions(passwordHasher, accountRepository, employeeRepository, idGenerator);
        assertThat(transactionRunner.events()).isEmpty();
    }

    static Stream<Arguments> invalidPeople() {
        return Stream.of(
            Arguments.of(null, "A propriedade app.demo.people deve listar ao menos uma pessoa no perfil demo."),
            Arguments.of(List.of(), "A propriedade app.demo.people deve listar ao menos uma pessoa no perfil demo."),
            Arguments.of(Arrays.asList(SIX_PEOPLE.get(0), null), "A propriedade app.demo.people[1] está vazia."),
            Arguments.of(List.of(new DemoPerson("Ana Souza", "ana.souza", "Tecnologia", null)),
                "A propriedade app.demo.people[0].role é obrigatória."),
            Arguments.of(List.of(new DemoPerson("Ana Souza", "ana.souza", null, Role.COORD)),
                "A propriedade app.demo.people[0].department é inválida: O departamento é obrigatório."),
            Arguments.of(List.of(new DemoPerson("Ana Souza", "Ana Souza", "Tecnologia", Role.COORD)),
                "A propriedade app.demo.people[0].email-local-part é inválida:"),
            Arguments.of(List.of(new DemoPerson("A", "ana.souza", "Tecnologia", Role.COORD)),
                "A propriedade app.demo.people[0].name é inválida:"),
            Arguments.of(List.of(SIX_PEOPLE.get(0),
                    new DemoPerson("Outra Pessoa", "tiago.moreira", "Arquitetura", Role.COORD)),
                "A propriedade app.demo.people[1].email-local-part repete o e-mail de outra pessoa do perfil demo."));
    }

    // Configuração de pessoas inválida → falha clara, que cita a propriedade, antes do hash e de qualquer gravação
    @ParameterizedTest
    @MethodSource("invalidPeople")
    void rejectsInvalidPeople(List<DemoPerson> people, String expectedMessage) {
        validConfiguration();

        assertThatThrownBy(() -> service.seedIfEmpty(command(people)))
            .isExactlyInstanceOf(DemoConfigurationException.class)
            .hasMessageStartingWith(expectedMessage);

        verifyNoInteractions(passwordHasher, accountRepository, employeeRepository, idGenerator);
    }

    // Design 004, passo 3 (como R002-21 CA-08): colisão de chave desfaz a transação inteira, que recomeça do lock
    @Test
    void retriesWholeTransactionOnKeyCollision() {
        emptyDatabase();
        when(idGenerator.next()).thenReturn(IDS.get(0), IDS.get(1), IDS.get(2), IDS.get(3), IDS.get(4));
        // 1ª transação: o funcionário colide; 2ª: a conta do ADMIN colide; 3ª: grava
        // doThrow/doAnswer: refazer o stub sem chamar o método (o stub anterior gravaria um evento falso)
        doThrow(new EmployeeIdAlreadyExistsException()).doAnswer(invocation -> {
            transactionRunner.record("employee.saveNew");
            return invocation.getArgument(0);
        }).when(employeeRepository).saveNew(any());
        doAnswer(invocation -> {
            transactionRunner.record("account.insert." + invocation.<Account>getArgument(0).type());
            return null;
        }).doThrow(new AccountIdAlreadyExistsException()).doAnswer(invocation -> {
            transactionRunner.record("account.insert." + invocation.<Account>getArgument(0).type());
            return null;
        }).when(accountRepository).insert(any());

        DemoSeedResult.Seeded seeded =
            (DemoSeedResult.Seeded) service.seedIfEmpty(command(SIX_PEOPLE.subList(0, 1)));

        assertThat(seeded.employees()).extracting(SeededEmployee::id).containsExactly(IDS.get(3));
        assertThat(seeded.adminId()).isEqualTo(IDS.get(4));
        verify(accountRepository, times(3)).acquireAdminCreationLock();
        verify(passwordHasher, times(2)).hash(anyString());
        assertThat(transactionRunner.events()).containsExactly(
            "hash.employee@no-tx", "hash.admin@no-tx",
            "begin", "lock@tx", "accounts.existsAny@tx", "employees.existsAny@tx", "rollback",
            "begin", "lock@tx", "accounts.existsAny@tx", "employees.existsAny@tx", "employee.saveNew@tx",
            "account.insert.EMPLOYEE@tx", "rollback",
            "begin", "lock@tx", "accounts.existsAny@tx", "employees.existsAny@tx", "employee.saveNew@tx",
            "account.insert.EMPLOYEE@tx", "account.insert.ADMIN@tx", "commit");
    }

    // 3 transações seguidas colidem → falha com mensagem clara, sem senha nem hash
    @Test
    void failsAfterThreeCollidingTransactions() {
        emptyDatabase();
        doThrow(new EmployeeIdAlreadyExistsException()).when(employeeRepository).saveNew(any());

        assertThatThrownBy(() -> service.seedIfEmpty(command(SIX_PEOPLE)))
            .isExactlyInstanceOf(DemoConfigurationException.class)
            .hasMessage("Não foi possível fazer a carga do perfil demo: a funcional sorteada colidiu com outro "
                + "cadastro em 3 tentativas seguidas.")
            .satisfies(e -> assertThat(e.getMessage()).doesNotContain(EMPLOYEE_PASSWORD)
                .doesNotContain(EMPLOYEE_HASH.value()));

        verify(accountRepository, times(3)).acquireAdminCreationLock();
        verify(accountRepository, never()).insert(any());
    }

    // Só a colisão de chave é repetida: outras falhas saem na 1ª transação
    @Test
    void otherFailuresAreNotRetried() {
        emptyDatabase();
        doThrow(new IllegalStateException("falha simulada")).when(employeeRepository).saveNew(any());

        assertThatThrownBy(() -> service.seedIfEmpty(command(SIX_PEOPLE))).isInstanceOf(IllegalStateException.class);

        verify(accountRepository, times(1)).acquireAdminCreationLock();
        assertThat(transactionRunner.events()).endsWith("rollback");
    }

    // R004-08 CA-04 (Dúvida 2): a carga não grava auditoria; o serviço nem recebe a porta de auditoria
    @Test
    void writesNoAudit() {
        for (Constructor<?> constructor : SeedDemoDataService.class.getConstructors()) {
            assertThat(constructor.getParameterTypes()).doesNotContain(AuditTrail.class);
        }
        for (Field field : SeedDemoDataService.class.getDeclaredFields()) {
            assertThat(field.getType()).isNotEqualTo(AuditTrail.class);
        }
        emptyDatabase();

        service.seedIfEmpty(command(SIX_PEOPLE));

        assertThat(transactionRunner.events()).noneMatch(event -> event.startsWith("audit"));
    }
}
