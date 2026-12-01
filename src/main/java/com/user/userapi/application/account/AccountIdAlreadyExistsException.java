package com.user.userapi.application.account;

/**
 * Lançada pelo repositório quando a funcional da conta nova já pertence a outra conta (chave primária).
 * Tratada pelos laços de novas tentativas que geram funcionais.
 */
public class AccountIdAlreadyExistsException extends RuntimeException {

    public AccountIdAlreadyExistsException() {
        super("A funcional gerada já pertence a uma conta.");
    }
}
