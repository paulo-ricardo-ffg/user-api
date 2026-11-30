package com.user.userapi.application.account.service;

import com.user.userapi.application.account.AccountIdAlreadyExistsException;
import com.user.userapi.application.account.FirstAdminConfigurationException;
import com.user.userapi.application.account.port.in.CreateFirstAdminUseCase;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.PasswordPolicy;
import com.user.userapi.domain.account.PasswordRuleViolation;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Criação do primeiro ADMIN na subida da aplicação (R002-21).
 * <p>
 * Cada tentativa é uma transação inteira que começa pelo lock consultivo, para que duas instâncias subindo juntas não
 * criem dois ADMIN (CA-04). Se a gravação colidir na chave primária, a transação é desfeita e a criação recomeça do
 * lock, até 3 vezes (CA-08). Se já existe um ADMIN, nada muda e a senha inicial nem é examinada (CA-03). As mensagens de
 * erro citam a variável de ambiente e as regras violadas, nunca o valor da senha (CA-06).
 */
public class CreateFirstAdminService implements CreateFirstAdminUseCase {

    /** Nome da variável de ambiente que fornece a senha inicial; citado nas mensagens de erro. */
    public static final String INITIAL_PASSWORD_VARIABLE = "APP_SECURITY_ADMIN_INITIAL_PASSWORD";

    static final String MISSING_PASSWORD_MESSAGE = "A variável de ambiente " + INITIAL_PASSWORD_VARIABLE
        + " é obrigatória enquanto não existir conta ADMIN.";
    static final String INVALID_PASSWORD_PREFIX = "A variável de ambiente " + INITIAL_PASSWORD_VARIABLE
        + " não atende às regras de senha:";
    static final String NO_FREE_ID_MESSAGE = "Não foi possível gerar uma funcional livre para o ADMIN.";

    static final String COLLISION_MESSAGE = "Não foi possível criar o ADMIN: a funcional sorteada colidiu com outro "
        + "cadastro em 3 tentativas seguidas.";

    /** Mesmo limite de sorteios do cadastro de funcionários. */
    static final int MAX_ID_ATTEMPTS = 10;

    /** Transações completas tentadas quando a gravação colide na chave primária (R002-21 CA-08). */
    static final int MAX_TRANSACTION_ATTEMPTS = 3;

    private final AccountRepository accountRepository;
    private final EmployeeRepository employeeRepository;
    private final EmployeeIdGenerator idGenerator;
    private final PasswordHasher passwordHasher;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    public CreateFirstAdminService(AccountRepository accountRepository, EmployeeRepository employeeRepository,
                                   EmployeeIdGenerator idGenerator, PasswordHasher passwordHasher,
                                   TransactionRunner transactionRunner, Clock clock) {
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository");
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Optional<EmployeeId> createIfAbsent(String initialPassword) {
        // A repetição fica fora da transação: no PostgreSQL, uma violação de chave invalida a transação em curso,
        // então cada tentativa recomeça do lock numa transação nova (R002-21 CA-08). Outras exceções não se repetem.
        for (int attempt = 0; attempt < MAX_TRANSACTION_ATTEMPTS; attempt++) {
            try {
                return transactionRunner.inTransaction(() -> createInsideLock(initialPassword));
            } catch (AccountIdAlreadyExistsException collision) {
                // Um cadastro de funcionário gravou a mesma funcional entre a verificação e a gravação.
            }
        }
        throw new FirstAdminConfigurationException(COLLISION_MESSAGE);
    }

    private Optional<EmployeeId> createInsideLock(String initialPassword) {
        // O lock vem antes de qualquer verificação (CA-04).
        accountRepository.acquireAdminCreationLock();
        if (accountRepository.existsAdmin()) {
            return Optional.empty();
        }
        validate(initialPassword);
        EmployeeId id = freeId();
        Instant now = Instant.now(clock);
        accountRepository.insert(Account.newAdmin(id, passwordHasher.hash(initialPassword), now));
        return Optional.of(id);
    }

    /** As mensagens nunca incluem o valor recebido (R002-21 CA-06, R002-24). */
    private static void validate(String initialPassword) {
        if (initialPassword == null || initialPassword.isBlank()) {
            throw new FirstAdminConfigurationException(MISSING_PASSWORD_MESSAGE);
        }
        List<PasswordRuleViolation> violations = PasswordPolicy.violationsOf(initialPassword);
        if (!violations.isEmpty()) {
            StringBuilder message = new StringBuilder(INVALID_PASSWORD_PREFIX);
            violations.forEach(violation -> message.append(' ').append(violation.message()));
            throw new FirstAdminConfigurationException(message.toString());
        }
    }

    /**
     * Funcional livre nas duas tabelas: os registros de funcionários sem conta (sandbox) também ocupam funcionais.
     */
    private EmployeeId freeId() {
        for (int attempt = 0; attempt < MAX_ID_ATTEMPTS; attempt++) {
            EmployeeId candidate = idGenerator.next();
            if (!accountRepository.existsById(candidate) && !employeeRepository.existsById(candidate)) {
                return candidate;
            }
        }
        throw new FirstAdminConfigurationException(NO_FREE_ID_MESSAGE);
    }
}
