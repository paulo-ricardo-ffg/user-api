package com.user.userapi.application.account.port.out;

/** Gera o valor opaco e aleatório do refresh token (R002-09). */
public interface RefreshTokenGenerator {

    String generate();
}
