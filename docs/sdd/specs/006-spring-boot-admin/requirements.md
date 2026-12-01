# 006 — Spring Boot Admin e Actuator protegido (Fase 5): requisitos

- **Status:** Aprovado pelo usuário em 01/12/2026
- **Fase:** 5 — complementos (Spring Boot Admin)
- **Requisitos do desafio atendidos:** diferencial Spring Boot Admin (seção 2); reforça D11 (execução via Docker) e D13 (README). Atende às seções 3 (Spring Boot Admin 3.5.x em `admin-server/`), 7.6 (Spring Boot Admin) e 11 (Fase 5) do prompt mestre e às seções 4 e 6 da constituição.

## Contexto
A API não tem Actuator hoje: o `spring-boot-starter-actuator` saiu do `pom.xml` na Fase 2 (design 001), com a promessa de voltar na Fase 5, protegido (README, limitações). A seção 7.6 pede um Spring Boot Admin como serviço separado no Compose, com login próprio, e um Actuator protegido por credencial técnica distinta dos usuários da API, em cadeia de segurança separada, expondo só o necessário e nunca `env`, `heapdump` ou `shutdown`; só um health check mínimo pode ser público. A cadeia atual (`SecurityConfiguration`) é única, stateless, com JWT e negação por padrão, e não pode mudar de comportamento nas rotas de negócio. Pelo prazo (02/12/2026, 10h), esta spec cobre só o mínimo que cumpre a seção 7.6; o resto fica fora de escopo e vai para as limitações do README.

## Requisitos

| ID | Descrição | Origem (prompt mestre) |
|---|---|---|
| R006-01 | A API passa a ter Actuator com exposição mínima por HTTP: somente os endpoints da Dúvida 2 (recomendação: `health`, `info` e `metrics`); `env`, `heapdump` e `shutdown` nunca ficam disponíveis, nem qualquer outro endpoint fora da lista | 3, 7.6 |
| R006-02 | `GET /actuator/health` é o único endpoint público e responde só o estado agregado (`status`), sem componentes, detalhes, versões nem dados do banco | 7.6 |
| R006-03 | Todos os demais caminhos sob `/actuator/**` ficam numa cadeia de segurança própria (com `securityMatcher` em `/actuator/**`), autenticada por uma credencial técnica (HTTP Basic), stateless, sem sessão nem cookie, com 401 em Problem Details; a autenticação é verificada antes de revelar se um endpoint existe | 6.3, 7.6; constitution 6 |
| R006-04 | Isolamento entre as cadeias: token JWT não é aceito no Actuator; a credencial técnica não é aceita nas rotas de negócio (`/employees/**`, `/auth/**`) nem serve para login; o comportamento das rotas de negócio, do Swagger e do OpenAPI não muda | 6, 7.1, 7.6 |
| R006-05 | A credencial técnica vem de variáveis de ambiente, sem valor padrão no código nem no repositório; ausência ou configuração incompleta segue a Dúvida 4; senha da credencial técnica nunca aparece em log nem em resposta | 1.4, 7.6; constitution 6 |
| R006-06 | Servidor Spring Boot Admin em `admin-server/`, como projeto Maven separado (pom próprio, fora do build da API), Java 21, Spring Boot 3.5.16 e Spring Boot Admin 3.5.x no patch atual conferido na fonte oficial (Dúvida 7), com testes próprios e `Dockerfile` em múltiplos estágios com usuário sem root | 3, 7.6 |
| R006-07 | O Admin tem login próprio por formulário, com uma credencial definida por variáveis de ambiente, sem valor padrão; sem ela o Admin não sobe; nenhuma página do painel nem da API interna do Admin é acessível sem login | 1.4, 7.6 |
| R006-08 | O Admin monitora a API (forma de registro conforme a Dúvida 1): mostra a instância da API com estado, health detalhado e métricas, usando a credencial técnica; a API sobe e funciona normalmente sem o Admin | 7.6 |
| R006-09 | Compose: serviço `admin` separado, construído a partir de `admin-server/`, com porta configurável (exposição conforme a Dúvida 5), variáveis obrigatórias (credencial do Admin e credencial técnica) declaradas sem valor padrão e `.env.example` só com marcadores | 1.4, 3, 7.6, D11 |
| R006-10 | CI: o workflow também compila e testa o `admin-server` e constrói a sua imagem, sem publicá-la e sem segredos reais (organização conforme a Dúvida 6) | 9 (CI) |
| R006-11 | Nenhuma senha, token ou hash em log da API ou do Admin, nem exibido no painel do Admin; nenhuma das duas aplicações gera senha padrão do Spring Security | 1.4; constitution 6 |
| R006-12 | Documentação: README com o Admin e o Actuator (como subir, URL, variáveis, endpoints expostos, o que é público, como testar) e as limitações desta spec; `AI_USAGE.md` atualizado só com o que aconteceu | 10, 12, D13 |

