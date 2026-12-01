package com.user.userapi.domain.employee;

import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Raiz do agregado funcionário. O estado só muda por métodos que revelam a intenção.
 */
public final class Employee {

    public static final int NAME_MIN_LENGTH = 2;
    public static final int NAME_MAX_LENGTH = 100;

    private final EmployeeId id;
    private String name;
    private Email email;
    private Department department;
    private Role role;
    private final Instant createdAt;
    private final Long version;
    private EmployeeStatus status;
    private Instant updatedAt;

    private Employee(EmployeeId id, String name, Email email, Department department, Role role,
                     EmployeeStatus status, Instant createdAt, Instant updatedAt, Long version) {
        this.id = required(id, "id");
        this.name = validName(name);
        this.email = required(email, "email");
        this.department = required(department, "department");
        this.role = required(role, "role");
        this.status = required(status, "status");
        this.createdAt = required(createdAt, "createdAt");
        this.updatedAt = required(updatedAt, "updatedAt");
        this.version = version;
    }

    /**
     * Cadastra um novo funcionário: ACTIVE, as duas datas iguais a {@code now}, ainda não persistido (sem versão).
     */
    public static Employee register(EmployeeId id, String name, Email email, Department department, Role role,
                                    Instant now) {
        return new Employee(id, name, email, department, role, EmployeeStatus.ACTIVE, now, now, null);
    }

    /**
     * Reconstrói um funcionário já persistido, validando de novo as invariantes sem alterar nenhum atributo.
     */
    public static Employee restore(EmployeeId id, String name, Email email, Department department, Role role,
                                   EmployeeStatus status, Instant createdAt, Instant updatedAt, Long version) {
        return new Employee(id, name, email, department, role, status, createdAt, updatedAt, version);
    }

    public void deactivate(Instant now) {
        required(now, "updatedAt");
        if (status == EmployeeStatus.INACTIVE) {
            throw new EmployeeAlreadyInactiveException();
        }
        this.status = EmployeeStatus.INACTIVE;
        this.updatedAt = now;
    }

    /**
     * Troca o nome, com as mesmas regras do cadastro (R001-03): {@code strip}, 2 a 100 caracteres, sem caractere de
     * controle. Só para funcionário ativo.
     */
    public void rename(String newName, Instant now) {
        requireActiveAt(now);
        this.name = validName(newName);
        this.updatedAt = now;
    }

    /** Troca o e-mail (já normalizado pelo {@link Email}). Só para funcionário ativo. */
    public void changeEmail(Email newEmail, Instant now) {
        requireActiveAt(now);
        this.email = required(newEmail, "email");
        this.updatedAt = now;
    }

    /** Transfere o funcionário para outro departamento. Só para funcionário ativo. */
    public void transferTo(Department newDepartment, Instant now) {
        requireActiveAt(now);
        this.department = required(newDepartment, "department");
        this.updatedAt = now;
    }

    /** Muda o cargo. Quem pode mudar para qual cargo é decidido pela política de autorização. */
    public void changeRole(Role newRole, Instant now) {
        requireActiveAt(now);
        this.role = required(newRole, "role");
        this.updatedAt = now;
    }

    /**
     * Reativa um funcionário excluído, mantendo funcional e dados (R003-12 CA-01). Se já estiver ativo, lança
     * {@link EmployeeAlreadyActiveException} (R003-12 CA-03).
     */
    public void reactivate(Instant now) {
        required(now, "updatedAt");
        if (status == EmployeeStatus.ACTIVE) {
            throw new EmployeeAlreadyActiveException();
        }
        this.status = EmployeeStatus.ACTIVE;
        this.updatedAt = now;
    }

    /**
     * Consulta pura: os campos enviados em {@code update} que diferem do valor atual (R003-10 CA-02 a CA-04).
     * O nome é comparado depois do {@code strip} (o que seria gravado); o e-mail, pelo valor normalizado.
     */
    public Set<EmployeeField> changedFields(EmployeeUpdate update) {
        required(update, "update");
        Set<EmployeeField> changed = EnumSet.noneOf(EmployeeField.class);
        if (update.name() != null && !update.name().strip().equals(name)) {
            changed.add(EmployeeField.NAME);
        }
        if (update.email() != null && !update.email().equals(email)) {
            changed.add(EmployeeField.EMAIL);
        }
        if (update.department() != null && !update.department().equals(department)) {
            changed.add(EmployeeField.DEPARTMENT);
        }
        if (update.role() != null && update.role() != role) {
            changed.add(EmployeeField.ROLE);
        }
        return Collections.unmodifiableSet(changed);
    }

    /** Defesa: os métodos de alteração exigem o instante e só valem para funcionário ativo. */
    private void requireActiveAt(Instant now) {
        required(now, "updatedAt");
        if (status == EmployeeStatus.INACTIVE) {
            throw new EmployeeAlreadyInactiveException();
        }
    }

    private static String validName(String name) {
        if (name == null) {
            throw new InvalidEmployeeDataException("name", "O nome é obrigatório.");
        }
        String stripped = name.strip();
        if (stripped.length() < NAME_MIN_LENGTH || stripped.length() > NAME_MAX_LENGTH) {
            throw new InvalidEmployeeDataException("name", "O nome deve ter entre 2 e 100 caracteres.");
        }
        if (containsControlCharacter(stripped)) {
            throw new InvalidEmployeeDataException("name", "O nome não pode conter caracteres de controle.");
        }
        return stripped;
    }

    /** Indica se o texto tem algum caractere de controle ({@code \p{Cc}}), como NUL, tabulação ou quebra de linha. */
    private static boolean containsControlCharacter(String text) {
        return text.chars().anyMatch(c -> Character.getType(c) == Character.CONTROL);
    }

    private static <T> T required(T value, String field) {
        if (value == null) {
            throw new InvalidEmployeeDataException(field, "Campo obrigatório.");
        }
        return value;
    }

    public EmployeeId id() {
        return id;
    }

    public String name() {
        return name;
    }

    public Email email() {
        return email;
    }

    public Department department() {
        return department;
    }

    public Role role() {
        return role;
    }

    public EmployeeStatus status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public Long version() {
        return version;
    }

    public boolean isActive() {
        return status == EmployeeStatus.ACTIVE;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof Employee that && id.equals(that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "Employee[id=" + id.value() + ", status=" + status + "]";
    }
}
