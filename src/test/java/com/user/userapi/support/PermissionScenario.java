package com.user.userapi.support;

import com.user.userapi.support.AuthFixtures.TestAccount;
import com.user.userapi.support.AuthHttp.Tokens;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Pessoas do cenário da spec 003 (requirements, "Convenções usadas nos critérios"), gravadas por {@link AuthFixtures}
 * com login de verdade (T19).
 *
 * <p>Os atores ({@code TM-T}, {@code COORD-T}, {@code MGR-T} e um {@code ADMIN} de teste) são pessoas diferentes dos
 * alvos: o alvo {@link Target#TM_T} é "outro TEAM_MEMBER de Tecnologia", e assim por diante; {@link Target#SELF} é o
 * próprio ator. Cada instância cria pessoas novas (funcionais sorteadas), então um teste nunca depende de outro. O
 * login de cada ator só acontece quando o token é pedido.
 */
public final class PermissionScenario {

    public static final String TECNOLOGIA = "Tecnologia";
    public static final String ARQUITETURA = "Arquitetura";

    /** Funcional com formato inválido (R003-05 CA-03). */
    public static final String INVALID_ID = "12ab";

    /** Atores das colunas da matriz do R003-17. */
    public enum Actor { TM_T, COORD_T, MGR_T, ADMIN }

    /** Alvos das linhas da matriz do R003-17 (além do próprio ator, do inexistente e do formato inválido). */
    public enum Target { SELF, TM_T, TM_A, COORD_T, COORD_A, MGR_T, MGR_A, ADMIN, MISSING, INVALID }

    private final AuthFixtures fixtures;
    private final AuthHttp http;
    private final Map<Actor, TestAccount> actors = new EnumMap<>(Actor.class);
    private final Map<Target, String> targets = new EnumMap<>(Target.class);
    private final Map<Actor, Tokens> tokens = new EnumMap<>(Actor.class);

    public PermissionScenario(AuthFixtures fixtures, AuthHttp http) {
        this.fixtures = Objects.requireNonNull(fixtures, "fixtures");
        this.http = Objects.requireNonNull(http, "http");
        actors.put(Actor.TM_T, fixtures.employee(false, "TEAM_MEMBER", TECNOLOGIA, "Ator Tm Tecnologia"));
        actors.put(Actor.COORD_T, fixtures.employee(false, "COORD", TECNOLOGIA, "Ator Coord Tecnologia"));
        actors.put(Actor.MGR_T, fixtures.employee(false, "MANAGER", TECNOLOGIA, "Ator Manager Tecnologia"));
        actors.put(Actor.ADMIN, fixtures.admin(false));
        targets.put(Target.TM_T, fixtures.employee(false, "TEAM_MEMBER", TECNOLOGIA, "Alvo Tm Tecnologia").id());
        targets.put(Target.TM_A, fixtures.employee(false, "TEAM_MEMBER", ARQUITETURA, "Alvo Tm Arquitetura").id());
        targets.put(Target.COORD_T, fixtures.employee(false, "COORD", TECNOLOGIA, "Alvo Coord Tecnologia").id());
        targets.put(Target.COORD_A, fixtures.employee(false, "COORD", ARQUITETURA, "Alvo Coord Arquitetura").id());
        targets.put(Target.MGR_T, fixtures.employee(false, "MANAGER", TECNOLOGIA, "Alvo Manager Tecnologia").id());
        targets.put(Target.MGR_A, fixtures.employee(false, "MANAGER", ARQUITETURA, "Alvo Manager Arquitetura").id());
        targets.put(Target.ADMIN, fixtures.admin(false).id());
        targets.put(Target.MISSING, fixtures.newId());
        targets.put(Target.INVALID, INVALID_ID);
    }

    public TestAccount account(Actor actor) {
        return actors.get(actor);
    }

    public String id(Actor actor) {
        return actors.get(actor).id();
    }

    /** Funcional do alvo; {@link Target#SELF} é a funcional do próprio ator. */
    public String id(Actor actor, Target target) {
        return target == Target.SELF ? id(actor) : targets.get(target);
    }

    public String id(Target target) {
        if (target == Target.SELF) {
            throw new IllegalArgumentException("SELF depende do ator");
        }
        return targets.get(target);
    }

    /** {@code Authorization} do ator (login real, feito na primeira vez que é pedido). */
    public String bearer(Actor actor) {
        return tokens.computeIfAbsent(actor, a -> http.loginOk(actors.get(a))).bearer();
    }

    public Tokens tokens(Actor actor) {
        bearer(actor);
        return tokens.get(actor);
    }

    /** Deixa o alvo inativo direto no banco (como depois de um {@code DELETE}). */
    public void deactivate(Actor actor, Target target) {
        fixtures.markEmployeeInactive(id(actor, target));
    }
}
