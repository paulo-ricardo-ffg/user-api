# 006 — Spring Boot Admin e Actuator protegido (Fase 5): design

- **Status:** Aprovado pelo usuário em 01/12/2026 (D1 confirmada pelo orquestrador; D2, D3 e D4 = A) (01/12/2026)
- **Requisitos:** `requirements.md` desta pasta (aprovado pelo usuário em 01/12/2026). Respostas aplicadas: Dúvida 1 = **B** (registro estático no `admin-server` pela descoberta simples do Spring Cloud; **sem troca automática para A**); Dúvidas 2 a 11 = **A**.
- **ADR:** `docs/adr/0004-actuator-protegido-e-admin-com-registro-estatico.md` (Proposto).
- **Depende de:** nenhuma spec em andamento. Toca em `SecurityConfiguration` só por convivência (cadeia nova, com ordem própria); a cadeia JWT existente não é alterada.

Convenções (iguais às das specs 004 e 005):
- **"conferir"**: nome de classe, propriedade ou comportamento a confirmar na documentação oficial da versão em uso **antes** do uso. Se não existir como descrito, o design é ajustado, com aprovação, antes do código.
- **"a conferir (versão)"**: número de versão que não foi confirmado na fonte oficial durante este design. **Nenhuma versão externa foi conferida nesta sessão**: o agente não tinha acesso à web e o repositório local do Maven (`~\.m2`) não tem artefatos `de.codecentric` nem `org.springframework.cloud`. Veja "Itens a conferir antes do uso" e a **Dúvida D1 (bloqueante)**.
- "Decisão do design" marca escolhas internas e reversíveis. Nada aqui é decisão do usuário além do que está no requirements.
- Pacote base da API `com.user.userapi` (abreviado `…`). Pacote base do Admin `com.user.adminserver`.

## Visão geral

```
                    host (127.0.0.1:${ADMIN_PORT:-8081})          host (${APP_PORT:-8080})
                               │                                          │
 navegador ──login (formulário + CSRF)──► admin (SBA 3.5.x)               │
                               │  registro estático (SimpleDiscoveryClient: "user-api" → http://app:8080)
                               │  HTTP Basic com a credencial técnica (APP_SECURITY_ACTUATOR_*)
                               ▼                                          ▼
                     app: /actuator/**  ── cadeia @Order(1), Basic, stateless ── health, info, metrics
                     app: todo o resto  ── cadeia JWT existente (sem mudança)
```

- A API **não conhece** o Admin: não tem cliente do SBA, não envia credenciais e não abre endpoint de registro (Dúvida 1 = B).
- O Admin conhece a API pela configuração estática e a consulta com a credencial técnica.
- A API sobe e funciona sem o Admin (R006-08 CA-04). O Admin sobe sem a API (mostra a instância como fora do ar até ela responder).

## Modelo de domínio
Sem mudanças. Nenhuma classe de `domain` ou `application` é criada ou alterada. O Actuator, as cadeias de segurança e o `admin-server` são borda e infraestrutura.

## Casos de uso e portas
Sem mudanças.

| Caso de uso | Porta de entrada | Portas de saída |
|---|---|---|
| — | — | — |

## Contratos da API (Actuator)

Base `/actuator`, na mesma porta da API (Dúvida 10 = A). Textos dos erros fixos, em português, nunca a mensagem da exceção.

| Método e rota | Sem credencial | Credencial técnica válida | Requisito |
|---|---|---|---|
| `GET /actuator/health` | **200** `{"status":"UP"}` (ou **503** `{"status":"DOWN"}`), sem nenhuma outra chave. Credencial inválida (Basic errado, Bearer qualquer) é ignorada: mesma resposta | 200/503 com `status` + `components` (ex.: `db`, `diskSpace`, `ping`) e detalhes (Dúvida 3 = A) | R006-02 |
| `GET /actuator` | **401** Problem Details + `WWW-Authenticate: Basic realm="actuator"` | 200, `_links` só de `self`, `health`, `health-path`, `info`, `metrics`, `metrics-requiredMetricName` (ver "Decisões internas") | R006-01 CA-01, R006-03 CA-01 |
| `GET /actuator/info` | 401 | 200, só o bloco `build` (artefato, nome, versão, grupo, data do build) | R006-01 CA-04 |
| `GET /actuator/metrics`, `GET /actuator/metrics/{nome}` | 401 | 200, JSON de métricas | R006-01 CA-03 |
| `GET /actuator/health/**` (subcaminhos, ex.: `/actuator/health/db`) | 401 | 200 (componente) | R006-03 |
| Qualquer outro caminho sob `/actuator/**` (`env`, `heapdump`, `shutdown`, `configprops`, `beans`, `loggers`, `threaddump`, `mappings`, `inexistente`), qualquer método | **401**, corpo idêntico ao de `GET /actuator` (não revela existência) | **404** Problem Details do `ApiExceptionHandler` ("Recurso não encontrado") | R006-01 CA-02, R006-03 CA-02 |
| `GET /employees`, `POST /auth/login` etc. com `Authorization: Basic <credencial técnica>` | — | Inalterado: a cadeia JWT ignora o Basic → 401 Bearer igual ao de sem token; `/auth/login` com usuário/senha técnicos no corpo → 401 de credencial inválida | R006-04 CA-02, CA-03 |

Corpo do 401 da cadeia do Actuator (Dúvida 11 = A):

```json
{"type":"about:blank","title":"Não autenticado","status":401,"detail":"Credencial ausente ou inválida.","instance":"/actuator/metrics"}
```

Cabeçalhos: `Content-Type: application/problem+json`, `WWW-Authenticate: Basic realm="actuator"`. Nenhum `Set-Cookie` (R006-03 CA-04).

O documento OpenAPI (`/v3/api-docs`) não ganha caminhos `/actuator` (R006-04 CA-05): o springdoc só documenta o Actuator com `springdoc.show-actuator=true`, cujo padrão é `false` (**conferir** na documentação do springdoc 2.8). Nada é configurado no springdoc; o `OpenApiDocumentIT` ganha um teste que prova a ausência.

## Configuração do Actuator na API

### Dependência e informação de build
- `pom.xml` da API: `spring-boot-starter-actuator` (versão do BOM do Boot 3.5.16).
- `spring-boot-maven-plugin`: execução com o goal `build-info` (gera `META-INF/build-info.properties` no JAR; o `info` mostra nome e versão). **Conferir** na documentação do plugin do Boot 3.5 ("Generate build information").

### `src/main/resources/application.yaml` (acréscimos)

```yaml
management:
  endpoints:
    access:
      # Nenhum endpoint existe, a menos que seja liberado abaixo (defesa em profundidade além da exposição).
      default: none
    web:
      exposure:
        include: health,info,metrics
  endpoint:
    health:
      access: read-only
      show-details: when-authorized
      show-components: when-authorized
      roles: ACTUATOR
    info:
      access: read-only
    metrics:
      access: read-only
  info:
    env:
      enabled: false
app:
  security:
    actuator:
      # Credencial técnica (spec 006). Sem valor padrão: ausentes, só o status do health fica público (Dúvida 4 = A).
      username: ${APP_SECURITY_ACTUATOR_USERNAME:}
      password: ${APP_SECURITY_ACTUATOR_PASSWORD:}
```

- **Conferir (Boot 3.5, "Actuator → Endpoints → Controlling Access to Endpoints"):** `management.endpoints.access.default` e `management.endpoint.<id>.access` com os valores `none`, `read-only` e `unrestricted` (introduzidos no Boot 3.4, substituindo `enabled-by-default`/`enabled`). Se não existirem assim no 3.5.16, usar `management.endpoints.enabled-by-default: false` + `management.endpoint.<id>.enabled: true` e registrar o desvio na `verification.md`. O `shutdown` já vem desligado por padrão; com `default: none`, `env`, `heapdump` e os demais nem são criados.
- **Conferir ("Health → Show details"):** `show-details`/`show-components` com `when-authorized` e `roles`. Com `roles` definido, só usuário com o papel vê detalhes; o Boot usa `HttpServletRequest#isUserInRole("ACTUATOR")`, que o Spring Security responde com o prefixo `ROLE_` (o usuário técnico é criado com `roles("ACTUATOR")` → autoridade `ROLE_ACTUATOR`).
- **Conferir ("Info → Auto-configured InfoContributors"):** `env` desligado por padrão desde o Boot 2.6; `java`, `os`, `process` e `ssl` desligados por padrão; `build` e `git` ligados quando o arquivo existe (o projeto não gera `git.properties`). `management.info.env.enabled: false` fica explícito por clareza.
- JMX: `spring.jmx.enabled` é `false` por padrão no Boot (**conferir**); nada é exposto por JMX.
- Porta: sem `management.server.port` (Dúvida 10 = A).

