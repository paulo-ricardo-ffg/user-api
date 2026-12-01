# 005 — Qualidade e integração contínua (Fase 4): design

- **Status:** Aprovado pelo usuário em 01/12/2026 (D1–D4: recomendação; repositório remoto privado até a entrega)
- **Requisitos:** `requirements.md` desta pasta (aprovado pelo usuário em 01/12/2026). Respostas aplicadas: todas as dúvidas = recomendação. Na Dúvida 3 (A), o workflow dispara em push em qualquer branch e em pull request para a `main`. Observação do usuário: antes de ir para a `main`, o CI é testado na branch `ci-test`, que serve só para testes e **nunca é mesclada na `main`**. Isso não muda nenhum requisito.
- **Fato do ambiente (orquestrador, 01/12/2026):** o repositório local não tem remoto configurado (`git remote -v` vazio) e o `mvnw` está no índice com modo `100644`.

Esta spec não muda o domínio, os casos de uso nem os dados. Ela mexe no build (`pom.xml`, Maven Wrapper), cria o workflow do GitHub Actions e faz três ajustes pequenos na borda HTTP (`ApiExceptionHandler`, `application.yaml` e, só se o teste mostrar necessidade, um customizador do Tomcat em `infrastructure`).

Itens marcados **"conferir"** são confirmados na documentação oficial (ou pelo teste indicado) antes do uso. Nenhuma versão ou propriedade foi inventada como certa.

## Modelo de domínio
Sem mudanças. Nenhuma classe de `domain` ou `application` é alterada por esta spec (só ganham, se necessário, testes para atingir a meta do R005-04; ver T03 do `tasks.md`).

## Casos de uso e portas
Sem mudanças.

| Caso de uso | Porta de entrada | Portas de saída |
|---|---|---|
| — | — | — |

## Contratos da API
Só respostas de erro mudam. Textos fixos escritos por nós, nunca a mensagem da exceção, nunca o tipo de mídia enviado pelo cliente.

| Situação | Status e corpo | Requisito |
|---|---|---|
| Corpo com `Content-Type` não aceito pela rota ou ausente (ex.: `POST /employees` com `text/plain`; `POST /auth/login` sem `Content-Type`) | **415**, `application/problem+json`, `title` = "Tipo de mídia não suportado", `detail` = "O tipo de conteúdo da requisição não é aceito nesta rota." O cabeçalho `Accept` (e `Accept-Patch`, quando houver) preenchido pelo Spring com os tipos **do servidor** é mantido. | R005-06 CA-01, CA-02 |
| `Accept` incompatível (ex.: `GET /employees` com `Accept: application/xml`) | **406**, `title` = "Formato de resposta indisponível", `detail` = "Não é possível responder no formato solicitado. Use application/json." Corpo em `application/problem+json` (Dúvida 11 = A), se viável sem contornos; senão 406 sem corpo (Dúvida 11, alternativa B, registrada no README). | R005-06 CA-03 |
| JSON com chave repetida em qualquer corpo (`POST /employees`, `PATCH /employees/{id}`, `POST /auth/login`, demais rotas com corpo) | **400** com o tratamento atual de corpo ilegível: `title` = "Requisição inválida", `detail` = "O corpo da requisição está ausente ou não é um JSON válido." Nenhum caso de uso é chamado (nada é gravado, nenhuma tentativa de login é contada). | R005-07 |
| Caminho recusado pelo servidor antes do Spring (ex.: `GET /employees/%00`) | **4xx**; o corpo e os cabeçalhos não contêm "Apache Tomcat/" nem stack trace. Status exato e formato do corpo são os que o servidor já produz (não fazem parte do contrato). | R005-08 |