## Critérios de aceite

### R006-01
- **CA-01:** Dado a API em execução e a credencial técnica válida, quando o cliente envia `GET /actuator`, então a resposta é 200 e a lista de links contém somente os endpoints da Dúvida 2 (recomendação: `health`, `info`, `metrics`, além do próprio `self`).
- **CA-02:** Dado a credencial técnica válida, quando o cliente envia `GET /actuator/env`, `GET /actuator/heapdump`, `POST /actuator/shutdown`, `GET /actuator/configprops`, `GET /actuator/beans`, `GET /actuator/loggers`, `GET /actuator/threaddump` e `GET /actuator/mappings`, então cada resposta é 404 e nenhuma revela configuração, variáveis de ambiente ou memória da JVM.
- **CA-03:** Dado a credencial técnica válida, quando o cliente envia `GET /actuator/metrics` e `GET /actuator/metrics/jvm.memory.used`, então ambas respondem 200 com JSON de métricas.
- **CA-04:** Dado a credencial técnica válida, quando o cliente envia `GET /actuator/info`, então a resposta é 200 e o corpo não contém variáveis de ambiente, propriedades de configuração, senhas nem dados de conexão do banco (conteúdo conforme a Dúvida 2).

### R006-02
- **CA-01:** Dado a API em execução com o banco disponível, quando o cliente envia `GET /actuator/health` sem nenhuma credencial, então a resposta é 200 e o corpo JSON tem somente a chave `status` com o valor `UP`.
- **CA-02:** Dado a API em execução sem acesso ao banco (teste com o banco parado ou indisponível), quando o cliente envia `GET /actuator/health` sem credencial, então a resposta é 503 e o corpo tem somente `status` com o valor `DOWN`, sem mensagem de erro, nome de host ou exceção.
- **CA-03:** Dado nenhuma credencial, quando o cliente envia `GET /actuator/health` com um token JWT inválido ou com HTTP Basic inválido, então a resposta continua 200 com somente `status` (credencial inválida não bloqueia nem amplia o health público).
- **CA-04:** Dado a credencial técnica válida, quando o cliente envia `GET /actuator/health`, então a resposta é 200 e traz os componentes (ex.: banco) conforme a Dúvida 3; sem credencial, os componentes nunca aparecem (CA-01).

### R006-03
- **CA-01:** Dado nenhuma credencial, quando o cliente envia `GET /actuator`, `GET /actuator/metrics` ou `GET /actuator/info`, então a resposta é 401 com `Content-Type: application/problem+json`, `title` e `detail` em português e sem dados do Actuator.
- **CA-02:** Dado nenhuma credencial, quando o cliente envia `GET /actuator/env`, `GET /actuator/heapdump` ou `GET /actuator/inexistente`, então a resposta é 401 em Problem Details, idêntica à do CA-01 (não revela se o endpoint existe).
- **CA-03:** Dado HTTP Basic com usuário técnico correto e senha errada, e HTTP Basic com usuário inexistente, quando o cliente envia `GET /actuator/metrics`, então as duas respostas são 401 com o mesmo corpo (não revelam qual parte estava errada).
- **CA-04:** Dado a credencial técnica válida, quando o cliente envia `GET /actuator/metrics`, então a resposta é 200 e não contém cabeçalho `Set-Cookie` (sem sessão HTTP).
- **CA-05:** Dado uma requisição autenticada com a credencial técnica, quando o cliente envia em seguida `GET /actuator/metrics` sem credencial, então a resposta é 401 (nenhuma autenticação é lembrada entre requisições).

