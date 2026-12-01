package com.user.userapi.support;

import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.domain.audit.AuditRecord;
import java.util.ArrayList;
import java.util.List;

/**
 * {@link AuditTrail} falso para testes unitários: guarda os registros recebidos e anota {@code audit@tx} ou
 * {@code audit@no-tx} na lista de eventos do {@link RecordingTransactionRunner}, para o teste conferir que a auditoria
 * aconteceu dentro da transação e depois das escritas de negócio.
 */
public final class RecordingAuditTrail implements AuditTrail {

    private final RecordingTransactionRunner transactionRunner;
    private final List<AuditRecord> records = new ArrayList<>();

    public RecordingAuditTrail(RecordingTransactionRunner transactionRunner) {
        this.transactionRunner = transactionRunner;
    }

    @Override
    public void append(AuditRecord record) {
        records.add(record);
        transactionRunner.record("audit");
    }

    public List<AuditRecord> records() {
        return List.copyOf(records);
    }

    /** O único registro gravado; falha se houver zero ou mais de um. */
    public AuditRecord single() {
        if (records.size() != 1) {
            throw new AssertionError("Esperado exatamente um registro de auditoria, havia " + records.size());
        }
        return records.get(0);
    }
}
