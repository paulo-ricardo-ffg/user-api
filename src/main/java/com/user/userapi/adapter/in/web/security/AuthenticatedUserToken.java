package com.user.userapi.adapter.in.web.security;

import com.user.userapi.application.account.AuthenticatedUser;
import java.util.List;
import java.util.Objects;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * Autenticação de uma requisição com access token válido (design 002, "Componentes").
 *
 * <p>O principal é o {@link AuthenticatedUser} relido do banco; as credenciais são {@code null} (o token não é
 * guardado). A única autoridade é {@value #PASSWORD_OK}, presente só quando a conta não está em troca obrigatória
 * de senha (R002-19). Não há autoridades de cargo: a autorização por cargo é da política pura da spec 003.
 */
public final class AuthenticatedUserToken extends AbstractAuthenticationToken {

    /** Autoridade exigida pelas rotas que pedem senha em dia. */
    public static final String PASSWORD_OK = "PASSWORD_OK";

    private final transient AuthenticatedUser user;

    public AuthenticatedUserToken(AuthenticatedUser user) {
        super(authoritiesOf(Objects.requireNonNull(user, "user")));
        this.user = user;
        super.setAuthenticated(true);
    }

    private static List<GrantedAuthority> authoritiesOf(AuthenticatedUser user) {
        return user.passwordChangeRequired() ? List.of() : List.of(new SimpleGrantedAuthority(PASSWORD_OK));
    }

    @Override
    public AuthenticatedUser getPrincipal() {
        return user;
    }

    /** O token não é guardado na autenticação. */
    @Override
    public Object getCredentials() {
        return null;
    }

    /** A funcional (não é segredo). */
    @Override
    public String getName() {
        return user.accountId().value();
    }

    /** Só o construtor marca como autenticado; ninguém pode promover a autenticação depois. */
    @Override
    public void setAuthenticated(boolean authenticated) {
        if (authenticated) {
            throw new IllegalArgumentException("A autenticação só é marcada como válida na construção.");
        }
        super.setAuthenticated(false);
    }
}