### R006-04
- **CA-01:** Dado um token de acesso válido de um ADMIN, quando o cliente envia `GET /actuator/metrics` com `Authorization: Bearer <token>`, então a resposta é 401 em Problem Details.
- **CA-02:** Dado a credencial técnica válida, quando o cliente envia `GET /employees` com `Authorization: Basic <credencial técnica>`, então a resposta é 401 em Problem Details, igual à de uma requisição sem token.
- **CA-03:** Dado a credencial técnica, quando o cliente envia `POST /auth/login` com o usuário e a senha técnicos no corpo, então a resposta é a mesma de credencial inválida (401) e nenhuma conta é criada ou alterada.
- **CA-04:** Dado a suíte de testes existente das specs 001 a 005, quando o `verify` executa após esta spec, então todos os testes de rotas de negócio, autenticação, autorização e Swagger continuam passando sem alteração de asserções (inclusive negação por padrão: rota inexistente fora de `/actuator/**` sem token → 401).
- **CA-05:** Dado o documento OpenAPI em `/v3/api-docs`, quando inspecionado, então não contém caminhos `/actuator`.

### R006-05
- **CA-01:** Dado o código e os arquivos versionados, quando inspecionados, então não existe usuário ou senha técnica com valor padrão; o `.env.example` traz só marcadores.
- **CA-02:** Dado a API iniciada sem as variáveis da credencial técnica, quando ela sobe, então o comportamento segue a Dúvida 4 (recomendação: sobe normalmente, `GET /actuator/health` continua público com somente `status`, e todo outro caminho de `/actuator/**` responde 401 com qualquer credencial).
- **CA-03:** Dado só o usuário técnico definido, sem a senha (ou só a senha, sem o usuário), quando a API sobe, então a inicialização falha com mensagem que cita o nome da variável ausente, sem exibir valor algum.
- **CA-04:** Dado a senha técnica definida com menos caracteres que o mínimo da Dúvida 4 (recomendação: 12), quando a API sobe, então a inicialização falha com mensagem que cita a variável, sem exibir o valor.
- **CA-05:** Dado a API iniciada com a credencial técnica, quando o log da inicialização e das requisições autenticadas e recusadas no Actuator é inspecionado, então não contém a senha técnica nem o cabeçalho `Authorization`.

### R006-06
- **CA-01:** Dado a pasta `admin-server/`, quando inspecionada, então contém um `pom.xml` próprio com parent `spring-boot-starter-parent` 3.5.16 e a dependência `spring-boot-admin-starter-server` na versão 3.5.x registrada no design como conferida na fonte oficial, e o `pom.xml` da raiz não inclui o `admin-server` como módulo.
- **CA-02:** Dado um clone limpo, quando se executa o build do `admin-server` com o comando documentado (conforme a Dúvida 8), então o build termina com sucesso e roda os testes do `admin-server`, com 0 falhas.
- **CA-03:** Dado um clone limpo, quando se executa `.\mvnw.cmd verify` na raiz, então o build da API não compila nem depende do `admin-server`.
- **CA-04:** Dado o `admin-server/Dockerfile`, quando a imagem é construída e executada, então o build usa múltiplos estágios e o processo roda com usuário sem root (verificado pelo usuário do processo no container).

