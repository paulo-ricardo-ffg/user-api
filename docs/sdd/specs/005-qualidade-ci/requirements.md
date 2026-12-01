# 005 — Qualidade e integração contínua (Fase 4): requisitos

- **Status:** Aprovado pelo usuário em 01/12/2026 (recomendação em todas as dúvidas; o CI é testado antes na branch `ci-test`, só de testes e nunca mesclada na `main`)
- **Fase:** 4 — qualidade (Testcontainers, GitHub Actions e metas do JaCoCo)
- **Requisitos do desafio atendidos:** reforça D11, D12 e D13; atende aos diferenciais CI/CD e JaCoCo (seção 2) e às seções 3, 9 e 11 (Fase 4) do prompt mestre e à seção 5 da constituição.

## Contexto
Até a spec 003, o build local (`.\mvnw.cmd verify`) compila, roda os testes unitários, o ArchUnit e os `*IT` com PostgreSQL real via Testcontainers, e o JaCoCo só gera relatório, sem meta. Falta o que a Fase 4 pede: um pipeline no GitHub Actions que repita essa verificação a cada mudança e construa a imagem, e as metas de cobertura da constituição quebrando o build. Esta spec também decide o destino das pendências acumuladas para a Fase 4 (`docs/memory/current-state.md`, Pendências; `001/verification.md`, destino das sugestões): as essenciais entram aqui, as demais viram limitações documentadas no README. Sobre o prazo (02/12/2026, 10h), a recomendação é tratar só o essencial.

## Requisitos

| ID | Descrição | Origem (prompt mestre) |
|---|---|---|
| R005-01 | Workflow do GitHub Actions executado em push e pull request, em Linux, com Java 21, que roda `./mvnw -B verify` (compilação, testes unitários, ArchUnit, `*IT` com Testcontainers e cobertura) e falha se o `verify` falhar | 3, 9 (CI), 11 (Fase 4) |
| R005-02 | O mesmo pipeline constrói a imagem Docker da aplicação a partir do `Dockerfile` do repositório, sem publicá-la | 9 (CI), D11 |
| R005-03 | Pipeline sem segredos reais, com cache do repositório local do Maven e com os relatórios de teste (Surefire e Failsafe) e de cobertura (JaCoCo) publicados como artefatos, inclusive quando o build falha | 1.4, 9 (CI) |
| R005-04 | Metas do JaCoCo verificadas no `verify` e que quebram o build: no mínimo 90% de linhas em `domain` e em `application` e 80% de linhas no total, sem exclusão de classes | 9 (Cobertura), constitution 5 |
| R005-05 | Agente do Mockito configurado explicitamente na execução dos testes, sem o aviso de carregamento dinâmico de agente da JVM | 3 (Mockito), 9; pendência da Fase 4 |
| R005-06 | Respostas 406 e 415 padronizadas em Problem Details, em português, sem ecoar o tipo de mídia enviado pelo cliente e sem detalhe interno | 6.3; `001/verification.md` (security-reviewer 2) |
| R005-07 | Corpo JSON com chave duplicada é rejeitado com 400 em Problem Details, sem alteração de estado (depende da Dúvida 5) | 6.1, 6.3; pendência da Fase 4 |
| R005-08 | Requisição recusada pelo servidor antes do Spring (ex.: `%00` codificado no caminho) não revela versão do servidor nem stack trace (depende da Dúvida 6) | 6.3; `001/verification.md` (security-reviewer, dúvida 2) |
| R005-09 | Maven Wrapper valida o SHA-256 da distribuição do Maven baixada (`distributionSha256Sum`) (depende da Dúvida 7) | 3 (Maven Wrapper), 9 (CI); pendência da Fase 4 |
| R005-10 | Documentação: README com o pipeline, como rodar e onde ver o relatório de cobertura, as metas e as limitações das pendências não tratadas; `AI_USAGE.md` atualizado só com o que aconteceu | 10, 12, D13 |

## Critérios de aceite

### R005-01
- **CA-01:** Dado o workflow em `.github/workflows/`, quando um push é enviado a uma branch do repositório remoto (conforme a Dúvida 3), então uma execução do workflow é iniciada e roda `./mvnw -B verify` em executor Linux com Java 21.
- **CA-02:** Dado um pull request aberto para a `main`, quando ele é criado ou atualizado, então o workflow é executado e seu resultado aparece no pull request.
- **CA-03:** Dado o código atual da branch com o `verify` local verde, quando o workflow executa, então o passo do `verify` termina com sucesso e os `*IT` rodam contra PostgreSQL via Testcontainers (relatório do Failsafe com a mesma contagem de testes do `verify` local, 0 falhas, 0 ignorados).
- **CA-04:** Dado um commit em que um teste falha (demonstração em branch descartável, sem merge), quando o workflow executa, então a execução termina com falha.

### R005-02
- **CA-01:** Dado o `verify` concluído com sucesso no workflow, quando o passo de imagem executa, então `docker build` com o `Dockerfile` do repositório termina com sucesso.
- **CA-02:** Dado o workflow, quando ele executa, então nenhuma imagem é enviada a registro (não há passo de `docker push` nem login em registro).

