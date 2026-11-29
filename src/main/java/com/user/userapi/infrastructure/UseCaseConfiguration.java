package com.user.userapi.infrastructure;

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
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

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
    public RegisterEmployeeUseCase registerEmployeeUseCase(EmployeeRepository employeeRepository,
                                                           DepartmentRepository departmentRepository,
                                                           EmployeeIdGenerator employeeIdGenerator,
                                                           Clock clock,
                                                           EmployeeProperties employeeProperties) {
        return new RegisterEmployeeService(employeeRepository, departmentRepository, employeeIdGenerator, clock,
            employeeProperties.emailDomain());
    }

    @Bean
    public ListEmployeesUseCase listEmployeesUseCase(EmployeeRepository employeeRepository) {
        return new ListEmployeesService(employeeRepository);
    }

    @Bean
    public DeactivateEmployeeUseCase deactivateEmployeeUseCase(EmployeeRepository employeeRepository, Clock clock) {
        return new DeactivateEmployeeService(employeeRepository, clock);
    }

    @Bean
    public DepartmentQuery departmentQuery(DepartmentRepository departmentRepository) {
        return new DepartmentQueryService(departmentRepository);
    }
}
