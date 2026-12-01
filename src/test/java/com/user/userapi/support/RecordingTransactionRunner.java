package com.user.userapi.support;

import com.user.userapi.application.shared.port.out.TransactionRunner;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * {@link TransactionRunner} falso para testes unitários: executa o bloco na mesma thread e registra a ordem dos
 * eventos ("begin", "commit", "rollback") numa lista que os dublês dos repositórios também podem usar. Assim o teste
 * confere que uma gravação aconteceu dentro da transação e antes da exceção do caso de uso.
 */
public final class RecordingTransactionRunner implements TransactionRunner {

    private final List<String> events = new ArrayList<>();
    private boolean active;

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        if (active) {
            throw new IllegalStateException("Transação aninhada não é esperada nos testes.");
        }
        events.add("begin");
        active = true;
        try {
            T result = work.get();
            events.add("commit");
            return result;
        } catch (RuntimeException e) {
            events.add("rollback");
            throw e;
        } finally {
            active = false;
        }
    }

    /** Registra um evento externo (por exemplo, uma gravação feita por um dublê de repositório). */
    public void record(String event) {
        events.add(event + (active ? "@tx" : "@no-tx"));
    }

    public boolean isActive() {
        return active;
    }

    public List<String> events() {
        return List.copyOf(events);
    }
}
