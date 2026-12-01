package com.user.userapi.domain.authorization;

import static com.user.userapi.domain.authorization.AccessDecision.ALLOWED;
import static com.user.userapi.domain.authorization.AccessDecision.FORBIDDEN;
import static com.user.userapi.domain.authorization.AccessDecision.NOT_VISIBLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.EmployeeUpdate;
import com.user.userapi.domain.employee.Role;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Regras da política por tema (design 003). A matriz completa está em {@link EmployeeAccessPolicyMatrixTest}. */
class EmployeeAccessPolicyTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final Department T = new Department("Tecnologia");
    private static final Department A = new Department("Arquitetura");

    private static final Employee TM_T = person("100000001", Role.TEAM_MEMBER, T);
    private static final Employee TM_T2 = person("100000002", Role.TEAM_MEMBER, T);
    private static final Employee TM_A = person("100000003", Role.TEAM_MEMBER, A);
    private static final Employee COORD_T = person("100000004", Role.COORD, T);
    private static final Employee COORD_T2 = person("100000005", Role.COORD, T);
    private static final Employee COORD_A = person("100000006", Role.COORD, A);
    private static final Employee MGR_T = person("100000007", Role.MANAGER, T);
    private static final Employee MGR_A = person("100000008", Role.MANAGER, A);
    private static final List<Employee> EVERYONE = List.of(TM_T, TM_T2, TM_A, COORD_T, COORD_T2, COORD_A, MGR_T, MGR_A);

    private static final Actor AS_TM_T = actorOf(TM_T);
    private static final Actor AS_COORD_T = actorOf(COORD_T);
    private static final Actor AS_MGR_T = actorOf(MGR_T);
    private static final Actor AS_ADMIN = Actor.admin(EmployeeId.of("900000001"));
    private static final List<Actor> ACTORS = List.of(AS_TM_T, AS_COORD_T, AS_MGR_T, AS_ADMIN);

    private static Employee person(String id, Role role, Department department) {
        return withStatus(id, role, department, EmployeeStatus.ACTIVE);
    }

    private static Employee withStatus(String id, Role role, Department department, EmployeeStatus status) {
        return Employee.restore(EmployeeId.of(id), "Pessoa " + id, Email.of("p" + id + "@" + DOMAIN, DOMAIN),
            department, role, status, NOW, NOW, 0L);
    }

    private static Employee inactive(Employee active) {
        return withStatus(active.id().value(), active.role(), active.department(), EmployeeStatus.INACTIVE);
    }

    private static Actor actorOf(Employee employee) {
        return Actor.employee(employee.id(), employee.role(), employee.department());
    }

    private static EmployeeUpdate name(String value) {
        return new EmployeeUpdate(value, null, null, null);
    }

    private static EmployeeUpdate department(Department value) {
        return new EmployeeUpdate(null, null, value, null);
    }

    private static EmployeeUpdate role(Role value) {
        return new EmployeeUpdate(null, null, null, value);
    }

    // R003-02 CA-01
    @Test
    void teamMemberSeesOnlySelf() {
        assertThat(EVERYONE).filteredOn(e -> EmployeeAccessPolicy.canView(AS_TM_T, e)).containsExactly(TM_T);
        assertThat(EmployeeAccessPolicy.visibleScope(AS_TM_T)).isEqualTo(new ListingScope(TM_T.id(), null, null));
    }

    // R003-02 CA-02: não vê outro COORD (nem de Tecnologia), TEAM_MEMBER de outro departamento nem MANAGER
    @Test
    void coordSeesSelfAndOwnDepartmentTeamMembers() {
        assertThat(EVERYONE).filteredOn(e -> EmployeeAccessPolicy.canView(AS_COORD_T, e))
            .containsExactlyInAnyOrder(COORD_T, TM_T, TM_T2);
    }

    // R003-02 CA-03
    @Test
    void managerAndAdminSeeAllActive() {
        assertThat(EVERYONE).allMatch(e -> EmployeeAccessPolicy.canView(AS_MGR_T, e));
        assertThat(EVERYONE).allMatch(e -> EmployeeAccessPolicy.canView(AS_ADMIN, e));
    }

    // R003-02 CA-05: inativo nunca é consultável, nem pelo ADMIN
    @Test
    void inactiveIsNeverVisibleForView() {
        for (Actor actor : ACTORS) {
            for (Employee employee : EVERYONE) {
                assertThat(EmployeeAccessPolicy.decideView(actor, inactive(employee))).isEqualTo(NOT_VISIBLE);
            }
        }
    }

    // Seção 5: gerenciar é sempre sobre outras pessoas; ninguém se exclui nem redefine a própria senha (403)
    @Test
    void nobodyManagesSelf() {
        for (Employee self : List.of(TM_T, COORD_T, MGR_T)) {
            Actor actor = actorOf(self);
            assertThat(EmployeeAccessPolicy.canManage(actor, self)).isFalse();
            assertThat(EmployeeAccessPolicy.decideDeactivate(actor, self)).isEqualTo(FORBIDDEN);
            assertThat(EmployeeAccessPolicy.decidePasswordReset(actor, self)).isEqualTo(FORBIDDEN);
            assertThat(EmployeeAccessPolicy.decideReactivate(actor, self)).isEqualTo(FORBIDDEN);
            assertThat(EmployeeAccessPolicy.decideUpdate(actor, self, role(Role.TEAM_MEMBER == self.role()
                ? Role.COORD : Role.TEAM_MEMBER))).isEqualTo(FORBIDDEN);
        }
    }

    // R003-11 CA-04: COORD gerencia só TEAM_MEMBER do próprio departamento
    @Test
    void coordManagesOnlyOwnDepartmentTeamMembers() {
        assertThat(EVERYONE).filteredOn(e -> EmployeeAccessPolicy.canManage(AS_COORD_T, e))
            .containsExactlyInAnyOrder(TM_T, TM_T2);
        assertThat(EmployeeAccessPolicy.decideDeactivate(AS_COORD_T, TM_T2)).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideDeactivate(AS_COORD_T, TM_A)).isEqualTo(NOT_VISIBLE);
        assertThat(EmployeeAccessPolicy.decideDeactivate(AS_COORD_T, COORD_T2)).isEqualTo(NOT_VISIBLE);
        assertThat(EmployeeAccessPolicy.decideDeactivate(AS_COORD_T, COORD_A)).isEqualTo(NOT_VISIBLE);
    }

    // Seção 5: MANAGER gerencia TEAM_MEMBER e COORD de qualquer departamento
    @Test
    void managerManagesTeamMembersAndCoords() {
        assertThat(EVERYONE).filteredOn(e -> EmployeeAccessPolicy.canManage(AS_MGR_T, e))
            .containsExactlyInAnyOrder(TM_T, TM_T2, TM_A, COORD_T, COORD_T2, COORD_A);
        assertThat(EmployeeAccessPolicy.decidePasswordReset(AS_MGR_T, COORD_A)).isEqualTo(ALLOWED);
    }

    // R003-11 CA-03, R003-09 CA-01: MANAGER não gerencia outro MANAGER (visível → 403); o ADMIN sim
    @Test
    void onlyAdminManagesManagers() {
        assertThat(EmployeeAccessPolicy.canManage(AS_MGR_T, MGR_A)).isFalse();
        assertThat(EmployeeAccessPolicy.decideDeactivate(AS_MGR_T, MGR_A)).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, MGR_A, name("Outro Nome"))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideCreate(AS_MGR_T, Role.MANAGER, T)).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.canManage(AS_ADMIN, MGR_A)).isTrue();
        assertThat(EmployeeAccessPolicy.decideDeactivate(AS_ADMIN, MGR_A)).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideCreate(AS_ADMIN, Role.MANAGER, A)).isEqualTo(ALLOWED);
    }

    // R003-09 CA-05 a CA-07, R003-10 CA-04
    @Test
    void selfUpdateRules() {
        EmployeeUpdate email = new EmployeeUpdate(null, Email.of("novo@" + DOMAIN, DOMAIN), null, null);

        assertThat(EmployeeAccessPolicy.decideUpdate(AS_TM_T, TM_T, name("Novo Nome"))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_TM_T, TM_T, email)).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_COORD_T, COORD_T, name("Novo Nome"))).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_COORD_T, COORD_T, email)).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_COORD_T, COORD_T, department(A))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, MGR_T, name("Novo Nome"))).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, MGR_T, department(A))).isEqualTo(ALLOWED);
        // O próprio cargo é sempre proibido, mesmo para o MANAGER
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, MGR_T, role(Role.COORD))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_COORD_T, COORD_T, role(Role.MANAGER))).isEqualTo(FORBIDDEN);
        // R003-10 CA-04: enviar o próprio cargo atual não é mudança
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, MGR_T, role(Role.MANAGER))).isEqualTo(ALLOWED);
        // R003-10 CA-02: departamento igual ao atual não conta
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_COORD_T, COORD_T,
            new EmployeeUpdate("Novo Nome", null, T, null))).isEqualTo(ALLOWED);
    }

    // R003-09 CA-02: transferir outra pessoa: MANAGER (TEAM_MEMBER e COORD) e ADMIN; COORD nunca
    @Test
    void transferRules() {
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_COORD_T, TM_T, department(A))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, TM_T, department(A))).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, COORD_A, department(T))).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, MGR_A, department(T))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_ADMIN, MGR_A, department(T))).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_TM_T, TM_A, department(T))).isEqualTo(NOT_VISIBLE);
    }

    // R003-09 CA-03, CA-04: permissão sobre o cargo atual e sobre o novo
    @Test
    void roleChangeNeedsPermissionOverCurrentAndNewRole() {
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_COORD_T, TM_T, role(Role.COORD))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, TM_A, role(Role.COORD))).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, COORD_T, role(Role.TEAM_MEMBER))).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, COORD_T, role(Role.MANAGER))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, MGR_A, role(Role.COORD))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_ADMIN, COORD_T, role(Role.MANAGER))).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_ADMIN, MGR_A, role(Role.TEAM_MEMBER))).isEqualTo(ALLOWED);
    }

    // R003-10 CA-01: um único campo proibido proíbe a requisição inteira
    @Test
    void oneForbiddenFieldForbidsWholeUpdate() {
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_COORD_T, COORD_T,
            new EmployeeUpdate("Novo Nome", null, A, null))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, TM_T,
            new EmployeeUpdate("Novo Nome", null, A, Role.MANAGER))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_COORD_T, TM_T,
            new EmployeeUpdate("Novo Nome", null, null, Role.COORD))).isEqualTo(FORBIDDEN);
    }

    // R003-10 CA-05 (Dúvida 4 = A): sem mudança, ainda é preciso poder editar o alvo
    @Test
    void allEqualValuesStillRequireEditPermission() {
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_TM_T, TM_T, sameValues(TM_T))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_MGR_T, MGR_A, sameValues(MGR_A))).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_COORD_T, TM_A, sameValues(TM_A))).isEqualTo(NOT_VISIBLE);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_COORD_T, TM_T, sameValues(TM_T))).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideUpdate(AS_COORD_T, COORD_T, sameValues(COORD_T))).isEqualTo(ALLOWED);
    }

    private static EmployeeUpdate sameValues(Employee employee) {
        return new EmployeeUpdate(employee.name(), employee.email(), employee.department(), employee.role());
    }

    // R003-12 CA-03 a CA-07
    @Test
    void reactivateRules() {
        // Ativo gerenciado: ALLOWED (a application responde 409); ativo visível não gerenciado: 403; não visível: 404
        assertThat(EmployeeAccessPolicy.decideReactivate(AS_MGR_T, TM_A)).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideReactivate(AS_MGR_T, MGR_A)).isEqualTo(FORBIDDEN);
        assertThat(EmployeeAccessPolicy.decideReactivate(AS_COORD_T, TM_A)).isEqualTo(NOT_VISIBLE);
        assertThat(EmployeeAccessPolicy.decideReactivate(AS_COORD_T, COORD_T)).as("si mesmo").isEqualTo(FORBIDDEN);
        // Inativo: gerencia → ALLOWED; senão 404
        assertThat(EmployeeAccessPolicy.decideReactivate(AS_COORD_T, inactive(TM_T2))).isEqualTo(ALLOWED);
        assertThat(EmployeeAccessPolicy.decideReactivate(AS_COORD_T, inactive(TM_A))).isEqualTo(NOT_VISIBLE);
        assertThat(EmployeeAccessPolicy.decideReactivate(AS_MGR_T, inactive(MGR_A))).isEqualTo(NOT_VISIBLE);
        assertThat(EmployeeAccessPolicy.decideReactivate(AS_TM_T, inactive(TM_T2))).isEqualTo(NOT_VISIBLE);
        assertThat(EmployeeAccessPolicy.decideReactivate(AS_ADMIN, inactive(MGR_A))).isEqualTo(ALLOWED);
    }

    // ADR 0003: o alcance da listagem concorda com canView (ativos) e canManage (inativos), para todo ator × alvo
    @Test
    void listingScopeAgreesWithViewAndManage() {
        List<String> disagreements = new ArrayList<>();
        for (Actor actor : ACTORS) {
            ListingScope active = EmployeeAccessPolicy.listingScope(actor, EmployeeStatus.ACTIVE);
            ListingScope inactiveScope = EmployeeAccessPolicy.listingScope(actor, EmployeeStatus.INACTIVE);
            for (Employee employee : EVERYONE) {
                if (active.includes(employee) != EmployeeAccessPolicy.canView(actor, employee)) {
                    disagreements.add("ativo " + actor + " × " + employee);
                }
                Employee gone = inactive(employee);
                if (inactiveScope.includes(gone) != EmployeeAccessPolicy.canManage(actor, gone)) {
                    disagreements.add("inativo " + actor + " × " + gone);
                }
            }
        }
        assertThat(disagreements).isEmpty();
    }

    // R003-04 CA-04: inativos listados pelo alcance de gerência, sem o próprio ator
    @Test
    void inactiveListingUsesManageableScope() {
        for (Actor actor : ACTORS) {
            assertThat(EmployeeAccessPolicy.listingScope(actor, EmployeeStatus.INACTIVE))
                .isEqualTo(EmployeeAccessPolicy.manageableScope(actor));
            assertThat(EmployeeAccessPolicy.listingScope(actor, EmployeeStatus.INACTIVE).self()).isNull();
        }
        assertThat(EmployeeAccessPolicy.listingScope(AS_TM_T, EmployeeStatus.INACTIVE).isEmpty()).isTrue();
        assertThat(EmployeeAccessPolicy.listingScope(AS_COORD_T, EmployeeStatus.INACTIVE))
            .isEqualTo(new ListingScope(null, Set.of(Role.TEAM_MEMBER), T));
        assertThat(EmployeeAccessPolicy.listingScope(AS_MGR_T, EmployeeStatus.INACTIVE).roles())
            .containsExactlyInAnyOrder(Role.TEAM_MEMBER, Role.COORD);
        assertThat(EmployeeAccessPolicy.listingScope(AS_ADMIN, EmployeeStatus.INACTIVE).roles())
            .containsExactlyInAnyOrder(Role.values());
        assertThatThrownBy(() -> EmployeeAccessPolicy.listingScope(AS_ADMIN, null))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