### R006-07
- **CA-01:** Dado o Admin em execução, quando o navegador acessa a URL raiz do painel sem login, então é redirecionado para a página de login.
- **CA-02:** Dado o Admin em execução, quando o cliente acessa sem login a API interna do Admin (ex.: lista de instâncias, conforme o caminho conferido no design), então não recebe dados de instâncias (401 ou redirecionamento ao login).
- **CA-03:** Dado a página de login, quando o usuário envia credencial errada, então permanece sem acesso e vê mensagem genérica de erro, sem indicar se o usuário ou a senha estava errado.
- **CA-04:** Dado a página de login, quando o usuário envia a credencial configurada, então acessa o painel; quando sai (logout), então uma nova visita ao painel volta a pedir login.
- **CA-05:** Dado o Admin iniciado sem as variáveis da sua credencial (ou com só uma delas), quando ele sobe, então a inicialização falha com mensagem que cita a variável ausente, sem exibir valor algum.
- **CA-06:** Dado um envio do formulário de login ou de logout sem o token CSRF, quando processado, então é recusado.

### R006-08
- **CA-01:** Dado o Compose em execução com a API e o Admin e as credenciais configuradas, quando o usuário entra no painel, então em até 2 minutos a instância da API aparece com estado `UP`.
- **CA-02:** Dado a instância da API no painel, quando o usuário abre seus detalhes, então vê o health com os componentes (ex.: banco) e as métricas, obtidos com a credencial técnica.
- **CA-03:** Dado a credencial técnica errada configurada no Admin, quando o Admin consulta a API, então os endpoints protegidos não são exibidos (a API responde 401) e nenhum dado além do `status` público aparece.
- **CA-04:** Dado o Admin parado ou ausente, quando a API sobe e recebe requisições de negócio, então a inicialização e as respostas são as mesmas de sem o Admin, e os testes da API não dependem do Admin.
- **CA-05:** Dado o `db` parado com a API em execução, quando o usuário consulta o painel, então a instância da API aparece como `DOWN` (ou estado equivalente do Admin) e volta a `UP` após o banco voltar.

### R006-09
- **CA-01:** Dado o `docker-compose.yml`, quando inspecionado, então contém o serviço `admin` com `build` a partir de `admin-server/`, porta configurável por variável com valor padrão documentado e publicação conforme a Dúvida 5 (recomendação: só em `127.0.0.1`).
- **CA-02:** Dado um `.env` sem a credencial do Admin ou sem a credencial técnica, quando se executa `docker compose up`, então o Compose recusa a configuração com mensagem que indica a variável ausente (sintaxe `:?`, como a chave JWT).
- **CA-03:** Dado o `.env.example`, quando inspecionado, então contém as novas variáveis só com marcadores, comentadas, e a porta do Admin.
- **CA-04:** Dado um nome de projeto do Compose novo e um `.env` completo, quando se executa `docker compose -p <novo> up --build` a partir de um clone limpo, então `db`, `app` e `admin` sobem, a API responde `GET /actuator/health` com `UP` e o painel do Admin abre a página de login.
- **CA-05:** Dado o serviço `app` no Compose, quando inspecionado, então recebe a credencial técnica pelas mesmas variáveis usadas pelo Admin para consultá-lo, e as demais variáveis e portas do `app` e do `db` não mudam.

### R006-10
- **CA-01:** Dado um push numa branch do repositório remoto, quando o workflow executa, então há um passo que roda o build com testes do `admin-server` e outro que executa `docker build` de `admin-server/`, e a execução falha se qualquer um falhar.
- **CA-02:** Dado o arquivo do workflow, quando inspecionado, então continua sem `secrets.*` além do `GITHUB_TOKEN` padrão e sem `docker push` nem login em registro.
- **CA-03:** Dado uma execução concluída, quando se abre a página da execução, então os relatórios de teste do `admin-server` estão disponíveis como artefato, junto com os da API.
- **CA-04:** Dado a execução do workflow após esta spec, quando concluída, então o passo `./mvnw -B -ntp verify` da API continua presente e as metas do JaCoCo da API continuam verificadas.

