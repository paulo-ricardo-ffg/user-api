# 0004 — Actuator em cadeia de segurança própria e Spring Boot Admin com registro estático

- **Status:** Aceito (01/12/2026, junto com o design da spec 006)
- **Data:** 01/12/2026
- **Requisitos relacionados:** R006-01 a R006-11 (prompt mestre, seções 3 e 7.6; constituição, seções 3, 4 e 6)

## Contexto
- A seção 7.6 pede um Spring Boot Admin (SBA) como serviço separado no Compose, com login próprio, e um Actuator protegido por credencial técnica diferente dos usuários da API, numa cadeia de segurança separada. Só um health check mínimo pode ser público; `env`, `heapdump` e `shutdown` nunca são expostos.
- A API tem hoje uma única cadeia do Spring Security: stateless, JWT, negação por padrão, sem `securityMatcher`. O comportamento das rotas de negócio não pode mudar.
- O SBA precisa conhecer a API. O usuário escolheu (Dúvida 1 do requirements = B, 01/12/2026) o registro estático no próprio Admin, sem cliente do SBA na API, e pediu para não trocar sozinho de opção se surgir incompatibilidade.

## Decisão
1. A API ganha o `spring-boot-starter-actuator`, com `management.endpoints.access.default: none` e somente `health`, `info` e `metrics` liberados (`read-only`) e expostos por HTTP, na mesma porta da API.
2. Uma segunda `SecurityFilterChain`, `@Order(1)`, com `securityMatcher("/actuator/**")`, atende ao Actuator: HTTP Basic com um usuário técnico em memória (variáveis de ambiente, sem valor padrão), stateless, sem CSRF, 401 em Problem Details com `WWW-Authenticate: Basic`. Só `GET /actuator/health` é público, e só com `status`; os detalhes aparecem apenas para a credencial técnica. O `AuthenticationManager` dessa cadeia é local (não é bean), e a cadeia JWT existente fica intacta.
3. O SBA fica em `admin-server/`, projeto Maven separado (pom próprio, parent Boot 3.5.16, sem módulo na raiz), com login por formulário, CSRF e credencial por variável de ambiente sem padrão. Ele conhece a API por uma instância estática do `SimpleDiscoveryClient` do Spring Cloud Commons e a consulta com a credencial técnica configurada só no Admin.
4. O build do Admin usa o Maven Wrapper da raiz (`-f admin-server/pom.xml`); a imagem é construída com contexto na raiz e um `.dockerignore` próprio do Dockerfile, em lista de permissão.

## Alternativas consideradas
- **Cliente do SBA na API (`spring-boot-admin-starter-client`)**: a API passaria a conhecer o Admin, a enviar credencial e a depender de um endpoint de registro com Basic e sem CSRF no Admin. Rejeitada pelo usuário (Dúvida 1).
- **Porta de gerenciamento separada (`management.server.port`)**: cria um contexto filho e muda a forma de aplicar a segurança; mais conferências perto do prazo (Dúvida 10).
- **`.httpBasic()` padrão na cadeia do Actuator**: o filtro padrão responde 401 a uma credencial inválida mesmo no `health` público, o que quebraria o R006-02 CA-03 (credencial inválida não bloqueia o health público). Por isso, o filtro Basic que ignora falhas é adicionado à mão.
- **Registrar o usuário técnico como `UserDetailsService` global**: a cadeia JWT herdaria um `AuthenticationManager` com esse usuário; descartada para manter o isolamento.
- **Wrapper próprio no `admin-server/`**: duplicaria o checksum validado na spec 005 (Dúvida 8).

## Consequências
- O Actuator fica isolado das rotas de negócio e testável com a infraestrutura de testes atual (`@SpringBootTest` + Testcontainers).
- A API não tem nenhuma dependência do Admin; o Admin depende do Spring Cloud Commons (só nele).
- O Compose passa a exigir quatro variáveis novas (credencial do painel e credencial técnica), inclusive para quem só quer a API.
- O CI ganha um job paralelo para o Admin (verify e build da imagem, sem publicação).

## Riscos
- **Compatibilidade (resolvido em 01/12/2026):** durante o design, ela não estava confirmada. A T09 conferiu na fonte oficial e nos JARs o SBA **3.5.11** e o Spring Cloud **2025.0.3** (compatível com o Boot 3.5.x). O verificador de compatibilidade do Spring Cloud continua ligado e aceitou o Boot 3.5.16. Fontes no design da spec 006, em "Conferências do orquestrador".
- **Janela de suporte:** SBA 3.5.x e o trem do Spring Cloud da linha 3.5 acompanham o fim do suporte OSS do Boot 3.5 (ADR 0001); registrar nas limitações e no caminho de migração para o Boot 4.
- **Sem bloqueio por tentativas nem TLS** na credencial técnica e no painel: mitigado pela senha mínima de 12 caracteres e pela porta do painel só em `127.0.0.1`; registrado nas limitações.
- O `.dockerignore` por Dockerfile depende do BuildKit (padrão no Docker atual e no Compose v2). Conferido na T14 e na T17 da spec 006: contexto de 51,56 kB com o `admin-server/target/` presente na pasta.
- **Riscos aceitos na revisão de segurança da spec 006 (decisão do usuário em 01/12/2026):** o `redirectTo` do login do painel não é restrito ao próprio painel, e o registro manual de instâncias (`POST /instances`) continua aberto para quem está logado. Ambos estão nas limitações do README.