### 415 e 406 (R005-06)
Em `ApiExceptionHandler` (já estende `ResponseEntityExceptionHandler`), sobrescrever:
- `handleHttpMediaTypeNotSupported(HttpMediaTypeNotSupportedException, HttpHeaders, HttpStatusCode, WebRequest)` → `problem(UNSUPPORTED_MEDIA_TYPE, ...)` e `handleExceptionInternal(ex, problem, headers, status, request)`. Os `headers` recebidos são repassados sem alteração (trazem só os tipos aceitos pelo servidor). O texto é genérico de propósito: o `PATCH` da spec 003 pode aceitar outro tipo de conteúdo que não `application/json`.
- `handleHttpMediaTypeNotAcceptable(HttpMediaTypeNotAcceptableException, ...)` → `problem(NOT_ACCEPTABLE, ...)` da mesma forma.
- Constantes novas no padrão das existentes: `UNSUPPORTED_MEDIA_TYPE_TITLE`, `UNSUPPORTED_MEDIA_TYPE_DETAIL`, `NOT_ACCEPTABLE_TITLE`, `NOT_ACCEPTABLE_DETAIL`.
- **Conferir (Spring Framework 6.2, `AbstractMessageConverterMethodProcessor`):** quando o corpo é `ProblemDetail` e o `Accept` do cliente não é compatível com nenhum conversor, o Spring recorre aos tipos de Problem Details (`application/problem+json`) para escrever a resposta. Se o teste `ContentNegotiationWebTest#unacceptableAcceptReturns406Problem` mostrar que isso funciona, fica a opção A. Se não funcionar (corpo vazio, 500 ou novo 406 aninhado), a sobrescrita devolve `ResponseEntity.status(406).headers(headers).build()` (opção B), o teste afirma "406 sem corpo e sem stack trace" e o README registra a limitação. Nenhum contorno (filtro, conversor próprio, escrita manual no `HttpServletResponse`).

### Chave JSON duplicada (R005-07, Dúvida 5 = A)
- Uma linha em `src/main/resources/application.yaml`: `spring.jackson.parser.strict-duplicate-detection: true`. **Conferir** na documentação do Spring Boot 3.5 ("Customize the Jackson ObjectMapper": `spring.jackson.parser.*` mapeia `com.fasterxml.jackson.core.JsonParser.Feature`) e no Javadoc do Jackson 2.x da BOM do Boot (`JsonParser.Feature.STRICT_DUPLICATE_DETECTION`).
- Efeito esperado: o Jackson lança `JsonParseException` ("Duplicate field ..."), o Spring a embrulha em `HttpMessageNotReadableException` e o `handleHttpMessageNotReadable` existente responde 400 com o texto fixo de corpo ilegível. Nenhuma mudança no handler: `unknownProperty` só reconhece `PropertyBindingException`, então a chave duplicada cai no ramo genérico.
- **Conferir:** a mensagem da exceção do Jackson não inclui o trecho do corpo (desde o Jackson 2.16, `StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION` vem desligado). Mesmo assim, o teste do login afirma que nem a resposta nem o log capturado contêm o valor da senha.
- Se a propriedade não existir com esse nome na versão do Boot, a Dúvida 5 cai na alternativa B (limitação no README), conforme a resposta aprovada ("A, se a configuração confirmada for de uma linha; senão B"). Nenhum `Jackson2ObjectMapperBuilderCustomizer` é criado para contornar.

### `%00` no caminho (R005-08, Dúvida 6 = A)
- Primeiro o teste: `UserApiApplicationIT#encodedNulInPathDoesNotRevealServerInternals`, no servidor real com porta aleatória (configuração já existente da classe), enviando `GET /employees/%00` com o `java.net.http.HttpClient` do JDK (o `URI.create` mantém o `%00` sem recodificar; mesmo cuidado já usado em `#matrixParametersReturn400ProblemEndToEnd`). Afirma status 4xx, corpo sem "Apache Tomcat/", sem "Exception" e sem linhas de stack trace (`at com.`/`at org.`), e cabeçalho `Server` ausente ou sem "Tomcat/".
- Só se o teste falhar: corrigir em `infrastructure` com um `WebServerFactoryCustomizer<TomcatServletWebServerFactory>` que configure o `ErrorReportValve` do Tomcat com `showServerInfo=false` e `showReport=false`. **Conferir** a forma de registro na documentação do Spring Boot 3.5 e no Javadoc do Tomcat 10.1 (`org.apache.catalina.valves.ErrorReportValve`). Se o teste passar de primeira, nada é alterado e a `verification.md` registra a resposta observada.

## Dados
Sem tabelas, colunas nem migrations novas.

## Build

### JaCoCo: dados de unitários e `*IT` (Dúvida 2 = A)
Hoje o `prepare-agent` grava a propriedade `argLine` com o agente do JaCoCo; o Surefire e o Failsafe usam essa propriedade por padrão, e os dois escrevem no mesmo `target/jacoco.exec` (`append` ligado por padrão). Ou seja, o arquivo já reúne as duas execuções e **não é preciso `merge`** nem `prepare-agent-integration`.
- **Conferir** pela página "Sessions" do relatório (`target/site/jacoco/jacoco-sessions.html`): devem aparecer as JVMs do Surefire e do Failsafe. Se só aparecer a do Surefire (o Failsafe herdado do parent do Boot sem `argLine`), acrescentar `<argLine>@{argLine} ...</argLine>` também ao Failsafe (já previsto abaixo para o Mockito).
- A ordem na fase `verify` segue a declaração no `pom.xml`: `failsafe:verify` (herdado, declarado antes), `jacoco:report`, `jacoco:check`. O `check` roda depois dos `*IT` (fase `integration-test`), como pede o R005-04 CA-01.

