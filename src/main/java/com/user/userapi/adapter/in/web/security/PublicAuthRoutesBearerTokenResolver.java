package com.user.userapi.adapter.in.web.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;

/**
 * Lê o Bearer do cabeçalho {@code Authorization}, exceto em {@code POST /auth/login} e {@code POST /auth/refresh}.
 *
 * <p>Nessas duas rotas públicas o cabeçalho é ignorado: sem isso, um cliente que mandasse o access token expirado
 * ao chamar o refresh receberia 401 do filtro antes de chegar à rota (R002-22 CA-02). Nas demais, delega ao
 * {@link DefaultBearerTokenResolver}, que por padrão não aceita token na query string nem no corpo de formulário.
 */
public final class PublicAuthRoutesBearerTokenResolver implements BearerTokenResolver {

    private static final Set<String> PUBLIC_POST_PATHS = Set.of("/auth/login", "/auth/refresh");

    private final BearerTokenResolver delegate = new DefaultBearerTokenResolver();

    @Override
    public String resolve(HttpServletRequest request) {
        if (isPublicAuthRoute(request)) {
            return null;
        }
        return delegate.resolve(request);
    }

    private static boolean isPublicAuthRoute(HttpServletRequest request) {
        if (!"POST".equals(request.getMethod())) {
            return false;
        }
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (uri == null) {
            return false;
        }
        String path = contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)
            ? uri.substring(contextPath.length())
            : uri;
        return PUBLIC_POST_PATHS.contains(path);
    }
}
