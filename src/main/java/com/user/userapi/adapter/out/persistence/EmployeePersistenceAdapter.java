package com.user.userapi.adapter.out.persistence;

import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeConcurrentUpdateException;
import com.user.userapi.application.employee.EmployeeIdAlreadyExistsException;
import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.authorization.ListingScope;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link EmployeeRepository} implementado com Spring Data JPA. Cada chamada roda na transação do próprio
 * repositório (ou entra na transação aberta pelo {@code TransactionRunner}); a consistência depende das constraints
 * do banco e da coluna {@code @Version}. A exceção é {@link #findByIdForUpdate}, que exige transação já aberta.
 */
@Component
public class EmployeePersistenceAdapter implements EmployeeRepository {

    static final String EMAIL_UNIQUE_CONSTRAINT = "uk_employees_email";
    static final String PRIMARY_KEY_CONSTRAINT = "pk_employees";
    static final Sort SORT_BY_NAME_THEN_ID = Sort.by(Sort.Direction.ASC, "name").and(Sort.by(Sort.Direction.ASC, "id"));

    private final EmployeeJpaRepository repository;
    private final EmployeeJpaMapper mapper;

    public EmployeePersistenceAdapter(EmployeeJpaRepository repository, EmployeeJpaMapper mapper) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    @Override
    public boolean existsById(EmployeeId id) {
        return repository.existsById(id.value());
    }

    /** Conta funcionários em qualquer status; tabela pequena, a contagem simples basta. */
    @Override
    public boolean existsAny() {
        return repository.count() > 0;
    }

    @Override
    public boolean existsByEmail(Email email) {
        return repository.existsByEmail(email.value());
    }

    @Override
    public Optional<Employee> findById(EmployeeId id) {
        return repository.findById(id.value()).map(mapper::toDomain);
    }

    /** O lock de linha só faz sentido até o fim de uma transação maior; fora dela, falha (MANDATORY). */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Employee> findByIdForUpdate(EmployeeId id) {
        return repository.findByIdForUpdate(id.value()).map(mapper::toDomain);
    }

    @Override
    public Employee saveNew(Employee employee) {
        try {
            return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(employee)));
        } catch (DataIntegrityViolationException violation) {
            String constraint = ConstraintViolations.nameOf(violation);
            if (EMAIL_UNIQUE_CONSTRAINT.equalsIgnoreCase(constraint)) {
                throw new EmailAlreadyInUseException();
            }
            if (PRIMARY_KEY_CONSTRAINT.equalsIgnoreCase(constraint)) {
                throw new EmployeeIdAlreadyExistsException();
            }
            throw violation;
        }
    }

    /**
     * Grava as mudanças de um funcionário existente. Colisão de versão vira {@link EmployeeConcurrentUpdateException};
     * e-mail tomado por outro registro entre a verificação e a gravação (corrida no {@code PATCH}) vira
     * {@link EmailAlreadyInUseException} (R003-03 CA-05).
     */
    @Override
    public Employee update(Employee employee) {
        try {
            return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(employee)));
        } catch (OptimisticLockingFailureException collision) {
            throw new EmployeeConcurrentUpdateException();
        } catch (DataIntegrityViolationException violation) {
            if (EMAIL_UNIQUE_CONSTRAINT.equalsIgnoreCase(ConstraintViolations.nameOf(violation))) {
                throw new EmailAlreadyInUseException();
            }
            throw violation;
        }
    }

    /**
     * A mesma especificação (filtros AND alcance) vai para a página e para a contagem do atalho de página enorme,
     * então o total e o {@code Link} contam só o alcance do ator (R003-04 CA-06 a CA-08).
     */
    @Override
    public PageResult<Employee> search(EmployeeSearchCriteria criteria, ListingScope scope, PageQuery page) {
        Specification<EmployeeJpaEntity> specification = EmployeeSpecifications.matching(criteria, scope);
        // O JPA recebe o deslocamento como int: acima de Integer.MAX_VALUE a página com certeza está vazia, então
        // só contamos os registros, para devolver o total real sem estourar (R001-10 CA-06).
        if ((long) page.page() * page.size() > Integer.MAX_VALUE) {
            return new PageResult<>(List.of(), repository.count(specification), page.page(), page.size());
        }
        PageRequest pageRequest = PageRequest.of(page.page(), page.size(), SORT_BY_NAME_THEN_ID);
        Page<EmployeeJpaEntity> result = repository.findAll(specification, pageRequest);
        return new PageResult<>(result.getContent().stream().map(mapper::toDomain).toList(),
            result.getTotalElements(), page.page(), page.size());
    }
}
