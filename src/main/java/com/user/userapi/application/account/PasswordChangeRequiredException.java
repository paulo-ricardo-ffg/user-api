package com.user.userapi.application.account;

/** Refresh recusado porque a conta precisa trocar a senha; o usuário deve fazer login de novo (R002-19 CA-04). */
public class PasswordChangeRequiredException extends RuntimeException {

    public PasswordChangeRequiredException() {
        super("A troca de senha é obrigatória.");
    }
}