### JaCoCo: metas (R005-04, Dúvida 1 = B)
Uma regra por camada **agregada** (não por pacote). O elemento `PACKAGE` do JaCoCo mediria cada pacote isoladamente (seria a opção A), então a agregação usa execuções de `check` separadas, cada uma restrita à camada pelo parâmetro `includes` do goal `check`, com regra no elemento `BUNDLE`:

| Execução (`id`) | Fase | `includes` | Regra |
|---|---|---|---|
| `report` (existente) | `verify` | — (tudo) | relatório completo em `target/site/jacoco` |
| `report-domain` | `verify` | `com/user/userapi/domain/**` | relatório da camada em `target/site/jacoco-domain` (`outputDirectory`) |
| `report-application` | `verify` | `com/user/userapi/application/**` | relatório da camada em `target/site/jacoco-application` |
| `check-total` | `verify` | — (tudo) | `BUNDLE`, `LINE`, `COVEREDRATIO`, `minimum` 0.80 |
| `check-domain` | `verify` | `com/user/userapi/domain/**` | `BUNDLE`, `LINE`, `COVEREDRATIO`, `minimum` 0.90 |
| `check-application` | `verify` | `com/user/userapi/application/**` | `BUNDLE`, `LINE`, `COVEREDRATIO`, `minimum` 0.90 |

- **Sem exclusões** (R005-04 CA-03): nenhum `excludes` em nenhuma execução. O `includes` das execuções por camada **não exclui nada da medição nem do relatório completo**; só define o recorte de cada meta. O README explica isso em uma frase.
- R005-04 CA-04: o total da meta de 80% aparece na linha "Total" de `target/site/jacoco/index.html`; os agregados de `domain` e `application` aparecem na linha "Total" dos relatórios por camada. Os três relatórios usam o mesmo `jacoco.exec`.
- `haltOnFailure` fica no padrão (`true`). A mensagem de violação do JaCoCo ("Rule violated for bundle ...: lines covered ratio is X, but expected minimum is Y") e o `id` da execução no log indicam qual meta falhou (R005-04 CA-02).
- **Conferir** no site do JaCoCo 0.8.16 (`check-mojo.html`, `report-mojo.html`): parâmetros `includes`, `rules` e `outputDirectory`, e o formato do `includes` (caminho de classe com `/`).
- Se, ao ligar as metas, alguma camada ficar abaixo do mínimo, a correção é escrever testes com asserções úteis (constituição, seção 5). Nunca baixar a meta, excluir classe ou escrever teste sem asserção. Se o déficit for grande para o prazo, o orquestrador leva ao usuário com opções.

### Agente do Mockito (R005-05)
Caminho documentado no Javadoc do Mockito 5 ("Explicitly setting up instrumentation for inline mocking (Java 21+)") — **conferir** o texto vigente:
- `maven-dependency-plugin` com o goal `properties` (expõe o caminho de cada dependência como a propriedade `groupId:artifactId:type`). Versão gerenciada pelo parent do Boot (**conferir**); fase padrão do goal `initialize` (**conferir**).
- Surefire **e** Failsafe com `<argLine>@{argLine} -javaagent:${org.mockito:mockito-core:jar}</argLine>`. O `@{argLine}` (substituição tardia) preserva o agente do JaCoCo que o `prepare-agent` grava em `argLine` (R005-05 CA-02).
- Propriedade vazia `<argLine/>` em `<properties>`, recomendada na documentação do JaCoCo, para que `@{argLine}` sempre exista (ex.: com `-Djacoco.skip=true`) — **conferir** no `prepare-agent-mojo.html`.
- Evidência: a saída do `verify` não contém "A Java agent has been loaded dynamically" nem "Mockito is currently self-attaching" (busca na saída gravada em arquivo UTF-8).

