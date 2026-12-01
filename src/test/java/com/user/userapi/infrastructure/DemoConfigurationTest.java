package com.user.userapi.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.demo.port.in.SeedDemoDataUseCase;
import com.user.userapi.application.employee.port.out.DepartmentRepository;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.application.shared.port.out.TransactionRunner;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Profile;

/**
 * T12: os beans do perfil {@code demo} só existem com o perfil ativo (R004-07 CA-01, CA-03; R004-10). As portas de
 * saída são dublês: o teste confere só a montagem condicional, sem banco.
 */
class DemoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withUserConfiguration(DemoConfiguration.class)
        .withBean(AccountRepository.class, () -> mock(AccountRepository.class))
        .withBean(EmployeeRepository.class, () -> mock(EmployeeRepository.class))
        .withBean(DepartmentRepository.class, () -> mock(DepartmentRepository.class))
        .withBean(EmployeeIdGenerator.class, () -> mock(EmployeeIdGenerator.class))
        .withBean(PasswordHasher.class, () -> mock(PasswordHasher.class))
        .withBean(TransactionRunner.class, () -> mock(TransactionRunner.class))
        .withBean(Clock.class, Clock::systemUTC)
        .withBean(EmployeeProperties.class, () -> new EmployeeProperties("itau-unibanco.com.br"));

    // R004-07 CA-01, CA-03: sem perfil (ou com outro perfil), nada do demo; com "demo", a carga e o inicializador
    @Test
    void isRestrictedToDemoProfile() {
        assertThat(DemoConfiguration.class.getAnnotation(Profile.class).value()).containsExactly("demo");

        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(SeedDemoDataUseCase.class);
            assertThat(context).doesNotHaveBean(DemoDataInitializer.class);
            assertThat(context).doesNotHaveBean(DemoProperties.class);
        });
        runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("prod")).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(DemoDataInitializer.class);
        });
        runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("demo")).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(SeedDemoDataUseCase.class);
            assertThat(context).hasSingleBean(DemoDataInitializer.class);
            assertThat(context).hasSingleBean(DemoProperties.class);
        });
    }
}
