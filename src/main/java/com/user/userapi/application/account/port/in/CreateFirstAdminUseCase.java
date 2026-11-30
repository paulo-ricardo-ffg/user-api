package com.user.userapi.application.account.port.in;

import com.user.userapi.domain.employee.EmployeeId;
import java.util.Optional;

public interface CreateFirstAdminUseCase {

    /**
     * Cria o primeiro ADMIN se ainda não existir nenhum (R002-21). Devolve a funcional criada ou vazio quando já
     * havia um ADMIN.
     *
     * @throws com.user.userapi.application.account.FirstAdminConfigurationException senha inicial ausente ou fora
     *         das regras, ou funcional livre não encontrada
     */
    Optional<EmployeeId> createIfAbsent(String initialPassword);
}