### R005-03
- **CA-01:** Dado o arquivo do workflow, quando ele é inspecionado, então não referencia `secrets.*` além do `GITHUB_TOKEN` padrão, e todo valor sensível usado nos testes é fictício e gerado ou definido no próprio código de teste.
- **CA-02:** Dado duas execuções seguidas sem mudança no `pom.xml`, quando a segunda executa, então o log mostra o cache do Maven restaurado.
- **CA-03:** Dado uma execução concluída (com sucesso ou falha no `verify`), quando se abre a página da execução, então estão disponíveis como artefatos os relatórios `target/surefire-reports`, `target/failsafe-reports` e `target/site/jacoco`.
- **CA-04:** Dado os logs da execução, quando são inspecionados, então não contêm senha, token, hash nem chave privada.

### R005-04
- **CA-01:** Dado o código atual, quando `.\mvnw.cmd verify` executa, então a verificação do JaCoCo roda na fase `verify`, após os `*IT`, e o build termina com sucesso, com cobertura de linhas ≥ 90% em `domain`, ≥ 90% em `application` e ≥ 80% no total (forma de medir conforme as Dúvidas 1 e 2).
- **CA-02:** Dado uma execução em que a cobertura medida fica abaixo de uma das metas (demonstração com a meta elevada temporariamente, sem commit), quando o `verify` executa, então o build falha com mensagem do JaCoCo indicando a regra violada.
- **CA-03:** Dado a configuração do JaCoCo no `pom.xml`, quando inspecionada, então não há exclusão de classes ou pacotes da medição nem do relatório.
- **CA-04:** Dado o relatório HTML em `target/site/jacoco/index.html`, quando aberto após o `verify`, então mostra os números usados pela verificação.

### R005-05
- **CA-01:** Dado o `verify`, quando os testes que usam Mockito executam, então a saída não contém o aviso da JVM sobre carregamento dinâmico de agente atribuído ao Mockito, e todos os testes continuam passando.
- **CA-02:** Dado a configuração do agente, quando o `verify` executa, então o agente do JaCoCo continua ativo (relatório de cobertura gerado com os mesmos testes).

### R005-06
- **CA-01:** Dado um ADMIN autenticado, quando envia `POST /employees` com `Content-Type: text/plain`, então a resposta é 415 com `Content-Type: application/problem+json`, `title` e `detail` em português, e o corpo não contém o valor `text/plain` enviado nem stack trace.
- **CA-02:** Dado nenhum token, quando o cliente envia `POST /auth/login` sem `Content-Type`, então a resposta é 415 em Problem Details nas mesmas condições do CA-01.
- **CA-03:** Dado um ADMIN autenticado, quando envia `GET /employees` com `Accept: application/xml`, então a resposta é 406, sem stack trace e sem ecoar o tipo pedido; o formato do corpo segue a Dúvida 11.

### R005-07
- **CA-01:** Dado um ADMIN autenticado, quando envia `POST /employees` com um JSON em que `email` aparece duas vezes, então a resposta é 400 em Problem Details e nenhum funcionário é criado.
- **CA-02:** Dado um ator com permissão sobre o alvo, quando envia `PATCH /employees/{id}` com `name` duplicado no JSON, então a resposta é 400 em Problem Details e o registro não muda.
- **CA-03:** Dado `POST /auth/login` com `password` duplicado no JSON, quando processado, então a resposta é 400 em Problem Details, sem contar tentativa de login e sem ecoar a senha.

### R005-08
- **CA-01:** Dado a aplicação rodando em servidor real (teste com porta aleatória ou fumaça no Compose), quando o cliente envia `GET /employees/%00`, então a resposta tem status 4xx e o corpo não contém a versão do servidor (ex.: "Apache Tomcat/") nem stack trace.

### R005-09
- **CA-01:** Dado `.mvn/wrapper/maven-wrapper.properties`, quando inspecionado, então contém `distributionSha256Sum` com o SHA-256 da distribuição indicada em `distributionUrl`, conferido na fonte oficial do Maven.
- **CA-02:** Dado o repositório local do wrapper sem a distribuição (pasta nova ou executor de CI), quando `./mvnw -v` executa, então o download é validado e o comando termina com sucesso.
- **CA-03:** Dado um valor de checksum incorreto (demonstração local, sem commit), quando o wrapper baixa a distribuição, então a execução falha com erro de validação do SHA-256.

### R005-10
- **CA-01:** Dado o README, quando lido, então descreve o pipeline (gatilhos, o que verifica, artefatos), como gerar e onde abrir o relatório de cobertura e as metas da constituição.
- **CA-02:** Dado o README, quando lido, então a seção de limitações lista cada pendência da Fase 4 que não entrou nesta spec (conforme as Dúvidas 5 a 10) e declara que não há CD (implantação ou publicação de imagem).
- **CA-03:** Dado o `AI_USAGE.md`, quando lido, então registra apenas o uso de IA que de fato ocorreu nesta spec.

