package com.user.userapi.adapter.in.web;

import com.user.userapi.application.account.IssuedTokens;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Resposta do login e do refresh (design 002, "Contratos da API"). O {@code toString()} mascara os dois tokens
 * (R002-24 CA-03).
 */
@Schema(description = "Tokens emitidos")
public record TokenResponse(

    @Schema(description = "Access token JWT")
    String accessToken,

    @Schema(description = "Tipo do token", example = "Bearer")
    String tokenType,

    @Schema(description = "Segundos até a expiração do access token (no máximo 900)", example = "900")
    long expiresIn,

    @Schema(description = "Refresh token opaco, de uso único")
    String refreshToken,

    @Schema(description = "Fim da sessão (UTC); depois disso o refresh deixa de funcionar",
        example = "2026-11-30T14:00:00Z")
    Instant sessionExpiresAt,

    @Schema(description = "Se verdadeiro, só é possível trocar a senha ou sair")
    boolean passwordChangeRequired) {

    static final String BEARER = "Bearer";

    /**
     * Monta a resposta a partir dos tokens emitidos. {@code expiresIn} é arredondado para cima em segundos, para que
     * um token de 15 minutos emitido há poucos milissegundos ainda apareça como 900; nunca é negativo.
     */
    static TokenResponse from(IssuedTokens tokens, Clock clock) {
        long millis = Duration.between(Instant.now(clock), tokens.accessTokenExpiresAt()).toMillis();
        long seconds = millis <= 0 ? 0 : (millis + 999) / 1000;
        return new TokenResponse(tokens.accessToken(), BEARER, seconds, tokens.refreshToken(),
            tokens.sessionExpiresAt(), tokens.passwordChangeRequired());
    }

    @Override
    public String toString() {
        return "TokenResponse[accessToken=***, tokenType=" + tokenType + ", expiresIn=" + expiresIn
            + ", refreshToken=***, sessionExpiresAt=" + sessionExpiresAt
            + ", passwordChangeRequired=" + passwordChangeRequired + "]";
    }
}
