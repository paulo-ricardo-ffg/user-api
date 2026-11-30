package com.user.userapi.application.account;

/**
 * Dados do login como chegaram, sem validação de formato: qualquer problema vira o 401 uniforme (R002-06).
 * O {@code toString()} mascara a senha (R002-24 CA-03).
 */
public record LoginCommand(String id, String password) {

    @Override
    public String toString() {
        return "LoginCommand[id=" + id + ", password=***]";
    }
}