## Segurança

### Cadeia do Actuator (R006-03, R006-04)
Classe nova `…infrastructure.ActuatorSecurityConfiguration` (`@Configuration`, `@ConditionalOnWebApplication(type = SERVLET)`), separada da `SecurityConfiguration` existente, que **não muda**.

```java
@Bean
@Order(1)
SecurityFilterChain actuatorSecurityFilterChain(HttpSecurity http, ActuatorSecurityProperties properties,
                                                ObjectMapper objectMapper) throws Exception {
    AuthenticationManager manager = actuatorAuthenticationManager(properties); // local, não é bean
    ActuatorAuthenticationEntryPoint entryPoint = new ActuatorAuthenticationEntryPoint(objectMapper);
    http
        .securityMatcher("/actuator/**")
        .authenticationManager(manager)
        .csrf(AbstractHttpConfigurer::disable)
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .requestCache(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        // Basic que IGNORA falhas: credencial inválida vira anônimo (health continua público, R006-02 CA-03);
        // nas demais rotas o anônimo cai no entry point (401 único, R006-03 CA-03).
        .addFilterAt(new BasicAuthenticationFilter(manager), BasicAuthenticationFilter.class)
        .authorizeHttpRequests(a -> a
            .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
            .anyRequest().hasRole("ACTUATOR"))
        .exceptionHandling(e -> e
            .authenticationEntryPoint(entryPoint)
            .accessDeniedHandler(new ProblemDetailAccessDeniedHandler(objectMapper)));
    return http.build();
}
```

- **Ordem:** `@Order(1)`. A cadeia JWT existente não tem `@Order` (fica por último) e não tem `securityMatcher`, então continua atendendo a todo o resto, inclusive a negação por padrão (rota inexistente fora de `/actuator/**` sem token → 401; R006-04 CA-04).
- **Por que não `.httpBasic(...)`:** o `BasicAuthenticationFilter` montado pelo `HttpBasicConfigurer` chama o entry point quando a credencial é inválida, o que daria 401 em `GET /actuator/health` com Basic errado e quebraria o R006-02 CA-03. O construtor `BasicAuthenticationFilter(AuthenticationManager)` (sem entry point) **ignora falhas** e deixa a requisição seguir como anônima. **Conferir** no Javadoc do Spring Security 6.5 ("Creates an instance which will authenticate against the supplied AuthenticationManager and which will ignore failed authentication attempts") e que o repositório de contexto padrão do filtro não grava sessão (`RequestAttributeSecurityContextRepository` desde o 6.0).
- **`AuthenticationManager` local:** `ProviderManager` com um `DaoAuthenticationProvider` sobre um `InMemoryUserDetailsManager`, criados dentro do método, **sem** registrar `UserDetailsService`, `AuthenticationProvider` nem `AuthenticationManager` como beans. Assim a cadeia JWT não herda o usuário técnico (isolamento, R006-04) e a autoconfiguração de usuário padrão do Boot continua desligada pela presença do `JwtDecoder` (como hoje; R006-11 CA-01, **conferir** a condição do `UserDetailsServiceAutoConfiguration` no Boot 3.5).
- **Usuário técnico:** `User.withUsername(username).password(encoder.encode(password)).roles("ACTUATOR")`, com um `BCryptPasswordEncoder` local (custo padrão). A senha em claro só existe nas propriedades; nenhum campo guarda o texto além do record de propriedades (com `toString` mascarado). Sem credencial configurada (Dúvida 4 = A), o `InMemoryUserDetailsManager` fica **vazio**: toda credencial falha, o anônimo recebe 401 em tudo menos no `health`.
- **Usuário inexistente × senha errada:** o `DaoAuthenticationProvider` já mitiga a diferença de tempo para usuário inexistente; as duas falhas viram anônimo e o mesmo 401 (R006-03 CA-03).
- **Bearer no Actuator:** a cadeia não tem resource server; o cabeçalho `Authorization: Bearer ...` é ignorado (o `BasicAuthenticationFilter` só olha o esquema `Basic`) → anônimo → 401 em rota protegida (R006-04 CA-01), `status` apenas no `health`.
- **Basic nas rotas de negócio:** a cadeia JWT tem `httpBasic` desligado e o `PublicAuthRoutesBearerTokenResolver` só reconhece `Bearer` → 401 igual ao de sem token (R006-04 CA-02). O login (`POST /auth/login`) consulta só as contas do banco → credencial técnica é credencial inválida (R006-04 CA-03).
- **CSRF desligado** na cadeia do Actuator: stateless, sem cookie de sessão, e todos os endpoints liberados são de leitura (`read-only`). Risco residual: navegador que guardou o Basic (após o pop-up) reenviaria em GET de outra origem; não há operação de escrita exposta.
- **`/error`:** fora do `securityMatcher` do Actuator; continua na cadeia JWT (público), como hoje.
- **404 com credencial:** endpoint não exposto não tem mapeamento; o `ResourceHttpRequestHandler` lança `NoResourceFoundException` e o `ApiExceptionHandler` existente responde 404 Problem Details. Para `POST /actuator/shutdown`, **conferir** pelo teste que a resposta é 404 (e não 405): no Spring Framework 6.2 o handler de recursos procura o recurso antes de checar o método. Se vier 405, o design é ajustado com aprovação (o critério R006-01 CA-02 diz 404).

### Entry point do Actuator (Dúvida 11 = A)
Classe nova `…adapter.in.web.security.ActuatorAuthenticationEntryPoint` (`public final`), no mesmo pacote de `ProblemResponses` (reuso do escritor package-private):
- `AuthenticationServiceException` → 500 com os mesmos textos do `ProblemDetailAuthenticationEntryPoint` (sem `WWW-Authenticate`); log ERROR com a URI (sem query string e sem credencial) e a causa com a pilha, mesma regra do `ProblemDetailAuthenticationEntryPoint` depois do E3.1 (decisão do usuário em 01/12/2026); textos do 500 vindos das constantes públicas do `ApiExceptionHandler`.
- Qualquer outra → `WWW-Authenticate: Basic realm="actuator"` + 401 com `title` "Não autenticado" e `detail` "Credencial ausente ou inválida.".
- A classe existente `ProblemDetailAuthenticationEntryPoint` **não muda** (continua `Bearer`).

### Propriedades e validação da credencial técnica (R006-05, Dúvida 4 = A)
Record novo `…infrastructure.ActuatorSecurityProperties(String username, String password)` com `@ConfigurationProperties("app.security.actuator")`, registrado como as demais propriedades do projeto (**a confirmar** no código: `@ConfigurationPropertiesScan` ou `@EnableConfigurationProperties`).
- **Sem Bean Validation** (mesmo motivo do `JwtProperties`: o relatório de falha do Boot pode ecoar o valor).
- `toString()` → `ActuatorSecurityProperties[username=<usuário>, password=***]`.
- Método `credentials()` → `Optional<...>`, com as regras:

| Situação | Resultado | Mensagem (sem valor algum) |
|---|---|---|
| Usuário e senha vazios ou ausentes | Sem credencial (`Optional.empty()`): sobe; só `GET /actuator/health` com `status` | — |
| Só um dos dois definido | `IllegalStateException` na subida | "APP_SECURITY_ACTUATOR_PASSWORD não está definida, mas APP_SECURITY_ACTUATOR_USERNAME está. Defina as duas ou nenhuma." (e a recíproca) |
| Senha com menos de 12 caracteres | `IllegalStateException` | "APP_SECURITY_ACTUATOR_PASSWORD deve ter no mínimo 12 caracteres." |
| Senha com mais de 72 bytes em UTF-8 | `IllegalStateException` | "APP_SECURITY_ACTUATOR_PASSWORD deve ter no máximo 72 bytes (limite do BCrypt)." |
| Usuário com `:` ou caractere de controle | `IllegalStateException` | "APP_SECURITY_ACTUATOR_USERNAME não pode conter ':' nem caracteres de controle." |

As duas últimas linhas são decisão do design (ver "Decisões internas" e Dúvida D3): o BCrypt do Spring Security recusa senhas acima de 72 bytes, e o HTTP Basic separa usuário e senha no primeiro `:`, então essas credenciais nunca funcionariam.

Logs: nenhum log novo com a credencial. O Boot não registra cabeçalhos de requisição por padrão; nenhum nível `DEBUG`/`TRACE` do Spring Security é ligado. Prova por teste com log capturado (R006-05 CA-05, R006-11 CA-02).