## Fora de escopo
- Implantação (CD), publicação de imagem em registro e implantação em nuvem (seção 3: não há implantação em nuvem).
- Novos testes de integração além dos critérios desta spec: os `*IT` com Testcontainers já existem desde as specs 001 a 003 e passam a rodar no CI.
- Proteção de branch e regras do repositório no GitHub (configuração do remoto, que exige aprovação própria).
- Verificação de vulnerabilidades em dependências (ADR 0001, "se houver tempo") e limite de taxa no login (`002/design.md`): ficam como limitações do README.
- Itens que a Dúvida correspondente decidir não tratar (recomendação: `\p{Cf}` e `CHECK` no nome, limite de corpo, usuário do banco sem superusuário), que vão para as limitações (R005-10 CA-02).
- Spring Boot Admin, skills, hooks e `how-to-evolve.md` (Fase 5).

## Dúvidas
| # | Dúvida | Opções | Recomendação | Resposta |
|---|---|---|---|---|
| 1 | Como medir os 90% em `domain` e `application`? | A) Cada pacote Java dentro dessas camadas com ≥ 90% (regra por pacote). B) Agregado de cada camada ≥ 90% (uma regra para `domain/**` e outra para `application/**`), mais o total ≥ 80%. | **B.** É a leitura literal da constituição e da seção 9, e evita pressão por testes sem valor em pacotes pequenos (ex.: só exceções). | B (usuário, 01/12/2026) |
| 2 | Quais execuções contam na cobertura? | A) Unitários + `*IT` juntos (dados do Surefire e do Failsafe). B) Só unitários. | **A.** Os `*IT` são testes reais dos adaptadores; a meta de 90% em `domain`/`application` continua sustentada pelos unitários. Registrar no README. | A (usuário, 01/12/2026) |
| 3 | Gatilhos do workflow. | A) Push em qualquer branch e pull request para a `main`. B) Push só na `main` e pull request para a `main`. | **A.** O trabalho acontece em branches de fase; o CI precisa validar antes do merge. | **A (usuário, 01/12/2026).** Observação do usuário: antes de ir para a `main`, o CI é testado numa branch própria, `ci-test`, que serve só para testes e **nunca é mesclada na `main`**. Isso não muda nenhum requisito. |
| 4 | Como validar o R005-01 a R005-03 antes da entrega, se o CI só roda no remoto? | A) Antecipar o push da branch para validar o CI (seção 11 permite, com aprovação de cada push). B) Validar só na publicação final de 02/12/2026. | **A.** Deixar a primeira execução do CI para a manhã do prazo é arriscado; o push continua exigindo aprovação. | A, pela branch de testes do CI da Dúvida 3 (usuário, 01/12/2026); cada push com aprovação. |
| 5 | Chave JSON duplicada (R005-07). | A) Tratar nesta spec (configuração do parser JSON; o nome exato da propriedade/recurso deve ser conferido na documentação oficial do Spring Boot/Jackson). B) Limitação no README. | **A**, se a configuração confirmada for de uma linha; senão **B**. Evita ambiguidade sobre qual valor vale, inclusive na senha do login. | Recomendação (usuário, 01/12/2026) |
| 6 | `%00` no caminho (R005-08). | A) Um teste em servidor real; corrigir só se revelar versão ou stack trace. B) Conferir manualmente na fumaça e registrar. C) Limitação no README. | **A.** Custo de um teste; a correção só é feita se o teste mostrar o problema. | Recomendação (usuário, 01/12/2026) |
| 7 | Checksum do Maven Wrapper (R005-09). | A) Tratar nesta spec. B) Limitação no README. | **A.** Uma linha no `maven-wrapper.properties`, protege o CI e o clone limpo; o valor deve ser conferido na fonte oficial do Maven. | Recomendação (usuário, 01/12/2026) |
| 8 | `\p{Cf}` (caracteres invisíveis, U+2028/2029) no `name` e `CHECK` no banco. | A) Tratar: nova validação no domínio e migration com `CHECK`. B) Limitação no README. | **B.** Muda regra de domínio e exige migration nova, com risco para dados já gravados nos volumes locais (recriar volume é ação destrutiva). Fora do essencial para o prazo. | Recomendação (usuário, 01/12/2026) |
| 9 | Limite de tamanho do corpo da requisição. | A) Tratar: limite explícito e 413 em Problem Details. B) Limitação no README. | **B.** API interna, dados fictícios; exige conferir limites do Tomcat e do Spring na documentação e testes próprios. | Recomendação (usuário, 01/12/2026) |
| 10 | Usuário do banco sem superusuário (Compose). | A) Tratar: usuário dedicado para a aplicação/Flyway com privilégios mínimos. B) Limitação no README. | **B.** Muda a inicialização do banco e as credenciais do Compose; sobre volumes existentes exigiria recriá-los (ação destrutiva). | Recomendação (usuário, 01/12/2026) |
| 11 | Corpo do 406 (R005-06 CA-03) quando o cliente não aceita JSON. | A) Problem Details em `application/problem+json` mesmo com `Accept` incompatível. B) 406 sem corpo. | **A**, se o design confirmar que é viável sem contornos; senão **B**, registrado no README. Mantém a seção 6.3 (erros em Problem Details). | Recomendação (usuário, 01/12/2026) |