### R006-11
- **CA-01:** Dado o log de inicialização da API e do Admin, quando inspecionados, então não contêm "Using generated security password".
- **CA-02:** Dado os logs da API e do Admin após login no painel, consultas do Admin ao Actuator e tentativas recusadas, quando inspecionados, então não contêm a senha do Admin, a senha técnica, cabeçalhos `Authorization`, tokens nem hashes.
- **CA-03:** Dado o painel do Admin, quando o usuário navega pelos detalhes da instância da API (incluindo metadados, se houver), então nenhuma senha aparece em claro.

### R006-12
- **CA-01:** Dado o README, quando lido, então explica como subir o Admin no Compose, a URL do painel, as variáveis novas, os endpoints expostos do Actuator, que só `GET /actuator/health` é público e com somente `status`, e como chamar um endpoint protegido com a credencial técnica (exemplo executado).
- **CA-02:** Dado o README, quando lido, então a seção de limitações remove a frase "Sem Actuator nem healthcheck da aplicação" e passa a listar as limitações desta spec (itens de "Fora de escopo" relevantes ao avaliador).
- **CA-03:** Dado o `AI_USAGE.md`, quando lido, então registra apenas o uso de IA que de fato ocorreu nesta spec.

## Fora de escopo
- Endpoints do Actuator além da lista da Dúvida 2, em especial os que alteram estado (`loggers` com POST, `shutdown`, `caches`, `refresh`) e os que expõem dados sensíveis (`env`, `configprops`, `heapdump`, `threaddump`, `mappings`, `beans`).
- Healthcheck do serviço `app` no Compose e `depends_on` do Admin condicionado à saúde da API (a imagem JRE não garante `curl`/`wget`; README, limitações).
- Notificações do Admin (e-mail, Slack etc.), persistência do histórico de eventos do Admin e clusterização.
- Spring Cloud Discovery, Eureka, Consul ou qualquer serviço de descoberta além do necessário para a Dúvida 1.
- Bloqueio por tentativas e limite de taxa na credencial técnica e no login do Admin (limitação no README).
- Mais de um usuário no Admin, perfis no Admin, integração do login do Admin com as contas da API e HTTPS/TLS (não há implantação em nuvem, seção 3).
- Integração do Actuator com Prometheus, tracing ou exportação de métricas.
- Metas do JaCoCo no `admin-server` (conforme a Dúvida 9).
- Demais entregas da Fase 5 (skills e hooks restantes, `how-to-evolve.md`): fora desta spec.
- Frontend (seção 3).