### ArchUnit
Nenhuma regra nova. As regras existentes já impedem `domain` e `application` de depender de Spring (o que inclui `org.springframework.boot.actuate..` e `org.springframework.security..`), e o isolamento entre as cadeias é comportamento HTTP, provado por teste ponta a ponta. Uma regra extra ("só `infrastructure` usa o Actuator") não teria uso concreto: nenhuma classe do projeto importa `org.springframework.boot.actuate` (constituição, seção 4).

## `admin-server/` (R006-06 a R006-08)

### Estrutura

```
admin-server/
  pom.xml
  Dockerfile
  Dockerfile.dockerignore
  src/main/java/com/user/adminserver/
    AdminServerApplication.java          @SpringBootApplication + @EnableAdminServer
    AdminSecurityConfiguration.java      login por formulário, CSRF, usuário em memória
    AdminSecurityProperties.java         record, validação, toString mascarado
  src/main/resources/application.yaml
  src/test/java/com/user/adminserver/
    AdminServerApplicationTest.java, AdminSecurityTest.java, AdminSecurityPropertiesTest.java,
    AdminStartupTest.java, AdminDiscoveryTest.java
```

O `pom.xml` da raiz **não** declara `<modules>` nem referência ao `admin-server` (R006-06 CA-01, CA-03).

### `admin-server/pom.xml`
- `parent`: `org.springframework.boot:spring-boot-starter-parent:3.5.16` com `<relativePath/>` (não herda do pom da raiz).
- Coordenadas: `com.user:admin-server:0.0.1-SNAPSHOT`; `java.version` 21.
- Propriedades: `spring-boot-admin.version` = **a conferir (versão)**, última 3.5.x de `de.codecentric:spring-boot-admin-starter-server` no Maven Central; `spring-cloud.version` = **a conferir (versão)**, último patch do trem do Spring Cloud compatível com o Boot 3.5 (por conhecimento prévio, **não conferido**: trem `2025.0.x`, "Northfields").
- `dependencyManagement`: `org.springframework.cloud:spring-cloud-dependencies:${spring-cloud.version}` (`type pom`, `scope import`).
- Dependências:
  - `de.codecentric:spring-boot-admin-starter-server:${spring-boot-admin.version}`;
  - `org.springframework.boot:spring-boot-starter-web` (**conferir** se a documentação do SBA 3.5 pede a declaração explícita; se o starter do SBA já a trouxer, a declaração fica por clareza, sem custo);
  - `org.springframework.boot:spring-boot-starter-security`;
  - `org.springframework.cloud:spring-cloud-commons` (traz o `SimpleDiscoveryClient`; **conferir** se basta ou se é preciso `spring-cloud-starter`, que acrescenta o `spring-cloud-context`);
  - teste: `spring-boot-starter-test`, `spring-security-test`.
- Plugins: `spring-boot-maven-plugin`. Sem JaCoCo com metas (Dúvida 9 = A); sem Testcontainers (o Admin não tem banco).

### `admin-server/src/main/resources/application.yaml`

```yaml
spring:
  application:
    name: admin-server
  cloud:
    discovery:
      client:
        simple:
          instances:
            user-api:
              - uri: ${USER_API_URL:http://app:8080}
  boot:
    admin:
      ui:
        title: user-api Admin
      instance-auth:
        # Credencial técnica da API (a mesma do app no Compose). Sem padrão: sem ela o Admin não sobe.
        service-map:
          user-api:
            user-name: ${APP_SECURITY_ACTUATOR_USERNAME}
            user-password: ${APP_SECURITY_ACTUATOR_PASSWORD}
server:
  port: 8080
  servlet:
    session:
      cookie:
        same-site: strict
admin:
  security:
    # Login do painel (spec 006). Sem valor padrão: sem elas o Admin não sobe (R006-07 CA-05).
    username: ${ADMIN_SERVER_USERNAME:}
    password: ${ADMIN_SERVER_PASSWORD:}
```

- **Registro estático (Dúvida 1 = B):** com `spring-cloud-commons` no classpath, o `SimpleDiscoveryClient` expõe as instâncias de `spring.cloud.discovery.client.simple.instances.<serviceId>[n].uri`, e o SBA (`AdminServerDiscoveryAutoConfiguration` + `InstanceDiscoveryListener`) registra cada serviço do `DiscoveryClient` na subida (`ApplicationReadyEvent`). **Conferir** na documentação de referência do SBA 3.5 ("Spring Cloud Discovery → Static Configuration via SimpleDiscoveryClient") e do Spring Cloud Commons do trem conferido ("SimpleDiscoveryClient").
- **Caminho do Actuator:** o conversor padrão do SBA (`DefaultServiceInstanceConverter`) usa `/actuator` quando o metadado `management.context-path` não é informado (**conferir**). Por isso não há metadados na instância. Se o padrão não for esse, acrescentar `metadata: { "[management.context-path]": /actuator }` (chave com ponto em YAML exige colchetes; **conferir** a sintaxe de mapa no Boot).
- **Credencial técnica (Dúvida D2, recomendação A):** `spring.boot.admin.instance-auth.service-map.<serviceId>.user-name`/`user-password`, que o SBA usa para montar o cabeçalho Basic das consultas à instância, **sem** pôr a senha nos metadados mostrados no painel (R006-11 CA-03). **Conferir** os nomes (`instance-auth.enabled`, `default-user-name`, `default-password`, `service-map`) na seção "Security → Securing Client Actuator Endpoints" da documentação do SBA 3.5. Alternativa (Dúvida D2, B): metadados `user.name`/`user.password` na instância estática, mascarados pelo painel com `spring.boot.admin.metadata-keys-to-sanitize` (padrão com `.*password$`, **conferir**).
- **Credencial técnica ausente:** os marcadores sem padrão (`${APP_SECURITY_ACTUATOR_USERNAME}`) fazem a subida falhar com "Could not resolve placeholder 'APP_SECURITY_ACTUATOR_USERNAME'..." (cita o nome, não há valor). Valor vazio não é barrado pelo Admin (o Compose já recusa com `:?`); a API responde 401 e o painel só mostra o `status` (R006-08 CA-03).
- **Cabeçalhos repassados pelo proxy do SBA:** **conferir** que `spring.boot.admin.instance-proxy.ignored-headers` tem por padrão `Cookie`, `Set-Cookie` e `Authorization`, para que o cookie de sessão do painel nunca chegue à API.

### Segurança do Admin (R006-07, R006-11)
`AdminSecurityConfiguration`, baseada no exemplo oficial do SBA para servlet (**conferir** na seção "Security → Securing Spring Boot Admin Server" da documentação 3.5), **sem** `httpBasic` (não há clientes que se registram; Dúvida 1 = B) e **sem** `rememberMe`:

```java
@Bean
SecurityFilterChain adminSecurityFilterChain(HttpSecurity http, AdminServerProperties admin) throws Exception {
    String base = admin.path("/");
    SavedRequestAwareAuthenticationSuccessHandler success = new SavedRequestAwareAuthenticationSuccessHandler();
    success.setTargetUrlParameter("redirectTo");
    success.setDefaultTargetUrl(base);
    http
        .authorizeHttpRequests(a -> a
            .requestMatchers(admin.path("/assets/**"), admin.path("/variables.css"), admin.path("/login")).permitAll()
            .anyRequest().authenticated())
        .formLogin(f -> f.loginPage(admin.path("/login")).successHandler(success))
        .logout(l -> l.logoutUrl(admin.path("/logout")))
        .csrf(c -> c
            .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
            .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()));
    return http.build();
}

@Bean
UserDetailsService adminUsers(AdminSecurityProperties properties) { /* InMemory, BCrypt, roles("ADMIN_UI") */ }
```

- **CSRF ativo em tudo** (inclusive login e logout; R006-07 CA-06). O painel (Vue) lê o cookie `XSRF-TOKEN` e envia o cabeçalho `X-XSRF-TOKEN`, por isso o repositório em cookie sem `HttpOnly` e o `CsrfTokenRequestAttributeHandler` (o padrão do Spring Security 6, com XOR, não funciona com o valor lido do cookie). O exemplo oficial ignora o CSRF em `POST /instances`, `DELETE /instances/*` e `/actuator/**`; aqui **nada é ignorado**, porque não há registro de clientes nem Actuator no Admin.
- **Sem login:** a página raiz e a API interna (`/instances`, `/applications`; **conferir** os caminhos) redirecionam para `/login` (302) (R006-07 CA-01, CA-02).
- **Falha de login:** o Spring Security redireciona para `/login?error`; a página do SBA mostra mensagem genérica (**conferir** o texto em `login.html` do SBA 3.5). Usuário inexistente e senha errada dão a mesma resposta (R006-07 CA-03).
- **Usuário em memória:** `UserDetailsService` como bean (aqui é o único mecanismo de autenticação, então a autoconfiguração do usuário padrão do Boot se desliga e não há "Using generated security password"; **conferir** a condição). Senha com `BCryptPasswordEncoder`.
- **`AdminSecurityProperties(String username, String password)`** (`@ConfigurationProperties("admin.security")`, sem Bean Validation, `toString` mascarado). Validação na criação do `UserDetailsService`: os dois obrigatórios (ausente ou vazio → `IllegalStateException` com o nome da variável, `ADMIN_SERVER_USERNAME` ou `ADMIN_SERVER_PASSWORD`); senha com 12 caracteres no mínimo e 72 bytes no máximo (Dúvida D3); usuário sem `:` nem caractere de controle. Mensagens sem valor algum.
- **Sessão do painel:** cookie de sessão `HttpOnly` (padrão do Boot) e `SameSite=Strict` (`server.servlet.session.cookie.same-site`, **conferir** no Boot 3.5). Sem HTTPS (fora de escopo; porta só em `127.0.0.1`, Dúvida 5 = A).
- **Logs:** nenhum log com credenciais; o SBA registra o registro de instâncias com nome e URL (**conferir** que não inclui cabeçalhos). Provado por teste com log capturado e na execução no Compose.

