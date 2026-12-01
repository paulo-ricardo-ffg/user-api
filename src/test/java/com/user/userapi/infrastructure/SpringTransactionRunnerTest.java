package com.user.userapi.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Contrato do {@link SpringTransactionRunner} com um gerenciador de transações dublê: retorno normal confirma,
 * exceção de execução desfaz e é relançada sem alteração. O efeito no PostgreSQL real fica nos testes de integração.
 */
@ExtendWith(MockitoExtension.class)
class SpringTransactionRunnerTest {

    @Mock
    private PlatformTransactionManager transactionManager;

    private final TransactionStatus status = new SimpleTransactionStatus();
    private SpringTransactionRunner runner;

    @BeforeEach
    void setUp() {
        when(transactionManager.getTransaction(any())).thenReturn(status);
        runner = new SpringTransactionRunner(transactionManager);
    }

    // Bloco que retorna normalmente: uma transação REQUIRED, confirmada, com o valor devolvido
    @Test
    void commitsAndReturnsResult() {
        String result = runner.inTransaction(() -> "ok");

        assertThat(result).isEqualTo("ok");
        ArgumentCaptor<TransactionDefinition> definition = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager).getTransaction(definition.capture());
        assertThat(definition.getValue().getPropagationBehavior())
            .isEqualTo(TransactionDefinition.PROPAGATION_REQUIRED);
        verify(transactionManager).commit(status);
        verify(transactionManager, never()).rollback(any());
    }

    // Exceção de execução no bloco: desfaz e relança a mesma exceção
    @Test
    void rollsBackAndRethrowsOnRuntimeException() {
        IllegalStateException failure = new IllegalStateException("falha simulada");

        assertThatThrownBy(() -> runner.inTransaction(() -> {
            throw failure;
        })).isSameAs(failure);

        verify(transactionManager).rollback(status);
        verify(transactionManager, never()).commit(any());
    }
}