### Maven Wrapper (R005-09, Dúvida 7 = A)
- Acrescentar `distributionSha256Sum=<valor>` em `.mvn/wrapper/maven-wrapper.properties`. O valor é o SHA-256 de `apache-maven-3.10.2-bin.zip` (o mesmo arquivo de `distributionUrl`), **conferido na fonte oficial do Maven**: baixar o zip da `distributionUrl`, confirmar sua integridade contra o checksum publicado pela Apache (arquivo `.sha512` em `downloads.apache.org`/`archive.apache.org` ou o checksum do Maven Central), e só então calcular o SHA-256 com `Get-FileHash -Algorithm SHA256`. Registrar as URLs e os valores na `verification.md`.
- **Conferir** na documentação do Maven Wrapper 3.3.4 que o tipo `only-script` valida `distributionSha256Sum` tanto no `mvnw` (Linux, CI e `Dockerfile`) quanto no `mvnw.cmd` (Windows), e que a pasta de cache respeita `MAVEN_USER_HOME`.
- Validação local sem apagar nada (R005-09 CA-02 e CA-03): `MAVEN_USER_HOME` apontando para uma pasta nova temporária fora do repositório; `.\mvnw.cmd -v` com o valor correto (sucesso) e com um valor errado temporário, sem commit (falha de validação). O `~\.m2` existente não é tocado.
- Efeito colateral desejado: o `docker build` (que roda `sh mvnw`) e o CI também passam a validar o download.

## Integração contínua (R005-01 a R005-03)

### Arquivo e gatilho
- Arquivo: `.github/workflows/ci.yml`, versionado na branch de trabalho e, ao fim da fase, na `main`.
- Gatilhos (Dúvida 3 = A): `push` em **qualquer** branch (sem filtro `branches`) e `pull_request` com destino à `main` (`branches: [main]`, tipos padrão: aberto, atualizado e reaberto). Nenhum filtro restringe o push à `ci-test`; ela dispara o workflow como qualquer outra branch. Não há `workflow_dispatch` nem `schedule`.
- Um push numa branch com pull request aberto para a `main` gera duas execuções (uma de `push`, uma de `pull_request`). Aceito: o resultado da de `pull_request` é o que aparece no pull request (R005-01 CA-02).

### Conteúdo proposto

```yaml
name: CI

on:
  push:
  pull_request:
    branches:
      - main

permissions:
  contents: read

concurrency:
  group: ci-${{ github.ref }}
  cancel-in-progress: true

jobs:
  build:
    name: Verify e imagem
    runs-on: ubuntu-latest
    timeout-minutes: 30
    steps:
      - name: Checkout
        uses: actions/checkout@v7
      - name: Java 21 (Temurin) com cache do Maven
        uses: actions/setup-java@v6
        with:
          distribution: temurin
          java-version: '21'
          cache: maven
      - name: Maven Wrapper (baixa e valida o SHA-256 da distribuição)
        run: ./mvnw -B -v
      - name: Verify (compilação, unitários, ArchUnit, *IT com Testcontainers, metas do JaCoCo)
        run: ./mvnw -B -ntp verify
      - name: Relatório de cobertura após falha
        if: failure()
        run: ./mvnw -B -ntp jacoco:report
      - name: Imagem Docker (somente build, sem push)
        run: docker build --tag user-api:ci .
      - name: Relatórios de teste e cobertura
        if: always()
        uses: actions/upload-artifact@v7
        with:
          name: relatorios
          path: |
            target/surefire-reports/
            target/failsafe-reports/
            target/site/
          if-no-files-found: warn
          retention-days: 14
```

