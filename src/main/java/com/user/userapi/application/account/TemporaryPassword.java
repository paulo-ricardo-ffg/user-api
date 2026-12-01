package com.user.userapi.application.account;

import com.user.userapi.domain.account.PasswordPolicy;

/**
 * Senha temporária gerada para um funcionário (R003-07, R003-12, R003-13). Mostrada uma única vez na resposta de
 * sucesso; o banco guarda só o hash BCrypt dela.
 * <p>
 * O valor sempre cumpre o R002-18. Valor fora da política indica defeito no gerador: a exceção não repete o valor.
 * O {@code toString()} é mascarado para a senha nunca ir para log (R003-18 CA-03).
 */
public record TemporaryPassword(String value) {

    public TemporaryPassword {
        if (!PasswordPolicy.isValid(value)) {
            throw new IllegalStateException("A senha temporária gerada não atende às regras de senha.");
        }
    }

    @Override
    public String toString() {
        return "TemporaryPassword[***]";
    }
}
