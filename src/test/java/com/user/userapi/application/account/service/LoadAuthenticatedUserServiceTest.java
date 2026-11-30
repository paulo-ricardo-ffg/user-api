package com.user.userapi.application.account.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.port.out.AccountRepository;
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
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Testes do usuário autenticado relido a cada requisição (R002-14, R002-15 CA-02) sem Spring: repositórios dublês e
 * relógio fixo. Os claims chegam como texto, do jeito que saem do JWT.
 */
@ExtendWith(MockitoExtension.class)
class LoadAuthenticatedUserServiceTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant CREATED = Instant.parse("2026-11-01T09:00:00Z");
    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final String ID_TEXT = "123456789";
    private static final EmployeeId ID = EmployeeId.of(ID_TEXT);
    private static final EmployeeId OTHER_ID = EmployeeId.of("987654321");
    private static final SessionId SESSION_ID = SessionId.newRandom();
    private static final String SID_TEXT = SESSION_ID.value().toString();
    private static final PasswordHash HASH = new PasswordHash("hash-ficticio-de-teste");

    @Mock
    private SessionRepository sessionRepository;
    @Mock
    private AccountRepository accountRepository;
    @Mock
    private EmployeeRepository employeeRepository;

    private LoadAuthenticatedUserService service;

    @BeforeEach
    void setUp() {
        service = new LoadAuthenticatedUserService(sessionRepository, accountRepository, employeeRepository,
            Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Session activeSession(EmployeeId owner) {
        return Session.open(SESSION_ID, owner, NOW.minus(Duration.ofHours(1)));
    }

    private static Account account(AccountType type, boolean changeRequired) {
        return Account.restore(ID, type, HASH, changeRequired, 0, null, CREATED, CREATED);
    }

    private static Employee employee(EmployeeStatus status, Role role, String department) {
        return Employee.restore(ID, "Ana Souza", Email.of("ana@itau-unibanco.com.br", DOMAIN),
            new Department(department), role, status, CREATED, CREATED, 0L);
    }

    private void givenSession(Session session) {
        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.of(session));
    }

    // R002-14 CA-02, R002-15 CA-02: sessão revogada (logout, troca de senha...) ou passada das 4 h não autentica
    @Test
    void emptyForRevokedOrExpiredSession() {
        Session revoked = activeSession(ID);
        revoked.revoke(RevocationReason.LOGOUT, NOW.minus(Duration.ofMinutes(1)));
        givenSession(revoked);
        assertThat(service.load(ID_TEXT, SID_TEXT)).isEmpty();

        // Aberta exatamente 4 h antes: no instante final já não está ativa.
        givenSession(Session.open(SESSION_ID, ID, NOW.minus(Session.DURATION)));
        assertThat(service.load(ID_TEXT, SID_TEXT)).isEmpty();

        when(sessionRepository.findById(SESSION_ID)).thenReturn(Optional.empty());
        assertThat(service.load(ID_TEXT, SID_TEXT)).isEmpty();

        verifyNoInteractions(accountRepository, employeeRepository);
    }

    // Token com sid de uma sessão de outra conta: não autentica nenhuma das duas
    @Test
    void emptyForSessionOfAnotherAccount() {
        givenSession(activeSession(OTHER_ID));

        assertThat(service.load(ID_TEXT, SID_TEXT)).isEmpty();

        verifyNoInteractions(accountRepository, employeeRepository);
    }

    // R002-14 CA-01: funcionário excluído (inativo) ou ausente não autentica; conta ausente também não
    @Test
    void emptyForInactiveOrMissingEmployee() {
        givenSession(activeSession(ID));
        when(accountRepository.findById(ID)).thenReturn(Optional.of(account(AccountType.EMPLOYEE, false)));

        when(employeeRepository.findById(ID)).thenReturn(
            Optional.of(employee(EmployeeStatus.INACTIVE, Role.TEAM_MEMBER, "Tecnologia")));
        assertThat(service.load(ID_TEXT, SID_TEXT)).isEmpty();

        when(employeeRepository.findById(ID)).thenReturn(Optional.empty());
        assertThat(service.load(ID_TEXT, SID_TEXT)).isEmpty();

        when(accountRepository.findById(ID)).thenReturn(Optional.empty());
        assertThat(service.load(ID_TEXT, SID_TEXT)).isEmpty();
    }

    // R002-14 CA-03, CA-04: cargo e departamento vêm do registro atual do funcionário, e não do token
    @Test
    void readsRoleAndDepartmentFromEmployee() {
        givenSession(activeSession(ID));
        when(accountRepository.findById(ID)).thenReturn(Optional.of(account(AccountType.EMPLOYEE, true)));
        when(employeeRepository.findById(ID)).thenReturn(
            Optional.of(employee(EmployeeStatus.ACTIVE, Role.COORD, "Tecnologia")));

        Optional<AuthenticatedUser> first = service.load(ID_TEXT, SID_TEXT);

        assertThat(first).contains(new AuthenticatedUser(ID, SESSION_ID, AccountType.EMPLOYEE, Role.COORD,
            new Department("Tecnologia"), true));

        // Mudança no banco vale já na requisição seguinte, com o mesmo token.
        when(employeeRepository.findById(ID)).thenReturn(
            Optional.of(employee(EmployeeStatus.ACTIVE, Role.MANAGER, "Financeiro")));

        Optional<AuthenticatedUser> second = service.load(ID_TEXT, SID_TEXT);

        assertThat(second).get().satisfies(user -> {
            assertThat(user.role()).isEqualTo(Role.MANAGER);
            assertThat(user.department()).isEqualTo(new Department("Financeiro"));
        });
    }

    // O ADMIN não tem registro de funcionário: sem cargo nem departamento, e o repositório de funcionários não é lido
    @Test
    void adminHasNoRoleNorDepartment() {
        givenSession(activeSession(ID));
        when(accountRepository.findById(ID)).thenReturn(Optional.of(account(AccountType.ADMIN, false)));

        Optional<AuthenticatedUser> loaded = service.load(ID_TEXT, SID_TEXT);

        assertThat(loaded).contains(new AuthenticatedUser(ID, SESSION_ID, AccountType.ADMIN, null, null, false));
        verifyNoInteractions(employeeRepository);
    }

    // Claims malformados resultam em vazio, sem exceção e sem acesso ao banco
    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
        "NULL, 3f2c1b9e-8a7d-4c6b-9e5f-1a2b3c4d5e6f",
        "'', 3f2c1b9e-8a7d-4c6b-9e5f-1a2b3c4d5e6f",
        "12345678a, 3f2c1b9e-8a7d-4c6b-9e5f-1a2b3c4d5e6f",
        "012345678, 3f2c1b9e-8a7d-4c6b-9e5f-1a2b3c4d5e6f",
        "123456789, NULL",
        "123456789, ''",
        "123456789, nao-e-uuid",
        "123456789, 1-2-3-4-5"
    })
    void emptyForMalformedSubjectOrSession(String subject, String sessionId) {
        assertThat(service.load(subject, sessionId)).isEmpty();

        verifyNoInteractions(sessionRepository, accountRepository, employeeRepository);
    }
}
