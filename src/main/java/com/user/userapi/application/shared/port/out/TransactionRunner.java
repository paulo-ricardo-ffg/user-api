package com.user.userapi.application.shared.port.out;

import java.util.function.Supplier;

/**
 * Executa um bloco de trabalho numa única transação. Exceção de execução lançada dentro do bloco desfaz tudo o que
 * ele gravou; por isso, quem precisa confirmar gravações e ainda assim responder com erro devolve um resultado do
 * bloco e só lança a exceção depois que este método retorna (padrão "grava e depois lança").
 */
public interface TransactionRunner {

    <T> T inTransaction(Supplier<T> work);
}
