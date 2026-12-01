package com.user.userapi.domain.audit;

import java.util.Objects;

/**
 * Um campo citado no registro de auditoria, com o valor anterior e o novo (Dúvida 3 do requirements 004).
 * <p>
 * Invariantes: {@link AuditedField#PASSWORD} nunca leva valor (só indica a redefinição; R004-04); os demais campos
 * exigem o valor novo, o anterior só é nulo na criação ({@link #initial}) e os dois são diferentes; nenhum valor passa
 * de {@value #MAX_VALUE_LENGTH} caracteres (o maior campo auditado, o e-mail, tem esse limite na V1).
 */
public record FieldChange(AuditedField field, String oldValue, String newValue) {

    public static final int MAX_VALUE_LENGTH = 254;

    public FieldChange {
        if (field == null) {
            throw new InvalidAuditRecordException("changes.field", "O campo alterado é obrigatório.");
        }
        if (field == AuditedField.PASSWORD) {
            if (oldValue != null || newValue != null) {
                throw new InvalidAuditRecordException("changes.password", "A redefinição de senha não leva valores.");
            }
        } else {
            if (newValue == null) {
                throw new InvalidAuditRecordException("changes.newValue", "O valor novo é obrigatório.");
            }
            if (Objects.equals(oldValue, newValue)) {
                throw new InvalidAuditRecordException("changes.newValue",
                    "O valor novo deve ser diferente do anterior.");
            }
            requireMaxLength(oldValue, "changes.oldValue");
            requireMaxLength(newValue, "changes.newValue");
        }
    }

    /** Mudança de um valor existente para outro (alteração, exclusão, reativação). */
    public static FieldChange of(AuditedField field, String oldValue, String newValue) {
        if (oldValue == null) {
            throw new InvalidAuditRecordException("changes.oldValue",
                "O valor anterior é obrigatório fora da criação.");
        }
        return new FieldChange(field, oldValue, newValue);
    }

    /** Valor inicial de um campo na criação (sem valor anterior). */
    public static FieldChange initial(AuditedField field, String value) {
        return new FieldChange(field, null, value);
    }

    /** Indicação de que a senha foi redefinida, sem valor algum (R004-02 CA-05). */
    public static FieldChange passwordReset() {
        return new FieldChange(AuditedField.PASSWORD, null, null);
    }

    private static void requireMaxLength(String value, String name) {
        if (value != null && value.length() > MAX_VALUE_LENGTH) {
            throw new InvalidAuditRecordException(name,
                "O valor auditado deve ter no máximo " + MAX_VALUE_LENGTH + " caracteres.");
        }
    }
}
