package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.support.AuthFixtures;
import com.user.userapi.support.AuthFixtures.TestAccount;
import com.user.userapi.support.AuthHttp;
import com.user.userapi.support.EmployeeHttp;
import com.user.userapi.support.TestSecurityProperties;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T20 (spec 003): alcance na listagem ponta a ponta, por HTTP contra a aplicação real e PostgreSQL de Testcontainers
 * (R003-04 CA-01 a CA-08, R003-22 CA-01 "paginação sem vazamento").
 *
 * <p>Os totais são exatos: antes de cada teste, funcionários, contas e sessões são apagados
 * ({@link AuthFixtures#deleteAllPeople()}) e o teste grava só o seu cenário. Os esperados vêm da seção 5 do prompt
 * mestre (linhas "Consultar" e "Gerenciar") e do R003-04, nunca do código.
 *
 * <p>Cenário base ({@link #givenBaseScenario()}), ativos: {@code TM-T} (ator), mais dois TEAM_MEMBER de Tecnologia,
 * {@code COORD-T} (ator), outro COORD de Tecnologia, um TEAM_MEMBER e um COORD de Arquitetura, {@code MGR-T} (ator),
 * {@code MGR-A}; inativos: um TEAM_MEMBER de cada departamento, um COORD de cada departamento e um MANAGER de
 * Arquitetura; e um ADMIN.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class ListingScopeIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final Set<String> SECRETS = ConcurrentHashMap.newKeySet();

    @DynamicPropertySource
    static void securityProperties(DynamicPropertyRegistry registry) {
        TestSecurityProperties.register(registry);
    }

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Clock clock;

    private AuthFixtures fixtures;
    private AuthHttp auth;
    private EmployeeHttp http;

    // Cenário base
    private TestAccount tmT;
    private String tmT2;
    private String tmT3;
    private TestAccount coordT;
    private String coordT2;
    private String tmA;
    private String coordA;
    private TestAccount mgrT;
    private String mgrA;
    private String inactiveTmT;
    private String inactiveTmA;
    private String inactiveCoordT;
    private String inactiveCoordA;
    private String inactiveMgrA;
    private TestAccount admin;

    @BeforeEach
    void setUp() {
        fixtures = new AuthFixtures(jdbc, clock, SECRETS);
        auth = new AuthHttp(rest, objectMapper, SECRETS);
        http = new EmployeeHttp(rest, objectMapper, SECRETS);
        fixtures.deleteAllPeople();
    }

    // R003-04 CA-01, R003-02 CA-01
    @Test
    void teamMemberListsOnlySelf() {
        givenBaseScenario();
        String bearer = auth.loginOk(tmT).bearer();

        ResponseEntity<String> response = http.list(bearer, "");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(http.ids(response)).containsExactly(tmT.id());
        assertThat(response.getHeaders().getFirst("X-Total-Count")).isEqualTo("1");
        assertThat(response.getHeaders().getFirst(HttpHeaders.LINK)).contains("page=0&size=20>; rel=\"last\"");
        // Com filtros que casam com outras pessoas, continua só ele
        assertThat(http.ids(http.list(bearer, "?department=Tecnologia&size=100"))).containsExactly(tmT.id());
        assertThat(http.ids(http.list(bearer, "?role=TEAM_MEMBER"))).containsExactly(tmT.id());
    }

    // R003-04 CA-02, R003-02 CA-02
    @Test
    void coordListsSelfAndOwnDepartmentTeamMembers() {
        givenBaseScenario();
        String bearer = auth.loginOk(coordT).bearer();

        ResponseEntity<String> response = http.list(bearer, "?size=100");

        assertThat(http.ids(response)).containsExactlyInAnyOrder(coordT.id(), tmT.id(), tmT2, tmT3);
        assertThat(http.totalCount(response)).isEqualTo(4);
        // Não vê outro COORD (nem de Tecnologia), TEAM_MEMBER de outro departamento nem MANAGER
        assertThat(http.ids(response)).doesNotContain(coordT2, tmA, coordA, mgrT.id(), mgrA);
    }

    // R003-04 CA-03, R003-02 CA-03 (o ADMIN nunca aparece, R002-02 CA-03)
    @Test
    void managerAndAdminListAllActive() {
        givenBaseScenario();
        List<String> allActive = List.of(tmT.id(), tmT2, tmT3, coordT.id(), coordT2, tmA, coordA, mgrT.id(), mgrA);
        for (TestAccount actor : List.of(mgrT, admin)) {
            ResponseEntity<String> response = http.list(auth.loginOk(actor).bearer(), "?size=100");

            assertThat(http.ids(response)).containsExactlyInAnyOrderElementsOf(allActive);
            assertThat(http.totalCount(response)).isEqualTo(allActive.size());
            assertThat(http.ids(response)).doesNotContain(admin.id());
        }
    }

    // R003-04 CA-04, R003-02 CA-05: inativos só para quem os gerencia
    @Test
    void inactiveListingFollowsManagePermission() {
        givenBaseScenario();
        String query = "?status=INACTIVE&size=100";

        ResponseEntity<String> forTm = http.list(auth.loginOk(tmT).bearer(), query);
        assertThat(http.ids(forTm)).isEmpty();
        assertThat(forTm.getHeaders().getFirst("X-Total-Count")).isEqualTo("0");

        ResponseEntity<String> forCoord = http.list(auth.loginOk(coordT).bearer(), query);
        assertThat(http.ids(forCoord)).containsExactly(inactiveTmT);
        assertThat(http.totalCount(forCoord)).isEqualTo(1);

        ResponseEntity<String> forManager = http.list(auth.loginOk(mgrT).bearer(), query);
        assertThat(http.ids(forManager))
            .containsExactlyInAnyOrder(inactiveTmT, inactiveTmA, inactiveCoordT, inactiveCoordA)
            .doesNotContain(inactiveMgrA);
        assertThat(http.totalCount(forManager)).isEqualTo(4);

        ResponseEntity<String> forAdmin = http.list(auth.loginOk(admin).bearer(), query);
        assertThat(http.ids(forAdmin))
            .containsExactlyInAnyOrder(inactiveTmT, inactiveTmA, inactiveCoordT, inactiveCoordA, inactiveMgrA);
        assertThat(http.totalCount(forAdmin)).isEqualTo(5);
    }

    // R003-04 CA-05: filtros nunca ampliam o alcance
    @Test
    void filtersNeverWidenScope() {
        givenBaseScenario();
        String bearer = auth.loginOk(coordT).bearer();

        for (String query : List.of("?department=Arquitetura", "?role=MANAGER", "?email=" + tmA,
            "?email=" + mgrA, "?name=Oculta", "?name=Manager", "?name=Coord Dois",
            "?status=INACTIVE&department=Arquitetura", "?status=INACTIVE&role=COORD",
            "?department=Arquitetura&role=TEAM_MEMBER", "?email=" + coordT2)) {
            ResponseEntity<String> response = http.list(bearer, query);
            assertThat(response.getStatusCode().value()).as(query).isEqualTo(200);
            assertThat(http.ids(response)).as(query).isEmpty();
            assertThat(response.getHeaders().getFirst("X-Total-Count")).as(query).isEqualTo("0");
        }
        // role=COORD: só ele mesmo
        ResponseEntity<String> coords = http.list(bearer, "?role=COORD");
        assertThat(http.ids(coords)).containsExactly(coordT.id());
        assertThat(http.totalCount(coords)).isEqualTo(1);
        // Filtro dentro do alcance continua funcionando
        assertThat(http.ids(http.list(bearer, "?email=" + tmT2))).containsExactly(tmT2);
        assertThat(http.ids(http.list(bearer, "?name=Visivel"))).containsExactlyInAnyOrder(tmT2, tmT3);
    }

    // R003-04 CA-06 e CA-08, R003-22 CA-01: 30 fora do alcance, 5 dentro, size=2 → 5 no total, páginas sem lacunas
    @Test
    void paginationDoesNotLeakHiddenRecords() {
        Set<String> inScope = givenThirtyHiddenAndFiveVisible();
        String bearer = auth.loginOk(coordT).bearer();

        List<String> seen = new ArrayList<>();
        int[] expectedSizes = {2, 2, 1};
        for (int page = 0; page < expectedSizes.length; page++) {
            ResponseEntity<String> response = http.list(bearer, "?size=2&page=" + page);
            assertThat(response.getStatusCode().value()).isEqualTo(200);
            assertThat(http.ids(response)).as("página %s", page).hasSize(expectedSizes[page]);
            assertThat(response.getHeaders().getFirst("X-Total-Count")).isEqualTo("5");
            assertThat(response.getHeaders().getFirst(HttpHeaders.LINK))
                .contains("</employees?page=2&size=2>; rel=\"last\"");
            seen.addAll(http.ids(response));
        }
        // Sem lacunas nem repetições: as três páginas juntas são exatamente o alcance
        assertThat(seen).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(inScope);

        ResponseEntity<String> beyond = http.list(bearer, "?size=2&page=3");
        assertThat(http.ids(beyond)).isEmpty();
        assertThat(beyond.getHeaders().getFirst("X-Total-Count")).isEqualTo("5");

        // Mesmo com filtro que casa com todos (nome comum), o total conta só o alcance
        ResponseEntity<String> filtered = http.list(bearer, "?name=Pessoa&size=2");
        assertThat(filtered.getHeaders().getFirst("X-Total-Count")).isEqualTo("4");
        assertThat(filtered.getHeaders().getFirst(HttpHeaders.LINK))
            .contains("</employees?name=Pessoa&page=1&size=2>; rel=\"last\"");
    }

    // R003-04 CA-07: página enorme (atalho do R001-10 CA-06) mantém o total e o last do alcance
    @Test
    void hugePageKeepsScopedTotalAndLink() {
        givenThirtyHiddenAndFiveVisible();
        String bearer = auth.loginOk(coordT).bearer();

        ResponseEntity<String> big = http.list(bearer, "?page=21474837&size=100");
        assertThat(big.getStatusCode().value()).isEqualTo(200);
        assertThat(http.ids(big)).isEmpty();
        assertThat(big.getHeaders().getFirst("X-Total-Count")).isEqualTo("5");
        assertThat(big.getHeaders().getFirst(HttpHeaders.LINK))
            .contains("</employees?page=0&size=100>; rel=\"last\"")
            .contains("</employees?page=0&size=100>; rel=\"prev\"");

        ResponseEntity<String> small = http.list(bearer, "?page=21474837&size=2");
        assertThat(http.ids(small)).isEmpty();
        assertThat(small.getHeaders().getFirst("X-Total-Count")).isEqualTo("5");
        assertThat(small.getHeaders().getFirst(HttpHeaders.LINK))
            .contains("</employees?page=2&size=2>; rel=\"last\"")
            .contains("</employees?page=2&size=2>; rel=\"prev\"");

        // Para o TEAM_MEMBER, o atalho também conta só ele mesmo
        ResponseEntity<String> forTm = http.list(auth.loginOk(tmT).bearer(), "?page=21474837&size=100");
        assertThat(forTm.getHeaders().getFirst("X-Total-Count")).isEqualTo("1");
        assertThat(forTm.getHeaders().getFirst(HttpHeaders.LINK)).contains("page=0&size=100>; rel=\"last\"");
    }

    // ---- cenários ----

    private void givenBaseScenario() {
        tmT = fixtures.employee(false, "TEAM_MEMBER", "Tecnologia", "Ator Tm");
        tmT2 = fixtures.employee(false, "TEAM_MEMBER", "Tecnologia", "Pessoa Visivel Um").id();
        tmT3 = fixtures.employee(false, "TEAM_MEMBER", "Tecnologia", "Pessoa Visivel Dois").id();
        coordT = fixtures.employee(false, "COORD", "Tecnologia", "Ator Coord");
        coordT2 = fixtures.employee(false, "COORD", "Tecnologia", "Coord Dois").id();
        tmA = fixtures.employee(false, "TEAM_MEMBER", "Arquitetura", "Pessoa Oculta").id();
        coordA = fixtures.employee(false, "COORD", "Arquitetura", "Coord Arquitetura").id();
        mgrT = fixtures.employee(false, "MANAGER", "Tecnologia", "Manager Tecnologia");
        mgrA = fixtures.employee(false, "MANAGER", "Arquitetura", "Manager Arquitetura").id();
        inactiveTmT = fixtures.inactiveEmployee("TEAM_MEMBER", "Tecnologia", "Inativo Tm T").id();
        inactiveTmA = fixtures.inactiveEmployee("TEAM_MEMBER", "Arquitetura", "Inativo Tm A").id();
        inactiveCoordT = fixtures.inactiveEmployee("COORD", "Tecnologia", "Inativo Coord T").id();
        inactiveCoordA = fixtures.inactiveEmployee("COORD", "Arquitetura", "Inativo Coord A").id();
        inactiveMgrA = fixtures.inactiveEmployee("MANAGER", "Arquitetura", "Inativo Manager A").id();
        admin = fixtures.admin(false);
    }

    /**
     * R003-04 CA-06: 30 registros fora do alcance de {@code COORD-T} (de todos os cargos e departamentos, inclusive
     * TEAM_MEMBER inativos de Tecnologia) e 5 dentro (ele mesmo e 4 TEAM_MEMBER ativos de Tecnologia). Os nomes
     * ocultos ordenam antes e depois dos visíveis, para que um filtro em memória depois do {@code LIMIT} deixasse
     * lacunas. Devolve as funcionais do alcance.
     */
    private Set<String> givenThirtyHiddenAndFiveVisible() {
        Set<String> inScope = new HashSet<>();
        coordT = fixtures.employee(false, "COORD", "Tecnologia", "Mario Coord");
        inScope.add(coordT.id());
        for (int i = 0; i < 4; i++) {
            inScope.add(fixtures.employee(false, "TEAM_MEMBER", "Tecnologia", "Pessoa Visivel " + (char) ('A' + i))
                .id());
        }
        String[][] hidden = {
            {"TEAM_MEMBER", "Arquitetura"}, {"COORD", "Tecnologia"}, {"COORD", "Arquitetura"},
            {"MANAGER", "Tecnologia"}, {"MANAGER", "Arquitetura"}, {"TEAM_MEMBER", "E-commerce"}};
        for (int i = 0; i < 30; i++) {
            String[] kind = hidden[i % hidden.length];
            String name = (i % 2 == 0 ? "Aaa Oculta " : "Zzz Oculta ") + (char) ('A' + i % 26);
            fixtures.employee(false, kind[0], kind[1], name);
        }
        // Também fora do alcance: TEAM_MEMBER inativo de Tecnologia (a listagem padrão é ACTIVE)
        fixtures.inactiveEmployee("TEAM_MEMBER", "Tecnologia", "Pessoa Inativa");
        tmT = fixtures.employee(false, "TEAM_MEMBER", "Recursos Humanos", "Tm Recursos Humanos");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM employees", Integer.class)).isEqualTo(37);
        return inScope;
    }
}
