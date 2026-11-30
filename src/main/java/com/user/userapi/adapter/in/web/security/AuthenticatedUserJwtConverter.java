package com.user.userapi.adapter.in.web.security;

import com.user.userapi.application.account.port.in.LoadAuthenticatedUserUseCase;
import java.util.Objects;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/**
 * Converte o JWT já validado (assinatura, emissor e tempo) no usuário autenticado (R002-14).
 *
 * <p>Lê só {@code sub} e {@code sid}; qualquer outro claim (por exemplo, cargo ou departamento forjados) é ignorado
 * (R002-14 CA-04). Sessão, conta, situação, cargo e departamento vêm de {@link LoadAuthenticatedUserUseCase}. Se o
 * usuário não puder ser carregado, lança uma exceção de autenticação com texto genérico, que o filtro do resource
 * server transforma em 401 pelo entry point (o texto nunca chega à resposta).
 */
public final class AuthenticatedUserJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    /** Nome do claim com o id da sessão (o mesmo usado na emissão). */
    static final String SESSION_CLAIM = "sid";

    /**
     * Texto interno da falha; nunca chega à resposta (o entry point usa texto fixo). Sem acentos de propósito: o
     * {@code BearerTokenError} só aceita ASCII imprimível na descrição (RFC 6750) e trocaria o texto pelo padrão.
     */
    static final String FAILURE_MESSAGE = "Autenticacao invalida.";

    private final LoadAuthenticatedUserUseCase loadAuthenticatedUser;

    public AuthenticatedUserJwtConverter(LoadAuthenticatedUserUseCase loadAuthenticatedUser) {
        this.loadAuthenticatedUser = Objects.requireNonNull(loadAuthenticatedUser, "loadAuthenticatedUser");
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        String subject = jwt.getSubject();
        String sessionId = jwt.getClaimAsString(SESSION_CLAIM);
        return loadAuthenticatedUser.load(subject, sessionId)
            .map(AuthenticatedUserToken::new)
            .orElseThrow(() -> new InvalidBearerTokenException(FAILURE_MESSAGE));
    }
}
