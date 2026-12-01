package com.user.userapi.domain.authorization;

import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeField;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.EmployeeUpdate;
import com.user.userapi.domain.employee.Role;
import java.util.EnumSet;
import java.util.Set;

/**
 * Política de autorização sobre funcionários (seção 5 do prompt mestre; R003-01). Java puro, sem estado, e única
 * fonte das regras de cargo e departamento.
 * <p>
 * Tudo deriva de dois alcances base: {@link #visibleScope(Actor)} (quem o ator consulta, entre os ativos) e
 * {@link #manageableScope(Actor)} (outras pessoas que ele gerencia: criar, alterar, excluir, reativar e redefinir a
 * senha). O alcance por departamento vale só para o COORD.
 */
public final class EmployeeAccessPolicy {

    private static final Set<Role> ALL_ROLES = EnumSet.allOf(Role.class);

    private EmployeeAccessPolicy() {
    }

    /** Quem o ator consulta, entre os ativos (R003-02). */
    public static ListingScope visibleScope(Actor actor) {
        if (actor.admin()) {
            return new ListingScope(null, ALL_ROLES, null);
        }
        return switch (actor.role()) {
            case TEAM_MEMBER -> new ListingScope(actor.id(), Set.of(), null);
            case COORD -> new ListingScope(actor.id(), Set.of(Role.TEAM_MEMBER), actor.department());
            case MANAGER -> new ListingScope(actor.id(), ALL_ROLES, null);
        };
    }

    /** Outras pessoas que o ator gerencia (seção 5, nota *); o próprio ator nunca entra. */
    public static ListingScope manageableScope(Actor actor) {
        if (actor.admin()) {
            return new ListingScope(null, ALL_ROLES, null);
        }
        return switch (actor.role()) {
            case TEAM_MEMBER -> ListingScope.none();
            case COORD -> new ListingScope(null, Set.of(Role.TEAM_MEMBER), actor.department());
            case MANAGER -> new ListingScope(null, Set.of(Role.TEAM_MEMBER, Role.COORD), null);
        };
    }

    /**
     * Alcance da listagem (R003-04): ativos pelo alcance de consulta; inativos só para quem os gerencia
     * (R003-02 CA-05, R003-04 CA-04).
     */
    public static ListingScope listingScope(Actor actor, EmployeeStatus status) {
        if (status == null) {
            throw new IllegalArgumentException("A situação da listagem é obrigatória.");
        }
        return status == EmployeeStatus.ACTIVE ? visibleScope(actor) : manageableScope(actor);
    }

    /** Só registros ativos são consultáveis (R003-02 CA-05). */
    public static boolean canView(Actor actor, Employee target) {
        return target.isActive() && visibleScope(actor).includes(target);
    }

    /** Gerenciar é sempre sobre outra pessoa; independe da situação do alvo (usado na reativação). */
    public static boolean canManage(Actor actor, Employee target) {
        return !actor.isSelf(target) && manageableScope(actor).includes(target);
    }

    public static AccessDecision decideView(Actor actor, Employee target) {
        return canView(actor, target) ? AccessDecision.ALLOWED : AccessDecision.NOT_VISIBLE;
    }

    /** Criação (R003-06): nunca {@code NOT_VISIBLE}, porque não há alvo existente. */
    public static AccessDecision decideCreate(Actor actor, Role role, Department department) {
        if (role == null || department == null) {
            throw new IllegalArgumentException("Cargo e departamento do novo registro são obrigatórios.");
        }
        boolean allowed;
        if (actor.admin()) {
            allowed = true;
        } else {
            allowed = switch (actor.role()) {
                case TEAM_MEMBER -> false;
                case COORD -> role == Role.TEAM_MEMBER && department.equals(actor.department());
                case MANAGER -> role != Role.MANAGER;
            };
        }
        return allowed ? AccessDecision.ALLOWED : AccessDecision.FORBIDDEN;
    }

    /**
     * Alteração (R003-09, R003-10). Só contam os campos que mudam de fato; um único campo proibido proíbe a
     * requisição inteira. Mesmo sem mudança, o ator precisa poder editar o alvo (Dúvida 4 da spec 003).
     */
    public static AccessDecision decideUpdate(Actor actor, Employee target, EmployeeUpdate update) {
        if (!canView(actor, target)) {
            return AccessDecision.NOT_VISIBLE;
        }
        Set<EmployeeField> changed = target.changedFields(update);
        if (actor.isSelf(target)) {
            return decideSelfUpdate(actor, changed);
        }
        if (!canManage(actor, target)) {
            return AccessDecision.FORBIDDEN;
        }
        if (changed.contains(EmployeeField.DEPARTMENT) && !(actor.admin() || actor.hasRole(Role.MANAGER))) {
            return AccessDecision.FORBIDDEN;
        }
        if (changed.contains(EmployeeField.ROLE) && !canAssignRole(actor, target.role(), update.role())) {
            return AccessDecision.FORBIDDEN;
        }
        return AccessDecision.ALLOWED;
    }

    /** Autoedição: TEAM_MEMBER nada; COORD nome e e-mail; MANAGER também o departamento; o próprio cargo nunca. */
    private static AccessDecision decideSelfUpdate(Actor actor, Set<EmployeeField> changed) {
        // O ADMIN não é funcionário ("não se aplica"); defesa caso as funcionais coincidam.
        if (actor.admin() || actor.hasRole(Role.TEAM_MEMBER)) {
            return AccessDecision.FORBIDDEN;
        }
        if (changed.contains(EmployeeField.ROLE)) {
            return AccessDecision.FORBIDDEN;
        }
        if (changed.contains(EmployeeField.DEPARTMENT) && !actor.hasRole(Role.MANAGER)) {
            return AccessDecision.FORBIDDEN;
        }
        return AccessDecision.ALLOWED;
    }

    /** Mudança de cargo exige permissão sobre o cargo atual e sobre o novo; só o ADMIN mexe com MANAGER. */
    private static boolean canAssignRole(Actor actor, Role current, Role next) {
        if (actor.admin()) {
            return true;
        }
        return actor.hasRole(Role.MANAGER) && current != Role.MANAGER && next != Role.MANAGER;
    }

    /** Exclusão (R003-11): 404 se não vê; 403 se vê e não gerencia (inclui si mesmo). */
    public static AccessDecision decideDeactivate(Actor actor, Employee target) {
        return decideManageVisible(actor, target);
    }

    /** Redefinição de senha (R003-13): mesma regra da exclusão. */
    public static AccessDecision decidePasswordReset(Actor actor, Employee target) {
        return decideManageVisible(actor, target);
    }

    /**
     * Reativação (R003-12). Alvo ativo: como a exclusão ({@code ALLOWED} vira 409 na application). Alvo inativo:
     * {@code ALLOWED} se gerencia, senão {@code NOT_VISIBLE}.
     */
    public static AccessDecision decideReactivate(Actor actor, Employee target) {
        if (target.isActive()) {
            return decideManageVisible(actor, target);
        }
        return canManage(actor, target) ? AccessDecision.ALLOWED : AccessDecision.NOT_VISIBLE;
    }

    private static AccessDecision decideManageVisible(Actor actor, Employee target) {
        if (!canView(actor, target)) {
            return AccessDecision.NOT_VISIBLE;
        }
        return canManage(actor, target) ? AccessDecision.ALLOWED : AccessDecision.FORBIDDEN;
    }
}
