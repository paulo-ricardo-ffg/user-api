package com.user.userapi.application.audit.port.out;

import com.user.userapi.domain.audit.AuditRecord;

/**
 * Trilha de auditoria (R004-05 CA-02): só gravação. Não há leitura, alteração nem exclusão pela aplicação.
 */
public interface AuditTrail {

    /** Grava o registro na transação em curso; falha se não houver transação aberta. */
    void append(AuditRecord record);
}
