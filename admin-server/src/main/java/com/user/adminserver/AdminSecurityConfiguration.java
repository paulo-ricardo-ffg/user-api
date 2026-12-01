package com.user.adminserver;

import de.codecentric.boot.admin.server.config.AdminServerProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

/**
 * Segurança do painel (spec 006, R006-07 e R006-11), baseada no exemplo oficial do Spring Boot Admin para servlet.
 *
 * <ul>
 *   <li>Login por formulário e logout; tudo exige login, exceto os recursos estáticos da página de login
 *       ({@code /assets/**}, {@code /variables.css}) e a própria {@code /login}.</li>
 *   <li>CSRF ativo em todas as rotas, inclusive login e logout. O painel (Vue) lê o cookie {@code XSRF-TOKEN} e
 *       devolve o cabeçalho {@code X-XSRF-TOKEN}; por isso o cookie sem {@code HttpOnly} e o
 *       {@link CsrfTokenRequestAttributeHandler} (o padrão com XOR não aceita o valor lido do cookie). Diferente do
 *       exemplo oficial, nada é ignorado: não há clientes que se registram nem Actuator no Admin.</li>
 *   <li>Sem {@code httpBasic} e sem {@code rememberMe}.</li>
 *   <li>Um único usuário em memória, com a senha em BCrypt. Por existir um {@link UserDetailsService}, o Boot não
 *       cria o usuário padrão nem registra "Using generated security password" (R006-11 CA-01).</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class AdminSecurityConfiguration {

    /** Papel do usuário do painel. */
    static final String ADMIN_UI_ROLE = "ADMIN_UI";

    @Bean
    SecurityFilterChain adminSecurityFilterChain(HttpSecurity http, AdminServerProperties admin) throws Exception {
        String base = admin.path("/");
        SavedRequestAwareAuthenticationSuccessHandler success = new SavedRequestAwareAuthenticationSuccessHandler();
        success.setTargetUrlParameter("redirectTo");
        success.setDefaultTargetUrl(base);
        http
            .authorizeHttpRequests(a -> a
                .requestMatchers(admin.path("/assets/**"), admin.path("/variables.css"), admin.path("/login"))
                .permitAll()
                .anyRequest().authenticated())
            .formLogin(f -> f.loginPage(admin.path("/login")).successHandler(success))
            .logout(l -> l.logoutUrl(admin.path("/logout")))
            .csrf(c -> c
                .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()));
        return http.build();
    }

    @Bean
    PasswordEncoder adminPasswordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Usuário único do painel. A validação da credencial ({@link AdminSecurityProperties#credentials()}) acontece
     * aqui, na subida: sem ela, o Admin não sobe (R006-07 CA-05).
     */
    @Bean
    UserDetailsService adminUsers(AdminSecurityProperties properties, PasswordEncoder encoder) {
        AdminSecurityProperties.Credentials credentials = properties.credentials();
        return new InMemoryUserDetailsManager(User.withUsername(credentials.username())
            .password(encoder.encode(credentials.password()))
            .roles(ADMIN_UI_ROLE)
            .build());
    }
}
