package com.user.userapi.application.account.port.out;

import com.user.userapi.domain.account.PasswordHash;

/**
 * Cálculo e verificação do hash de senha (BCrypt no adaptador). O domínio e a application nunca conhecem o algoritmo.
 */
public interface PasswordHasher {

    PasswordHash hash(String raw);

    boolean matches(String raw, PasswordHash hash);

    /**
     * Gasta o mesmo tempo de uma verificação real, contra um hash fictício, sem resultado útil. Usada nos caminhos
     * de falha que não verificam a senha de verdade, para não revelar a causa pelo tempo de resposta (R002-06 CA-03).
     */
    void verifyAgainstDummy(String raw);
}
