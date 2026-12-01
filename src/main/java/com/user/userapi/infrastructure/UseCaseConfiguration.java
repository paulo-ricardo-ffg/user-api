package com.user.userapi.infrastructure;

import com.user.userapi.application.account.port.in.ChangePasswordUseCase;
import com.user.userapi.application.account.port.in.CreateFirstAdminUseCase;
import com.user.userapi.application.account.port.in.LoadAuthenticatedUserUseCase;
import com.user.userapi.application.account.port.in.LoginUseCase;
import com.user.userapi.application.account.port.in.LogoutUseCase;
import com.user.userapi.application.account.port.in.RefreshSessionUseCase;
import com.user.userapi.application.account.port.out.AccessTokenIssuer;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.account.port.out.RefreshTokenGenerator;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.account.port.out.TemporaryPasswordGenerator;
import com.user.userapi.application.account.service.ChangePasswordService;
import com.user.userapi.application.account.service.CreateFirstAdminService;
import com.user.userapi.application.account.service.LoadAuthenticatedUserService;
import com.user.userapi.application.account.service.LoginService;
import com.user.userapi.application.account.service.LogoutService;
import com.user.userapi.application.account.service.RefreshSessionService;
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.employee.service.DeactivateEmployeeService;
import com.user.userapi.application.employee.service.DepartmentQueryService;
import com.user.userapi.application.employee.service.GetEmployeeService;
import com.user.userapi.application.employee.service.ListEmployeesService;
import com.user.userapi.application.employee.service.ReactivateEmployeeService;
import com.user.userapi.application.employee.service.RegisterEmployeeService;
import com.user.userapi.application.employee.service.ResetEmployeePasswordService;
import com.user.userapi.application.employee.service.UpdateEmployeeService;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Monta os serviços da aplicação (sem anotações do Spring na camada de aplicação) e o inicializador do primeiro
 * ADMIN.
 */
@Configuration
@EnableConfigurationProperties({EmployeeProperties.class, AdminBootstrapProperties.class})
public class UseCaseConfiguration {

    @Bean
    public EmployeeIdGenerator employeeIdGenerator() {
        return new SecureRandomEmployeeIdGenerator();
    }

    @Bean
    public TransactionRunner transactionRunner(PlatformTransactionManager transactionManager) {
        return new SpringTransactionRunner(transactionManager);
    }

    @Bean
    public RegisterEmployeeUseCase registerEmployeeUseCase(EmployeeRepository employeeRepository,
                                                           AccountRepository accountRepository,
                                                           DepartmentRepository departmentRepository,
                                                           EmployeeIdGenerator employeeIdGenerator,
                                                           TemporaryPasswordGenerator temporaryPasswordGenerator,
                                                           PasswordHasher passwordHasher,
                                                           TransactionRunner transactionRunner,
                                                           AuditTrail auditTrail,
                                                           Clock clock,
                                                           EmployeeProperties employeeProperties) {
        return new RegisterEmployeeService(employeeRepository, accountRepository, departmentRepository,
            employeeIdGenerator, temporaryPasswordGenerator, passwordHasher, transactionRunner, auditTrail, clock,
            employeeProperties.emailDomain());
    }

    @Bean
    public ListEmployeesUseCase listEmployeesUseCase(EmployeeRepository employeeRepository) {
        return new ListEmployeesService(employeeRepository);
    }

    @Bean
    public GetEmployeeUseCase getEmployeeUseCase(EmployeeRepository employeeRepository) {
        return new GetEmployeeService(employeeRepository);
    }

    @Bean
    public UpdateEmployeeUseCase updateEmployeeUseCase(EmployeeRepository employeeRepository,
                                                       DepartmentRepository departmentRepository,
                                                       TransactionRunner transactionRunner, AuditTrail auditTrail,
                                                       Clock clock, EmployeeProperties employeeProperties) {
        return new UpdateEmployeeService(employeeRepository, departmentRepository, transactionRunner, auditTrail,
            clock, employeeProperties.emailDomain());
    }

    @Bean
    public DeactivateEmployeeUseCase deactivateEmployeeUseCase(EmployeeRepository employeeRepository,
                                                               SessionRepository sessionRepository,
                                                               TransactionRunner transactionRunner,
                                                               AuditTrail auditTrail, Clock clock) {
        return new DeactivateEmployeeService(employeeRepository, sessionRepository, transactionRunner, auditTrail,
            clock);
    }

