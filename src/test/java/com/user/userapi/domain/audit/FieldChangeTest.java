package com.user.userapi.domain.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** T01: invariantes de {@link FieldChange} (R004-02, R004-04). */
class FieldChangeTest {

    // R004-02 CA-05, R004-04: a redefinição de senha só indica o campo, nunca leva valor
    @Test
    void passwordChangeCarriesNoValues() {
        FieldChange reset = FieldChange.passwordReset();

        assertThat(reset.field()).isEqualTo(AuditedField.PASSWORD);
        assertThat(reset.oldValue()).isNull();
        assertThat(reset.newValue()).isNull();
        assertThatThrownBy(() -> new FieldChange(AuditedField.PASSWORD, null, "x"))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> new FieldChange(AuditedField.PASSWORD, "x", null))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> FieldChange.initial(AuditedField.PASSWORD, "x"))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> FieldChange.of(AuditedField.PASSWORD, "a", "b"))
            .isInstanceOf(InvalidAuditRecordException.class);
    }

    // Design 004: demais campos exigem o valor novo, diferente do anterior; anterior nulo só na criação
    @Test
    void otherFieldsRequireNewValueDifferentFromOld() {
        assertThat(FieldChange.of(AuditedField.NAME, "Ana", "Ana Souza"))
            .isEqualTo(new FieldChange(AuditedField.NAME, "Ana", "Ana Souza"));
        assertThat(FieldChange.initial(AuditedField.ROLE, "COORD").oldValue()).isNull();

        assertThatThrownBy(() -> FieldChange.of(AuditedField.NAME, "Ana", null))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> FieldChange.of(AuditedField.NAME, "Ana", "Ana"))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> FieldChange.of(AuditedField.EMAIL, null, "a@b.c"))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> FieldChange.initial(AuditedField.STATUS, null))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> new FieldChange(null, "a", "b"))
            .isInstanceOf(InvalidAuditRecordException.class);
    }

    // Design 004: nenhum valor passa de 254 caracteres (tamanho das colunas da V5)
    @Test
    void valuesLongerThan254AreRejected() {
        String max = "a".repeat(254);
        String tooLong = "a".repeat(255);

        assertThat(FieldChange.initial(AuditedField.EMAIL, max).newValue()).hasSize(254);
        assertThat(FieldChange.of(AuditedField.EMAIL, max, "b").oldValue()).hasSize(254);
        assertThatThrownBy(() -> FieldChange.initial(AuditedField.EMAIL, tooLong))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> FieldChange.of(AuditedField.EMAIL, tooLong, "b"))
            .isInstanceOf(InvalidAuditRecordException.class);
    }
}
