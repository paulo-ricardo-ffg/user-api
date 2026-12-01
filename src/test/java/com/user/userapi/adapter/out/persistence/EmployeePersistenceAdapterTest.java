package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeConcurrentUpdateException;
import com.user.userapi.application.employee.EmployeeIdAlreadyExistsException;
import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.domain.authorization.ListingScope;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/**
 * T13: tradução de erros do banco, paginação/ordenação e exclusão lógica, com o repositório do Spring Data
 * mockado (sem contexto Spring, R001-16 CA-02).
 */
@ExtendWith(MockitoExtension.class)
class EmployeePersistenceAdapterTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant CREATED = Instant.parse("2026-11-01T10:00:00Z");
    private static final Instant UPDATED = Instant.parse("2026-11-28T12:00:00Z");
    /** Alcance do ADMIN (todos os cargos, qualquer departamento): mantém o comportamento testado na spec 001. */
    private static final ListingScope ADMIN_SCOPE = new ListingScope(null, Set.of(Role.values()), null);

    @Mock
    private EmployeeJpaRepository repository;

    private final EmployeeJpaMapper mapper = new EmployeeJpaMapper();

    private EmployeePersistenceAdapter adapter;

    @BeforeEach
    void setUp() {
        adapter = new EmployeePersistenceAdapter(repository, mapper);
    }

    private static Employee newEmployee() {
        return Employee.register(EmployeeId.of("123456789"), "Ana Souza",
            Email.of("ana.souza@itau-unibanco.com.br", DOMAIN), new Department("Tecnologia"), Role.TEAM_MEMBER,
            CREATED);
    }

    private static Employee persistedEmployee(String id, String name, EmployeeStatus status, long version) {
        return Employee.restore(EmployeeId.of(id), name, Email.of(id + "@itau-unibanco.com.br", DOMAIN),
            new Department("Tecnologia"), Role.COORD, status, CREATED, UPDATED, version);
    }

    /** Mesmo formato que o Spring produz quando o Hibernate informa uma violação de constraint. */
    private static DataIntegrityViolationException violationOf(String constraintName) {
        ConstraintViolationException cause = new ConstraintViolationException(
            "could not execute statement", new SQLException("duplicate key value", "23505"), constraintName);
        return new DataIntegrityViolationException("could not execute statement", cause);
    }

    // R001-05 CA-03: a constraint unique do e-mail vira a exceção da aplicação (-> 409)
    @Test
    void emailUniqueViolationBecomesEmailAlreadyInUse() {
        when(repository.saveAndFlush(any())).thenThrow(violationOf("uk_employees_email"));

        assertThatThrownBy(() -> adapter.saveNew(newEmployee()))
            .isInstanceOf(EmailAlreadyInUseException.class);
    }

    // R001-02 CA-02: colisão de chave primária vira a exceção tratada pelo laço de novas tentativas
    @Test
    void primaryKeyViolationBecomesIdAlreadyExists() {
        when(repository.saveAndFlush(any())).thenThrow(violationOf("pk_employees"));

        assertThatThrownBy(() -> adapter.saveNew(newEmployee()))
            .isInstanceOf(EmployeeIdAlreadyExistsException.class);
    }

    // Design: a comparação do nome da constraint ignora maiúsculas/minúsculas
    @ParameterizedTest
    @ValueSource(strings = {"UK_EMPLOYEES_EMAIL", "Uk_Employees_Email"})
    void emailConstraintNameIsComparedIgnoringCase(String constraintName) {
        when(repository.saveAndFlush(any())).thenThrow(violationOf(constraintName));

        assertThatThrownBy(() -> adapter.saveNew(newEmployee()))
            .isInstanceOf(EmailAlreadyInUseException.class);
    }

    // Design: a comparação do nome da constraint ignora maiúsculas/minúsculas
    @ParameterizedTest
    @ValueSource(strings = {"PK_EMPLOYEES", "Pk_Employees"})
    void primaryKeyConstraintNameIsComparedIgnoringCase(String constraintName) {
        when(repository.saveAndFlush(any())).thenThrow(violationOf(constraintName));

        assertThatThrownBy(() -> adapter.saveNew(newEmployee()))
            .isInstanceOf(EmployeeIdAlreadyExistsException.class);
    }

    // Design: qualquer outra violação é relançada sem alteração (-> 500 genérico)
    @ParameterizedTest
    @ValueSource(strings = {"fk_employees_department", "ck_employees_name_length", "uk_employees_email_old"})
    void otherConstraintViolationIsRethrown(String constraintName) {
        DataIntegrityViolationException violation = violationOf(constraintName);
        when(repository.saveAndFlush(any())).thenThrow(violation);

        assertThatThrownBy(() -> adapter.saveNew(newEmployee())).isSameAs(violation);
    }

    // Design: violação sem causa do Hibernate (sem nome de constraint) é relançada sem alteração
    @Test
    void violationWithoutConstraintNameIsRethrown() {
        DataIntegrityViolationException violation = new DataIntegrityViolationException("not null violation");
        when(repository.saveAndFlush(any())).thenThrow(violation);

        assertThatThrownBy(() -> adapter.saveNew(newEmployee())).isSameAs(violation);
    }

    // R001-08 CA-01: salvar um funcionário novo devolve o estado persistido (version atribuída pelo banco)
    @Test
    void saveNewPersistsAndReturnsSavedState() {
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> {
            EmployeeJpaEntity sent = invocation.getArgument(0);
            Employee asSent = mapper.toDomain(sent);
            return mapper.toEntity(Employee.restore(asSent.id(), asSent.name(), asSent.email(),
                asSent.department(), asSent.role(), asSent.status(), asSent.createdAt(), asSent.updatedAt(), 0L));
        });

        Employee saved = adapter.saveNew(newEmployee());

        ArgumentCaptor<EmployeeJpaEntity> sent = ArgumentCaptor.forClass(EmployeeJpaEntity.class);
        verify(repository).saveAndFlush(sent.capture());
        assertThat(mapper.toDomain(sent.getValue()).version()).isNull();
        assertThat(saved.id().value()).isEqualTo("123456789");
        assertThat(saved.email().value()).isEqualTo("ana.souza@itau-unibanco.com.br");
        assertThat(saved.status()).isEqualTo(EmployeeStatus.ACTIVE);
        assertThat(saved.version()).isZero();
    }

    // R001-11 CA-05: falha de bloqueio otimista vira a exceção da aplicação (-> 409)
    @Test
    void optimisticLockBecomesConcurrentUpdate() {
        Employee employee = persistedEmployee("123456789", "Ana Souza", EmployeeStatus.ACTIVE, 3L);
        employee.deactivate(UPDATED.plusSeconds(60));
        when(repository.saveAndFlush(any())).thenThrow(new OptimisticLockingFailureException("stale"));

        assertThatThrownBy(() -> adapter.update(employee))
            .isInstanceOf(EmployeeConcurrentUpdateException.class);
    }

    // R001-11 CA-04: a desativação é salva via update e nada é apagado
    @Test
    @SuppressWarnings("unchecked")
    void updateNeverDeletes() {
        Employee employee = persistedEmployee("123456789", "Ana Souza", EmployeeStatus.ACTIVE, 3L);
        Instant deactivatedAt = UPDATED.plusSeconds(60);
        employee.deactivate(deactivatedAt);
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Employee result = adapter.update(employee);

        ArgumentCaptor<EmployeeJpaEntity> sent = ArgumentCaptor.forClass(EmployeeJpaEntity.class);
        verify(repository).saveAndFlush(sent.capture());
        Employee asSent = mapper.toDomain(sent.getValue());
        assertThat(asSent.status()).isEqualTo(EmployeeStatus.INACTIVE);
        assertThat(asSent.updatedAt()).isEqualTo(deactivatedAt);
        assertThat(asSent.version()).isEqualTo(3L);
        assertThat(result.status()).isEqualTo(EmployeeStatus.INACTIVE);

        verify(repository, never()).delete(any(EmployeeJpaEntity.class));
        verify(repository, never()).delete(any(Specification.class));
        verify(repository, never()).deleteById(anyString());
        verify(repository, never()).deleteAll();
        verify(repository, never()).deleteAll(anyIterable());
        verify(repository, never()).deleteAllById(anyIterable());
        verify(repository, never()).deleteAllInBatch();
        verify(repository, never()).deleteAllInBatch(anyIterable());
        verify(repository, never()).deleteAllByIdInBatch(anyIterable());
    }

    // R001-10 CA-04, CA-05: paginação e ordenação estável (nome, depois id, crescente) ficam a cargo do banco
    @Test
    @SuppressWarnings("unchecked")
    void searchSortsByNameThenId() {
        List<EmployeeJpaEntity> rows = List.of(
            mapper.toEntity(persistedEmployee("200000000", "Maria Silva", EmployeeStatus.ACTIVE, 0L)),
            mapper.toEntity(persistedEmployee("300000000", "Maria Silva", EmployeeStatus.ACTIVE, 1L)));
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
            .thenAnswer(invocation -> new PageImpl<>(rows, invocation.getArgument(1), 45));

        PageResult<Employee> result = adapter.search(
            new EmployeeSearchCriteria("silva", null, "Tecnologia", Role.COORD, null), ADMIN_SCOPE, new PageQuery(1, 20));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort().toList())
            .containsExactly(Sort.Order.asc("name"), Sort.Order.asc("id"));

        assertThat(result.totalElements()).isEqualTo(45);
        assertThat(result.page()).isEqualTo(1);
        assertThat(result.size()).isEqualTo(20);
        assertThat(result.items()).extracting(e -> e.id().value()).containsExactly("200000000", "300000000");
        assertThat(result.items()).extracting(Employee::version).containsExactly(0L, 1L);
    }

    // R001-09 CA-02: página vazia vira resultado vazio com o total filtrado
    @Test
    @SuppressWarnings("unchecked")
    void searchWithoutMatchesReturnsEmptyResult() {
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
            .thenAnswer(invocation -> new PageImpl<>(List.of(), invocation.getArgument(1), 0));

        PageResult<Employee> result = adapter.search(
            new EmployeeSearchCriteria("ninguem", null, null, null, null), ADMIN_SCOPE, new PageQuery(0, 20));

        assertThat(result.items()).isEmpty();
        assertThat(result.totalElements()).isZero();
        assertThat(result.page()).isZero();
        assertThat(result.size()).isEqualTo(20);
    }

    // R001-05: a existência por e-mail usa o valor normalizado (qualquer status)
    @Test
    void existsByEmailUsesNormalizedValue() {
        when(repository.existsByEmail("ana.souza@itau-unibanco.com.br")).thenReturn(true);

        assertThat(adapter.existsByEmail(Email.of(" Ana.Souza@ITAU-UNIBANCO.COM.BR ", DOMAIN))).isTrue();
    }

    // R001-02 CA-02: a existência por id delega à busca por chave primária
    @Test
    void existsByIdDelegatesToRepository() {
        when(repository.existsById("123456789")).thenReturn(true);
        when(repository.existsById("987654321")).thenReturn(false);

        assertThat(adapter.existsById(EmployeeId.of("123456789"))).isTrue();
        assertThat(adapter.existsById(EmployeeId.of("987654321"))).isFalse();
    }

    // R001-11 CA-01: findById converte a entidade para o modelo de domínio
    @Test
    void findByIdConvertsEntityToDomain() {
        Employee stored = persistedEmployee("123456789", "Ana Souza", EmployeeStatus.INACTIVE, 2L);
        when(repository.findById("123456789")).thenReturn(Optional.of(mapper.toEntity(stored)));
        when(repository.findById("987654321")).thenReturn(Optional.empty());

        Optional<Employee> found = adapter.findById(EmployeeId.of("123456789"));

        assertThat(found).isPresent();
        assertThat(found.get().status()).isEqualTo(EmployeeStatus.INACTIVE);
        assertThat(found.get().version()).isEqualTo(2L);
        assertThat(adapter.findById(EmployeeId.of("987654321"))).isEmpty();
    }

    // ---- Spec 003: alcance na consulta (R003-04) e e-mail duplicado no update (R003-03 CA-05) ----

    /** Alcance do COORD de Tecnologia: ele mesmo ou TEAM_MEMBER de Tecnologia. */
    private static final ListingScope COORD_SCOPE = new ListingScope(EmployeeId.of("200000001"),
        Set.of(Role.TEAM_MEMBER), new Department("Tecnologia"));

    /**
     * Aplica a especificação a um {@code Root} e a um {@code CriteriaBuilder} falsos e confere que o predicado do
     * alcance foi montado: {@code id = self} e {@code role IN roles AND department = d}.
     */
    @SuppressWarnings("unchecked")
    private static void assertAppliesCoordScope(Specification<EmployeeJpaEntity> specification) {
        Root<EmployeeJpaEntity> root = mock(Root.class, RETURNS_DEEP_STUBS);
        CriteriaQuery<?> query = mock(CriteriaQuery.class);
        CriteriaBuilder cb = mock(CriteriaBuilder.class, RETURNS_DEEP_STUBS);

        specification.toPredicate(root, query, cb);

        verify(cb).equal(root.get("id"), "200000001");
        verify(root.get("role")).in(Set.of(Role.TEAM_MEMBER));
        verify(cb).equal(root.get("department"), "Tecnologia");
        verify(cb).equal(root.get("status"), EmployeeStatus.ACTIVE);
    }

    // R003-04 CA-06 a CA-08: a página e a contagem do atalho de página enorme recebem a especificação com o alcance
    @Test
    @SuppressWarnings("unchecked")
    void pageAndShortcutCountUseSameScopedSpecification() {
        EmployeeSearchCriteria active = new EmployeeSearchCriteria(null, null, null, null, null);
        when(repository.findAll(any(Specification.class), any(Pageable.class)))
            .thenAnswer(invocation -> new PageImpl<>(List.of(), invocation.getArgument(1), 5));
        when(repository.count(any(Specification.class))).thenReturn(5L);

        PageResult<Employee> page = adapter.search(active, COORD_SCOPE, new PageQuery(0, 2));
        PageResult<Employee> huge = adapter.search(active, COORD_SCOPE, new PageQuery(21474837, 100));

        ArgumentCaptor<Specification<EmployeeJpaEntity>> pageSpecification = ArgumentCaptor.forClass(Specification.class);
        ArgumentCaptor<Specification<EmployeeJpaEntity>> countSpecification =
            ArgumentCaptor.forClass(Specification.class);
        verify(repository).findAll(pageSpecification.capture(), any(Pageable.class));
        verify(repository).count(countSpecification.capture());
        assertAppliesCoordScope(pageSpecification.getValue());
        assertAppliesCoordScope(countSpecification.getValue());
        assertThat(page.totalElements()).isEqualTo(5);
        assertThat(huge.items()).isEmpty();
        assertThat(huge.totalElements()).isEqualTo(5);
    }

    // R003-03 CA-05: e-mail tomado por outro registro entre a verificação e a gravação do update -> 409
    @Test
    void updateTranslatesEmailUniqueViolation() {
        Employee employee = persistedEmployee("123456789", "Ana Souza", EmployeeStatus.ACTIVE, 3L);
        when(repository.saveAndFlush(any())).thenThrow(violationOf("uk_employees_email"));

        assertThatThrownBy(() -> adapter.update(employee)).isExactlyInstanceOf(EmailAlreadyInUseException.class);

        DataIntegrityViolationException other = violationOf("fk_employees_department");
        doThrow(other).when(repository).saveAndFlush(any());
        assertThatThrownBy(() -> adapter.update(employee)).isSameAs(other);
    }
}