package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.audit.AuditAction;
import com.user.userapi.domain.audit.AuditActor;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.audit.AuditedField;
import com.user.userapi.domain.audit.EmployeeSnapshot;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** T04: conversão do registro de auditoria do domínio para a entidade JPA. */
class AuditRecordJpaMapperTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private final AuditRecordJpaMapper mapper = new AuditRecordJpaMapper();

    // R004-02, R004-05: todos os atributos copiados; mudanças na mesma ordem do domínio; sem id (gerado pelo banco)
    @Test
    void mapsAllFieldsAndKeepsChangeOrder() {
        EmployeeId target = EmployeeId.of("123456789");
        AuditActor actor = new AuditActor(EmployeeId.of("900000001"), AccountType.ADMIN);
        EmployeeSnapshot created = new EmployeeSnapshot(target, "Ana Souza", "ana@itau-unibanco.com.br",
            "Tecnologia", Role.TEAM_MEMBER, EmployeeStatus.ACTIVE);

        AuditRecordJpaEntity entity = mapper.toNewEntity(AuditRecord.employeeCreated(actor, created, NOW));

        assertThat(entity.getId()).isNull();
        assertThat(entity.getOccurredAt()).isEqualTo(NOW);
        assertThat(entity.getActorId()).isEqualTo("900000001");
        assertThat(entity.getActorType()).isEqualTo(AccountType.ADMIN);
        assertThat(entity.getAction()).isEqualTo(AuditAction.EMPLOYEE_CREATED);
        assertThat(entity.getTargetId()).isEqualTo("123456789");
        assertThat(entity.getChanges())
            .extracting(FieldChangeEmbeddable::getField, FieldChangeEmbeddable::getOldValue,
                FieldChangeEmbeddable::getNewValue)
            .containsExactly(
                tuple(AuditedField.NAME, null, "Ana Souza"),
                tuple(AuditedField.EMAIL, null, "ana@itau-unibanco.com.br"),
                tuple(AuditedField.DEPARTMENT, null, "Tecnologia"),
                tuple(AuditedField.ROLE, null, "TEAM_MEMBER"),
                tuple(AuditedField.STATUS, null, "ACTIVE"));

        AuditRecordJpaEntity reset = mapper.toNewEntity(AuditRecord.employeePasswordReset(actor, target, NOW));
        assertThat(reset.getAction()).isEqualTo(AuditAction.EMPLOYEE_PASSWORD_RESET);
        assertThat(reset.getChanges())
            .extracting(FieldChangeEmbeddable::getField, FieldChangeEmbeddable::getOldValue,
                FieldChangeEmbeddable::getNewValue)
            .containsExactly(tuple(AuditedField.PASSWORD, null, null));
    }
}
