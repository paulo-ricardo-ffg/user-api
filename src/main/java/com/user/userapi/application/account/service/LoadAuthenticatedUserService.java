package com.user.userapi.application.account.service;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.port.in.LoadAuthenticatedUserUseCase;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.Session;
import com.user.userapi.domain.account.SessionId;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Usuário autenticado relido do banco a cada requisição (R002-14).
 * <p>
 * O access token só prova a funcional ({@code sub}) e a sessão ({@code sid}). Sessão, conta, situação do funcionário,
 * cargo e departamento vêm sempre do banco, por isso uma revogação ou exclusão vale na requisição seguinte
 * (R002-14 CA-01, CA-02; R002-15 CA-02). Qualquer dado inválido ou ausente resulta em vazio, sem exceção.
 */
public class LoadAuthenticatedUserService implements LoadAuthenticatedUserUseCase {

    private final SessionRepository sessionRepository;
    private final AccountRepository accountRepository;
    private final EmployeeRepository employeeRepository;
    private final Clock clock;

    public LoadAuthenticatedUserService(SessionRepository sessionRepository, AccountRepository accountRepository,
                                        EmployeeRepository employeeRepository, Clock clock) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository, "sessionRepository");
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository");
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Optional<AuthenticatedUser> load(String subject, String sessionId) {
        if (!EmployeeId.isValid(subject)) {
            return Optional.empty();
        }
        Optional<SessionId> parsedSessionId = SessionId.parse(sessionId);
        if (parsedSessionId.isEmpty()) {
            return Optional.empty();
        }
        EmployeeId accountId = EmployeeId.of(subject);
        Instant now = Instant.now(clock);

        Optional<Session> session = sessionRepository.findById(parsedSessionId.get());
        if (session.isEmpty() || !session.get().isActiveAt(now) || !session.get().accountId().equals(accountId)) {
            return Optional.empty();
        }

        Optional<Account> account = accountRepository.findById(accountId);
        if (account.isEmpty()) {
            return Optional.empty();
        }
        Account found = account.get();

        if (found.type() == AccountType.ADMIN) {
            return Optional.of(new AuthenticatedUser(accountId, session.get().id(), AccountType.ADMIN, null, null,
                found.passwordChangeRequired()));
        }

        // Cargo e departamento vêm deste registro, nunca do token (R002-14 CA-03, CA-04).
        Optional<Employee> employee = employeeRepository.findById(accountId);
        if (employee.isEmpty() || !employee.get().isActive()) {
            return Optional.empty();
        }
        return Optional.of(new AuthenticatedUser(accountId, session.get().id(), AccountType.EMPLOYEE,
            employee.get().role(), employee.get().department(), found.passwordChangeRequired()));
    }
}