## Dúvidas
| # | Dúvida | Opções | Recomendação | Resposta |
|---|---|---|---|---|
| 1 | Como o Admin passa a conhecer a API (R006-08)? | A) A API usa `spring-boot-admin-starter-client` e se registra no Admin (dependência nova na API; a API precisa da URL do Admin e de uma credencial para o endpoint de registro do Admin, que precisa aceitar HTTP Basic e dispensar CSRF nesse caminho). B) Registro estático no Admin (descoberta simples do Spring Cloud, `SimpleDiscoveryClient`, configurada no `admin-server`, com a URL da API e a credencial técnica), sem dependência nova na API além do Actuator. | **B.** A API fica isolada (não conhece o Admin, não envia credencial a ele e não abre um endpoint de registro a mais), e a credencial técnica fica só no Admin e na API. Custo: dependência do Spring Cloud só no `admin-server`, com a linha compatível com o Boot 3.5 conferida na documentação oficial no design. Se a compatibilidade não se confirmar, cair para **A**. | B (usuário, 01/12/2026; mantida sem troca automática para A: se o Spring Cloud não for compatível, parar e perguntar) |
| 2 | Quais endpoints do Actuator expor (R006-01) e o que vai no `info`? | A) `health`, `info` e `metrics`; `info` só com nome e versão da aplicação (informação de build). B) A + `loggers` só leitura e `threaddump`. C) Só `health` e `metrics`. | **A.** É o que o painel do Admin precisa para mostrar estado, versão e métricas; `threaddump` pode expor dados de requisições em andamento e `loggers` permite alteração em tempo de execução. | A (usuário, 01/12/2026) |
| 3 | Detalhes do `health` com a credencial técnica (R006-02 CA-04)? | A) Componentes e detalhes só com a credencial técnica; sem credencial, só `status`. B) Nunca mostrar componentes, nem com credencial. | **A.** O painel do Admin mostra o estado do banco, que é o principal valor operacional; o público continua só com `status` (7.6). | A (usuário, 01/12/2026) |
| 4 | Comportamento da API sem a credencial técnica configurada (R006-05)? | A) Sobe normalmente; `health` público com `status`; todo o resto do Actuator responde 401. Meia configuração (só usuário ou só senha) ou senha com menos de 12 caracteres falha na subida. B) A credencial é obrigatória: sem ela a API não sobe. | **A.** Seguro por padrão (nada além do `status` fica acessível) e não quebra a execução local nem os testes existentes; no Compose as variáveis são obrigatórias (`:?`) porque o Admin depende delas. O mínimo de 12 segue o mínimo das senhas de conta (seção 7.2). | A (usuário, 01/12/2026) |
| 5 | Exposição da porta do Admin no Compose (R006-09)? | A) Só em `127.0.0.1` do host. B) Todas as interfaces, como o `app`. | **A.** O painel mostra dados operacionais e tem um único login sem bloqueio por tentativas; o avaliador usa a máquina local. | A (usuário, 01/12/2026) |
| 6 | Organização do CI para o `admin-server` (R006-10)? | A) Mesmo workflow, job separado (roda em paralelo com o da API). B) Mesmo job, passos a mais depois dos da API. C) Workflow separado. | **A.** Falha isolada e legível, sem aumentar o tempo do job da API, mantendo um único arquivo. | A (usuário, 01/12/2026) |
| 7 | Versão do Spring Boot Admin (R006-06). | A) Última versão 3.5.x publicada no Maven Central, conferida na fonte oficial durante o design, compatível com o Boot 3.5.16. B) Fixar agora uma versão sem conferir. | **A.** A seção 3 manda conferir o patch atual; não se inventa versão. | A (usuário, 01/12/2026) |
| 8 | Maven Wrapper do `admin-server` (R006-06 CA-02). | A) Usar o wrapper da raiz com `-f admin-server/pom.xml`. B) Wrapper próprio dentro de `admin-server/` (com checksum, como o da raiz). | **A.** Um só wrapper com o checksum já validado (spec 005); o `admin-server` continua um projeto Maven separado (pom próprio, sem módulo na raiz). O `Dockerfile` do `admin-server` precisa então do wrapper no contexto do build, a resolver no design (ex.: contexto na raiz ou imagem Maven oficial no estágio de build). | A (usuário, 01/12/2026) |
| 9 | Cobertura do `admin-server`. | A) Sem meta do JaCoCo no `admin-server` (só configuração, sem regra de negócio), com testes de segurança do login e da subida; registrado no README. B) Aplicar as mesmas metas (80% no total). | **A.** As metas da constituição (90% em `domain`/`application`, 80% no total) se referem à API; o `admin-server` não tem `domain` nem `application`, e meta sobre código de configuração estimularia testes sem valor. | A (usuário, 01/12/2026) |
| 10 | Porta do Actuator na API. | A) Mesma porta da API (8080), com a cadeia separada por `securityMatcher`. B) Porta de gerenciamento separada, não publicada no host. | **A.** Mais simples, testável com a infraestrutura de testes atual e é o que a seção 7.6 descreve (cadeia separada). B cria um contexto filho e muda a forma de aplicar a segurança, com custo de conferência maior perto do prazo. | A (usuário, 01/12/2026) |
| 11 | Formato do 401 da cadeia do Actuator (R006-03 CA-01). | A) Problem Details em português, como o resto da API, com o cabeçalho `WWW-Authenticate: Basic`. B) Resposta padrão do Spring Security (sem corpo). | **A.** Mantém a seção 6.3 (erros em Problem Details) e reaproveita o padrão de 401 já existente. | A (usuário, 01/12/2026) |