Notas:
- **Decisão do usuário (01/12/2026):** usar `actions/checkout@v7`, `actions/setup-java@v6` e `actions/upload-artifact@v7` (conferidas em 01/12/2026; as `v4` rodam em `node20`, as novas em `node24`, com os mesmos inputs). Substitui o `@v4` abaixo.
- **Versões das actions (conferir):** `actions/checkout@v4`, `actions/setup-java@v4` e `actions/upload-artifact@v4` são as maiores estáveis conhecidas por este design. Antes da T06, conferir a página de releases de cada uma e usar a maior estável vigente (se já houver `v5` ou superior estável, ou se a `v4` estiver obsoleta pelo runtime do Node nos executores, adotar a nova). Fixar pela tag maior; fixar por SHA fica como limitação (simplicidade).
- **Java 21 Temurin e cache:** `setup-java` com `distribution: temurin`, `java-version: '21'` e `cache: maven` (chave derivada dos `pom.xml`; guarda o repositório local do Maven). **Conferir** no README do `setup-java` que o cache é só de `~/.m2/repository`: a distribuição do wrapper (`~/.m2/wrapper`) fica fora, então todo executor novo baixa e valida o checksum (evidência do R005-09 CA-02 no CI).
- **Docker no `ubuntu-latest`:** o executor hospedado já tem Docker Engine em execução; o Testcontainers o usa direto, sem serviço extra nem `services:` no job. **Risco (conferir na primeira execução):** se a versão do Docker Engine do executor exigir uma versão mínima de API acima da suportada pelo Testcontainers da BOM do Boot 3.5.16, os `*IT` falham ao conectar. Mitigação só com aprovação do usuário (não há troca de versão prevista).
- **Imagem:** `docker build` a partir do `Dockerfile` do repositório, só depois do `verify` verde (passo sem `if`, então é pulado em falha). Sem `docker login`, sem `docker push`, sem registro (R005-02 CA-02).
- **Relatórios também em falha:** o upload tem `if: always()`. Quando a falha é de teste unitário, o build para no Surefire antes do `jacoco:report` da fase `verify`; por isso o passo `if: failure()` gera o relatório com os dados já gravados. Em falha de compilação não há dados de cobertura: o JaCoCo pula o relatório e o upload só avisa (`if-no-files-found: warn`). Esse caso é registrado como limite natural, não como falha do R005-03 CA-03.
- **Permissões mínimas e segredos:** `permissions: contents: read` no nível do workflow; nenhuma referência a `secrets.*` (o `checkout` usa o `GITHUB_TOKEN` padrão). Nenhuma variável `env:`: os testes já geram ou definem no próprio código os valores fictícios (chave RSA de teste, senha do ADMIN de teste, banco do Testcontainers). **Conferir** antes do primeiro push que `.\mvnw.cmd verify` passa num terminal sem `DB_*`, `APP_SECURITY_*` e `APP_EMPLOYEE_*` definidas (se dependesse de variável local, o CI quebraria).
- **`concurrency`:** cancela a execução anterior da mesma referência quando chega um push novo (`github.ref` é a branch no `push` e a referência do pull request no `pull_request`, então as duas não se cancelam entre si); evita fila de execuções obsoletas.
- **`./mvnw` executável:** o `.gitattributes` já força LF em `/mvnw`, mas o modo no índice é `100644` (confirmado pelo orquestrador). Corrigir com `git update-index --chmod=+x mvnw` no mesmo commit do workflow (sem `chmod` no workflow); evidência: `git ls-files -s mvnw` com `100755`.
- **Pull requests de fork** (relevante só quando o repositório for público): o GitHub executa o `pull_request` de fork com `GITHUB_TOKEN` somente leitura e sem segredos; como o workflow não usa segredos nem permissão de escrita, não há exposição adicional.
- **Repositório privado até a entrega:** as execuções consomem a cota de minutos do GitHub Actions da conta (conferir a cota do plano). Tornar o repositório público é ação separada, fora desta spec, com aprovação própria.
- `timeout-minutes: 30`: limite de segurança contra execução presa (os `*IT` locais levam poucos minutos).

### Repositório remoto (pré-requisito do primeiro push)
Hoje não há remoto (`git remote -v` vazio). Antes do primeiro envio, o orquestrador, **com aprovação do usuário** (prompt mestre, 1.1, item 6), cria o repositório `paulo-ricardo-ffg/user-api` no GitHub, **privado até a entrega**, vazio (sem README, `.gitignore` nem licença gerados pelo GitHub, para não criar histórico divergente), e configura o `origin` (`git remote add origin <URL do repositório>`). A forma de criar (`gh repo create`, se o `gh` estiver instalado e autenticado, ou pela interface web pelo próprio usuário) é escolhida na hora; instalar ou autenticar o `gh` também exige aprovação. Tornar o repositório público (D14) fica para a publicação final, com aprovação própria.

### Fluxo da branch `ci-test` (Dúvidas 3 e 4)
O workflow roda em qualquer push e em pull request para a `main`; a `ci-test` é o **meio de testar o CI antes de levar algo à `main`** (observação do usuário na Dúvida 3). Ela é só de testes: recebe cópias de commits já verificados localmente na branch de trabalho, nada volta dela para a branch de trabalho nem para a `main`, e ela nunca é mesclada na `main`.

1. **Pré-condição de cada envio:** `origin` configurado (seção anterior), commit aprovado na branch de trabalho, `.\mvnw.cmd verify` local verde nesse commit e o workflow presente nele (o GitHub usa o arquivo do workflow do próprio commit enviado).
2. **Envio (orquestrador, sempre com aprovação do usuário para cada push):** sem trocar a branch do diretório de trabalho (outro agente pode estar editando `src/`):
   ```powershell
   git push origin <branch-de-trabalho>:refs/heads/ci-test
   ```
   Na primeira vez cria a `ci-test` no remoto; nas seguintes é avanço rápido (fast-forward). **Nunca** `--force`.
