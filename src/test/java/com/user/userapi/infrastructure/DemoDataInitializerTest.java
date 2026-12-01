package com.user.userapi.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.user.userapi.application.account.port.in.CreateFirstAdminUseCase;
import com.user.userapi.application.demo.DemoConfigurationException;
import com.user.userapi.application.demo.DemoSeedCommand;
import com.user.userapi.application.demo.DemoSeedResult;
import com.user.userapi.application.demo.SeededEmployee;
import com.user.userapi.application.demo.port.in.SeedDemoDataUseCase;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.Role;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;

/**
 * T13: inicializador do perfil {@code demo} (R004-09 a R004-11). O log é capturado com um {@link ListAppender} do
 * Logback ligado só ao logger da classe, em {@code TRACE}, para procurar senhas em qualquer nível.
 */
class DemoDataInitializerTest {

    /** Senhas fictícias, só para procurar vazamento no log. */
    private static final String EMPLOYEE_PASSWORD = "Demo-Senha-Ficticia-Pessoas";
    private static final String ADMIN_PASSWORD = "Demo-Senha-Ficticia-Admin";

    private static final DemoProperties PROPERTIES = new DemoProperties(EMPLOYEE_PASSWORD, ADMIN_PASSWORD,
        List.of(new DemoProperties.Person("Tiago Moreira", "tiago.moreira", "Tecnologia", Role.TEAM_MEMBER),
            new DemoProperties.Person("Mariana Assis", "mariana.assis", "Arquitetura", Role.MANAGER)));

    private static final DemoSeedResult.Seeded SEEDED = new DemoSeedResult.Seeded(List.of(
        new SeededEmployee(EmployeeId.of("111111111"), "Tiago Moreira", Role.TEAM_MEMBER, "Tecnologia"),
        new SeededEmployee(EmployeeId.of("222222222"), "Mariana Assis", Role.MANAGER, "Arquitetura")),
        EmployeeId.of("333333333"));

    private final SeedDemoDataUseCase useCase = mock(SeedDemoDataUseCase.class);
    private final DemoDataInitializer initializer = new DemoDataInitializer(useCase, PROPERTIES);

