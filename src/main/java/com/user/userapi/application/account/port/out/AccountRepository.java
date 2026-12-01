package com.user.userapi.application.account.port.out;

import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.employee.EmployeeId;
import java.util.Optional;

public interface AccountRepository {

    boolean existsById(EmployeeId id);

    boolean existsAdmin();

    /** Verdadeiro se existir qualquer conta, de qualquer tipo (carga do perfil {@code demo}, R004-09). */
    boolean existsAny();

    /** Leitura simples, sem lock. */
    Optional<Account> findById(EmployeeId id);

    /** Leitura com lock de linha ({@code SELECT ... FOR UPDATE}); exige transação aberta. */
    Optional<Account> findByIdForUpdate(EmployeeId id);

    /**
     * Insere uma conta nova.
     *
     * @throws com.user.userapi.application.account.AccountIdAlreadyExistsException se a funcional já tiver conta
     */
    void insert(Account account);

    void update(Account account);

    /** Lock consultivo que serializa a criação do primeiro ADMIN; exige transação aberta. */
    void acquireAdminCreationLock();
}
