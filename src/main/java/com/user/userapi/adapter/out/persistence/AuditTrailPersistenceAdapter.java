package com.user.userapi.adapter.out.persistence;

import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.domain.audit.AuditRecord;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link AuditTrail} com Spring Data JPA (R004-03, R004-05). Exige transação já aberta ({@code MANDATORY}): a
 * auditoria nunca é gravada sozinha, fora da transação da operação. O {@code saveAndFlush} faz qualquer violação de
 * restrição aparecer dentro do bloco do {@code TransactionRunner}, desfazendo também a operação de negócio.
 */
@Component
public class AuditTrailPersistenceAdapter implements AuditTrail {

    private final AuditRecordJpaRepository repository;
    private final AuditRecordJpaMapper mapper;

    public AuditTrailPersistenceAdapter(AuditRecordJpaRepository repository, AuditRecordJpaMapper mapper) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(AuditRecord record) {
        Objects.requireNonNull(record, "record");
        repository.saveAndFlush(mapper.toNewEntity(record));
    }
}
