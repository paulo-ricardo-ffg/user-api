package com.user.userapi.infrastructure;

import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.demo.port.in.SeedDemoDataUseCase;
import com.user.userapi.application.demo.service.SeedDemoDataService;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Beans do perfil {@code demo} (R004-07): o caso de uso da carga e o inicializador. Sem o perfil ativo, nada daqui
 * existe, nem o vínculo de {@link DemoProperties}.
 */
@Configuration(proxyBeanMethods = false)
@Profile(DemoConfiguration.PROFILE)
@EnableConfigurationProperties(DemoProperties.class)
public class DemoConfiguration {

    /** Nome do perfil de demonstração (seção 7.4). */
    public static final String PROFILE = "demo";

    @Bean
    public SeedDemoDataUseCase seedDemoDataUseCase(AccountRepository accountRepository,
                                                   EmployeeRepository employeeRepository,
                                                   DepartmentRepository departmentRepository,
                                                   EmployeeIdGenerator employeeIdGenerator,
                                                   PasswordHasher passwordHasher,
                                                   TransactionRunner transactionRunner, Clock clock,
                                                   EmployeeProperties employeeProperties) {
        return new SeedDemoDataService(accountRepository, employeeRepository, departmentRepository,
            employeeIdGenerator, passwordHasher, transactionRunner, clock, employeeProperties.emailDomain());
    }

    /** Roda antes do inicializador do primeiro ADMIN (Dúvida 7). */
    @Bean
    public DemoDataInitializer demoDataInitializer(SeedDemoDataUseCase seedDemoDataUseCase,
                                                   DemoProperties demoProperties) {
        return new DemoDataInitializer(seedDemoDataUseCase, demoProperties);
    }
}
