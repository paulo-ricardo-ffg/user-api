package com.user.userapi.application.account;

import java.time.Instant;

/**
 * Tokens entregues no login e no refresh. {@code accessTokenExpiresAt} nunca passa de {@code sessionExpiresAt}
 * (R002-07 CA-02). O {@code toString()} mascara os dois tokens (R002-24 CA-03).
 */
public record IssuedTokens(String accessToken, Instant accessTokenExpiresAt, String refreshToken,
                           Instant sessionExpiresAt, boolean passwordChangeRequired) {

    @Override
    public String toString() {
        return "IssuedTokens[accessToken=***, accessTokenExpiresAt=" + accessTokenExpiresAt
            + ", refreshToken=***, sessionExpiresAt=" + sessionExpiresAt
            + ", passwordChangeRequired=" + passwordChangeRequired + "]";
    }
}
