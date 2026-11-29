package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeConcurrentUpdateException;
import com.user.userapi.application.employee.EmployeeIdAlreadyExistsException;
import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * T23: adaptador de persistência contra um PostgreSQL real (Testcontainers) com a migration V1 do Flyway.
 *
 * <p>{@code @DataJpaTest} envolve cada teste numa transação desfeita no fim. Isso não funciona aqui: os
 * testes de concorrência e de bloqueio otimista precisam de transações independentes e confirmadas, e no
 * PostgreSQL uma violação de constraint aborta a transação em volta. Por isso a transação do teste é desativada com
 * {@code NOT_SUPPORTED} (cada chamada ao repositório roda na própria transação, como em produção) e a
 * tabela {@code employees} é limpa antes de cada teste. As linhas de {@code departments} vêm da migration
 * e nunca são alteradas.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
@Import({EmployeePersistenceAdapter.class, DepartmentPersistenceAdapter.class, EmployeeJpaMapper.class})
class EmployeePersistenceAdapterIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant NOW = Instant.parse("2026-11-28T12:00:00Z");

    @Autowired
    private EmployeePersistenceAdapter adapter;

    @Autowired
    private DepartmentPersistenceAdapter departmentAdapter;

    @Autowired
    private EmployeeJpaRepository employeeJpaRepository;

    @Autowired
    private DepartmentJpaRepository departmentJpaRepository;

    @BeforeEach
    void cleanEmployees() {
        employeeJpaRepository.deleteAllInBatch();
    }

    private static Employee employee(String id, String name, String email, String department, Role role) {
        return Employee.register(EmployeeId.of(id), name, Email.of(email, DOMAIN), new Department(department), role,
            NOW);
    }

    private Employee saveDeactivated(Employee employee) {
        Employee saved = adapter.saveNew(employee);
        saved.deactivate(NOW.plusSeconds(60));
        return adapter.update(saved);
    }

    private static List<String> ids(PageResult<Employee> result) {
        return result.items().stream().map(e -> e.id().value()).toList();
    }

    // R001-06 CA-03: a tabela recém-migrada tem exatamente os quatro departamentos
    @Test
    void departmentsHaveExactlyFourItems() {
        assertThat(departmentJpaRepository.count()).isEqualTo(4);
        assertThat(List.of("Arquitetura", "E-commerce", "Tecnologia", "Recursos Humanos"))
            .allSatisfy(name -> assertThat(departmentAdapter.existsByName(name)).as(name).isTrue());
        assertThat(departmentAdapter.existsByName("tecnologia")).isFalse();
        assertThat(departmentAdapter.existsByName("Ecommerce")).isFalse();
    }

    // R001-08 CA-01, R001-13: insere e lê de volta com a version atribuída pelo banco
    @Test
    void savesAndFindsEmployee() {
        Employee saved = adapter.saveNew(
            employee("123456789", "Ana Souza", "ana.souza@itau-unibanco.com.br", "Tecnologia", Role.COORD));

        assertThat(saved.version()).isNotNull();
        Employee found = adapter.findById(EmployeeId.of("123456789")).orElseThrow();
        assertThat(found.name()).isEqualTo("Ana Souza");
        assertThat(found.email().value()).isEqualTo("ana.souza@itau-unibanco.com.br");
        assertThat(found.department().name()).isEqualTo("Tecnologia");
        assertThat(found.role()).isEqualTo(Role.COORD);
        assertThat(found.status()).isEqualTo(EmployeeStatus.ACTIVE);
        assertThat(found.createdAt()).isEqualTo(NOW);
        assertThat(found.updatedAt()).isEqualTo(NOW);
        assertThat(adapter.existsById(EmployeeId.of("123456789"))).isTrue();
        assertThat(adapter.existsByEmail(Email.of("ana.souza@itau-unibanco.com.br", DOMAIN))).isTrue();
        assertThat(adapter.existsById(EmployeeId.of("987654321"))).isFalse();
    }

    // R001-05 CA-01, CA-03: a constraint unique rejeita um segundo funcionário ativo com o mesmo e-mail
    @Test
    void duplicateEmailOfActiveIsRejected() {
        adapter.saveNew(employee("123456789", "Ana Souza", "ana@itau-unibanco.com.br", "Tecnologia", Role.COORD));

        assertThatThrownBy(() -> adapter.saveNew(
            employee("987654321", "Ana Lima", "ANA@itau-unibanco.com.br", "Arquitetura", Role.TEAM_MEMBER)))
            .isInstanceOf(EmailAlreadyInUseException.class);
        assertThat(employeeJpaRepository.count()).isEqualTo(1);
    }

    // R001-05 CA-02: o e-mail de um funcionário inativo continua ocupado
    @Test
    void duplicateEmailOfInactiveIsRejected() {
        saveDeactivated(employee("123456789", "Ana Souza", "ana@itau-unibanco.com.br", "Tecnologia", Role.COORD));

        assertThatThrownBy(() -> adapter.saveNew(
            employee("987654321", "Ana Lima", "ana@itau-unibanco.com.br", "Arquitetura", Role.TEAM_MEMBER)))
            .isInstanceOf(EmailAlreadyInUseException.class);
        assertThat(employeeJpaRepository.count()).isEqualTo(1);
    }

    // R001-05 CA-03: dois cadastros simultâneos com o mesmo e-mail -> um salvo, o outro rejeitado
    @Test
    void concurrentSameEmailSavesOnlyOne() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        Callable<Employee> first = () -> {
            start.await();
            return adapter.saveNew(
                employee("111111111", "Ana Souza", "ana@itau-unibanco.com.br", "Tecnologia", Role.COORD));
        };
        Callable<Employee> second = () -> {
            start.await();
            return adapter.saveNew(
                employee("222222222", "Ana Lima", "ana@itau-unibanco.com.br", "Arquitetura", Role.MANAGER));
        };

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Employee> firstResult = executor.submit(first);
            Future<Employee> secondResult = executor.submit(second);
            start.countDown();

            int saved = 0;
            List<Throwable> failures = new ArrayList<>();
            for (Future<Employee> result : List.of(firstResult, secondResult)) {
                try {
                    result.get(30, TimeUnit.SECONDS);
                    saved++;
                } catch (ExecutionException e) {
                    failures.add(e.getCause());
                }
            }

            assertThat(saved).isEqualTo(1);
            assertThat(failures).singleElement().isInstanceOf(EmailAlreadyInUseException.class);
            assertThat(employeeJpaRepository.count()).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    // R001-02 CA-02: colisão de chave primária no insert é informada ao laço de novas tentativas
    @Test
    void primaryKeyCollisionIsReported() {
        adapter.saveNew(employee("123456789", "Ana Souza", "ana@itau-unibanco.com.br", "Tecnologia", Role.COORD));

        assertThatThrownBy(() -> adapter.saveNew(
            employee("123456789", "Bruno Lima", "bruno@itau-unibanco.com.br", "Tecnologia", Role.COORD)))
            .isInstanceOf(EmployeeIdAlreadyExistsException.class);
        Employee kept = adapter.findById(EmployeeId.of("123456789")).orElseThrow();
        assertThat(kept.name()).isEqualTo("Ana Souza");
    }

    // R001-11 CA-05: duas cópias do mesmo registro; a segunda atualização colide na version
    @Test
    void staleVersionUpdateIsRejected() {
        adapter.saveNew(employee("123456789", "Ana Souza", "ana@itau-unibanco.com.br", "Tecnologia", Role.COORD));
        Employee firstCopy = adapter.findById(EmployeeId.of("123456789")).orElseThrow();
        Employee secondCopy = adapter.findById(EmployeeId.of("123456789")).orElseThrow();

        firstCopy.deactivate(NOW.plusSeconds(60));
        adapter.update(firstCopy);

        secondCopy.deactivate(NOW.plusSeconds(120));
        assertThatThrownBy(() -> adapter.update(secondCopy))
            .isInstanceOf(EmployeeConcurrentUpdateException.class);

        Employee stored = adapter.findById(EmployeeId.of("123456789")).orElseThrow();
        assertThat(stored.updatedAt()).isEqualTo(NOW.plusSeconds(60));
    }

    // R001-11 CA-04: a exclusão lógica mantém a linha (o id nunca é reutilizado)
    @Test
    void deactivateKeepsRow() {
        Employee saved = adapter.saveNew(
            employee("123456789", "Ana Souza", "ana@itau-unibanco.com.br", "Tecnologia", Role.COORD));
        Long versionBefore = saved.version();

        saveDeactivatedCopy("123456789");

        assertThat(employeeJpaRepository.count()).isEqualTo(1);
        assertThat(employeeJpaRepository.existsById("123456789")).isTrue();
        Employee stored = adapter.findById(EmployeeId.of("123456789")).orElseThrow();
        assertThat(stored.status()).isEqualTo(EmployeeStatus.INACTIVE);
        assertThat(stored.updatedAt()).isEqualTo(NOW.plusSeconds(60));
        assertThat(stored.createdAt()).isEqualTo(NOW);
        assertThat(stored.version()).isGreaterThan(versionBefore);
    }

    private void saveDeactivatedCopy(String id) {
        Employee loaded = adapter.findById(EmployeeId.of(id)).orElseThrow();
        loaded.deactivate(NOW.plusSeconds(60));
        adapter.update(loaded);
    }

    private void saveSearchFixture() {
        adapter.saveNew(employee("100000001", "Ana Souza", "ana.souza@itau-unibanco.com.br", "Tecnologia",
            Role.TEAM_MEMBER));
        adapter.saveNew(employee("100000002", "Bruno Sousa", "bruno@itau-unibanco.com.br", "Tecnologia", Role.COORD));
        adapter.saveNew(employee("100000003", "Carla SOUZA", "carla.ana@itau-unibanco.com.br", "Arquitetura",
            Role.COORD));
        saveDeactivated(employee("100000004", "Diego Souza", "diego@itau-unibanco.com.br", "Tecnologia", Role.COORD));
        adapter.saveNew(employee("100000005", "Elisa Rocha", "elisa@itau-unibanco.com.br", "Recursos Humanos",
            Role.MANAGER));
        adapter.saveNew(employee("100000006", "Fabio 100% Lima", "fabio_lima@itau-unibanco.com.br", "E-commerce",
            Role.TEAM_MEMBER));
    }

    // R001-09 CA-03, CA-04: filtros "contém" sem diferenciar maiúsculas em nome e e-mail (ativos por padrão)
    @Test
    void containsFiltersIgnoreCase() {
        saveSearchFixture();

        PageResult<Employee> byName = adapter.search(
            new EmployeeSearchCriteria("sou", null, null, null, null), new PageQuery(0, 20));
        PageResult<Employee> byEmail = adapter.search(
            new EmployeeSearchCriteria(null, "ANA", null, null, null), new PageQuery(0, 20));

        assertThat(ids(byName)).containsExactly("100000001", "100000002", "100000003");
        assertThat(byName.totalElements()).isEqualTo(3);
        assertThat(ids(byEmail)).containsExactly("100000001", "100000003");
        assertThat(byEmail.totalElements()).isEqualTo(2);
    }

    // Design: curingas do LIKE no filtro são literais (escape de %, _ e \)
    @Test
    void likeWildcardsInFilterAreLiteral() {
        saveSearchFixture();

        PageResult<Employee> percent = adapter.search(
            new EmployeeSearchCriteria("100%", null, null, null, null), new PageQuery(0, 20));
        PageResult<Employee> onlyPercent = adapter.search(
            new EmployeeSearchCriteria("%", null, null, null, null), new PageQuery(0, 20));
        PageResult<Employee> underscore = adapter.search(
            new EmployeeSearchCriteria(null, "o_l", null, null, null), new PageQuery(0, 20));
        PageResult<Employee> literalUnderscore = adapter.search(
            new EmployeeSearchCriteria(null, "_", null, null, null), new PageQuery(0, 20));

        assertThat(ids(percent)).containsExactly("100000006");
        assertThat(ids(onlyPercent)).containsExactly("100000006");
        assertThat(ids(underscore)).containsExactly("100000006");
        assertThat(ids(literalUnderscore)).containsExactly("100000006");
    }

    // R001-09 CA-05, CA-06, R001-10 CA-05: filtros exatos se combinam com AND; o total conta só linhas filtradas
    @Test
    void filtersCombineAndCountOnlyFiltered() {
        saveSearchFixture();

        PageResult<Employee> techCoord = adapter.search(
            new EmployeeSearchCriteria(null, null, "Tecnologia", Role.COORD, null), new PageQuery(0, 20));
        PageResult<Employee> techFirstPage = adapter.search(
            new EmployeeSearchCriteria(null, null, "Tecnologia", null, null), new PageQuery(0, 1));
        PageResult<Employee> inactive = adapter.search(
            new EmployeeSearchCriteria(null, null, null, null, EmployeeStatus.INACTIVE), new PageQuery(0, 20));
        PageResult<Employee> nameAndDepartment = adapter.search(
            new EmployeeSearchCriteria("souza", null, "Arquitetura", Role.COORD, EmployeeStatus.ACTIVE),
            new PageQuery(0, 20));
        PageResult<Employee> wrongCaseDepartment = adapter.search(
            new EmployeeSearchCriteria(null, null, "tecnologia", null, null), new PageQuery(0, 20));
        PageResult<Employee> none = adapter.search(
            new EmployeeSearchCriteria("ninguem", null, null, null, null), new PageQuery(0, 20));

        assertThat(ids(techCoord)).containsExactly("100000002");
        assertThat(techCoord.totalElements()).isEqualTo(1);
        assertThat(ids(techFirstPage)).containsExactly("100000001");
        assertThat(techFirstPage.totalElements()).isEqualTo(2);
        assertThat(techFirstPage.totalPages()).isEqualTo(2);
        assertThat(ids(inactive)).containsExactly("100000004");
        assertThat(inactive.items()).allSatisfy(e -> assertThat(e.status()).isEqualTo(EmployeeStatus.INACTIVE));
        assertThat(ids(nameAndDepartment)).containsExactly("100000003");
        assertThat(wrongCaseDepartment.items()).isEmpty();
        assertThat(none.items()).isEmpty();
        assertThat(none.totalElements()).isZero();
    }

    // R001-10 CA-06: página cujo offset passa de Integer.MAX_VALUE -> página vazia com o total real, sem exceção
    @Test
    void hugePageReturnsEmptyResultWithRealTotal() {
        saveSearchFixture();
        EmployeeSearchCriteria active = new EmployeeSearchCriteria(null, null, null, null, null);

        PageResult<Employee> huge = adapter.search(active, new PageQuery(21474837, 100));
        PageResult<Employee> maxPage = adapter.search(active, new PageQuery(Integer.MAX_VALUE, 100));

        assertThat(huge.items()).isEmpty();
        assertThat(huge.totalElements()).isEqualTo(5);
        assertThat(huge.page()).isEqualTo(21474837);
        assertThat(huge.size()).isEqualTo(100);
        assertThat(maxPage.items()).isEmpty();
        assertThat(maxPage.totalElements()).isEqualTo(5);
        assertThat(maxPage.page()).isEqualTo(Integer.MAX_VALUE);
    }

    // R001-10 CA-06: uma página comum além da última (offset dentro de int) continua funcionando
    @Test
    void pageBeyondLastReturnsEmptyResultWithRealTotal() {
        saveSearchFixture();

        PageResult<Employee> beyond = adapter.search(
            new EmployeeSearchCriteria(null, null, "Tecnologia", null, null), new PageQuery(5, 20));

        assertThat(beyond.items()).isEmpty();
        assertThat(beyond.totalElements()).isEqualTo(2);
    }

    // R001-10 CA-04: nomes repetidos são ordenados por id, sempre na mesma ordem, entre páginas
    @Test
    void sortsByNameThenIdWithRepeatedNames() {
        adapter.saveNew(employee("300000000", "Maria Silva", "maria3@itau-unibanco.com.br", "Tecnologia", Role.COORD));
        adapter.saveNew(employee("100000001", "Maria Silva", "maria1@itau-unibanco.com.br", "Tecnologia", Role.COORD));
        adapter.saveNew(employee("900000000", "Aline Costa", "aline@itau-unibanco.com.br", "Tecnologia", Role.COORD));
        adapter.saveNew(employee("200000000", "Maria Silva", "maria2@itau-unibanco.com.br", "Tecnologia", Role.COORD));
        adapter.saveNew(employee("150000000", "Zeca Alves", "zeca@itau-unibanco.com.br", "Tecnologia", Role.COORD));
        List<String> expected = List.of("900000000", "100000001", "200000000", "300000000", "150000000");
        EmployeeSearchCriteria all = new EmployeeSearchCriteria(null, null, null, null, null);

        for (int run = 0; run < 3; run++) {
            assertThat(ids(adapter.search(all, new PageQuery(0, 20)))).containsExactlyElementsOf(expected);
        }
        List<String> paged = new ArrayList<>();
        paged.addAll(ids(adapter.search(all, new PageQuery(0, 2))));
        paged.addAll(ids(adapter.search(all, new PageQuery(1, 2))));
        paged.addAll(ids(adapter.search(all, new PageQuery(2, 2))));
        assertThat(paged).containsExactlyElementsOf(expected);
    }
}