3. **Conferência:** abrir a execução na aba Actions (ou `gh run list --branch ci-test`/`gh run view`, se o `gh` estiver disponível; senão pelo navegador), registrar na `verification.md` o link da execução, o resultado de cada passo, a contagem de testes dos relatórios baixados (Surefire e Failsafe iguais ao `verify` local do mesmo commit, R005-01 CA-03), a mensagem de cache restaurado (segunda execução sem mudança no `pom.xml`, R005-03 CA-02) e a busca por segredos no log (R005-03 CA-04).
4. **Demonstração de falha (R005-01 CA-04), por último:** com o diretório de trabalho limpo, criar a branch local `ci-test` a partir de `origin/ci-test`, fazer um commit que quebra uma asserção de um teste unitário simples (mensagem deixando claro "falha proposital, não mesclar"), enviar, conferir a execução vermelha, `git revert --no-edit HEAD`, enviar e conferir a execução verde. Cada commit e cada push com aprovação. A árvore do commit de reversão é idêntica à do último commit da branch de trabalho, então a última execução verde vale para ele.
5. **Se for preciso enviar de novo depois da demonstração** (o avanço rápido deixa de ser possível): na branch local `ci-test`, `git merge --no-ff <branch-de-trabalho>` e `git push origin ci-test` (com aprovação). Nunca `--force`, nunca rebase da `ci-test`.
6. **Proibido:** mesclar `ci-test` em qualquer branch, abrir pull request a partir dela, apagá-la sem aprovação (apagar branch remota é ação destrutiva; a recomendação é mantê-la, porque o histórico de execuções fica associado a ela).
7. **Pull request para a `main` (R005-01 CA-02):** é aberto a partir da **branch de trabalho** (nunca da `ci-test`), quando a fase for levada à `main`. Exige o push da branch de trabalho e a abertura do pull request, cada um com aprovação do usuário. A evidência é a execução do evento `pull_request` com o resultado visível no próprio pull request. Mesclar o pull request é outra ação, com aprovação própria (fim de fase).

### O que o README diz (R005-10)
Seção "Integração contínua" (nova) com, em essência:
- O workflow `.github/workflows/ci.yml` roda em todo push, em qualquer branch, e em todo pull request para a `main` (aberto, atualizado ou reaberto).
- Antes de levar mudanças à `main`, o CI é testado na branch `ci-test`, que serve só para isso: recebe cópias de commits já verificados (`git push origin <branch>:refs/heads/ci-test`) e nunca é mesclada na `main`.
- O que o pipeline verifica: compilação, testes unitários, ArchUnit, `*IT` com PostgreSQL real via Testcontainers, metas do JaCoCo e build da imagem Docker (sem publicação).
- Artefato `relatorios` em cada execução (também em falha): Surefire, Failsafe e JaCoCo.
- Onde ver: aba Actions do repositório e a seção de verificações de cada pull request.
- Sem segredos: o workflow não usa `secrets`; os testes usam só dados fictícios gerados no próprio código.

Seção "Testes e cobertura" (atualizar): metas (90% de linhas agregadas em `domain` e em `application`, 80% no total) quebram o `verify`; a cobertura soma unitários e `*IT`; relatórios em `target/site/jacoco` (completo), `target/site/jacoco-domain` e `target/site/jacoco-application`; nenhuma classe é excluída; o agente do Mockito é configurado explicitamente.

Seção "Limitações conhecidas" (R005-10 CA-02): remover as linhas resolvidas (sem CI e sem meta; 406/415 em inglês; chave JSON duplicada; checksum do wrapper; e a do `%00`, se não se aplicar) e manter ou acrescentar:
- Sem CD: nenhuma implantação nem publicação de imagem.
- Actions fixadas por tag maior, não por SHA.
- Limite de tamanho do corpo da requisição: só os padrões do servidor embutido (Dúvida 9 = B).
- Usuário do banco no Compose é o superusuário da imagem do PostgreSQL (Dúvida 10 = B).
- Caracteres de formatação invisíveis (`\p{Cf}`, U+2028/U+2029) aceitos no `name` e sem `CHECK` no banco (Dúvida 8 = B).
- Sem verificação automática de vulnerabilidades em dependências; sem limite de taxa no login (já registrada).
- 406 sem corpo, se a Dúvida 11 cair na alternativa B; chave JSON duplicada, se a Dúvida 5 cair na alternativa B.

