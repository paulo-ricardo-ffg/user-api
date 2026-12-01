package com.user.userapi.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repositório interno do {@link AuditTrailPersistenceAdapter}. A restrição "só inserir" é da porta
 * {@code AuditTrail}; este repositório não é usado por mais ninguém.
 */
public interface AuditRecordJpaRepository extends JpaRepository<AuditRecordJpaEntity, Long> {
}
