package com.user.userapi.domain.authorization;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.EmployeeUpdate;
import com.user.userapi.domain.employee.Role;
import java.time.Instant;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Matriz de permissões do R003-17 (CA-01), com os valores esperados <b>digitados</b> a partir da tabela do
 * requirements da spec 003 e da seção 5 do prompt mestre, nunca derivados da política.
 * <p>
 * Atores: {@code TM_T}, {@code COORD_T}, {@code MGR_T} (departamento Tecnologia) e {@code ADMIN}.
 * Alvos: {@code SELF} (o próprio ator; não se aplica ao ADMIN), {@code TM_T} (um TEAM_MEMBER de Tecnologia que não é o
 * ator), {@code TM_A}, {@code COORD_T} (um COORD de Tecnologia que não é o ator), {@code COORD_A} e {@code MGR_A}.
 * Esperado: {@code ALLOWED}, {@code FORBIDDEN} (403) ou {@code NOT_VISIBLE} (404). Na reativação de alvo ativo,
 * {@code ALLOWED} vira 409 na application.
 * <p>
 * Os testes rodam sem Spring (R003-01 CA-02).
 */
class EmployeeAccessPolicyMatrixTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final Department TECNOLOGIA = new Department("Tecnologia");
    private static final Department ARQUITETURA = new Department("Arquitetura");

    /** Pessoas do cenário (funcionais fictícias). */
    private enum Person {
        TM_T("100000001", Role.TEAM_MEMBER, TECNOLOGIA),
        OTHER_TM_T("100000002", Role.TEAM_MEMBER, TECNOLOGIA),
        TM_A("100000003", Role.TEAM_MEMBER, ARQUITETURA),
        COORD_T("100000004", Role.COORD, TECNOLOGIA),
        OTHER_COORD_T("100000005", Role.COORD, TECNOLOGIA),
        COORD_A("100000006", Role.COORD, ARQUITETURA),
        MGR_T("100000007", Role.MANAGER, TECNOLOGIA),
        MGR_A("100000008", Role.MANAGER, ARQUITETURA);

        final String id;
        final Role role;
        final Department department;

        Person(String id, Role role, Department department) {
            this.id = id;
            this.role = role;
            this.department = department;
        }
    }

    private static final EmployeeId ADMIN_ID = EmployeeId.of("900000001");

    private static Actor actor(String name) {
        return switch (name) {
            case "ADMIN" -> Actor.admin(ADMIN_ID);
            case "TM_T" -> employeeActor(Person.TM_T);
            case "COORD_T" -> employeeActor(Person.COORD_T);
            case "MGR_T" -> employeeActor(Person.MGR_T);
            default -> throw new IllegalArgumentException("ator desconhecido: " + name);
        };
    }

    private static Actor employeeActor(Person person) {
        return Actor.employee(EmployeeId.of(person.id), person.role, person.department);
    }

    private static Person targetPerson(String actorName, String target) {
        return switch (target) {
            case "SELF" -> Person.valueOf(actorName);
            case "TM_T" -> Person.OTHER_TM_T;
            case "TM_A" -> Person.TM_A;
            case "COORD_T" -> Person.OTHER_COORD_T;
            case "COORD_A" -> Person.COORD_A;
            case "MGR_A" -> Person.MGR_A;
            default -> throw new IllegalArgumentException("alvo desconhecido: " + target);
        };
    }

    private static Employee target(String actorName, String target, EmployeeStatus status) {
        Person person = targetPerson(actorName, target);
        return Employee.restore(EmployeeId.of(person.id), "Pessoa " + person.name(),
            Email.of(person.name().toLowerCase().replace('_', '.') + "@" + DOMAIN, DOMAIN),
            person.department, person.role, status, NOW, NOW, 0L);
    }

    private static Department otherDepartment(Department department) {
        return department.equals(TECNOLOGIA) ? ARQUITETURA : TECNOLOGIA;
    }

    // R003-02, R003-05: consultar por id (alvo ativo e inativo)
    @ParameterizedTest(name = "{0} vê {1} ({2}) → {3}")
    @CsvSource({
        // TM_T: vê só a si mesmo
        "TM_T,    SELF,    ACTIVE, ALLOWED",
        "TM_T,    TM_T,    ACTIVE, NOT_VISIBLE",
        "TM_T,    TM_A,    ACTIVE, NOT_VISIBLE",
        "TM_T,    COORD_T, ACTIVE, NOT_VISIBLE",
        "TM_T,    COORD_A, ACTIVE, NOT_VISIBLE",
        "TM_T,    MGR_A,   ACTIVE, NOT_VISIBLE",
        // COORD_T: a si mesmo e os TEAM_MEMBER de Tecnologia
        "COORD_T, SELF,    ACTIVE, ALLOWED",
        "COORD_T, TM_T,    ACTIVE, ALLOWED",
        "COORD_T, TM_A,    ACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_T, ACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_A, ACTIVE, NOT_VISIBLE",
        "COORD_T, MGR_A,   ACTIVE, NOT_VISIBLE",
        // MGR_T: todos
        "MGR_T,   SELF,    ACTIVE, ALLOWED",
        "MGR_T,   TM_T,    ACTIVE, ALLOWED",
        "MGR_T,   TM_A,    ACTIVE, ALLOWED",
        "MGR_T,   COORD_T, ACTIVE, ALLOWED",
        "MGR_T,   COORD_A, ACTIVE, ALLOWED",
        "MGR_T,   MGR_A,   ACTIVE, ALLOWED",
        // ADMIN: todos
        "ADMIN,   TM_T,    ACTIVE, ALLOWED",
        "ADMIN,   TM_A,    ACTIVE, ALLOWED",
        "ADMIN,   COORD_T, ACTIVE, ALLOWED",
        "ADMIN,   COORD_A, ACTIVE, ALLOWED",
        "ADMIN,   MGR_A,   ACTIVE, ALLOWED",
        // Inativos: 404 para todos (R003-02 CA-05)
        "TM_T,    TM_T,    INACTIVE, NOT_VISIBLE",
        "COORD_T, TM_T,    INACTIVE, NOT_VISIBLE",
        "COORD_T, TM_A,    INACTIVE, NOT_VISIBLE",
        "MGR_T,   TM_T,    INACTIVE, NOT_VISIBLE",
        "MGR_T,   TM_A,    INACTIVE, NOT_VISIBLE",
        "MGR_T,   COORD_T, INACTIVE, NOT_VISIBLE",
        "MGR_T,   COORD_A, INACTIVE, NOT_VISIBLE",
        "MGR_T,   MGR_A,   INACTIVE, NOT_VISIBLE",
        "ADMIN,   TM_T,    INACTIVE, NOT_VISIBLE",
        "ADMIN,   TM_A,    INACTIVE, NOT_VISIBLE",
        "ADMIN,   COORD_T, INACTIVE, NOT_VISIBLE",
        "ADMIN,   COORD_A, INACTIVE, NOT_VISIBLE",
        "ADMIN,   MGR_A,   INACTIVE, NOT_VISIBLE"
    })
    void viewMatrix(String actor, String target, EmployeeStatus status, AccessDecision expected) {
        assertThat(EmployeeAccessPolicy.decideView(actor(actor), target(actor, target, status))).isEqualTo(expected);
    }

    // R003-06: tabela de criação (COORD e MANAGER testados nos dois departamentos: "qualquer departamento")
    @ParameterizedTest(name = "{0} cria {1} em {2} → {3}")
    @CsvSource({
        "TM_T,    TEAM_MEMBER, Tecnologia,  FORBIDDEN",
        "TM_T,    TEAM_MEMBER, Arquitetura, FORBIDDEN",
        "TM_T,    COORD,       Tecnologia,  FORBIDDEN",
        "TM_T,    COORD,       Arquitetura, FORBIDDEN",
        "TM_T,    MANAGER,     Tecnologia,  FORBIDDEN",
        "TM_T,    MANAGER,     Arquitetura, FORBIDDEN",
        "COORD_T, TEAM_MEMBER, Tecnologia,  ALLOWED",
        "COORD_T, TEAM_MEMBER, Arquitetura, FORBIDDEN",
        "COORD_T, COORD,       Tecnologia,  FORBIDDEN",
        "COORD_T, COORD,       Arquitetura, FORBIDDEN",
        "COORD_T, MANAGER,     Tecnologia,  FORBIDDEN",
        "COORD_T, MANAGER,     Arquitetura, FORBIDDEN",
        "MGR_T,   TEAM_MEMBER, Tecnologia,  ALLOWED",
        "MGR_T,   TEAM_MEMBER, Arquitetura, ALLOWED",
        "MGR_T,   COORD,       Tecnologia,  ALLOWED",
        "MGR_T,   COORD,       Arquitetura, ALLOWED",
        "MGR_T,   MANAGER,     Tecnologia,  FORBIDDEN",
        "MGR_T,   MANAGER,     Arquitetura, FORBIDDEN",
        "ADMIN,   TEAM_MEMBER, Tecnologia,  ALLOWED",
        "ADMIN,   TEAM_MEMBER, Arquitetura, ALLOWED",
        "ADMIN,   COORD,       Tecnologia,  ALLOWED",
        "ADMIN,   COORD,       Arquitetura, ALLOWED",
        "ADMIN,   MANAGER,     Tecnologia,  ALLOWED",
        "ADMIN,   MANAGER,     Arquitetura, ALLOWED"
    })
    void createMatrix(String actor, Role role, String department, AccessDecision expected) {
        assertThat(EmployeeAccessPolicy.decideCreate(actor(actor), role, new Department(department)))
            .isEqualTo(expected);
    }

    /**
     * R003-09, R003-10: alteração de um único campo (ou de nenhum, em {@code SAME_VALUES}). {@code newRole} só é usado
     * em {@code ROLE}. Nome e e-mail seguem a mesma regra; departamento vai para o outro departamento.
     */
    @ParameterizedTest(name = "{0} altera {2} de {1} ({4}) para {3} → {5}")
    @CsvSource({
        // ---- TM_T: autoedição nada; ninguém mais é visível
        "TM_T,    SELF,    NAME,        ,            ACTIVE, FORBIDDEN",
        "TM_T,    SELF,    EMAIL,       ,            ACTIVE, FORBIDDEN",
        "TM_T,    SELF,    DEPARTMENT,  ,            ACTIVE, FORBIDDEN",
        "TM_T,    SELF,    ROLE,        COORD,       ACTIVE, FORBIDDEN",
        "TM_T,    SELF,    ROLE,        MANAGER,     ACTIVE, FORBIDDEN",
        "TM_T,    SELF,    SAME_VALUES, ,            ACTIVE, FORBIDDEN",
        "TM_T,    TM_T,    NAME,        ,            ACTIVE, NOT_VISIBLE",
        "TM_T,    TM_T,    SAME_VALUES, ,            ACTIVE, NOT_VISIBLE",
        "TM_T,    TM_A,    NAME,        ,            ACTIVE, NOT_VISIBLE",
        "TM_T,    COORD_T, EMAIL,       ,            ACTIVE, NOT_VISIBLE",
        "TM_T,    COORD_A, DEPARTMENT,  ,            ACTIVE, NOT_VISIBLE",
        "TM_T,    MGR_A,   ROLE,        COORD,       ACTIVE, NOT_VISIBLE",
        // ---- COORD_T: autoedição nome e e-mail; gerencia TEAM_MEMBER de Tecnologia, sem transferir nem mudar cargo
        "COORD_T, SELF,    NAME,        ,            ACTIVE, ALLOWED",
        "COORD_T, SELF,    EMAIL,       ,            ACTIVE, ALLOWED",
        "COORD_T, SELF,    DEPARTMENT,  ,            ACTIVE, FORBIDDEN",
        "COORD_T, SELF,    ROLE,        TEAM_MEMBER, ACTIVE, FORBIDDEN",
        "COORD_T, SELF,    ROLE,        MANAGER,     ACTIVE, FORBIDDEN",
        "COORD_T, SELF,    SAME_VALUES, ,            ACTIVE, ALLOWED",
        "COORD_T, TM_T,    NAME,        ,            ACTIVE, ALLOWED",
        "COORD_T, TM_T,    EMAIL,       ,            ACTIVE, ALLOWED",
        "COORD_T, TM_T,    DEPARTMENT,  ,            ACTIVE, FORBIDDEN",
        "COORD_T, TM_T,    ROLE,        COORD,       ACTIVE, FORBIDDEN",
        "COORD_T, TM_T,    ROLE,        MANAGER,     ACTIVE, FORBIDDEN",
        "COORD_T, TM_T,    SAME_VALUES, ,            ACTIVE, ALLOWED",
        "COORD_T, TM_A,    NAME,        ,            ACTIVE, NOT_VISIBLE",
        "COORD_T, TM_A,    SAME_VALUES, ,            ACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_T, NAME,        ,            ACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_T, ROLE,        TEAM_MEMBER, ACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_A, EMAIL,       ,            ACTIVE, NOT_VISIBLE",
        "COORD_T, MGR_A,   DEPARTMENT,  ,            ACTIVE, NOT_VISIBLE",
        // ---- MGR_T: autoedição nome, e-mail e departamento; gerencia TEAM_MEMBER e COORD; não gerencia MANAGER
        "MGR_T,   SELF,    NAME,        ,            ACTIVE, ALLOWED",
        "MGR_T,   SELF,    EMAIL,       ,            ACTIVE, ALLOWED",
        "MGR_T,   SELF,    DEPARTMENT,  ,            ACTIVE, ALLOWED",
        "MGR_T,   SELF,    ROLE,        TEAM_MEMBER, ACTIVE, FORBIDDEN",
        "MGR_T,   SELF,    ROLE,        COORD,       ACTIVE, FORBIDDEN",
        "MGR_T,   SELF,    SAME_VALUES, ,            ACTIVE, ALLOWED",
        "MGR_T,   TM_T,    NAME,        ,            ACTIVE, ALLOWED",
        "MGR_T,   TM_T,    EMAIL,       ,            ACTIVE, ALLOWED",
        "MGR_T,   TM_T,    DEPARTMENT,  ,            ACTIVE, ALLOWED",
        "MGR_T,   TM_T,    ROLE,        COORD,       ACTIVE, ALLOWED",
        "MGR_T,   TM_T,    ROLE,        MANAGER,     ACTIVE, FORBIDDEN",
        "MGR_T,   TM_T,    SAME_VALUES, ,            ACTIVE, ALLOWED",
        "MGR_T,   TM_A,    NAME,        ,            ACTIVE, ALLOWED",
        "MGR_T,   TM_A,    EMAIL,       ,            ACTIVE, ALLOWED",
        "MGR_T,   TM_A,    DEPARTMENT,  ,            ACTIVE, ALLOWED",
        "MGR_T,   TM_A,    ROLE,        COORD,       ACTIVE, ALLOWED",
        "MGR_T,   TM_A,    ROLE,        MANAGER,     ACTIVE, FORBIDDEN",
        "MGR_T,   TM_A,    SAME_VALUES, ,            ACTIVE, ALLOWED",
        "MGR_T,   COORD_T, NAME,        ,            ACTIVE, ALLOWED",
        "MGR_T,   COORD_T, EMAIL,       ,            ACTIVE, ALLOWED",
        "MGR_T,   COORD_T, DEPARTMENT,  ,            ACTIVE, ALLOWED",
        "MGR_T,   COORD_T, ROLE,        TEAM_MEMBER, ACTIVE, ALLOWED",
        "MGR_T,   COORD_T, ROLE,        MANAGER,     ACTIVE, FORBIDDEN",
        "MGR_T,   COORD_T, SAME_VALUES, ,            ACTIVE, ALLOWED",
        "MGR_T,   COORD_A, NAME,        ,            ACTIVE, ALLOWED",
        "MGR_T,   COORD_A, EMAIL,       ,            ACTIVE, ALLOWED",
        "MGR_T,   COORD_A, DEPARTMENT,  ,            ACTIVE, ALLOWED",
        "MGR_T,   COORD_A, ROLE,        TEAM_MEMBER, ACTIVE, ALLOWED",
        "MGR_T,   COORD_A, ROLE,        MANAGER,     ACTIVE, FORBIDDEN",
        "MGR_T,   COORD_A, SAME_VALUES, ,            ACTIVE, ALLOWED",
        "MGR_T,   MGR_A,   NAME,        ,            ACTIVE, FORBIDDEN",
        "MGR_T,   MGR_A,   EMAIL,       ,            ACTIVE, FORBIDDEN",
        "MGR_T,   MGR_A,   DEPARTMENT,  ,            ACTIVE, FORBIDDEN",
        "MGR_T,   MGR_A,   ROLE,        TEAM_MEMBER, ACTIVE, FORBIDDEN",
        "MGR_T,   MGR_A,   ROLE,        COORD,       ACTIVE, FORBIDDEN",
        "MGR_T,   MGR_A,   SAME_VALUES, ,            ACTIVE, FORBIDDEN",
        // ---- ADMIN: gerencia todos, transfere, qualquer cargo
        "ADMIN,   TM_T,    NAME,        ,            ACTIVE, ALLOWED",
        "ADMIN,   TM_T,    EMAIL,       ,            ACTIVE, ALLOWED",
        "ADMIN,   TM_T,    DEPARTMENT,  ,            ACTIVE, ALLOWED",
        "ADMIN,   TM_T,    ROLE,        COORD,       ACTIVE, ALLOWED",
        "ADMIN,   TM_T,    ROLE,        MANAGER,     ACTIVE, ALLOWED",
        "ADMIN,   TM_T,    SAME_VALUES, ,            ACTIVE, ALLOWED",
        "ADMIN,   TM_A,    NAME,        ,            ACTIVE, ALLOWED",
        "ADMIN,   TM_A,    EMAIL,       ,            ACTIVE, ALLOWED",
        "ADMIN,   TM_A,    DEPARTMENT,  ,            ACTIVE, ALLOWED",
        "ADMIN,   TM_A,    ROLE,        COORD,       ACTIVE, ALLOWED",
        "ADMIN,   TM_A,    ROLE,        MANAGER,     ACTIVE, ALLOWED",
        "ADMIN,   TM_A,    SAME_VALUES, ,            ACTIVE, ALLOWED",
        "ADMIN,   COORD_T, NAME,        ,            ACTIVE, ALLOWED",
        "ADMIN,   COORD_T, EMAIL,       ,            ACTIVE, ALLOWED",
        "ADMIN,   COORD_T, DEPARTMENT,  ,            ACTIVE, ALLOWED",
        "ADMIN,   COORD_T, ROLE,        TEAM_MEMBER, ACTIVE, ALLOWED",
        "ADMIN,   COORD_T, ROLE,        MANAGER,     ACTIVE, ALLOWED",
        "ADMIN,   COORD_T, SAME_VALUES, ,            ACTIVE, ALLOWED",
        "ADMIN,   COORD_A, NAME,        ,            ACTIVE, ALLOWED",
        "ADMIN,   COORD_A, EMAIL,       ,            ACTIVE, ALLOWED",
        "ADMIN,   COORD_A, DEPARTMENT,  ,            ACTIVE, ALLOWED",
        "ADMIN,   COORD_A, ROLE,        TEAM_MEMBER, ACTIVE, ALLOWED",
        "ADMIN,   COORD_A, ROLE,        MANAGER,     ACTIVE, ALLOWED",
        "ADMIN,   COORD_A, SAME_VALUES, ,            ACTIVE, ALLOWED",
        "ADMIN,   MGR_A,   NAME,        ,            ACTIVE, ALLOWED",
        "ADMIN,   MGR_A,   EMAIL,       ,            ACTIVE, ALLOWED",
        "ADMIN,   MGR_A,   DEPARTMENT,  ,            ACTIVE, ALLOWED",
        "ADMIN,   MGR_A,   ROLE,        TEAM_MEMBER, ACTIVE, ALLOWED",
        "ADMIN,   MGR_A,   ROLE,        COORD,       ACTIVE, ALLOWED",
        "ADMIN,   MGR_A,   SAME_VALUES, ,            ACTIVE, ALLOWED",
        // ---- Inativos: 404 para todos (R003-02 CA-05)
        "COORD_T, TM_T,    NAME,        ,            INACTIVE, NOT_VISIBLE",
        "MGR_T,   TM_A,    DEPARTMENT,  ,            INACTIVE, NOT_VISIBLE",
        "MGR_T,   COORD_A, ROLE,        TEAM_MEMBER, INACTIVE, NOT_VISIBLE",
        "MGR_T,   MGR_A,   NAME,        ,            INACTIVE, NOT_VISIBLE",
        "ADMIN,   TM_T,    SAME_VALUES, ,            INACTIVE, NOT_VISIBLE",
        "ADMIN,   MGR_A,   ROLE,        COORD,       INACTIVE, NOT_VISIBLE"
    })
    void updateMatrix(String actor, String target, String field, Role newRole, EmployeeStatus status,
                      AccessDecision expected) {
        Employee employee = target(actor, target, status);
        EmployeeUpdate update = switch (field) {
            case "NAME" -> new EmployeeUpdate("Nome Alterado", null, null, null);
            case "EMAIL" -> new EmployeeUpdate(null, Email.of("novo.email@" + DOMAIN, DOMAIN), null, null);
            case "DEPARTMENT" -> new EmployeeUpdate(null, null, otherDepartment(employee.department()), null);
            case "ROLE" -> new EmployeeUpdate(null, null, null, newRole);
            case "SAME_VALUES" -> new EmployeeUpdate(employee.name(), employee.email(), employee.department(),
                employee.role());
            default -> throw new IllegalArgumentException("campo desconhecido: " + field);
        };

        assertThat(EmployeeAccessPolicy.decideUpdate(actor(actor), employee, update)).isEqualTo(expected);
    }

    // R003-11: excluir (gerenciar outra pessoa; ninguém se exclui; inativo é 404)
    @ParameterizedTest(name = "{0} exclui {1} ({2}) → {3}")
    @CsvSource({
        "TM_T,    SELF,    ACTIVE, FORBIDDEN",
        "TM_T,    TM_T,    ACTIVE, NOT_VISIBLE",
        "TM_T,    TM_A,    ACTIVE, NOT_VISIBLE",
        "TM_T,    COORD_T, ACTIVE, NOT_VISIBLE",
        "TM_T,    COORD_A, ACTIVE, NOT_VISIBLE",
        "TM_T,    MGR_A,   ACTIVE, NOT_VISIBLE",
        "COORD_T, SELF,    ACTIVE, FORBIDDEN",
        "COORD_T, TM_T,    ACTIVE, ALLOWED",
        "COORD_T, TM_A,    ACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_T, ACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_A, ACTIVE, NOT_VISIBLE",
        "COORD_T, MGR_A,   ACTIVE, NOT_VISIBLE",
        "MGR_T,   SELF,    ACTIVE, FORBIDDEN",
        "MGR_T,   TM_T,    ACTIVE, ALLOWED",
        "MGR_T,   TM_A,    ACTIVE, ALLOWED",
        "MGR_T,   COORD_T, ACTIVE, ALLOWED",
        "MGR_T,   COORD_A, ACTIVE, ALLOWED",
        "MGR_T,   MGR_A,   ACTIVE, FORBIDDEN",
        "ADMIN,   TM_T,    ACTIVE, ALLOWED",
        "ADMIN,   TM_A,    ACTIVE, ALLOWED",
        "ADMIN,   COORD_T, ACTIVE, ALLOWED",
        "ADMIN,   COORD_A, ACTIVE, ALLOWED",
        "ADMIN,   MGR_A,   ACTIVE, ALLOWED",
        "COORD_T, TM_T,    INACTIVE, NOT_VISIBLE",
        "MGR_T,   TM_A,    INACTIVE, NOT_VISIBLE",
        "MGR_T,   COORD_A, INACTIVE, NOT_VISIBLE",
        "MGR_T,   MGR_A,   INACTIVE, NOT_VISIBLE",
        "ADMIN,   TM_T,    INACTIVE, NOT_VISIBLE",
        "ADMIN,   MGR_A,   INACTIVE, NOT_VISIBLE"
    })
    void deactivateMatrix(String actor, String target, EmployeeStatus status, AccessDecision expected) {
        assertThat(EmployeeAccessPolicy.decideDeactivate(actor(actor), target(actor, target, status)))
            .isEqualTo(expected);
    }

    // R003-13: redefinir a senha de outra pessoa (ninguém redefine a própria por esta rota; inativo é 404)
    @ParameterizedTest(name = "{0} redefine a senha de {1} ({2}) → {3}")
    @CsvSource({
        "TM_T,    SELF,    ACTIVE, FORBIDDEN",
        "TM_T,    TM_T,    ACTIVE, NOT_VISIBLE",
        "TM_T,    TM_A,    ACTIVE, NOT_VISIBLE",
        "TM_T,    COORD_T, ACTIVE, NOT_VISIBLE",
        "TM_T,    COORD_A, ACTIVE, NOT_VISIBLE",
        "TM_T,    MGR_A,   ACTIVE, NOT_VISIBLE",
        "COORD_T, SELF,    ACTIVE, FORBIDDEN",
        "COORD_T, TM_T,    ACTIVE, ALLOWED",
        "COORD_T, TM_A,    ACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_T, ACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_A, ACTIVE, NOT_VISIBLE",
        "COORD_T, MGR_A,   ACTIVE, NOT_VISIBLE",
        "MGR_T,   SELF,    ACTIVE, FORBIDDEN",
        "MGR_T,   TM_T,    ACTIVE, ALLOWED",
        "MGR_T,   TM_A,    ACTIVE, ALLOWED",
        "MGR_T,   COORD_T, ACTIVE, ALLOWED",
        "MGR_T,   COORD_A, ACTIVE, ALLOWED",
        "MGR_T,   MGR_A,   ACTIVE, FORBIDDEN",
        "ADMIN,   TM_T,    ACTIVE, ALLOWED",
        "ADMIN,   TM_A,    ACTIVE, ALLOWED",
        "ADMIN,   COORD_T, ACTIVE, ALLOWED",
        "ADMIN,   COORD_A, ACTIVE, ALLOWED",
        "ADMIN,   MGR_A,   ACTIVE, ALLOWED",
        "COORD_T, TM_T,    INACTIVE, NOT_VISIBLE",
        "MGR_T,   TM_A,    INACTIVE, NOT_VISIBLE",
        "MGR_T,   COORD_A, INACTIVE, NOT_VISIBLE",
        "MGR_T,   MGR_A,   INACTIVE, NOT_VISIBLE",
        "ADMIN,   TM_T,    INACTIVE, NOT_VISIBLE",
        "ADMIN,   MGR_A,   INACTIVE, NOT_VISIBLE"
    })
    void passwordResetMatrix(String actor, String target, EmployeeStatus status, AccessDecision expected) {
        assertThat(EmployeeAccessPolicy.decidePasswordReset(actor(actor), target(actor, target, status)))
            .isEqualTo(expected);
    }

    /**
     * R003-12: reativar. Alvo ativo: 404 se não vê, 403 se vê e não gerencia (inclui si mesmo), ALLOWED (409 na
     * application) se gerencia. Alvo inativo: ALLOWED (200) se gerencia, senão 404.
     */
    @ParameterizedTest(name = "{0} reativa {1} ({2}) → {3}")
    @CsvSource({
        // Alvos ativos
        "TM_T,    SELF,    ACTIVE, FORBIDDEN",
        "TM_T,    TM_T,    ACTIVE, NOT_VISIBLE",
        "TM_T,    TM_A,    ACTIVE, NOT_VISIBLE",
        "TM_T,    COORD_T, ACTIVE, NOT_VISIBLE",
        "TM_T,    COORD_A, ACTIVE, NOT_VISIBLE",
        "TM_T,    MGR_A,   ACTIVE, NOT_VISIBLE",
        "COORD_T, SELF,    ACTIVE, FORBIDDEN",
        "COORD_T, TM_T,    ACTIVE, ALLOWED",
        "COORD_T, TM_A,    ACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_T, ACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_A, ACTIVE, NOT_VISIBLE",
        "COORD_T, MGR_A,   ACTIVE, NOT_VISIBLE",
        "MGR_T,   SELF,    ACTIVE, FORBIDDEN",
        "MGR_T,   TM_T,    ACTIVE, ALLOWED",
        "MGR_T,   TM_A,    ACTIVE, ALLOWED",
        "MGR_T,   COORD_T, ACTIVE, ALLOWED",
        "MGR_T,   COORD_A, ACTIVE, ALLOWED",
        "MGR_T,   MGR_A,   ACTIVE, FORBIDDEN",
        "ADMIN,   TM_T,    ACTIVE, ALLOWED",
        "ADMIN,   TM_A,    ACTIVE, ALLOWED",
        "ADMIN,   COORD_T, ACTIVE, ALLOWED",
        "ADMIN,   COORD_A, ACTIVE, ALLOWED",
        "ADMIN,   MGR_A,   ACTIVE, ALLOWED",
        // Alvos inativos
        "TM_T,    SELF,    INACTIVE, NOT_VISIBLE",
        "TM_T,    TM_T,    INACTIVE, NOT_VISIBLE",
        "TM_T,    TM_A,    INACTIVE, NOT_VISIBLE",
        "TM_T,    COORD_T, INACTIVE, NOT_VISIBLE",
        "TM_T,    COORD_A, INACTIVE, NOT_VISIBLE",
        "TM_T,    MGR_A,   INACTIVE, NOT_VISIBLE",
        "COORD_T, SELF,    INACTIVE, NOT_VISIBLE",
        "COORD_T, TM_T,    INACTIVE, ALLOWED",
        "COORD_T, TM_A,    INACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_T, INACTIVE, NOT_VISIBLE",
        "COORD_T, COORD_A, INACTIVE, NOT_VISIBLE",
        "COORD_T, MGR_A,   INACTIVE, NOT_VISIBLE",
        "MGR_T,   SELF,    INACTIVE, NOT_VISIBLE",
        "MGR_T,   TM_T,    INACTIVE, ALLOWED",
        "MGR_T,   TM_A,    INACTIVE, ALLOWED",
        "MGR_T,   COORD_T, INACTIVE, ALLOWED",
        "MGR_T,   COORD_A, INACTIVE, ALLOWED",
        "MGR_T,   MGR_A,   INACTIVE, NOT_VISIBLE",
        "ADMIN,   TM_T,    INACTIVE, ALLOWED",
        "ADMIN,   TM_A,    INACTIVE, ALLOWED",
        "ADMIN,   COORD_T, INACTIVE, ALLOWED",
        "ADMIN,   COORD_A, INACTIVE, ALLOWED",
        "ADMIN,   MGR_A,   INACTIVE, ALLOWED"
    })
    void reactivateMatrix(String actor, String target, EmployeeStatus status, AccessDecision expected) {
        assertThat(EmployeeAccessPolicy.decideReactivate(actor(actor), target(actor, target, status)))
            .isEqualTo(expected);
    }
}
