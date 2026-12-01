package com.user.userapi.adapter.in.web.security;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.port.in.LoadAuthenticatedUserUseCase;
import java.util.Objects;
import java.util.Optional;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/**
 * Converte o JWT já validado (assinatura, emissor e tempo) no usuário autenticado (R002-14).
 *
 * <p>Lê só {@code sub} e {@code sid}; qualquer outro claim (por exemplo, cargo ou departamento forjados) é ignorado
 * (R002-14 CA-04). Sessão, conta, situação, cargo e departamento vêm de {@link LoadAuthenticatedUserUseCase}. Se o
 * usuário não puder ser carregado, lança uma exceção de autenticação com texto genérico, que o filtro do resource
 * server transforma em 401 pelo entry point (o texto nunca chega à resposta). Uma falha que não seja de autenticação
 * (por exemplo, banco fora) vira {@link AuthenticationServiceException}, que o entry point responde com 500.
 */
public final class AuthenticatedUserJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    /** Nome do claim com o id da sessão (o mesmo usado na emissão). */
    static final String SESSION_CLAIM = "sid";

    /**
     * Texto interno da falha; nunca chega à resposta (o entry point usa texto fixo). Sem acentos de propósito: o
     * {@code BearerTokenError} só aceita ASCII imprimível na descrição (RFC 6750) e trocaria o texto pelo padrão.
     */
    static final String FAILURE_MESSAGE = "Autenticacao invalida.";

    /** Texto interno da falha de infraestrutura; nunca chega à resposta nem leva a mensagem da causa. */
    static final String INFRASTRUCTURE_FAILURE_MESSAGE = "Falha de infraestrutura ao carregar o usuario autenticado.";

    private final LoadAuthenticatedUserUseCase loadAuthenticatedUser;

    public AuthenticatedUserJwtConverter(LoadAuthenticatedUserUseCase loadAuthenticatedUser) {
        this.loadAuthenticatedUser = Objects.requireNonNull(loadAuthenticatedUser, "loadAuthenticatedUser");
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        String subject = jwt.getSubject();
        String sessionId = jwt.getClaimAsString(SESSION_CLAIM);
        Optional<AuthenticatedUser> user;
        try {
            user = loadAuthenticatedUser.load(subject, sessionId);
        } catch (AuthenticationException credentialFailure) {
            throw credentialFailure;
        } catch (RuntimeException infrastructureFailure) {
            // Banco fora ou outro erro que não é de credencial: vira 500 no entry point, não 401 (design 002,
            // "Falha de infraestrutura"). A causa fica só para o log do entry point (a classe), nunca na resposta.
            throw new AuthenticationServiceException(INFRASTRUCTURE_FAILURE_MESSAGE, infrastructureFailure);
        }
        return user
            .map(AuthenticatedUserToken::new)
            .orElseThrow(() -> new InvalidBearerTokenException(FAILURE_MESSAGE));
    }
}
