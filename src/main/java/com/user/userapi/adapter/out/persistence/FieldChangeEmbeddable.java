package com.user.userapi.adapter.out.persistence;

import com.user.userapi.domain.audit.AuditedField;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** Uma linha de {@code audit_record_changes}: campo citado, valor anterior e novo (nulos para a senha). */
@Embeddable
public class FieldChangeEmbeddable {

    @Enumerated(EnumType.STRING)
    @Column(name = "field", length = 20, nullable = false, updatable = false)
    private AuditedField field;

    @Column(name = "old_value", length = 254, updatable = false)
    private String oldValue;

    @Column(name = "new_value", length = 254, updatable = false)
    private String newValue;

    /** Exigido pelo JPA. */
    protected FieldChangeEmbeddable() {
    }

    FieldChangeEmbeddable(AuditedField field, String oldValue, String newValue) {
        this.field = field;
        this.oldValue = oldValue;
        this.newValue = newValue;
    }

    public AuditedField getField() {
        return field;
    }

    public String getOldValue() {
        return oldValue;
    }

    public String getNewValue() {
        return newValue;
    }
}