### Dockerfile e build com o wrapper da raiz (Dúvida 8 = A)
Comando de build local documentado (R006-06 CA-02):

```powershell
.\mvnw.cmd -f admin-server/pom.xml verify
```

O `mvnw`/`mvnw.cmd` ficam na raiz; o `-f` aponta o pom do Admin. O Maven procura a pasta `.mvn/` subindo a partir do diretório do pom informado e encontra a da raiz (**conferir** na execução: `.\mvnw.cmd -f admin-server/pom.xml -v` e build com o checksum do wrapper validado).

Contexto do build da imagem (decisão do design): **raiz do repositório**, com `dockerfile: admin-server/Dockerfile`, e um arquivo de exclusão próprio do Dockerfile, `admin-server/Dockerfile.dockerignore`, em lista de permissão. O BuildKit usa `<caminho do Dockerfile>.dockerignore` no lugar do `.dockerignore` da raiz (**conferir** em https://docs.docker.com/build/concepts/context/#filename-and-location). O `.dockerignore` da raiz e o `Dockerfile` da API **não mudam**.

`admin-server/Dockerfile.dockerignore`:

```
*
!mvnw
!.mvn/
!admin-server/pom.xml
!admin-server/src/
```

`admin-server/Dockerfile` (mesmo padrão do `Dockerfile` da API):

```dockerfile
# syntax=docker/dockerfile:1
# Contexto: raiz do repositório (wrapper único, Dúvida 8 = A). Exclusões em admin-server/Dockerfile.dockerignore.
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /workspace
RUN apt-get update \
    && apt-get install -y --no-install-recommends unzip \
    && rm -rf /var/lib/apt/lists/*
COPY mvnw ./
COPY .mvn/ .mvn/
COPY admin-server/pom.xml admin-server/pom.xml
RUN sh mvnw -B -q -f admin-server/pom.xml dependency:go-offline
COPY admin-server/src/ admin-server/src/
RUN sh mvnw -B -f admin-server/pom.xml -DskipTests package

FROM eclipse-temurin:21-jre-noble AS runtime
RUN groupadd --system admin \
    && useradd --system --gid admin --home-dir /app --no-create-home --shell /usr/sbin/nologin admin
WORKDIR /app
COPY --from=build --chown=admin:admin /workspace/admin-server/target/admin-server-0.0.1-SNAPSHOT.jar /app/app.jar
USER admin:admin
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
```

- `unzip` só no estágio de build, pelo mesmo motivo do `Dockerfile` da API (o checksum do wrapper é o do `.zip`).
- Tags das imagens iguais às da API (já conferidas em 28/11/2026).
- Comando manual: `docker build -f admin-server/Dockerfile -t user-api-admin .` (na raiz).

## Compose (R006-09, Dúvida 5 = A)

Acréscimos ao `docker-compose.yml` (o `db` e as variáveis e portas atuais do `app` não mudam; R006-09 CA-05):

```yaml
  app:
    environment:
      # ... variáveis atuais, sem mudança ...
      # Credencial técnica do Actuator (spec 006): a mesma que o admin usa para consultar a API.
      APP_SECURITY_ACTUATOR_USERNAME: ${APP_SECURITY_ACTUATOR_USERNAME:?defina APP_SECURITY_ACTUATOR_USERNAME no .env}
      APP_SECURITY_ACTUATOR_PASSWORD: ${APP_SECURITY_ACTUATOR_PASSWORD:?defina APP_SECURITY_ACTUATOR_PASSWORD no .env}

  admin:
    build:
      context: .
      dockerfile: admin-server/Dockerfile
    depends_on:
      - app
    environment:
      USER_API_URL: http://app:8080
      ADMIN_SERVER_USERNAME: ${ADMIN_SERVER_USERNAME:?defina ADMIN_SERVER_USERNAME no .env}
      ADMIN_SERVER_PASSWORD: ${ADMIN_SERVER_PASSWORD:?defina ADMIN_SERVER_PASSWORD no .env}
      APP_SECURITY_ACTUATOR_USERNAME: ${APP_SECURITY_ACTUATOR_USERNAME:?defina APP_SECURITY_ACTUATOR_USERNAME no .env}
      APP_SECURITY_ACTUATOR_PASSWORD: ${APP_SECURITY_ACTUATOR_PASSWORD:?defina APP_SECURITY_ACTUATOR_PASSWORD no .env}
    ports:
      # Só na interface local do host (Dúvida 5 = A): o painel mostra dados operacionais.
      - "127.0.0.1:${ADMIN_PORT:-8081}:8080"
```

- `depends_on` simples (ordem de criação), sem `condition: service_healthy` (fora de escopo: a imagem JRE não garante `curl`/`wget`). O Admin tolera a API ainda subindo (mostra fora do ar e atualiza).
- `.env.example` (R006-09 CA-03), bloco novo comentado:

```
# Spring Boot Admin e Actuator (spec 006). Painel em http://127.0.0.1:${ADMIN_PORT}.
ADMIN_PORT=8081
# Login do painel. Obrigatórias; senha de 12 a 72 bytes.
ADMIN_SERVER_USERNAME=<defina-um-usuario-do-painel>
ADMIN_SERVER_PASSWORD=<defina-uma-senha-de-no-minimo-12-caracteres>
# Credencial técnica do Actuator, usada pelo painel para consultar a API. Obrigatórias no Compose; senha de 12 a 72 bytes.
APP_SECURITY_ACTUATOR_USERNAME=<defina-um-usuario-tecnico>
APP_SECURITY_ACTUATOR_PASSWORD=<defina-uma-senha-tecnica-de-no-minimo-12-caracteres>
```

- Efeito colateral: com o `:?` no `app`, todo `docker compose` (inclusive `config`, `down` e a sobreposição `docker-compose.demo.yml`) passa a exigir as quatro variáveis novas. O `scripts/smoke-test.ps1` precisa defini-las (Dúvida D4).

## CI (R006-10, Dúvida 6 = A)
Job novo no mesmo `.github/workflows/ci.yml`, em paralelo ao `build` existente, que **não muda** (R006-10 CA-04):

```yaml
  admin-server:
    name: Admin server (verify e imagem)
    runs-on: ubuntu-latest
    timeout-minutes: 20
    steps:
      - name: Checkout
        uses: actions/checkout@v7
      - name: Java 21 (Temurin) com cache do Maven
        uses: actions/setup-java@v6
        with:
          distribution: temurin
          java-version: '21'
          cache: maven
      - name: Verify do admin-server (compilação e testes)
        run: ./mvnw -B -ntp -f admin-server/pom.xml verify
      - name: Imagem Docker do admin-server (somente build, sem push)
        run: docker build --file admin-server/Dockerfile --tag user-api-admin:ci .
      - name: Relatórios de teste do admin-server
        if: always()
        uses: actions/upload-artifact@v7
        with:
          name: relatorios-admin-server
          path: admin-server/target/surefire-reports/
          if-no-files-found: warn
          retention-days: 14
```

- Mesmas versões de actions já aprovadas (decisão do usuário em 01/12/2026). Nome do artefato diferente do `relatorios` da API (nomes de artefato são únicos por execução nas versões novas do `upload-artifact`).
- Sem `secrets.*`, sem `env:`, sem `docker login`/`docker push` (R006-10 CA-02). Os testes do Admin definem credenciais fictícias no próprio código.
- Cache: o `setup-java` com `cache: maven` usa por padrão o hash de `**/pom.xml` (**conferir** no README do `setup-java`), então o pom do Admin entra na chave; os dois jobs compartilham o repositório local em cache.

## Dependências novas

| Dependência | Onde | Justificativa (uma linha) |
|---|---|---|
| `org.springframework.boot:spring-boot-starter-actuator` (BOM do Boot 3.5.16) | API | Fornece `health`, `info` e `metrics` que o painel consulta (R006-01, seção 7.6). |
| `spring-boot-maven-plugin`, goal `build-info` (já no projeto; execução nova) | API | Gera nome e versão para o `info` (Dúvida 2 = A). |
| `de.codecentric:spring-boot-admin-starter-server` (3.5.x, **a conferir**) | Admin | É o próprio servidor do Spring Boot Admin exigido pela seção 3. |
| `org.springframework.boot:spring-boot-starter-web` (BOM do Boot) | Admin | Pilha servlet usada pelo SBA e pela configuração de segurança do exemplo oficial. |
| `org.springframework.boot:spring-boot-starter-security` (BOM do Boot) | Admin | Login próprio por formulário com CSRF (R006-07). |
| `org.springframework.cloud:spring-cloud-commons` + BOM `spring-cloud-dependencies` (trem compatível com o Boot 3.5, **a conferir**) | Admin | `SimpleDiscoveryClient` para o registro estático da API (Dúvida 1 = B). |
| `spring-boot-starter-test`, `spring-security-test` (BOM do Boot; escopo de teste) | Admin | Testes de contexto, login, CSRF e subida (R006-06 CA-02). |
| Imagens `eclipse-temurin:21-jdk-noble`/`21-jre-noble` (já usadas) | Admin | Mesmo build multiestágio da API, sem imagem nova. |

Nenhuma dependência nova na API além do Actuator: nada de `spring-boot-admin-starter-client` (Dúvida 1 = B).

## Estratégia de testes

| Tipo | O que cobre | Ferramenta |
|---|---|---|
| Unitário (API, infraestrutura) | `ActuatorSecurityProperties`: ausência total, meia configuração, senha curta, senha acima de 72 bytes, usuário com `:`; mensagens com o nome da variável e sem o valor; `toString` mascarado | JUnit 5 + AssertJ |
| Unitário (API, web) | `ActuatorAuthenticationEntryPoint`: 401 com `WWW-Authenticate: Basic realm="actuator"` e textos fixos; `AuthenticationServiceException` → 500 sem `WWW-Authenticate`; log sem mensagem da exceção | JUnit 5 + `MockHttpServletRequest/Response` + `OutputCaptureExtension` |
| Ponta a ponta (API) | R006-01 a R006-04 por HTTP real com credencial técnica fictícia, token JWT de ADMIN real (`AuthFixtures`/`AuthHttp`), sem `Set-Cookie`, log sem senha | `@SpringBootTest(RANDOM_PORT)` + Testcontainers `postgres:17-alpine` + `java.net.http.HttpClient` (controle total de cabeçalhos) + `OutputCaptureExtension` |
| Ponta a ponta (API, banco fora) | R006-02 CA-02: `health` público 503 só com `DOWN` | `ProgrammaticStartup` com contêiner PostgreSQL próprio do teste, parado depois da subida; `spring.datasource.hikari.connection-timeout` curto só no teste |
| Subida (API) | Sem credencial (sobe; só `status`; 401 com qualquer credencial); meia configuração e senha curta falham com o nome da variável; log sem valor e sem "Using generated security password" | `ProgrammaticStartup` + `OutputCaptureExtension` |
| OpenAPI | Sem caminhos `/actuator` | `OpenApiDocumentIT` (método novo) |
| Regressão | Toda a suíte das specs 001 a 005 sem mudança de asserção (R006-04 CA-04) | `.\mvnw.cmd verify` |
| Admin: contexto e segurança | Contexto sobe; `/` e `/instances` sem login → redirecionamento a `/login`; página de login pública; login errado → `/login?error`; login certo → acesso; logout → login de novo; login e logout sem CSRF → 403 | `@SpringBootTest` + `@AutoConfigureMockMvc` + `spring-security-test` (`csrf()`, `formLogin()`), propriedades fictícias no teste |
| Admin: subida | Sem `ADMIN_SERVER_*`, com só um, senha curta, sem a credencial técnica → falha com o nome da variável e sem valor; sem "Using generated security password" | `SpringApplicationBuilder` + `OutputCaptureExtension` |
| Admin: registro | Instância `user-api` registrada a partir do `SimpleDiscoveryClient` com a URL configurada; a credencial técnica **não** aparece nos metadados registrados; o provedor de cabeçalhos do SBA gera `Authorization: Basic` para a instância (**conferir** a classe: `BasicAuthHttpHeaderProvider`) | `@SpringBootTest` (sem a API no ar: a instância fica fora do ar, o que não importa para o registro) |
| Imagem | Multiestágio; processo com usuário sem root | `docker build` + `docker run`/`docker compose exec admin id -u` (≠ 0) |
| Integração real | Painel mostra a API `UP` em até 2 minutos; health com `db` e métricas; credencial técnica errada → só `status`; banco parado → `DOWN` e volta a `UP`; logs sem segredos | Compose com nome de projeto novo, execução manual registrada na `verification.md` |
| CI | Job `admin-server` verde, imagem construída, artefato `relatorios-admin-server`; job `build` intacto | GitHub Actions (push na `ci-test`, com aprovação) |

Observação a conferir no primeiro teste: o `@SpringBootTest` do Boot 3 desliga a exportação de métricas, mas mantém um `MeterRegistry` em memória; `GET /actuator/metrics` deve responder 200 sem `@AutoConfigureObservability`. Se não responder, o teste usa essa anotação (não é enfraquecimento: só religa o registro de métricas no teste).

### Matriz requisito → teste

| Requisito | Critérios | Testes principais | Tarefas |
|---|---|---|---|
| R006-01 | CA-01 | `ActuatorSecurityIT#indexListsOnlyHealthInfoAndMetrics` | T01, T04, T05 |
| R006-01 | CA-02 | `ActuatorSecurityIT#sensitiveEndpointsAreNotFoundEvenWithCredential` (8 caminhos, inclusive `POST /actuator/shutdown`) | T01, T05 |
| R006-01 | CA-03, CA-04 | `ActuatorSecurityIT#metricsRespondWithCredential`, `#infoHasOnlyBuildData` | T01, T05 |
| R006-02 | CA-01, CA-03, CA-04 | `ActuatorSecurityIT#publicHealthHasOnlyStatus`, `#invalidCredentialsDoNotChangePublicHealth` (Basic errado, Bearer inválido, Bearer válido), `#healthWithCredentialShowsComponents` | T04, T05 |
| R006-02 | CA-02 | `ActuatorDatabaseDownIT#publicHealthIsDownWithOnlyStatus` | T06 |
| R006-03 | CA-01, CA-02 | `ActuatorSecurityIT#protectedPathsWithoutCredentialReturnSame401` (`/actuator`, `metrics`, `info`, `env`, `heapdump`, `inexistente`, `health/db`); `ActuatorAuthenticationEntryPointTest` | T03, T04, T05 |
| R006-03 | CA-03 | `ActuatorSecurityIT#wrongPasswordAndUnknownUserGiveSame401` | T05 |
| R006-03 | CA-04, CA-05 | `ActuatorSecurityIT#noSessionCookieAndNothingRemembered` | T05 |
| R006-04 | CA-01 a CA-03 | `ActuatorSecurityIT#adminBearerDoesNotOpenActuator`, `#technicalBasicDoesNotOpenEmployees`, `#technicalCredentialIsNotALogin` | T05 |
| R006-04 | CA-04 | `.\mvnw.cmd verify` com a suíte existente sem mudança de asserções | T08 |
| R006-04 | CA-05 | `OpenApiDocumentIT#documentsNoActuatorPath` | T08 |
| R006-05 | CA-01 | Busca em arquivos versionados (verification) + `ActuatorConfigFilesTest#noDefaultTechnicalCredential` (`application.yaml`, `docker-compose.yml`, `.env.example`) | T02, T15 |
| R006-05 | CA-02 a CA-04 | `ActuatorSecurityPropertiesTest`; `ActuatorStartupIT#startsWithoutCredentialAndOnlyStatusIsPublic`, `#partialConfigurationFailsNamingTheVariable`, `#shortPasswordFailsNamingTheVariable` | T02, T07 |
| R006-05 | CA-05 | `ActuatorSecurityIT#logsNeverContainTechnicalPasswordOrAuthorization`; `ActuatorStartupIT` (log da falha sem valor) | T05, T07 |
| R006-06 | CA-01, CA-03 | Inspeção do `admin-server/pom.xml` e do pom da raiz (verification); `.\mvnw.cmd verify` na raiz sem o Admin | T09, T10 |
| R006-06 | CA-02 | `.\mvnw.cmd -f admin-server/pom.xml verify` (0 falhas) | T10–T13 |
| R006-06 | CA-04 | `docker build` + `id -u` no contêiner | T14, T17 |
| R006-07 | CA-01 a CA-04, CA-06 | `AdminSecurityTest#rootRedirectsToLogin`, `#instancesApiRequiresLogin`, `#loginPageIsPublic`, `#wrongCredentialsShowGenericError`, `#unknownUserAndWrongPasswordLookTheSame`, `#validLoginGrantsAccess`, `#logoutRequiresLoginAgain`, `#loginWithoutCsrfIsRejected`, `#logoutWithoutCsrfIsRejected` | T11 |
| R006-07 | CA-05 | `AdminSecurityPropertiesTest`; `AdminStartupTest#failsWithoutCredentialsNamingTheVariable`, `#failsWithOnlyOneCredential`, `#failsWithShortPassword` | T11, T12 |
| R006-08 | CA-01, CA-02, CA-03, CA-05 | `AdminDiscoveryTest#registersApiFromStaticConfiguration`, `#technicalCredentialIsNotInMetadata`, `#sendsBasicHeaderToApi`; execução no Compose | T13, T17 |
| R006-08 | CA-04 | `.\mvnw.cmd verify` da API sem o Admin; Compose com `admin` parado | T08, T17 |
| R006-09 | CA-01 a CA-05 | `docker compose config` com e sem cada variável; subida num projeto novo | T15, T17 |
| R006-10 | CA-01 a CA-04 | Inspeção do workflow; execução na `ci-test` | T18 |
| R006-11 | CA-01, CA-02 | `ActuatorStartupIT#noGeneratedSecurityPassword`; `AdminStartupTest#noGeneratedSecurityPasswordAndNoSecretsInLog`; busca nos logs do Compose | T05, T07, T12, T17 |
| R006-11 | CA-03 | `AdminDiscoveryTest#technicalCredentialIsNotInMetadata`; inspeção do painel no Compose | T13, T17 |
| R006-12 | CA-01 a CA-03 | Revisão do README; exemplo com a credencial técnica executado; `AI_USAGE.md` no fechamento | T19, T20 |

## Impacto no código e nos testes existentes
Nenhuma asserção existente é removida ou alterada. O que muda:

| Código/teste existente | Mudança | Motivo |
|---|---|---|
| `pom.xml` (API) | `spring-boot-starter-actuator`; execução `build-info` | R006-01, Dúvida 2 |
| `application.yaml` | Bloco `management.*` e `app.security.actuator.*` | R006-01, R006-02, R006-05 |
| `SecurityConfiguration` | **Nenhuma** (a cadeia nova fica em classe separada, com `@Order(1)`) | R006-04 |
| `@WebMvcTest` existentes | Nenhuma: importam só a `SecurityConfiguration` (via `WebSecurityTestConfiguration`); a `ActuatorSecurityConfiguration` não entra nesses contextos | — |
| `*IT` existentes com `@SpringBootTest` | Nenhuma: sobem sem credencial técnica (Dúvida 4 = A), com o Actuator ativo | R006-04 CA-04 |
| `OpenApiDocumentIT` | Método novo `#documentsNoActuatorPath` | R006-04 CA-05 |
| `docker-compose.yml`, `.env.example` | Serviço `admin`; duas variáveis técnicas no `app` | R006-09 |
| `scripts/smoke-test.ps1` | Define em memória (como a chave JWT) as quatro variáveis novas com valores fictícios e as restaura no fim; demais verificações sem mudança (Dúvida D4) | R006-09 CA-02 (o `:?` passa a exigir as variáveis) |
| `.github/workflows/ci.yml` | Job novo `admin-server`; job `build` intacto | R006-10 |
| `README.md` | Seção "Spring Boot Admin e Actuator"; variáveis; limitações (remove "Sem Actuator nem healthcheck da aplicação") | R006-12 |
| `DemoConfigFilesTest` | Nenhuma esperada (continua lendo `docker-compose.yml` e `.env.example` à procura do perfil `demo` e de senhas de demonstração) | — |
| `docs/api/user-api.insomnia.json` | Nenhuma (o Actuator não é rota de negócio; o README traz o exemplo) | — |

Cobertura: as classes novas da API (`ActuatorSecurityConfiguration`, `ActuatorSecurityProperties`, `ActuatorAuthenticationEntryPoint`) entram na meta total de 80%; `domain` e `application` não mudam.

## Segurança — ameaças e mitigação

| Ameaça | Mitigação |
|---|---|
| Vazamento de configuração, variáveis ou memória pelo Actuator | `access.default: none`; só `health`, `info`, `metrics` em `read-only`; exposição web só desses três; `info.env` desligado; teste dos 8 caminhos sensíveis (R006-01 CA-02) |
| Detalhes do banco no `health` público | `show-details`/`show-components: when-authorized` + `roles: ACTUATOR`; teste com o corpo exatamente `{"status":...}` |
| Enumeração de endpoints sem credencial | Toda rota de `/actuator/**` exceto `GET /actuator/health` exige autenticação antes do roteamento; 401 idêntico |
| Token JWT abrindo o Actuator ou credencial técnica abrindo a API | Cadeias separadas por `securityMatcher`, `AuthenticationManager` local não registrado como bean, Basic desligado na cadeia JWT; testes cruzados (R006-04) |
| Senha técnica ou do painel em log, resposta ou painel | Records com `toString` mascarado, sem Bean Validation, mensagens só com o nome da variável; credencial técnica no `instance-auth` (fora dos metadados); proxy do SBA sem repassar `Authorization`/`Cookie` (**conferir**); testes com log capturado; busca nos logs do Compose |
| Senha padrão gerada pelo Spring Security | API: `JwtDecoder` desliga o usuário padrão; Admin: `UserDetailsService` próprio; testes procuram "Using generated security password" |
| CSRF no painel | CSRF ativo em todas as rotas do Admin, inclusive login e logout; teste sem token → 403 |
| Força bruta na credencial técnica ou no login do painel | Fora de escopo (limitação no README); senha mínima de 12; painel só em `127.0.0.1` |
| Tráfego sem TLS entre Admin e API | Rede interna do Compose; fora de escopo (sem implantação; limitação no README) |
| Dependência fora do suporte | Boot 3.5.16 já é a última OSS da linha (ADR 0001); SBA 3.5.x e Spring Cloud do trem do Boot 3.5 seguem a mesma janela (registrar nas limitações) |

## Itens a conferir antes do uso

| Item | Onde conferir |
|---|---|
| Última versão 3.5.x de `de.codecentric:spring-boot-admin-starter-server` e compatibilidade com o Boot 3.5.16 | https://central.sonatype.com/artifact/de.codecentric/spring-boot-admin-starter-server/versions e https://github.com/codecentric/spring-boot-admin/releases |
| Trem do Spring Cloud compatível com o Boot 3.5 e último patch de `spring-cloud-dependencies` | https://spring.io/projects/spring-cloud (tabela "Release train Spring Boot compatibility") e https://central.sonatype.com/artifact/org.springframework.cloud/spring-cloud-dependencies/versions |
| O verificador de compatibilidade do Spring Cloud aceita o Boot 3.5.16 (sem desligá-lo) | Notas do trem e subida do `admin-server` (`AdminServerApplicationTest#contextLoads`) |
| `spring-cloud-commons` basta para o `SimpleDiscoveryClient` (ou exige `spring-cloud-starter`) e a propriedade `spring.cloud.discovery.client.simple.instances.<serviceId>[n].uri` | https://docs.spring.io/spring-cloud-commons/reference/ (seção "SimpleDiscoveryClient") |
| Registro pelo `DiscoveryClient` no SBA, caminho padrão `/actuator` e metadado `management.context-path` | https://docs.spring-boot-admin.com/ (versão 3.5.x, "Spring Cloud Discovery") |
| `spring.boot.admin.instance-auth.*` (`service-map.<serviceId>.user-name`/`user-password`) e metadados `user.name`/`user.password` | https://docs.spring-boot-admin.com/ ("Security → Securing Client Actuator Endpoints") |
| `metadata-keys-to-sanitize` e `instance-proxy.ignored-headers` (padrões) | Documentação de propriedades do SBA 3.5 |
| Configuração de segurança do servidor (formulário, `CookieCsrfTokenRepository.withHttpOnlyFalse()`, `CsrfTokenRequestAttributeHandler`, caminhos públicos `/assets/**`, `/variables.css`, `/login`), texto de erro do login e caminhos `/instances`/`/applications` | https://docs.spring-boot-admin.com/ ("Security → Securing Spring Boot Admin Server") |
| `starter-web` explícito no Admin | Seção "Getting Started → Setting up the Server" do SBA 3.5 |
| `management.endpoints.access.default`, `management.endpoint.<id>.access` | https://docs.spring.io/spring-boot/3.5/reference/actuator/endpoints.html |
| `show-details`, `show-components`, `roles` do health | Mesma página, seção "Health Information" |
| Contribuidores do `info` e goal `build-info` | https://docs.spring.io/spring-boot/3.5/reference/actuator/endpoints.html ("Application Information") e https://docs.spring.io/spring-boot/3.5/maven-plugin/build-info.html |
| `BasicAuthenticationFilter(AuthenticationManager)` ignora falhas | Javadoc do Spring Security 6.5 |
| Condição do `UserDetailsServiceAutoConfiguration` no Boot 3.5 | Javadoc/código da classe no Boot 3.5 |
| `springdoc.show-actuator` (padrão `false`) | https://springdoc.org/ (propriedades) |
| `server.servlet.session.cookie.same-site` | Propriedades comuns do Boot 3.5 |
| `<Dockerfile>.dockerignore` no BuildKit (Compose e `docker build`) | https://docs.docker.com/build/concepts/context/#filename-and-location |
| `.mvn/` da raiz encontrado com `-f admin-server/pom.xml` | Execução `.\mvnw.cmd -f admin-server/pom.xml -v` |
| Chave do cache do `setup-java` (`**/pom.xml`) | README do `actions/setup-java` |
| `POST /actuator/shutdown` não exposto → 404 (não 405) | Teste `ActuatorSecurityIT#sensitiveEndpointsAreNotFoundEvenWithCredential` |

## Riscos

| Risco | Mitigação |
|---|---|
| **Spring Cloud ou SBA 3.5.x sem versão compatível confirmada com o Boot 3.5.16** | Dúvida D1 (bloqueante para o lote 2). O usuário pediu para **não** trocar sozinho para a opção A (cliente do SBA na API); se a compatibilidade não se confirmar, parar e perguntar. O lote 1 (Actuator na API) não depende disso e pode seguir. |
| Verificador de compatibilidade do Spring Cloud recusa o Boot 3.5.16 | Não desligar o verificador sem aprovação (seria enfraquecer uma verificação); levar ao usuário com opções. |
| Exemplo oficial de segurança do SBA diferente do previsto | Seguir a documentação conferida; o design é ajustado antes do código, com aprovação se mudar comportamento. |
| `Dockerfile.dockerignore` não respeitado em alguma ferramenta | Teste na T14 com `docker build` e no Compose (T17); alternativa: `.dockerignore` da raiz ganha exceções sem afetar a API (decisão com aprovação). |
| Compose passa a exigir quatro variáveis novas (inclusive para quem só quer a API) | Exigência do R006-09 CA-02; `.env.example` e README atualizados; script de fumaça ajustado (Dúvida D4). |
| Tempo de CI maior | Job paralelo; `timeout-minutes: 20`. |
| Prazo (02/12/2026, 10h) | Lote 1 independente; lote 2 só depois da D1; execução no Compose e CI ao fim. |

## Decisões internas
- Cadeia do Actuator em classe própria (`ActuatorSecurityConfiguration`), sem tocar na `SecurityConfiguration`.
- `BasicAuthenticationFilter` adicionado à mão (construtor que ignora falhas) em vez de `.httpBasic()`, para o `health` continuar público com credencial inválida; o 401 vem sempre do entry point.
- `AuthenticationManager`, `UserDetailsService` e `PasswordEncoder` do Actuator locais ao método da cadeia, nunca beans (isolamento da cadeia JWT).
- Papel `ACTUATOR` no usuário técnico e em `management.endpoint.health.roles`.
- Entry point novo com `WWW-Authenticate: Basic realm="actuator"` e `detail` "Credencial ausente ou inválida."; o entry point Bearer existente não muda.
- `GET /actuator/health` é a única rota pública; subcaminhos (`/actuator/health/**`) exigem credencial.
- R006-01 CA-01: a lista de links do `GET /actuator` inclui `health-path` e `metrics-requiredMetricName` (links com modelo dos mesmos endpoints). O teste compara o conjunto de **endpoints** (prefixo antes de `-`) com `{self, health, info, metrics}` e registra as chaves exatas na `verification.md`.
- `info` só com o bloco `build` (`build-info`); sem `git.properties`.
- Senha técnica e do painel com no máximo 72 bytes e usuário sem `:` (limites do BCrypt e do Basic), além do mínimo de 12 (Dúvida D3 para o painel).
- Nomes de variáveis: `APP_SECURITY_ACTUATOR_USERNAME`/`APP_SECURITY_ACTUATOR_PASSWORD` (API e Admin), `ADMIN_SERVER_USERNAME`/`ADMIN_SERVER_PASSWORD` (login do painel), `ADMIN_PORT` (porta no host, padrão 8081), `USER_API_URL` (URL da API vista pelo Admin, padrão `http://app:8080`).
- Admin em `com.user:admin-server`, pacote `com.user.adminserver`, porta 8080 no contêiner.
- Contexto de build do Admin na raiz, com `admin-server/Dockerfile.dockerignore` em lista de permissão; `.dockerignore` da raiz intocado.
- `SameSite=Strict` no cookie de sessão do painel.
- Sem regra ArchUnit nova (justificativa em "ArchUnit").
- Teste de banco fora com contêiner próprio (`ProgrammaticStartup`), para não parar o contêiner compartilhado dos outros `*IT`.

## Dúvidas (para o orquestrador levar ao usuário)

| # | Dúvida | Opções | Recomendação |
|---|---|---|---|
| D1 | **Bloqueante para o lote 2 (T09 em diante).** Nesta sessão não foi possível conferir na fonte oficial nem a última versão 3.5.x do SBA nem o trem do Spring Cloud compatível com o Boot 3.5.16 (sem acesso à web; nada no `~\.m2`). Pelo pedido do usuário, não há troca automática para a opção A. | A) O orquestrador confere as fontes da tabela "Itens a conferir" (T09), registra versões e links no design e segue, se a compatibilidade se confirmar. B) Se não se confirmar (ou se o verificador do Spring Cloud recusar o Boot 3.5.16), parar e levar ao usuário a escolha entre: B1) cliente do SBA na API (opção A do requirements, com mudança da spec); B2) registro estático sem Spring Cloud (exige código próprio de registro no Admin, a desenhar); B3) cortar o diferencial e registrar nas limitações. | **A**, com B como plano de parada. O lote 1 (Actuator protegido na API) não depende da D1 e pode começar após a aprovação. |
| D2 | Onde fica a credencial técnica no Admin. | A) `spring.boot.admin.instance-auth.service-map.user-api.*` (o Admin monta o Basic; a senha não fica nos metadados da instância). B) Metadados `user.name`/`user.password` na instância estática (forma mais citada na documentação; o painel mascara chaves que terminam em `password`). | **A**: a senha não passa pelos metadados exibidos no painel, o que cumpre o R006-11 CA-03 sem depender do mascaramento. Se a propriedade não existir como descrita no SBA 3.5, cair para B e provar o mascaramento no teste. |
| D3 | Regras da senha do painel. O R006-07 exige credencial obrigatória, mas não fixa tamanho. | A) Mesmas regras da credencial técnica: 12 caracteres no mínimo, 72 bytes no máximo, usuário sem `:`. B) Só obrigatória (não vazia). | **A**: coerência com a seção 7.2 e com a credencial técnica; evita senha fraca num painel sem bloqueio por tentativas. |
| D4 | Script de fumaça (`scripts/smoke-test.ps1`): com o `:?`, o Compose passa a exigir as quatro variáveis novas. | A) O script define as quatro variáveis em memória (valores fictícios, como já faz com a chave JWT), restaura no fim e sobe todos os serviços; nenhuma verificação nova. B) Igual a A, mais duas verificações (`GET /actuator/health` só com `status`; `GET /actuator/metrics` sem credencial → 401). C) Igual a A, mas sobe só `db` e `app`. | **A**: menor mudança que mantém o script funcionando; as verificações do Actuator já estão nos `*IT` e na execução real (T17). |

