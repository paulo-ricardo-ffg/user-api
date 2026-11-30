package com.user.userapi.infrastructure;

import com.user.userapi.application.shared.port.out.TransactionRunner;
import java.util.Objects;
import java.util.function.Supplier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * {@link TransactionRunner} com o {@link TransactionTemplate} do spring-tx (propagação REQUIRED). Exceção de execução
 * lançada pelo bloco desfaz a transação e é relançada sem alteração; retorno normal confirma.
 */
public class SpringTransactionRunner implements TransactionRunner {

    private final TransactionTemplate template;

    public SpringTransactionRunner(PlatformTransactionManager transactionManager) {
        this.template = new TransactionTemplate(Objects.requireNonNull(transactionManager, "transactionManager"));
    }

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        Objects.requireNonNull(work, "work");
        return template.execute(status -> work.get());
    }
}
