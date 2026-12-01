package com.user.userapi.application.employee.port.out;

import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.domain.authorization.ListingScope;
import com.user.userapi.domain.employee.Email;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeId;
import java.util.Optional;

public interface EmployeeRepository {

    boolean existsById(EmployeeId id);

    /** Verdadeiro se existir qualquer funcionário, ativo ou inativo (carga do perfil {@code demo}, R004-09). */
    boolean existsAny();

    /** Considera funcionários em qualquer status, inclusive inativos. */
    boolean existsByEmail(Email email);

    Optional<Employee> findById(EmployeeId id);

    /**
     * Lê o funcionário com lock de linha ({@code PESSIMISTIC_WRITE}) até o fim da transação em curso; exige transação
     * aberta. Usado quando a decisão da política depende de cargo, departamento ou situação e a operação não grava o
     * funcionário (redefinição de senha, design 003, "Trava do alvo na redefinição"): um {@code PATCH} ou
     * {@code DELETE} concorrente espera o commit em vez de mudar o alvo depois da decisão. Também é o primeiro passo
     * da reativação (design 003, correção E1). Ordem obrigatória das travas: funcionário antes da conta. Inverter a
     * ordem num caso de uso novo permite deadlock com a redefinição de senha.
     */
    Optional<Employee> findByIdForUpdate(EmployeeId id);

    /**
     * Insere um novo funcionário.
     *
     * @throws com.user.userapi.application.employee.EmployeeIdAlreadyExistsException se o id já estiver em uso
     * @throws com.user.userapi.application.employee.EmailAlreadyInUseException se o e-mail já estiver em uso
     */
    Employee saveNew(Employee employee);

    /**
     * Atualiza um funcionário existente.
     *
     * @throws com.user.userapi.application.employee.EmployeeConcurrentUpdateException em colisão de versão
     * @throws com.user.userapi.application.employee.EmailAlreadyInUseException se o novo e-mail já estiver em uso
     */
    Employee update(Employee employee);

    /**
     * Busca paginada dos funcionários que atendem aos filtros <b>e</b> estão no alcance do ator. O alcance é
     * aplicado na própria consulta, antes da paginação e na contagem (R003-04); os filtros nunca o ampliam.
     */
    PageResult<Employee> search(EmployeeSearchCriteria criteria, ListingScope scope, PageQuery page);
}