## Conferências do orquestrador (01/12/2026)
- **Spring Boot Admin:** a linha 3.5.x tem as versões 3.5.0 a **3.5.11** (https://repo1.maven.org/maven2/de/codecentric/spring-boot-admin-starter-server/maven-metadata.xml). A última versão geral é a 4.1.5, que é de outra linha e não se aplica ao Boot 3.5. Usar **3.5.11**.
- **Spring Cloud:** a tabela de compatibilidade em https://spring.io/projects/spring-cloud indica "2025.0.x aka Northfields | 3.5.x". A página marca essa linha como fora de suporte (EOL), mas ela continua compatível. A última versão da linha 2025.0 é a **2025.0.3** (https://repo1.maven.org/maven2/org/springframework/cloud/spring-cloud-dependencies/maven-metadata.xml). A **D1 fica confirmada (A)**. O EOL vai para as limitações do README.
- **Credenciais por instância no SBA 3.5:** `spring.boot.admin.instance-auth.enabled` e `spring.boot.admin.instance-auth.service-map.<serviço>.user-name` / `.user-password`, conforme https://docs.spring-boot-admin.com/3.5.0/docs/server/server-properties e https://docs.spring-boot-admin.com/3.5.0/docs/server/security. Credenciais nos metadados têm precedência sobre o `instance-auth`.
- **T09 concluída em 01/12/2026.** Os artefatos foram baixados com `.\mvnw.cmd dependency:get` para o `~\.m2` e conferidos em `META-INF/spring-configuration-metadata.json`, nas listas de autoconfiguração e com `javap`:
  - **`spring-cloud-dependencies` 2025.0.3:** traz o `spring-cloud-commons` **4.3.3**.
  - **`spring-cloud-commons` 4.3.3:**
    - `SimpleDiscoveryProperties#instances` é `Map<String, List<DefaultServiceInstance>>`, com a propriedade `spring.cloud.discovery.client.simple.instances` no metadado. A forma `instances.user-api[0].uri` do design vale.
    - `SimpleDiscoveryClientAutoConfiguration` está no `AutoConfiguration.imports` do próprio commons, e também o `CompatibilityVerifierAutoConfiguration`, que fica ligado.
    - A suficiência do commons sem o `spring-cloud-context` é provada por `AdminServerApplicationTest#contextLoads` e `AdminDiscoveryTest`. Se faltar classe, acrescentar `spring-cloud-starter` (decisão interna, registrar).
  - **`spring-boot-admin-server` 3.5.11:**
    - `instance-auth.enabled`, `default-user-name`, `default-password` e `service-map` existem no metadado.
    - `metadata-keys-to-sanitize` tem como padrão `.*password$`, `.*secret$`, `.*key$`, `.*token$` e outros.
    - `InstanceProxyProperties#ignoredHeaders` tem como padrão `Cookie`, `Set-Cookie` e `Authorization` (`javap -c`).
    - O pom declara `spring-boot-starter-webflux` como compile e `spring-boot-starter-web` como **optional**. Por isso o `starter-web` explícito no Admin é **necessário** para o modo servlet, e não só por clareza.
  - **`spring-boot-admin-server-cloud` 3.5.11** (vem pelo `starter-server`):
    - `AdminServerDiscoveryAutoConfiguration` está no `AutoConfiguration.imports`, condicionada a `DiscoveryClient` e a `spring.boot.admin.discovery.enabled`.
    - `DefaultServiceInstanceConverter` usa `/actuator` como caminho padrão e `health` como endpoint de saúde (constantes no `javap -c`). Não é preciso metadado `management.context-path`.
  - **Ficam para os testes e a execução:**
    - exemplo de segurança do servidor;
    - texto do erro de login;
    - caminhos `/instances` e `/applications`;
    - condição do `UserDetailsServiceAutoConfiguration`;
    - `same-site`;
    - `<Dockerfile>.dockerignore`;
    - cache do `setup-java`.

    São comportamentos provados pelos testes das T11–T13, pela T14 e pela T17. A conferência na documentação fica com o agente de cada tarefa, que registra a fonte.

## Ajustes da implementação (lote 2, 01/12/2026)
- **Credencial técnica ausente.**
  - O que acontecia: o marcador sem padrão `${APP_SECURITY_ACTUATOR_USERNAME}` **não** derruba a subida. O `Binder` do Boot ignora marcadores não resolvidos ao preencher `AdminServerProperties`, e o texto literal `${...}` seria enviado como usuário e senha. O teste `AdminStartupTest#failsWithoutTechnicalCredentialNamingTheVariable` falhou e mostrou isso.
  - Correção aceita pelo orquestrador, porque restaura o comportamento previsto: a classe nova `com.user.adminserver.TechnicalCredentialCheck` (`@Configuration`) lê as duas chaves de `instance-auth.service-map.user-api.*` com `Environment#getRequiredProperty`.
  - Resultado: a subida falha com "Could not resolve placeholder '<VARIÁVEL>'", só com o nome. O YAML não muda, e valor vazio continua aceito.
- **Fontes conferidas pelo agente** (JARs 3.5.11):
  - `BasicAuthHttpHeaderProvider`: os metadados `user.name` têm precedência sobre o `service-map`, e `instance-auth.enabled` vem `true` por padrão;
  - caminhos `/instances` e `/applications`, em `InstancesController` e `ApplicationsController`;
  - `login.html` com `?error` mostra a mensagem genérica `login.error.invalid_username_or_password`;
  - a condição do `UserDetailsServiceAutoConfiguration` no Boot 3.5.16;
  - o verificador do Spring Cloud ficou ligado e aceitou o Boot 3.5.16;
  - o `spring-cloud-commons` basta, sem o `spring-cloud-starter`.
- **`PasswordEncoder`:** é um bean no Admin, porque lá ele é o único mecanismo de autenticação.
- **Mockito:** o pom do Admin repete o agente explícito do Mockito da API.
- **Actuator dentro do Admin:** o SBA traz o Actuator, que expõe só o `/actuator/health` do próprio Admin. Ele fica atrás do login do painel (`anyRequest().authenticated()`). **Decisão do usuário em 01/12/2026 (opção A):** manter, sem configuração extra. Isso substitui a frase "não há Actuator no Admin" da seção de CSRF.
- **Aviso `Cannot find template location: classpath:/templates/` (Thymeleaf do SBA):** inofensivo, mantido.
- **Log do `StatusUpdater`:** com a instância fora do ar, ele registra em INFO a instância com URL e metadados, sem cabeçalhos nem credencial (provado por `AdminStartupTest`).
- **Efeito do `SameSite=Strict` no cookie real:** fica para a T17, porque o MockMvc não aplica o atributo do Tomcat.

## Ajustes da execução real (lote 3, 01/12/2026)
- **Logout do painel com 403 (viola o R006-07 CA-04).**
  - Causa: o `CookieCsrfTokenRepository` apaga o `XSRF-TOKEN` no login. Como o token do Spring Security 6 é carregado sob demanda e o `GET /` do painel não o carrega, o cookie não volta. A UI do SBA lê o token de `document.cookie` e envia vazio.
  - O `AdminSecurityTest#logoutRequiresLoginAgain` não pegou o problema porque usa `with(csrf())`.
  - **Decisão do usuário em 01/12/2026 (opção A):** a cadeia do Admin passa a carregar o token CSRF em toda requisição, o que reemite o cookie `XSRF-TOKEN`. A forma é o padrão para SPA da documentação do Spring Security 6.5: `csrf.spa()`, se existir na versão em uso, ou um filtro que chama `CsrfToken#getToken()`, conferido na documentação ou no JAR.
  - O CSRF continua ativo em tudo, inclusive login e logout. Nenhum caminho passa a ser ignorado.
  - Teste novo escrito antes da correção: o fluxo real de cookies, sem `with(csrf())`. Login → `GET /` → ler o `XSRF-TOKEN` do cookie → `POST /logout` com `X-XSRF-TOKEN` → redirecionamento ao login.
  - **Implementado:**
    - O `csrf.spa()` **não existe** no Spring Security 6.5.11 (`javap` de `CsrfConfigurer`). Por isso foi usado o filtro interno `AdminSecurityConfiguration.CsrfCookieFilter` (`OncePerRequestFilter`, depois do `CsrfFilter`), que chama `CsrfToken#getToken()`.
    - O `CsrfTokenRequestAttributeHandler` foi mantido.
    - Teste: `AdminSecurityTest#logoutWorksWithTokenReadFromCookie`. Antes da correção, falhava com "cookie XSRF-TOKEN reemitido no GET / depois do login: expecting actual not to be null".
    - O método tem `@DirtiesContext(BEFORE_METHOD)`, porque o `csrf()` do `spring-security-test` usado pelos outros testes troca o repositório do `CsrfFilter` compartilhado. É também por isso que `#logoutRequiresLoginAgain` não pegava o defeito.
- **Banco parado:** o painel mostra `OFFLINE`, não `DOWN`. O SBA desiste em 9 s, e a API leva cerca de 30 s (espera de conexão do pool) para responder 503. O R006-08 CA-05 admite "estado equivalente". A volta a `UP` foi provada (6 a 18 s). Sem mudança de configuração (decisão do orquestrador).