    @Bean
    public ReactivateEmployeeUseCase reactivateEmployeeUseCase(EmployeeRepository employeeRepository,
                                                               AccountRepository accountRepository,
                                                               TemporaryPasswordGenerator temporaryPasswordGenerator,
                                                               PasswordHasher passwordHasher,
                                                               TransactionRunner transactionRunner,
                                                               AuditTrail auditTrail, Clock clock) {
        return new ReactivateEmployeeService(employeeRepository, accountRepository, temporaryPasswordGenerator,
            passwordHasher, transactionRunner, auditTrail, clock);
    }

    @Bean
    public ResetEmployeePasswordUseCase resetEmployeePasswordUseCase(EmployeeRepository employeeRepository,
                                                                     AccountRepository accountRepository,
                                                                     SessionRepository sessionRepository,
                                                                     TemporaryPasswordGenerator
                                                                         temporaryPasswordGenerator,
                                                                     PasswordHasher passwordHasher,
                                                                     TransactionRunner transactionRunner,
                                                                     AuditTrail auditTrail,
                                                                     Clock clock) {
        return new ResetEmployeePasswordService(employeeRepository, accountRepository, sessionRepository,
            temporaryPasswordGenerator, passwordHasher, transactionRunner, auditTrail, clock);
    }

    @Bean
    public DepartmentQuery departmentQuery(DepartmentRepository departmentRepository) {
        return new DepartmentQueryService(departmentRepository);
    }

    /** Usado a cada requisição pelo conversor do JWT (R002-14). */
    @Bean
    public LoadAuthenticatedUserUseCase loadAuthenticatedUserUseCase(SessionRepository sessionRepository,
                                                                     AccountRepository accountRepository,
                                                                     EmployeeRepository employeeRepository,
                                                                     Clock clock) {
        return new LoadAuthenticatedUserService(sessionRepository, accountRepository, employeeRepository, clock);
    }

    @Bean
    public LoginUseCase loginUseCase(AccountRepository accountRepository, EmployeeRepository employeeRepository,
                                     SessionRepository sessionRepository, PasswordHasher passwordHasher,
                                     RefreshTokenGenerator refreshTokenGenerator, AccessTokenIssuer accessTokenIssuer,
                                     TransactionRunner transactionRunner, Clock clock) {
        return new LoginService(accountRepository, employeeRepository, sessionRepository, passwordHasher,
            refreshTokenGenerator, accessTokenIssuer, transactionRunner, clock);
    }

    @Bean
    public RefreshSessionUseCase refreshSessionUseCase(SessionRepository sessionRepository,
                                                       AccountRepository accountRepository,
                                                       EmployeeRepository employeeRepository,
                                                       RefreshTokenGenerator refreshTokenGenerator,
                                                       AccessTokenIssuer accessTokenIssuer,
                                                       TransactionRunner transactionRunner, Clock clock) {
        return new RefreshSessionService(sessionRepository, accountRepository, employeeRepository,
            refreshTokenGenerator, accessTokenIssuer, transactionRunner, clock);
    }

    @Bean
    public LogoutUseCase logoutUseCase(SessionRepository sessionRepository, Clock clock) {
        return new LogoutService(sessionRepository, clock);
    }

    @Bean
    public ChangePasswordUseCase changePasswordUseCase(AccountRepository accountRepository,
                                                       EmployeeRepository employeeRepository,
                                                       SessionRepository sessionRepository,
                                                       PasswordHasher passwordHasher,
                                                       TransactionRunner transactionRunner, Clock clock) {
        return new ChangePasswordService(accountRepository, employeeRepository, sessionRepository, passwordHasher,
            transactionRunner, clock);
    }

    @Bean
    public CreateFirstAdminUseCase createFirstAdminUseCase(AccountRepository accountRepository,
                                                           EmployeeRepository employeeRepository,
                                                           EmployeeIdGenerator employeeIdGenerator,
                                                           PasswordHasher passwordHasher,
                                                           TransactionRunner transactionRunner, Clock clock) {
        return new CreateFirstAdminService(accountRepository, employeeRepository, employeeIdGenerator,
            passwordHasher, transactionRunner, clock);
    }

    /** Cria o primeiro ADMIN na subida, se ainda não houver nenhum (R002-21). */
    @Bean
    public FirstAdminInitializer firstAdminInitializer(CreateFirstAdminUseCase createFirstAdminUseCase,
                                                       AdminBootstrapProperties adminBootstrapProperties) {
        return new FirstAdminInitializer(createFirstAdminUseCase, adminBootstrapProperties);
    }
}