## Segurança
- **Workflow:** permissão mínima `contents: read`; sem segredos, sem `env` sensível, sem login em registro. Gatilhos `push` e `pull_request` (nunca `pull_request_target`): pull request de fork, se houver depois da publicação, roda com token somente leitura e sem segredos.
- **Log do CI (R005-03 CA-04):** após cada execução, baixar o log e procurar padrões de JWT (`eyJ`), hash BCrypt (`$2a$`, `$2b$`, `$2y$`), chave privada (`PRIVATE KEY`, blocos base64 longos iniciados por `MII`) e as senhas fictícias dos testes; resultado esperado: nenhuma ocorrência. As regras de log existentes (nunca registrar senha, token ou hash) continuam valendo.
- **415/406:** textos fixos, sem ecoar `Content-Type`/`Accept` do cliente (fecha o achado "security-reviewer 2" da `001/verification.md`).
- **Chave duplicada:** elimina a ambiguidade sobre qual valor vale (ex.: dois `password` no login) e rejeita antes do caso de uso, sem contar tentativa.
- **`%00`:** garante por teste que o servidor não revela versão nem stack trace.
- **Wrapper:** o checksum impede usar uma distribuição do Maven adulterada no clone limpo, no `docker build` e no CI.
- **Ameaças aceitas (README):** actions sem fixação por SHA; ausência de verificação de vulnerabilidades em dependências; itens das Dúvidas 8 a 10.

## Dependências novas
Nenhuma biblioteca nova. Plugins e actions:

| Dependência | Justificativa (uma linha) |
|---|---|
| `maven-dependency-plugin` (goal `properties`, versão gerenciada pelo parent do Boot — conferir) | Expõe o caminho do jar do `mockito-core` para o `-javaagent`, caminho documentado pelo Mockito para Java 21+. |
| `actions/checkout` (versão a conferir) | Obtém o código do commit enviado (push) ou do pull request. |
| `actions/setup-java` (versão a conferir) | Instala o Temurin 21 e faz o cache do repositório do Maven. |
| `actions/upload-artifact` (versão a conferir) | Publica os relatórios de teste e cobertura como artefatos da execução. |

## Estratégia de testes
| Tipo | O que cobre | Ferramenta |
|---|---|---|
| Web (MockMvc, cadeia de segurança real) | 415 com `text/plain` e sem `Content-Type` em `POST /employees` e `POST /auth/login`; 406 com `Accept: application/xml`; corpo sem o tipo enviado e sem stack trace (R005-06) | `ContentNegotiationWebTest` (novo, em `adapter.in.web`, com o suporte já existente `WebTestSupport`/`WebSecurityTestConfiguration`) |
| Web (MockMvc) | Chave duplicada em `POST /employees`, `PATCH /employees/{id}` e `POST /auth/login` → 400 Problem Details; porta de entrada nunca chamada (`verifyNoInteractions`); senha não aparece na resposta nem no log capturado (R005-07) | `DuplicateJsonKeyWebTest` (novo), com `OutputCaptureExtension` |
| Ponta a ponta (servidor real, PostgreSQL via Testcontainers) | 415 e chave duplicada de ponta a ponta com a configuração real do `application.yaml`; nenhum funcionário criado; `%00` sem versão do servidor nem stack trace (R005-06, R005-07, R005-08) | `UserApiApplicationIT` (métodos novos) |
| Build | Metas do JaCoCo, agente do Mockito, ordem `*IT` → `check` (R005-04, R005-05) | `.\mvnw.cmd verify` + inspeção da saída e dos relatórios |
| Build (demonstração, sem commit) | Meta elevada temporariamente → build falha com a mensagem da regra (R005-04 CA-02); checksum errado → wrapper falha (R005-09 CA-03) | Execução local registrada na `verification.md` |
| CI | Execuções de push na `ci-test` (verde, cache restaurado, artefatos, imagem, log sem segredos, falha proposital) e de `pull_request` para a `main` com resultado no pull request (R005-01 a R005-03) | GitHub Actions |

## Itens a conferir antes do uso
| Item | Onde conferir |
|---|---|
| Fallback do `ProblemDetail` para `application/problem+json` com `Accept` incompatível | Código/Javadoc do Spring Framework 6.2 e teste `ContentNegotiationWebTest` |
| `spring.jackson.parser.strict-duplicate-detection` | Documentação do Spring Boot 3.5 e Javadoc de `JsonParser.Feature` (Jackson 2.x da BOM) |
| Mensagem do Jackson sem trecho do corpo | Javadoc de `StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION` |
| Registro do `ErrorReportValve` (só se necessário) | Documentação do Spring Boot 3.5 (customização do Tomcat) e Javadoc do Tomcat 10.1 |
| `includes`, `rules`, `outputDirectory`, `argLine` vazio | Site do JaCoCo 0.8.16 (`check-mojo`, `report-mojo`, `prepare-agent-mojo`) |
| `-javaagent:${org.mockito:mockito-core:jar}` + `dependency:properties` | Javadoc do Mockito 5 e site do `maven-dependency-plugin` |
| `distributionSha256Sum` no `only-script` (`mvnw` e `mvnw.cmd`) e `MAVEN_USER_HOME` | Documentação do Maven Wrapper 3.3.4 |
| Valor do SHA-256 de `apache-maven-3.10.2-bin.zip` | Checksum oficial publicado pela Apache/Maven Central |
| Versões estáveis vigentes de `checkout`, `setup-java`, `upload-artifact` | Páginas de releases das actions no GitHub |
| Cache do `setup-java` (escopo `~/.m2/repository`) | README do `actions/setup-java` |

