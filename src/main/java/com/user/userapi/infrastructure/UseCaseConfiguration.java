package com.user.userapi.infrastructure;

import com.user.userapi.application.account.port.in.LoadAuthenticatedUserUseCase;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.SessionRepository;
import com.user.userapi.application.account.service.LoadAuthenticatedUserService;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.DepartmentQuery;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.employee.service.DeactivateEmployeeService;
import com.user.userapi.application.employee.service.DepartmentQueryService;
import com.user.userapi.application.employee.service.ListEmployeesService;
import com.user.userapi.application.employee.service.RegisterEmployeeService;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Monta os serviços simples da aplicação (sem anotações do Spring na camada de aplicação).
 */
@Configuration
@EnableConfigurationProperties(EmployeeProperties.class)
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
                                                           TransactionRunner transactionRunner,
                                                           Clock clock,
                                                           EmployeeProperties employeeProperties) {
        return new RegisterEmployeeService(employeeRepository, accountRepository, departmentRepository,
            employeeIdGenerator, transactionRunner, clock, employeeProperties.emailDomain());
    }

    @Bean
    public ListEmployeesUseCase listEmployeesUseCase(EmployeeRepository employeeRepository) {
        return new ListEmployeesService(employeeRepository);
    }

    @Bean
    public DeactivateEmployeeUseCase deactivateEmployeeUseCase(EmployeeRepository employeeRepository,
                                                               SessionRepository sessionRepository,
                                                               TransactionRunner transactionRunner, Clock clock) {
        return new DeactivateEmployeeService(employeeRepository, sessionRepository, transactionRunner, clock);
    }

    @Bean
    public DepartmentQuery departmentQuery(DepartmentRepository departmentRepository) {
        return new DepartmentQueryService(departmentRepository);
    }

    /** Usado a cada requisição pelo conversor do JWT (R002-14). Os demais serviços de conta entram na T18. */
    @Bean
    public LoadAuthenticatedUserUseCase loadAuthenticatedUserUseCase(SessionRepository sessionRepository,
                                                                     AccountRepository accountRepository,
                                                                     EmployeeRepository employeeRepository,
                                                                     Clock clock) {
        return new LoadAuthenticatedUserService(sessionRepository, accountRepository, employeeRepository, clock);
    }
}
