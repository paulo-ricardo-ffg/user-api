package com.user.userapi.adapter.out.persistence;

import com.user.userapi.application.account.AccountIdAlreadyExistsException;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.employee.EmployeeId;
import java.sql.ResultSet;
import java.util.Objects;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link AccountRepository} com Spring Data JPA. Os métodos de escrita entram na transação aberta pelo
 * {@code TransactionRunner} ou abrem uma própria; os que dependem de lock exigem transação já aberta.
 */
@Component
public class AccountPersistenceAdapter implements AccountRepository {

    static final String PRIMARY_KEY_CONSTRAINT = "pk_accounts";

    /**
     * Chave do lock consultivo ({@code pg_advisory_xact_lock}) que serializa a criação do primeiro ADMIN
     * (R002-21 CA-04). Valor fixo e exclusivo desta aplicação: os bytes ASCII de "userapi" seguidos de 0x01.
     * Mudar o valor quebra a exclusão mútua entre instâncias de versões diferentes.
     */
    static final long ADMIN_CREATION_LOCK_KEY = 0x7573657261706901L;

    static final String ADMIN_CREATION_LOCK_SQL = "SELECT pg_advisory_xact_lock(?)";

    private final AccountJpaRepository repository;
    private final AccountJpaMapper mapper;
    private final JdbcTemplate jdbcTemplate;

    public AccountPersistenceAdapter(AccountJpaRepository repository, AccountJpaMapper mapper,
                                     JdbcTemplate jdbcTemplate) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate");
    }

    @Override
    public boolean existsById(EmployeeId id) {
        return repository.existsById(id.value());
    }

    @Override
    public boolean existsAdmin() {
        return repository.existsByType(AccountType.ADMIN);
    }

    /** As tabelas são pequenas; a contagem simples basta (design 004, "Métodos novos nos repositórios"). */
    @Override
    public boolean existsAny() {
        return repository.count() > 0;
    }

    @Override
    public Optional<Account> findById(EmployeeId id) {
        return repository.findById(id.value()).map(mapper::toDomain);
    }

    /** O lock de linha só faz sentido até o fim de uma transação maior; fora dela, falha (MANDATORY). */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Account> findByIdForUpdate(EmployeeId id) {
        return repository.findByIdForUpdate(id.value()).map(mapper::toDomain);
    }

    @Override
    @Transactional
    public void insert(Account account) {
        try {
            repository.saveAndFlush(mapper.toNewEntity(account));
        } catch (DataIntegrityViolationException violation) {
            if (PRIMARY_KEY_CONSTRAINT.equalsIgnoreCase(ConstraintViolations.nameOf(violation))) {
                throw new AccountIdAlreadyExistsException();
            }
            throw violation;
        }
    }

    /**
     * Copia o estado do agregado sobre a entidade gerenciada (já carregada por {@link #findByIdForUpdate} na mesma
     * transação) e sincroniza. Sem {@code merge}: uma conta inexistente é erro, nunca um insert silencioso.
     */
    @Override
    @Transactional
    public void update(Account account) {
        AccountJpaEntity managed = repository.findById(account.id().value())
            .orElseThrow(() -> new IllegalStateException("Conta inexistente não pode ser atualizada."));
        managed.copyMutableStateFrom(mapper.toExistingEntity(account));
        repository.flush();
    }

    /** Usa a mesma conexão da transação JPA em curso; o lock é liberado no commit ou no rollback. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void acquireAdminCreationLock() {
        jdbcTemplate.query(ADMIN_CREATION_LOCK_SQL, (ResultSetExtractor<Void>) (ResultSet resultSet) -> null,
            ADMIN_CREATION_LOCK_KEY);
    }
}