## Riscos
| Risco | Mitigação |
|---|---|
| Alguma camada abaixo de 90% depois da spec 003 | Medir na T03; escrever testes úteis; nunca baixar a meta; levar ao usuário se o prazo apertar. |
| Primeira execução do CI falhar por diferença de ambiente (Docker do executor, variável local, permissão do `mvnw`) | Envio antecipado para a `ci-test` (Dúvida 4 = A) logo após o lote 1; itens "conferir" do workflow checados antes; `mvnw` com `100755` no índice. |
| Sem remoto configurado hoje | Tarefa própria (T07), com aprovação, antes do primeiro push; repositório privado até a entrega. |
| Concorrência com a implementação da spec 003 (mesmo `ApiExceptionHandler`, `ApiExceptionHandlerTest`, `UserApiApplicationIT`; `verify` simultâneos disputam o `target/`) | Lote 2 desta spec só depois do lote 3 da 003 (rota `PATCH` pronta); `verify` sempre um de cada vez. |
| Tempo de CI (download de dependências e imagem Docker sem cache de camadas) | Aceito; `timeout-minutes: 30`. |

## Decisões internas
- Um único `jacoco.exec` para unitários e `*IT` (sem `merge`): a configuração atual já acumula as duas execuções; menos configuração.
- Relatórios por camada (`jacoco-domain`, `jacoco-application`) para que os números das metas agregadas apareçam num HTML (R005-04 CA-04), sem excluir nada do relatório completo.
- Passo `jacoco:report` com `if: failure()` no workflow para que o relatório de cobertura exista no artefato também quando um teste falha.
- Envio para a `ci-test` por `git push origin <branch>:refs/heads/ci-test`, sem trocar a branch do diretório de trabalho; demonstração de falha por último, com commit de reversão (sem `--force`).
- Textos dos 415/406 genéricos (sem citar `application/json` no 415), porque o `PATCH` pode aceitar outro tipo de conteúdo.
- Nomes de classes de teste novas: `ContentNegotiationWebTest` e `DuplicateJsonKeyWebTest` (o `java-developer`/`test-engineer` pode reaproveitar classes existentes se ficar mais simples, registrando na `verification.md`).

## Dúvidas (para o orquestrador levar ao usuário quando indicado)
| # | Dúvida | Opções | Recomendação |
|---|---|---|---|
| D1 | A demonstração de falha (R005-01 CA-04) custa 2 commits e 2 pushes na `ci-test`, cada um com aprovação, e duas execuções do CI. | A) Fazer, como descrito no fluxo (passo 4). B) Dispensar e registrar o CA-04 como não demonstrado. | **A**: o critério está aprovado e é a prova de que o pipeline barra regressões; fica para o fim, quando não há mais envios. |
| D2 | Ordem em relação à spec 003, que está sendo implementada agora. | A) Lote 1 (só `pom.xml`, wrapper e workflow, fora de `src/`) em paralelo com a 003, `verify` serializados; primeiro push da `ci-test` só com a 003 commitada até onde estiver verde; lote 2 depois do lote 3 da 003. B) Tudo depois da spec 003 concluída. | **A**: ganha tempo sem tocar nos arquivos da 003 (decisão interna do orquestrador; não exige o usuário). |
| D3 | Quando abrir o pull request para a `main` que comprova o R005-01 CA-02. | A) Ao fim da Fase 4 (ou da Fase 3, se for antes), a partir da branch de trabalho, como forma de levar a fase à `main`. B) Pull request de teste aberto e fechado sem merge. | **A**: o pull request serve à entrega e à evidência ao mesmo tempo; B gasta aprovações sem ganho. |
| D4 | Fixar as actions por SHA do commit em vez da tag maior. | A) Tag maior (`@vN`) e limitação no README. B) SHA fixo com comentário da versão. | **A**: simplicidade e prazo; o workflow não tem segredos nem permissão de escrita, o que reduz o impacto. |