    private final Logger logger = (Logger) LoggerFactory.getLogger(DemoDataInitializer.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private Level previousLevel;

    @BeforeEach
    void captureLog() {
        previousLevel = logger.getLevel();
        logger.setLevel(Level.TRACE);
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void releaseLog() {
        logger.detachAppender(appender);
        appender.stop();
        logger.setLevel(previousLevel);
    }

    private static String everything(ILoggingEvent event) {
        return event.getFormattedMessage() + " " + event.getMessage() + " "
            + Arrays.toString(event.getArgumentArray());
    }

    private List<String> messagesAt(Level level) {
        return appender.list.stream().filter(event -> event.getLevel() == level)
            .map(ILoggingEvent::getFormattedMessage).toList();
    }

    // R004-10 CA-02: o WARN de perfil ativo vem sempre e primeiro, tanto na carga quanto quando ela é ignorada
    @Test
    void warnsThatDemoProfileIsActive() throws Exception {
        String expected = "Perfil demo ATIVO: cria pessoas e credenciais públicas de demonstração. "
            + "Não use em produção.";
        for (DemoSeedResult result : List.of(SEEDED, new DemoSeedResult.Skipped())) {
            appender.list.clear();
            when(useCase.seedIfEmpty(any())).thenReturn(result);

            initializer.run(new DefaultApplicationArguments());

            assertThat(appender.list.get(0).getLevel()).isEqualTo(Level.WARN);
            assertThat(appender.list.get(0).getFormattedMessage()).isEqualTo(expected);
        }
    }

    // R004-10 CA-02: mesmo com falha na carga, o aviso sai antes, e a exceção impede a subida
    @Test
    void warnsEvenWhenSeedFails() {
        DemoConfigurationException failure = new DemoConfigurationException(
            "A propriedade app.demo.admin-password é obrigatória no perfil demo.");
        when(useCase.seedIfEmpty(any())).thenThrow(failure);

        assertThatThrownBy(() -> initializer.run(new DefaultApplicationArguments())).isSameAs(failure);
        assertThat(messagesAt(Level.WARN)).singleElement().asString().startsWith("Perfil demo ATIVO");
    }

    // R004-09 CA-03: banco não vazio → WARN de carga ignorada; nenhuma pessoa no log
    @Test
    void warnsWhenSeedIsSkipped() throws Exception {
        when(useCase.seedIfEmpty(any())).thenReturn(new DemoSeedResult.Skipped());

        initializer.run(new DefaultApplicationArguments());

        assertThat(messagesAt(Level.WARN)).containsExactly(
            "Perfil demo ATIVO: cria pessoas e credenciais públicas de demonstração. Não use em produção.",
            "Carga do perfil demo ignorada: o banco não está vazio.");
        assertThat(messagesAt(Level.INFO)).isEmpty();
    }

    // R004-11 CA-01: um INFO por pessoa com funcional, nome, cargo e departamento
    @Test
    void logsIdRoleAndDepartmentOfEachPerson() throws Exception {
        when(useCase.seedIfEmpty(any())).thenReturn(SEEDED);

        initializer.run(new DefaultApplicationArguments());

        assertThat(messagesAt(Level.INFO)).startsWith(
            "Demo: funcional 111111111 | Tiago Moreira | TEAM_MEMBER | Tecnologia",
            "Demo: funcional 222222222 | Mariana Assis | MANAGER | Arquitetura");
        assertThat(messagesAt(Level.WARN)).noneMatch(message -> message.contains("ignorada"));
    }

    // R004-11 CA-01: INFO com a funcional do ADMIN de demonstração, depois das pessoas
    @Test
    void logsDemoAdminId() throws Exception {
        when(useCase.seedIfEmpty(any())).thenReturn(SEEDED);

        initializer.run(new DefaultApplicationArguments());

        List<String> info = messagesAt(Level.INFO);
        assertThat(info).hasSize(3);
        assertThat(info.get(2)).isEqualTo("Demo: ADMIN de demonstração, funcional 333333333");
    }

    // R004-11 CA-02: as senhas chegam ao caso de uso, mas não aparecem no log em nível nenhum
    @Test
    void neverLogsPasswords() throws Exception {
        ArgumentCaptor<DemoSeedCommand> command = ArgumentCaptor.forClass(DemoSeedCommand.class);
        when(useCase.seedIfEmpty(command.capture())).thenReturn(SEEDED);

        initializer.run(new DefaultApplicationArguments());

        assertThat(command.getValue().employeePassword()).isEqualTo(EMPLOYEE_PASSWORD);
        assertThat(command.getValue().adminPassword()).isEqualTo(ADMIN_PASSWORD);
        assertThat(appender.list).isNotEmpty().allSatisfy(event -> assertThat(everything(event))
            .doesNotContain(EMPLOYEE_PASSWORD)
            .doesNotContain(ADMIN_PASSWORD));
    }

    // Dúvida 7 (design 004): a carga roda antes do primeiro ADMIN; o SpringApplication ordena os runners pelo Ordered
    @Test
    void runsBeforeFirstAdminInitializer() {
        FirstAdminInitializer firstAdmin = new FirstAdminInitializer(mock(CreateFirstAdminUseCase.class),
            new AdminBootstrapProperties(null));

        assertThat(initializer.getOrder()).isEqualTo(DemoDataInitializer.ORDER).isZero();
        assertThat(firstAdmin.getOrder()).isEqualTo(FirstAdminInitializer.ORDER).isEqualTo(100);
        assertThat(initializer.getOrder()).isLessThan(firstAdmin.getOrder());

        // Mesmo comparador que o SpringApplication#callRunners usa quando a fábrica não define outro
        List<ApplicationRunner> runners = new ArrayList<>(List.of(firstAdmin, initializer));
        runners.sort(AnnotationAwareOrderComparator.INSTANCE);
        assertThat(runners).containsExactly(initializer, firstAdmin);
    }
}
