package com.user.userapi.domain.audit;

import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Registro imutável de uma operação auditável (R004-01, R004-02): ator (funcional e tipo), ação, alvo (funcional),
 * instante e campos citados. Só nasce pelas fábricas com intenção, uma por ação; não há método de alteração.
 * <p>
 * Sem segredos por construção (R004-04 CA-03): nenhum atributo guarda senha, hash ou token, e a redefinição de senha
 * aparece só como {@link FieldChange#passwordReset()}.
 */
public final class AuditRecord {

    private final AuditActor actor;
    private final AuditAction action;
    private final EmployeeId target;
    private final Instant occurredAt;
    private final List<FieldChange> changes;

    private AuditRecord(AuditActor actor, AuditAction action, EmployeeId target, Instant occurredAt,
                        List<FieldChange> changes) {
        this.actor = required(actor, "actor");
        this.action = required(action, "action");
        this.target = required(target, "target");
        this.occurredAt = required(occurredAt, "occurredAt");
        this.changes = validChanges(changes);
    }

    /** Criação: valores iniciais de nome, e-mail, departamento, cargo e situação (R004-02 CA-03). */
    public static AuditRecord employeeCreated(AuditActor actor, EmployeeSnapshot created, Instant now) {
        required(created, "created");
        return new AuditRecord(actor, AuditAction.EMPLOYEE_CREATED, created.id(), now, List.of(
            FieldChange.initial(AuditedField.NAME, created.name()),
            FieldChange.initial(AuditedField.EMAIL, created.email()),
            FieldChange.initial(AuditedField.DEPARTMENT, created.department()),
            FieldChange.initial(AuditedField.ROLE, created.role().name()),
            FieldChange.initial(AuditedField.STATUS, created.status().name())));
    }

    /**
     * Alteração: só os campos com valor diferente entre as duas fotos, com anterior e novo (R004-02 CA-02). Fotos de
     * funcionários diferentes ou sem diferença são rejeitadas (defesa do R004-06 CA-03: {@code PATCH} sem mudança não
     * grava).
     */
    public static AuditRecord employeeUpdated(AuditActor actor, EmployeeSnapshot before, EmployeeSnapshot after,
                                              Instant now) {
        required(before, "before");
        required(after, "after");
        if (!before.id().equals(after.id())) {
            throw new InvalidAuditRecordException("target", "As fotos devem ser do mesmo funcionário.");
        }
        List<FieldChange> changes = new ArrayList<>();
        addIfDifferent(changes, AuditedField.NAME, before.name(), after.name());
        addIfDifferent(changes, AuditedField.EMAIL, before.email(), after.email());
        addIfDifferent(changes, AuditedField.DEPARTMENT, before.department(), after.department());
        addIfDifferent(changes, AuditedField.ROLE, before.role().name(), after.role().name());
        if (changes.isEmpty()) {
            throw new InvalidAuditRecordException("changes", "Uma alteração sem diferença não é auditada.");
        }
        return new AuditRecord(actor, AuditAction.EMPLOYEE_UPDATED, before.id(), now, changes);
    }

    /** Exclusão lógica: situação de {@code ACTIVE} para {@code INACTIVE} (R004-02 CA-04). */
    public static AuditRecord employeeDeleted(AuditActor actor, EmployeeId target, Instant now) {
        return new AuditRecord(actor, AuditAction.EMPLOYEE_DELETED, target, now,
            List.of(statusChange(EmployeeStatus.ACTIVE, EmployeeStatus.INACTIVE)));
    }

    /** Reativação: situação de {@code INACTIVE} para {@code ACTIVE} (R004-02 CA-04; Dúvida 2 do design = A). */
    public static AuditRecord employeeReactivated(AuditActor actor, EmployeeId target, Instant now) {
        return new AuditRecord(actor, AuditAction.EMPLOYEE_REACTIVATED, target, now,
            List.of(statusChange(EmployeeStatus.INACTIVE, EmployeeStatus.ACTIVE)));
    }

    /** Redefinição de senha: só a indicação, sem valor (R004-02 CA-05). */
    public static AuditRecord employeePasswordReset(AuditActor actor, EmployeeId target, Instant now) {
        return new AuditRecord(actor, AuditAction.EMPLOYEE_PASSWORD_RESET, target, now,
            List.of(FieldChange.passwordReset()));
    }

    private static FieldChange statusChange(EmployeeStatus from, EmployeeStatus to) {
        return FieldChange.of(AuditedField.STATUS, from.name(), to.name());
    }

    private static void addIfDifferent(List<FieldChange> changes, AuditedField field, String before, String after) {
        if (!Objects.equals(before, after)) {
            changes.add(FieldChange.of(field, before, after));
        }
    }

    private static List<FieldChange> validChanges(List<FieldChange> changes) {
        if (changes == null || changes.isEmpty()) {
            throw new InvalidAuditRecordException("changes", "O registro exige ao menos um campo.");
        }
        Set<AuditedField> seen = EnumSet.noneOf(AuditedField.class);
        for (FieldChange change : changes) {
            if (change == null) {
                throw new InvalidAuditRecordException("changes", "Campo nulo no registro.");
            }
            if (!seen.add(change.field())) {
                throw new InvalidAuditRecordException("changes", "Campo repetido no registro.");
            }
        }
        return List.copyOf(changes);
    }

    private static <T> T required(T value, String field) {
        if (value == null) {
            throw new InvalidAuditRecordException(field, "Atributo obrigatório do registro de auditoria.");
        }
        return value;
    }

    public AuditActor actor() {
        return actor;
    }

    public AuditAction action() {
        return action;
    }

    public EmployeeId target() {
        return target;
    }

    public Instant occurredAt() {
        return occurredAt;
    }

    /** Lista imutável, na ordem em que os campos foram registrados. */
    public List<FieldChange> changes() {
        return changes;
    }

    /** Só ação, ator e alvo: nada de nome ou e-mail (dados pessoais) em log por acidente. */
    @Override
    public String toString() {
        return "AuditRecord[action=" + action + ", actor=" + actor.id().value() + "/" + actor.type()
            + ", target=" + target.value() + "]";
    }
}
