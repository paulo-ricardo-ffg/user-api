package com.user.userapi.domain.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** T01: fábricas, invariantes e ausência de segredos do registro de auditoria (R004-02, R004-04, R004-06). */
class AuditRecordTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final EmployeeId TARGET = EmployeeId.of("123456789");
    private static final AuditActor COORD = new AuditActor(EmployeeId.of("200000001"), AccountType.EMPLOYEE);
    private static final AuditActor ADMIN = new AuditActor(EmployeeId.of("900000001"), AccountType.ADMIN);
    private static final String DOMAIN = "itau-unibanco.com.br";

    private static EmployeeSnapshot snapshot(String name, String email, String department, Role role) {
        return new EmployeeSnapshot(TARGET, name, email, department, role, EmployeeStatus.ACTIVE);
    }

    private static final EmployeeSnapshot ANA =
        snapshot("Ana Souza", "ana@" + DOMAIN, "Tecnologia", Role.TEAM_MEMBER);

    // R004-02 CA-03: a criação registra os valores iniciais dos cinco campos, sem valor anterior
    @Test
    void creationRecordsInitialValuesOfFiveFields() {
        AuditRecord record = AuditRecord.employeeCreated(COORD, ANA, NOW);

        assertThat(record.action()).isEqualTo(AuditAction.EMPLOYEE_CREATED);
        assertThat(record.actor()).isEqualTo(COORD);
        assertThat(record.target()).isEqualTo(TARGET);
        assertThat(record.occurredAt()).isEqualTo(NOW);
        assertThat(record.changes()).containsExactly(
            FieldChange.initial(AuditedField.NAME, "Ana Souza"),
            FieldChange.initial(AuditedField.EMAIL, "ana@" + DOMAIN),
            FieldChange.initial(AuditedField.DEPARTMENT, "Tecnologia"),
            FieldChange.initial(AuditedField.ROLE, "TEAM_MEMBER"),
            FieldChange.initial(AuditedField.STATUS, "ACTIVE"));
    }

    // R004-02 CA-02: só os campos diferentes, com anterior e novo; cargo igual não aparece
    @Test
    void updateRecordsOnlyDifferingFieldsWithOldAndNew() {
        EmployeeSnapshot after = snapshot("Ana Lima", "ana@" + DOMAIN, "Arquitetura", Role.TEAM_MEMBER);

        AuditRecord record = AuditRecord.employeeUpdated(COORD, ANA, after, NOW);

        assertThat(record.action()).isEqualTo(AuditAction.EMPLOYEE_UPDATED);
        assertThat(record.target()).isEqualTo(TARGET);
        assertThat(record.changes()).containsExactly(
            FieldChange.of(AuditedField.NAME, "Ana Souza", "Ana Lima"),
            FieldChange.of(AuditedField.DEPARTMENT, "Tecnologia", "Arquitetura"));

        AuditRecord emailAndRole = AuditRecord.employeeUpdated(COORD, ANA,
            snapshot("Ana Souza", "ana.nova@" + DOMAIN, "Tecnologia", Role.COORD), NOW);
        assertThat(emailAndRole.changes()).containsExactly(
            FieldChange.of(AuditedField.EMAIL, "ana@" + DOMAIN, "ana.nova@" + DOMAIN),
            FieldChange.of(AuditedField.ROLE, "TEAM_MEMBER", "COORD"));
    }

    // R004-06 CA-03 (defesa): alteração sem diferença não gera registro
    @Test
    void updateWithoutDifferenceIsRejected() {
        assertThatThrownBy(() -> AuditRecord.employeeUpdated(COORD, ANA,
            snapshot("Ana Souza", "ana@" + DOMAIN, "Tecnologia", Role.TEAM_MEMBER), NOW))
            .isInstanceOf(InvalidAuditRecordException.class);
    }

    // Design 004: fotos de funcionários diferentes são erro de programação
    @Test
    void updateWithDifferentIdsIsRejected() {
        EmployeeSnapshot other = new EmployeeSnapshot(EmployeeId.of("987654321"), "Ana Lima", "ana@" + DOMAIN,
            "Tecnologia", Role.TEAM_MEMBER, EmployeeStatus.ACTIVE);

        assertThatThrownBy(() -> AuditRecord.employeeUpdated(COORD, ANA, other, NOW))
            .isInstanceOf(InvalidAuditRecordException.class);
    }

    // R004-02 CA-04: exclusão é STATUS de ACTIVE para INACTIVE
    @Test
    void deletionRecordsStatusActiveToInactive() {
        AuditRecord record = AuditRecord.employeeDeleted(COORD, TARGET, NOW);

        assertThat(record.action()).isEqualTo(AuditAction.EMPLOYEE_DELETED);
        assertThat(record.changes()).containsExactly(FieldChange.of(AuditedField.STATUS, "ACTIVE", "INACTIVE"));
    }

    // R004-02 CA-04 (Dúvida 2 do design = A): reativação é só STATUS de INACTIVE para ACTIVE
    @Test
    void reactivationRecordsStatusInactiveToActive() {
        AuditRecord record = AuditRecord.employeeReactivated(ADMIN, TARGET, NOW);

        assertThat(record.action()).isEqualTo(AuditAction.EMPLOYEE_REACTIVATED);
        assertThat(record.changes()).containsExactly(FieldChange.of(AuditedField.STATUS, "INACTIVE", "ACTIVE"));
    }

    // R004-02 CA-05: a redefinição só indica PASSWORD, sem valor
    @Test
    void passwordResetRecordsIndicatorWithoutValues() {
        AuditRecord record = AuditRecord.employeePasswordReset(ADMIN, TARGET, NOW);

        assertThat(record.action()).isEqualTo(AuditAction.EMPLOYEE_PASSWORD_RESET);
        assertThat(record.actor().type()).isEqualTo(AccountType.ADMIN);
        assertThat(record.changes()).containsExactly(new FieldChange(AuditedField.PASSWORD, null, null));
    }

    // R004-02 CA-01: ator, ação, alvo e instante são obrigatórios
    @Test
    void requiresActorActionTargetAndInstant() {
        assertThatThrownBy(() -> AuditRecord.employeeDeleted(null, TARGET, NOW))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> AuditRecord.employeeDeleted(COORD, null, NOW))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> AuditRecord.employeeDeleted(COORD, TARGET, null))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> AuditRecord.employeeCreated(COORD, null, NOW))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> AuditRecord.employeeUpdated(COORD, ANA, null, NOW))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> new AuditActor(null, AccountType.ADMIN))
            .isInstanceOf(InvalidAuditRecordException.class);
        assertThatThrownBy(() -> new AuditActor(TARGET, null))
            .isInstanceOf(InvalidAuditRecordException.class);
        // A ação é fixada pela fábrica: não há como criar registro sem ela.
        assertThat(Arrays.stream(AuditRecord.class.getDeclaredConstructors()))
            .allSatisfy(constructor -> assertThat(Modifier.isPrivate(constructor.getModifiers())).isTrue());
    }

    // Design 004: a lista de mudanças é cópia imutável
    @Test
    void changesAreImmutableCopy() {
        AuditRecord record = AuditRecord.employeeCreated(COORD, ANA, NOW);
        List<FieldChange> changes = record.changes();

        assertThatThrownBy(() -> changes.add(FieldChange.passwordReset()))
            .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(changes::clear).isInstanceOf(UnsupportedOperationException.class);
        assertThat(record.changes()).hasSize(5);
        assertThat(Arrays.stream(AuditRecord.class.getDeclaredFields())
            .filter(field -> !field.isSynthetic()))
            .allSatisfy(field -> assertThat(Modifier.isFinal(field.getModifiers())).as(field.getName()).isTrue());
    }

    // R004-04 CA-03: nenhum tipo do registro tem campo de senha, hash ou token
    @Test
    void hasNoSecretFields() {
        for (Class<?> type : List.of(AuditRecord.class, AuditActor.class, FieldChange.class,
            EmployeeSnapshot.class)) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                String name = field.getName().toLowerCase(Locale.ROOT);
                String typeName = field.getType().getSimpleName().toLowerCase(Locale.ROOT);
                assertThat(name).as("%s.%s", type.getSimpleName(), field.getName())
                    .doesNotContain("password", "hash", "token", "secret");
                assertThat(typeName).as("%s.%s", type.getSimpleName(), field.getName())
                    .doesNotContain("password", "hash", "token", "secret");
            }
        }
    }

    // R004-04 CA-03, design 004: toString só com ação, ator e alvo (sem nome, e-mail ou valores)
    @Test
    void toStringShowsOnlyActionActorAndTarget() {
        AuditRecord record = AuditRecord.employeeCreated(COORD, ANA, NOW);

        assertThat(record.toString())
            .contains("EMPLOYEE_CREATED", "200000001", "EMPLOYEE", "123456789")
            .doesNotContain("Ana", "ana@", "Tecnologia", "TEAM_MEMBER", "ACTIVE", "2026");
    }
}
