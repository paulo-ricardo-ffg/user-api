package com.user.userapi.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.user.userapi.application.account.FirstAdminConfigurationException;
import com.user.userapi.application.account.port.in.CreateFirstAdminUseCase;
import com.user.userapi.domain.employee.EmployeeId;
import java.util.Arrays;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.DefaultApplicationArguments;

/**
 * T18: o inicializador do primeiro ADMIN registra a funcional criada e nunca a senha (R002-21 CA-02, R002-24 CA-02);
 * não registra nada quando já existe ADMIN (CA-03); a falha do caso de uso não é engolida, para impedir a subida
 * (CA-06). O log é capturado com um {@link ListAppender} do Logback ligado só ao logger da classe.
 */
class FirstAdminInitializerTest {

    /** Senha fictícia, só para procurar vazamento no log. */
    private static final String INITIAL_PASSWORD = "senha-inicial-ficticia-1";

    private final CreateFirstAdminUseCase useCase = mock(CreateFirstAdminUseCase.class);
    private final FirstAdminInitializer initializer =
        new FirstAdminInitializer(useCase, new AdminBootstrapProperties(INITIAL_PASSWORD));

    private final Logger logger = (Logger) LoggerFactory.getLogger(FirstAdminInitializer.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private Level previousLevel;

    @BeforeEach
    void captureLog() {
        previousLevel = logger.getLevel();
        logger.setLevel(Level.INFO);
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

    // R002-21 CA-02: ADMIN criado -> um INFO com a funcional e a orientação, sem a senha
    @Test
    void logsIdNeverPassword() throws Exception {
        when(useCase.createIfAbsent(INITIAL_PASSWORD)).thenReturn(Optional.of(EmployeeId.of("123456789")));

        initializer.run(new DefaultApplicationArguments());

        verify(useCase).createIfAbsent(INITIAL_PASSWORD);
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getLevel()).isEqualTo(Level.INFO);
            assertThat(event.getFormattedMessage()).isEqualTo(
                "Primeiro ADMIN criado. Funcional: 123456789. Faça login com a senha inicial e troque a senha.");
            assertThat(everything(event)).doesNotContain(INITIAL_PASSWORD);
        });
    }

    // R002-21 CA-03: já existe ADMIN -> nada é registrado
    @Test
    void logsNothingWhenAdminExists() throws Exception {
        when(useCase.createIfAbsent(INITIAL_PASSWORD)).thenReturn(Optional.empty());

        initializer.run(new DefaultApplicationArguments());

        verify(useCase).createIfAbsent(INITIAL_PASSWORD);
        assertThat(appender.list).isEmpty();
    }

    // R002-21 CA-06: a exceção do caso de uso sai do runner (o Boot interrompe a subida) e nada é registrado aqui
    @Test
    void configurationFailurePropagates() {
        FirstAdminConfigurationException failure = new FirstAdminConfigurationException(
            "A variável de ambiente APP_SECURITY_ADMIN_INITIAL_PASSWORD é obrigatória enquanto não existir conta ADMIN.");
        when(useCase.createIfAbsent(INITIAL_PASSWORD)).thenThrow(failure);

        assertThatThrownBy(() -> initializer.run(new DefaultApplicationArguments())).isSameAs(failure);
        assertThat(appender.list).isEmpty();
    }

    // Sem senha configurada (propriedade vazia ou ausente), o valor chega ao caso de uso como veio
    @Test
    void passesMissingPasswordToUseCase() throws Exception {
        FirstAdminInitializer withoutPassword = new FirstAdminInitializer(useCase, new AdminBootstrapProperties(null));
        when(useCase.createIfAbsent(null)).thenReturn(Optional.empty());

        withoutPassword.run(new DefaultApplicationArguments());

        verify(useCase).createIfAbsent(null);
    }
}
