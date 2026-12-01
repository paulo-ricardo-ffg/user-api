package com.user.userapi.application.demo.service;

import com.user.userapi.application.account.AccountIdAlreadyExistsException;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.demo.DemoConfigurationException;
import com.user.userapi.application.demo.DemoPerson;
import com.user.userapi.application.demo.DemoSeedCommand;
import com.user.userapi.application.demo.DemoSeedResult;
import com.user.userapi.application.demo.SeededEmployee;
import com.user.userapi.application.demo.port.in.SeedDemoDataUseCase;
import com.user.userapi.application.employee.EmployeeIdAlreadyExistsException;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.account.PasswordPolicy;
import com.user.userapi.domain.account.PasswordRuleViolation;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.InvalidEmployeeDataException;
import com.user.userapi.domain.employee.Role;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Carga do perfil {@code demo} (R004-08, R004-09): seis pessoas fictícias com conta e um {@code ADMIN} de
 * demonstração, todos sem troca obrigatória de senha, só em banco sem nenhuma conta e sem nenhum funcionário.
 * <p>
 * Passos (design 004, "Carga do demo"):
 * <ol>
 *   <li>validação da configuração, com mensagens que citam a propriedade e a regra, nunca o valor de senha;</li>
 *   <li>hash das duas senhas, uma vez cada, fora da transação;</li>
 *   <li>transação que começa pelo <b>mesmo</b> lock consultivo do primeiro ADMIN e só então verifica se o banco está
 *       vazio (duas instâncias subindo juntas criam um único conjunto, R004-09 CA-04); colisão de chave primária desfaz
 *       a transação inteira, que recomeça do lock, até 3 vezes.</li>
 * </ol>
 * A carga não é operação da API e não grava auditoria: o serviço nem recebe a porta de auditoria (R004-08 CA-04).
 */
public class SeedDemoDataService implements SeedDemoDataUseCase {

    static final String PEOPLE_PROPERTY = "app.demo.people";
    static final String EMPLOYEE_PASSWORD_PROPERTY = "app.demo.employee-password";
    static final String ADMIN_PASSWORD_PROPERTY = "app.demo.admin-password";

    static final String NO_PEOPLE_MESSAGE = "A propriedade " + PEOPLE_PROPERTY
        + " deve listar ao menos uma pessoa no perfil demo.";
    static final String NO_FREE_ID_MESSAGE = "Não foi possível gerar uma funcional livre para a carga do perfil demo.";
    static final String COLLISION_MESSAGE = "Não foi possível fazer a carga do perfil demo: a funcional sorteada "
        + "colidiu com outro cadastro em 3 tentativas seguidas.";

    /** Mesmo limite de sorteios do cadastro de funcionários e do primeiro ADMIN. */
    static final int MAX_ID_ATTEMPTS = 10;

    /** Transações completas tentadas quando a gravação colide na chave primária (como na R002-21 CA-08). */
    static final int MAX_TRANSACTION_ATTEMPTS = 3;

    /**
     * Funcional só para validar as invariantes do nome com {@link Employee#register} antes do BCrypt e do lock; o
     * objeto é descartado e nunca gravado.
     */
    private static final EmployeeId VALIDATION_ID = EmployeeId.of("100000000");

    private final AccountRepository accountRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final EmployeeIdGenerator idGenerator;
    private final PasswordHasher passwordHasher;
    private final TransactionRunner transactionRunner;
    private final Clock clock;
    private final String emailDomain;

    public SeedDemoDataService(AccountRepository accountRepository, EmployeeRepository employeeRepository,
                               DepartmentRepository departmentRepository, EmployeeIdGenerator idGenerator,
                               PasswordHasher passwordHasher, TransactionRunner transactionRunner, Clock clock,
                               String emailDomain) {
        this.accountRepository = Objects.requireNonNull(accountRepository, "accountRepository");
        this.employeeRepository = Objects.requireNonNull(employeeRepository, "employeeRepository");
        this.departmentRepository = Objects.requireNonNull(departmentRepository, "departmentRepository");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator");
        this.passwordHasher = Objects.requireNonNull(passwordHasher, "passwordHasher");
        this.transactionRunner = Objects.requireNonNull(transactionRunner, "transactionRunner");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.emailDomain = Objects.requireNonNull(emailDomain, "emailDomain");
    }

    @Override
    public DemoSeedResult seedIfEmpty(DemoSeedCommand command) {
        Objects.requireNonNull(command, "command");
        validatePassword(command.employeePassword(), EMPLOYEE_PASSWORD_PROPERTY);
        validatePassword(command.adminPassword(), ADMIN_PASSWORD_PROPERTY);
        List<ValidPerson> people = validatePeople(command.people());

        // Duas execuções de BCrypt, fora da transação, para não segurar o lock durante o hash.
        PasswordHash employeeHash = passwordHasher.hash(command.employeePassword());
        PasswordHash adminHash = passwordHasher.hash(command.adminPassword());

        for (int attempt = 0; attempt < MAX_TRANSACTION_ATTEMPTS; attempt++) {
            try {
                return transactionRunner.inTransaction(() -> seedInsideLock(people, employeeHash, adminHash));
            } catch (EmployeeIdAlreadyExistsException | AccountIdAlreadyExistsException collision) {
                // Outra gravação ocupou a funcional sorteada: a transação foi desfeita; recomeça do lock.
            }
        }
        throw new DemoConfigurationException(COLLISION_MESSAGE);
    }

