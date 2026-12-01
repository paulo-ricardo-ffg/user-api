package com.user.userapi.adapter.out.persistence;

import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.audit.FieldChange;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Converte o registro de auditoria do domínio na entidade JPA. Só nesse sentido: a aplicação nunca lê a auditoria.
 */
@Component
public class AuditRecordJpaMapper {

    public AuditRecordJpaEntity toNewEntity(AuditRecord record) {
        List<FieldChangeEmbeddable> changes = record.changes().stream()
            .map(AuditRecordJpaMapper::toEmbeddable)
            .toList();
        return new AuditRecordJpaEntity(record.occurredAt(), record.actor().id().value(), record.actor().type(),
            record.action(), record.target().value(), changes);
    }

    private static FieldChangeEmbeddable toEmbeddable(FieldChange change) {
        return new FieldChangeEmbeddable(change.field(), change.oldValue(), change.newValue());
    }
}
