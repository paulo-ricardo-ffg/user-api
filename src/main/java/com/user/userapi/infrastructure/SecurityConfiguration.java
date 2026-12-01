package com.user.userapi.infrastructure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.adapter.in.web.security.AuthenticatedUserJwtConverter;
import com.user.userapi.adapter.in.web.security.AuthenticatedUserToken;
import com.user.userapi.adapter.in.web.security.ProblemDetailAccessDeniedHandler;
import com.user.userapi.adapter.in.web.security.ProblemDetailAuthenticationEntryPoint;
import com.user.userapi.adapter.in.web.security.ProblemDetailRequestRejectedHandler;
import com.user.userapi.adapter.in.web.security.PublicAuthRoutesBearerTokenResolver;
import com.user.userapi.application.account.port.in.LoadAuthenticatedUserUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationEntryPointFailureHandler;
import org.springframework.security.web.firewall.RequestRejectedHandler;

/**
 * Cadeia do Spring Security das rotas de negócio (design 002, "Cadeia de filtros"; R002-22), sem
 * {@code securityMatcher}. O Actuator tem cadeia própria, em {@link ActuatorSecurityConfiguration} (spec 006).
 *
 * <ul>
 *   <li>Sem sessão HTTP, sem cookie, sem CSRF (a autenticação vai no cabeçalho {@code Authorization}, que o navegador
 *       não envia sozinho; ADR 0002), sem login por formulário nem HTTP Basic.</li>
 *   <li>Públicas: {@code POST /auth/login}, {@code POST /auth/refresh}, Swagger/OpenAPI e {@code /error}.</li>
 *   <li>{@code POST /auth/logout} e {@code POST /auth/change-password}: basta estar autenticado, inclusive com troca
 *       obrigatória de senha (R002-19 CA-02).</li>
 *   <li>Qualquer outra rota exige a autoridade {@code PASSWORD_OK} (negação por padrão; Dúvida 1 = A).</li>
 * </ul>
 * Falhas de autenticação viram 401 e a falta de {@code PASSWORD_OK} vira 403, ambos em Problem Details.
 *
 * <p>Só existe em aplicação web servlet (a aplicação real sempre é); sem servidor HTTP não há rota a proteger.
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfiguration {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtDecoder jwtDecoder,
                                                   LoadAuthenticatedUserUseCase loadAuthenticatedUser,
                                                   ObjectMapper objectMapper) throws Exception {
        ProblemDetailAuthenticationEntryPoint entryPoint = new ProblemDetailAuthenticationEntryPoint(objectMapper);
        ProblemDetailAccessDeniedHandler accessDeniedHandler = new ProblemDetailAccessDeniedHandler(objectMapper);
        AuthenticatedUserJwtConverter converter = new AuthenticatedUserJwtConverter(loadAuthenticatedUser);

        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .logout(AbstractHttpConfigurer::disable)
            .requestCache(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(authorize -> authorize
                .requestMatchers(HttpMethod.POST, "/auth/login", "/auth/refresh").permitAll()
                .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**")
                .permitAll()
                .requestMatchers("/error").permitAll()
                .requestMatchers(HttpMethod.POST, "/auth/logout", "/auth/change-password").authenticated()
                .anyRequest().hasAuthority(AuthenticatedUserToken.PASSWORD_OK))
            .oauth2ResourceServer(resourceServer -> resourceServer
                .jwt(jwt -> jwt.decoder(jwtDecoder).jwtAuthenticationConverter(converter))
                .bearerTokenResolver(new PublicAuthRoutesBearerTokenResolver())
                .authenticationEntryPoint(entryPoint)
                .accessDeniedHandler(accessDeniedHandler)
                .withObjectPostProcessor(failuresGoToEntryPoint(entryPoint)))
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(entryPoint)
                .accessDeniedHandler(accessDeniedHandler));
        return http.build();
    }

    /**
     * Por padrão, o {@code BearerTokenAuthenticationFilter} relança {@link AuthenticationServiceException} em vez de
     * chamar o entry point ({@code AuthenticationEntryPointFailureHandler}, {@code rethrowAuthenticationServiceException
     * = true}), e a exceção escaparia da cadeia para o {@code /error} do Boot. Com o relançamento desligado, toda falha
     * de autenticação passa pelo entry point: credencial vira 401 e falha de infraestrutura vira 500 em Problem Details
     * (design 002, "Falha de infraestrutura").
     */
    private static ObjectPostProcessor<BearerTokenAuthenticationFilter> failuresGoToEntryPoint(
        AuthenticationEntryPoint entryPoint) {
        return new ObjectPostProcessor<>() {
            @Override
            public <O extends BearerTokenAuthenticationFilter> O postProcess(O filter) {
                AuthenticationEntryPointFailureHandler failureHandler =
                    new AuthenticationEntryPointFailureHandler(entryPoint);
                failureHandler.setRethrowAuthenticationServiceException(false);
                filter.setAuthenticationFailureHandler(failureHandler);
                return filter;
            }
        };
    }

    /**
     * O firewall padrão do Spring Security ({@code StrictHttpFirewall}) continua ativo; este bean só troca a resposta
     * da recusa por um 400 em Problem Details. O {@code WebSecurity} procura um bean deste tipo no contexto.
     */
    @Bean
    public RequestRejectedHandler requestRejectedHandler(ObjectMapper objectMapper) {
        return new ProblemDetailRequestRejectedHandler(objectMapper);
    }
}