    private DemoSeedResult seedInsideLock(List<ValidPerson> people, PasswordHash employeeHash,
                                          PasswordHash adminHash) {
        // O lock vem antes da verificação de banco vazio (R004-09 CA-04).
        accountRepository.acquireAdminCreationLock();
        if (accountRepository.existsAny() || employeeRepository.existsAny()) {
            return new DemoSeedResult.Skipped();
        }
        Instant now = Instant.now(clock);
        Set<EmployeeId> used = new HashSet<>();
        List<SeededEmployee> seeded = new ArrayList<>(people.size());
        for (ValidPerson person : people) {
            EmployeeId id = freeId(used);
            Employee employee = Employee.register(id, person.name(), person.email(), person.department(),
                person.role(), now);
            employeeRepository.saveNew(employee);
            accountRepository.insert(Account.newDemoAccount(id, AccountType.EMPLOYEE, employeeHash, now));
            seeded.add(new SeededEmployee(id, person.name(), person.role(), person.department().name()));
        }
        EmployeeId adminId = freeId(used);
        accountRepository.insert(Account.newDemoAccount(adminId, AccountType.ADMIN, adminHash, now));
        return new DemoSeedResult.Seeded(seeded, adminId);
    }

    /** Funcional livre nas duas tabelas e ainda não usada nesta carga. */
    private EmployeeId freeId(Set<EmployeeId> used) {
        for (int attempt = 0; attempt < MAX_ID_ATTEMPTS; attempt++) {
            EmployeeId candidate = idGenerator.next();
            if (!used.contains(candidate) && !accountRepository.existsById(candidate)
                && !employeeRepository.existsById(candidate)) {
                used.add(candidate);
                return candidate;
            }
        }
        throw new DemoConfigurationException(NO_FREE_ID_MESSAGE);
    }

    /** As mensagens citam a propriedade e as regras violadas, nunca o valor (R004-11 CA-02). */
    private static void validatePassword(String password, String property) {
        if (password == null || password.isBlank()) {
            throw new DemoConfigurationException("A propriedade " + property + " é obrigatória no perfil demo.");
        }
        List<PasswordRuleViolation> violations = PasswordPolicy.violationsOf(password);
        if (!violations.isEmpty()) {
            StringBuilder message = new StringBuilder("A propriedade ").append(property)
                .append(" não atende às regras de senha:");
            violations.forEach(violation -> message.append(' ').append(violation.message()));
            throw new DemoConfigurationException(message.toString());
        }
    }

    private List<ValidPerson> validatePeople(List<DemoPerson> people) {
        if (people == null || people.isEmpty()) {
            throw new DemoConfigurationException(NO_PEOPLE_MESSAGE);
        }
        List<ValidPerson> valid = new ArrayList<>(people.size());
        Set<Email> emails = new HashSet<>();
        for (int index = 0; index < people.size(); index++) {
            String property = PEOPLE_PROPERTY + "[" + index + "]";
            ValidPerson person = validatePerson(people.get(index), property);
            if (!emails.add(person.email())) {
                throw new DemoConfigurationException("A propriedade " + property
                    + ".email-local-part repete o e-mail de outra pessoa do perfil demo.");
            }
            valid.add(person);
        }
        return List.copyOf(valid);
    }

    private ValidPerson validatePerson(DemoPerson person, String property) {
        if (person == null) {
            throw new DemoConfigurationException("A propriedade " + property + " está vazia.");
        }
        if (person.role() == null) {
            throw new DemoConfigurationException("A propriedade " + property + ".role é obrigatória.");
        }
        Department department;
        try {
            department = new Department(person.department());
        } catch (InvalidEmployeeDataException invalid) {
            throw new DemoConfigurationException("A propriedade " + property + ".department é inválida: "
                + invalid.getMessage(), invalid);
        }
        if (!departmentRepository.existsByName(department.name())) {
            throw new DemoConfigurationException("A propriedade " + property + ".department não é um departamento "
                + "permitido: " + department.name() + ".");
        }
        Email email;
        try {
            email = Email.of(person.emailLocalPart() + "@" + emailDomain, emailDomain);
        } catch (InvalidEmployeeDataException invalid) {
            throw new DemoConfigurationException("A propriedade " + property + ".email-local-part é inválida: "
                + invalid.getMessage(), invalid);
        }
        try {
            Employee.register(VALIDATION_ID, person.name(), email, department, person.role(), Instant.now(clock));
        } catch (InvalidEmployeeDataException invalid) {
            throw new DemoConfigurationException("A propriedade " + property + ".name é inválida: "
                + invalid.getMessage(), invalid);
        }
        return new ValidPerson(person.name(), email, department, person.role());
    }

    /** Pessoa já validada, com e-mail e departamento como objetos do domínio. */
    private record ValidPerson(String name, Email email, Department department, Role role) {
    }
}
