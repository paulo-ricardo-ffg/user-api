package com.user.userapi.infrastructure;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.adapter.in.web.security.ActuatorAuthenticationEntryPoint;
import com.user.userapi.adapter.in.web.security.ProblemDetailAccessDeniedHandler;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;

/**
 * Cadeia do Spring Security só para {@code /actuator/**} (spec 006, design "Cadeia do Actuator"; R006-02 a R006-04).
 *
 * <ul>
 *   <li>{@code @Order(1)} com {@code securityMatcher("/actuator/**")}: atende só o Actuator. A cadeia JWT da
 *       {@link SecurityConfiguration} (sem ordem nem matcher) continua atendendo todo o resto, sem mudança.</li>
 *   <li>Autenticação só por HTTP Basic com a credencial técnica; nenhum resource server: o JWT nunca autentica aqui,
 *       e a cadeia JWT não conhece o usuário técnico.</li>
 *   <li>O {@link BasicAuthenticationFilter} é criado com o construtor que <b>ignora falhas</b>: credencial inválida
 *       vira anônimo. Assim {@code GET /actuator/health} continua público (só o status) com qualquer credencial
 *       errada, e as demais rotas respondem sempre o mesmo 401 do entry point.</li>
 *   <li>Sem sessão, sem cookie, sem CSRF (todos os endpoints liberados são de leitura), sem cache de requisição,
 *       sem formulário nem logout.</li>
 * </ul>
 *
 * <p>{@code AuthenticationManager}, {@code UserDetailsService} e {@code PasswordEncoder} são locais ao método, nunca
 * beans: registrar qualquer um deles mudaria a autoconfiguração de segurança da aplicação e poderia vazar o usuário
 * técnico para a cadeia JWT.
 */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(ActuatorSecurityProperties.class)
public class ActuatorSecurityConfiguration {

    /** Papel do usuário técnico; o mesmo de {@code management.endpoint.health.roles}. */
    static final String ACTUATOR_ROLE = "ACTUATOR";

    @Bean
    @Order(1)
    public SecurityFilterChain actuatorSecurityFilterChain(HttpSecurity http, ActuatorSecurityProperties properties,
                                                           ObjectMapper objectMapper) throws Exception {
        AuthenticationManager manager = actuatorAuthenticationManager(properties);
        ActuatorAuthenticationEntryPoint entryPoint = new ActuatorAuthenticationEntryPoint(objectMapper);

        http
            .securityMatcher("/actuator/**")
            .authenticationManager(manager)
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .requestCache(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .logout(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .addFilterAt(new BasicAuthenticationFilter(manager), BasicAuthenticationFilter.class)
            .authorizeHttpRequests(authorize -> authorize
                .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                .anyRequest().hasRole(ACTUATOR_ROLE))
            .exceptionHandling(exceptions -> exceptions
                .authenticationEntryPoint(entryPoint)
                .accessDeniedHandler(new ProblemDetailAccessDeniedHandler(objectMapper)));
        return http.build();
    }

    /**
     * Gerenciador local com o usuário técnico em memória (senha em BCrypt). Sem credencial configurada, o repositório
     * fica vazio: toda credencial falha e só o status do {@code health} fica acessível.
     */
    static AuthenticationManager actuatorAuthenticationManager(ActuatorSecurityProperties properties) {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        InMemoryUserDetailsManager users = new InMemoryUserDetailsManager();
        properties.credentials().ifPresent(credentials -> users.createUser(User.withUsername(credentials.username())
            .password(encoder.encode(credentials.password()))
            .roles(ACTUATOR_ROLE)
            .build()));
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(List.of(provider));
    }
}
