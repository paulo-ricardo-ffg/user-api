# 004 — Auditoria e perfil `demo` (Fase 3): requisitos

- **Status:** Aprovado pelo usuário em 01/12/2026 (recomendação nas 11 dúvidas; R004-09 ajustado pela Dúvida 1 do design)
- **Fase:** 3 — segurança (spec 3 de 3: `002` contas e autenticação; `003` autorização e operações; `004` auditoria e perfil `demo`)
- **Requisitos do desafio atendidos:** mantém D01 a D03 e D05 a D12; reforça D13 (roteiro com exemplos de chamadas no README). Atende às seções 7.4, 7.5, 9 (integração: auditoria) e 10 (README: roteiro do perfil `demo`) do prompt mestre.

## Contexto
Com as specs 002 e 003, a API autentica e aplica a política de autorização, mas não deixa rastro de quem alterou o quê. Esta spec fecha a Fase 3 com a auditoria das operações de gestão de funcionários (seção 7.5) e com o perfil `demo` (seção 7.4), que cria pessoas fictícias de cada cargo para o avaliador testar login e permissões seguindo um roteiro curto no README.

## Convenções usadas nos critérios
- "Operação auditável" = criação (`POST /employees`), alteração (`PATCH /employees/{id}`), exclusão (`DELETE /employees/{id}`), reativação (`POST /employees/{id}/reactivate`) e redefinição de senha (`POST /employees/{id}/password-reset`), conforme a seção 7.5.
- "Ator" = conta autenticada que fez a requisição (funcionário ou `ADMIN`). "Alvo" = funcionário sobre o qual a operação age.
- Atores dos critérios como na spec 003 (`TM-T`, `COORD-T`, `MGR-T`, `MGR-A`, `ADMIN` etc.), já com a senha trocada.
- Relógio controlável nos testes, como nas specs 002 e 003.

## Requisitos

| ID | Descrição | Origem (prompt mestre) |
|---|---|---|
| R004-01 | Toda operação auditável concluída com sucesso grava exatamente um registro de auditoria | 7.5 |
| R004-02 | O registro contém: quem (funcional e tipo da conta do ator), ação, alvo (funcional), data e hora e campos alterados (Dúvida 3) | 7.5 |
| R004-03 | O registro é gravado na mesma transação da operação: ou ambos são gravados, ou nenhum | 7.5 |
| R004-04 | A auditoria não contém segredos: senha (temporária, atual ou nova), hash de senha, access token, refresh token nem hash de token | 7.5, 1.4, constitution 6 |
| R004-05 | A auditoria fica em tabela própria, criada por migration nova; a aplicação só insere registros (sem alteração nem exclusão) e não há endpoint de consulta | 7.5, 3 (Flyway), skill `flyway-migration` |
| R004-06 | Requisições rejeitadas (400, 401, 403, 404, 409) e `PATCH` sem mudança efetiva não geram registro (Dúvidas 4 e 5) | 7.5, 5 |
| R004-07 | Perfil `demo` desativado por padrão e ativado somente de forma explícita | 7.4 |
| R004-08 | Com o perfil `demo`, a aplicação cria pessoas fictícias de cada cargo, em pelo menos dois departamentos, e um `ADMIN` de demonstração, todos com senhas conhecidas da demonstração e sem troca obrigatória | 7.4 |
| R004-09 | A carga do `demo` é idempotente e só acontece em banco sem nenhuma conta; ela substitui a criação do primeiro `ADMIN` nesse caso (Dúvida 7) | 7.4, 7.3, R002-21 |
| R004-10 | Produção nunca recebe os dados do `demo`: eles não estão em migration, a configuração padrão (aplicação e Compose) não ativa o perfil, e a ativação gera aviso no log | 7.4 |
| R004-11 | As senhas da demonstração nunca aparecem em log; a funcional de cada pessoa criada aparece no log (Dúvida 6) | 7.4, 7.3, 1.4 |
| R004-12 | README traz o roteiro curto do perfil `demo`, com `curl` que funciona no Windows, cobrindo login, permissões permitidas e negadas, e avisa que o perfil não é para produção | 7.4, 10, D13 |
| R004-13 | README explica a auditoria (o que é registrado, onde fica, que não há endpoint de consulta) | 10, D13, 7.5 |
| R004-14 | Testes de integração com PostgreSQL real para a auditoria (inclusive a transação) e para a carga do perfil `demo` | 9, D12 |

## Critérios de aceite

### R004-01 — Um registro por operação auditável
- **CA-01:** Dado o `ADMIN` autenticado, quando executa com sucesso cada operação auditável (criação, alteração, exclusão, reativação e redefinição de senha), então, após cada uma, a tabela de auditoria tem exatamente um registro novo, com a ação correspondente.
- **CA-02:** Dado `COORD-T` criando um `TEAM_MEMBER` em `Tecnologia` (201), quando consulto a auditoria, então o registro tem ator `COORD-T` e alvo igual ao `id` devolvido na resposta.
- **CA-03:** Dado operações de autenticação (`/auth/login`, `/auth/refresh`, `/auth/logout`, `/auth/change-password`), bloqueio de conta e consultas (`GET /employees`, `GET /employees/{id}`), quando executadas, então não geram registro de auditoria (Dúvida 2).

### R004-02 — Conteúdo do registro
- **CA-01:** Dado uma operação auditável às 10:00:00 (relógio controlável), quando consulto o registro, então ele traz a funcional do ator, o tipo da conta do ator (`EMPLOYEE` ou `ADMIN`), a ação, a funcional do alvo e o instante 10:00:00 com fuso (UTC).
- **CA-02:** Dado `MGR-T` alterando `name` e `department` de `TM-T` num `PATCH` que também envia `role` igual ao atual, quando consulto o registro, então os campos alterados são exatamente `name` e `department`, com valor anterior e novo (Dúvida 3); `role` não aparece.
- **CA-03:** Dado uma criação, quando consulto o registro, então os campos registrados são os valores iniciais de `name`, `email`, `department`, `role` e `status`.
- **CA-04:** Dado uma exclusão ou reativação, quando consulto o registro, então o campo alterado é `status`, de `ACTIVE` para `INACTIVE` ou o contrário.
- **CA-05:** Dado uma redefinição de senha, quando consulto o registro, então ele indica que a senha foi redefinida, sem valor algum de senha ou hash.
- **CA-06:** Dado um registro feito pelo `ADMIN`, quando consultado, então o ator é a funcional do `ADMIN` com tipo `ADMIN` (o `ADMIN` não é `Employee`, e isso não impede a gravação).

### R004-03 — Mesma transação
- **CA-01:** Dado uma falha forçada na gravação da auditoria durante um `PATCH` (teste de integração), quando a requisição termina, então o funcionário continua com os valores anteriores, a resposta não é 2xx e não há registro de auditoria.
- **CA-02:** Dado uma falha forçada na gravação da auditoria durante a redefinição de senha, quando a requisição termina, então a senha anterior continua válida para login, as sessões do alvo continuam válidas e não há registro de auditoria.
- **CA-03:** Dado uma operação que falha depois de iniciada (por exemplo, colisão de e-mail na gravação → 409), quando a requisição termina, então não há registro de auditoria dela.

### R004-04 — Sem segredos
- **CA-01:** Dado a execução dos testes de criação, reativação e redefinição, quando procuro nas colunas da tabela de auditoria a senha temporária devolvida na resposta e o hash gravado na conta, então nenhum dos dois aparece.
- **CA-02:** Dado a execução dos testes desta spec, quando procuro na auditoria e no log senhas, tokens e hashes usados, então nenhum aparece.
- **CA-03:** Dado o tipo que representa um registro de auditoria, quando chamo `toString`, então não há campo de senha, token ou hash (o tipo não os possui).

### R004-05 — Armazenamento e ausência de consulta
- **CA-01:** Dado o código-fonte, quando inspeciono as migrations, então a tabela de auditoria é criada por migration nova (`V5` ou seguinte) e as migrations já compartilhadas não mudam (checksums do Flyway válidos).
- **CA-02:** Dado a porta de saída da auditoria, quando inspecionada, então ela só oferece gravação (nenhum método de alterar ou excluir).
- **CA-03:** Dado qualquer conta autenticada, inclusive o `ADMIN`, quando chamo uma rota de consulta de auditoria (por exemplo, `GET /audit`), então não existe rota: a resposta é a mesma de rota inexistente para usuário autenticado (404), e o OpenAPI não lista rota de auditoria.

### R004-06 — O que não é registrado
- **CA-01:** Dado `TM-T` tentando `DELETE` de `TM-A` (404), `COORD-T` tentando criar um `COORD` (403) e um `PATCH` com corpo inválido (400), quando consulto a auditoria, então não há registro dessas tentativas (Dúvida 4).
- **CA-02:** Dado a reativação de um registro já ativo (409), quando consulto a auditoria, então não há registro.
- **CA-03:** Dado um `PATCH` permitido em que todos os valores enviados são iguais aos atuais (200 sem mudança, R003-10 e Dúvida 4 da 003), quando consulto a auditoria, então não há registro (Dúvida 5).

### R004-07 — Ativação explícita
- **CA-01:** Dado a aplicação iniciada sem perfil ativo (configuração padrão), quando consulto o banco, então nenhuma pessoa ou conta de demonstração existe.
- **CA-02:** Dado `docker compose up` com os arquivos e o `.env.example` padrão, quando a aplicação sobe, então o perfil `demo` não está ativo.
- **CA-03:** Dado a ativação explícita do perfil `demo` (forma definida no design, Dúvida 8), quando a aplicação sobe em banco vazio, então os dados de demonstração são criados.

### R004-08 — Dados de demonstração
- **CA-01:** Dado a carga do `demo`, quando consulto `GET /employees` com o `ADMIN` de demonstração, então há ao menos um `TEAM_MEMBER`, um `COORD` e um `MANAGER`, distribuídos em pelo menos dois departamentos, de modo que exista um `COORD` com `TEAM_MEMBER` no próprio departamento e outro `TEAM_MEMBER` fora dele, e dois `MANAGER` (Dúvida 9).
- **CA-02:** Dado cada pessoa da demonstração e o `ADMIN` de demonstração, quando faz `POST /auth/login` com a funcional e a senha da demonstração, então recebe 200 e consegue chamar `GET /employees` sem 403 de troca obrigatória.
- **CA-03:** Dado a carga do `demo`, quando inspeciono os dados, então nomes são fictícios, e-mails usam o domínio configurado (`itau-unibanco.com.br`), funcionais seguem a seção 4.3 (geradas pelo sistema, Dúvida 6) e senhas estão gravadas só como hash BCrypt e cumprem o R002-18.
- **CA-04:** Dado a carga do `demo`, quando consulto a auditoria, então ela não tem registros da carga (ela não é operação da API; Dúvida 2).

### R004-09 — Idempotência e relação com o primeiro `ADMIN`
- **CA-01:** Dado um banco sem nenhuma conta e sem nenhum funcionário, quando a aplicação sobe com o perfil `demo`, então os dados de demonstração e o `ADMIN` de demonstração são criados e o primeiro `ADMIN` da seção 7.3 não é criado (já existe um `ADMIN`), mesmo sem `APP_SECURITY_ADMIN_INITIAL_PASSWORD`.
- **CA-02:** Dado a carga do CA-01, quando a aplicação reinicia com o perfil `demo`, então nada é duplicado nem alterado (mesmas funcionais, mesmo número de contas).
- **CA-03:** Dado um banco que já tem qualquer conta ou qualquer funcionário (por exemplo, o primeiro `ADMIN` criado sem o perfil, ou funcionários antigos sem conta), quando a aplicação sobe com o perfil `demo`, então nenhum dado de demonstração é criado e o log avisa, em nível WARN, que a carga foi ignorada porque o banco não está vazio (Dúvida 7).
- **CA-04:** Dado duas instâncias subindo ao mesmo tempo com o perfil `demo` no mesmo banco vazio, quando ambas terminam, então existe um único conjunto de dados de demonstração e um único `ADMIN`.

### R004-10 — Produção protegida
- **CA-01:** Dado as migrations do projeto, quando inspecionadas, então nenhuma insere pessoas, contas ou senhas de demonstração.
- **CA-02:** Dado a aplicação subindo com o perfil `demo`, quando leio o log, então há um aviso em nível WARN de que o perfil `demo` está ativo, usa credenciais públicas e não é para produção.
- **CA-03:** Dado a configuração padrão (`application.yaml`, `docker-compose.yml`, `.env.example`), quando inspecionada, então não há perfil `demo` ativo nem senha de demonstração.

### R004-11 — Logs da carga
- **CA-01:** Dado a carga do `demo`, quando leio o log, então aparecem a funcional, o cargo e o departamento de cada pessoa criada e a funcional do `ADMIN` de demonstração.
- **CA-02:** Dado a mesma carga, quando procuro no log as senhas da demonstração e seus hashes, então não aparecem em nenhum nível de log.

### R004-12 — Roteiro no README
- **CA-01:** Dado o README, quando lido, então há a seção do perfil `demo` com: aviso de que não é para produção, como ativá-lo a partir de um clone limpo (com nome de projeto do Compose próprio), as credenciais de demonstração e como obter as funcionais.
- **CA-02:** Dado o roteiro, quando executado no Windows PowerShell 5.1 com `curl.exe`, então cobre, com o status esperado escrito ao lado de cada comando: login (200); `COORD` listando (só o próprio departamento); `COORD` consultando `TEAM_MEMBER` de outro departamento (404); `COORD` tentando criar `COORD` (403); `MANAGER` tentando excluir outro `MANAGER` (403); uma operação permitida, como `MANAGER` alterando um `TEAM_MEMBER` (200).
- **CA-03:** Dado o roteiro executado do início ao fim num ambiente novo do Compose com o perfil `demo`, quando comparo os status obtidos com os escritos, então todos coincidem (evidência registrada na verification).

### R004-13 — README da auditoria
- **CA-01:** Dado o README, quando lido, então explica que operações são auditadas, quais dados o registro guarda (e que não guarda segredos), que fica em tabela do banco na mesma transação, e que não há endpoint de consulta (consulta direta no banco, só para quem administra o banco).

### R004-14 — Testes
- **CA-01:** Dado a suíte, quando executo `.\mvnw.cmd verify`, então há testes de integração com PostgreSQL (Testcontainers) que passam para: um registro por operação auditável (R004-01); conteúdo e campos alterados (R004-02); rollback conjunto (R004-03); ausência de registro em tentativas negadas (R004-06).
- **CA-02:** Dado a mesma suíte, então há testes que passam para: aplicação sem perfil não cria dados de demonstração; perfil `demo` em banco vazio cria os dados e permite login sem troca obrigatória; reinício sem duplicação; banco não vazio ignora a carga.
- **CA-03:** Dado a mesma suíte, então os testes de unidade e de arquitetura continuam passando (o domínio não depende de Spring, JPA, HTTP nem Jackson, inclusive o código novo de auditoria).

## Fora de escopo
- Endpoint ou tela de consulta da auditoria (seção 7.5: "Não há endpoint de consulta").
- Auditoria de login, refresh, logout, troca de senha, bloqueio, consultas e inicialização (primeiro `ADMIN` e carga do `demo`): a seção 7.5 lista só criação, alteração, exclusão, reativação e redefinição (Dúvida 2).
- Política de retenção, expurgo ou arquivamento da auditoria; imutabilidade garantida pelo banco (gatilhos, permissões do usuário do banco) (Dúvida 10).
- Envio da auditoria para log externo, SIEM ou mensageria (regra de simplicidade, seção 1.3).
- Criação, consulta ou gestão de contas `ADMIN` pela API (seção 5); o `ADMIN` de demonstração é criado só pela carga do perfil.
- Spring Boot Admin e Actuator (Fase 5); CI e metas do JaCoCo (Fase 4 / spec 005). Frontend.

## Decisões internas propostas (reversíveis)
- Ação gravada como texto em inglês: `EMPLOYEE_CREATED`, `EMPLOYEE_UPDATED`, `EMPLOYEE_DELETED`, `EMPLOYEE_REACTIVATED`, `EMPLOYEE_PASSWORD_RESET`.
- Instante gravado em UTC (`timestamptz`), vindo do mesmo `Clock` da aplicação.
- O alvo é guardado pela funcional, sem chave estrangeira obrigatória para funcionários, para não acoplar o registro ao ciclo de vida do alvo; o ator idem (o `ADMIN` não é `Employee`).

## Dúvidas
| # | Dúvida | Opções | Recomendação | Resposta |
|---|---|---|---|---|
| 1 | **Onde guardar a auditoria.** | A) Tabela no PostgreSQL, gravada pela mesma transação da operação. B) Log estruturado (arquivo ou saída padrão). C) Ambos. | **A.** A seção 7.5 exige "na mesma transação" e proíbe endpoint de consulta; só a tabela garante atomicidade. Log extra (C) duplica sem requisito. | Recomendação (usuário, 01/12/2026) |
| 2 | **Quais eventos entram.** | A) Só os cinco da seção 7.5 (criação, alteração, exclusão, reativação, redefinição). B) Também login, falhas de login, bloqueio, logout e troca de senha. | **A.** É o que a seção 7.5 pede; B amplia o escopo no fim do prazo e já existe log de bloqueio (spec 002). | Recomendação (usuário, 01/12/2026) |
| 3 | **"Campos alterados": nomes ou valores.** | A) Nome do campo + valor anterior e novo (para `name`, `email`, `department`, `role`, `status`); senha só como indicação de redefinição, sem valor. B) Só os nomes dos campos. | **A.** Permite reconstruir o que mudou, que é o propósito da auditoria; esses campos não são segredos e os dados são fictícios. B é mais enxuto se o usuário preferir não duplicar e-mail na auditoria. | Recomendação (usuário, 01/12/2026) |
| 4 | **Tentativas negadas (400/403/404/409) entram?** | A) Não; só operações concluídas. B) Sim, com resultado "negado". | **A.** A seção 7.5 fala de "campos alterados" de operações realizadas; registrar 404 exigiria gravar fora da transação de negócio (que não ocorre) e poderia registrar alvos que o ator nem pode ver. | Recomendação (usuário, 01/12/2026) |
| 5 | **`PATCH` sem mudança efetiva (200 sem alterar nada).** | A) Sem registro. B) Registro com lista de campos vazia. | **A.** Nada foi alterado; coerente com "valor igual não é mudança" (seção 5) e com a data/versão que não mudam (R003, Dúvida 4 da 003). | Recomendação (usuário, 01/12/2026) |
| 6 | **Funcionais das pessoas do `demo`.** O roteiro fica mais simples com funcionais fixas, mas a seção 4.3 diz que a funcional é gerada pelo sistema com `SecureRandom`. | A) Geradas pelo sistema, escritas no log na carga; o roteiro ensina a copiá-las do log (como o primeiro `ADMIN`, seção 7.3) e, opcionalmente, a listá-las com o `ADMIN` de demonstração. B) Funcionais fixas conhecidas, só no perfil `demo`. | **A.** Respeita a seção 4.3 sem exceção. B deixa o roteiro "copiar e colar", mas cria uma exceção à regra da funcional: só com decisão explícita do usuário. | Recomendação (usuário, 01/12/2026) |
| 7 | **`ADMIN` de demonstração versus primeiro `ADMIN` (pendência da spec 002).** | A) A carga roda antes da criação do primeiro `ADMIN` e só em banco sem nenhuma conta; o `ADMIN` de demonstração passa a ser o único `ADMIN` e a criação do primeiro `ADMIN` não ocorre. Em banco não vazio, a carga é ignorada com WARN. B) Criar o `ADMIN` de demonstração além do primeiro `ADMIN` (dois `ADMIN`). C) Em banco não vazio, falhar a inicialização. | **A.** Um único `ADMIN`, idempotência simples ("banco vazio") e nenhuma mistura de dados de demonstração com dados reais. C é mais rígido, mas impede reiniciar o ambiente de demonstração. | Recomendação (usuário, 01/12/2026) |
| 8 | **Como ativar o `demo` no Compose.** | A) Arquivo de sobreposição (`docker-compose.demo.yml`) que define o perfil, usado com `-f` e nome de projeto próprio. B) Variável `SPRING_PROFILES_ACTIVE=demo` no `.env`/linha de comando. | **A.** A ativação fica explícita no comando e não fica esquecida num `.env`; o Compose padrão continua sem `demo`. | Recomendação (usuário, 01/12/2026) |
| 9 | **Quantas pessoas no `demo`.** | A) Seis + `ADMIN`: `TEAM_MEMBER`, `COORD` e `MANAGER` em `Tecnologia` e em `Arquitetura` (mesmo conjunto das convenções da 003). B) Mínimo: um de cada cargo + um `TEAM_MEMBER` em outro departamento + um segundo `MANAGER`. | **A.** Cobre todos os casos do roteiro (alcance do COORD, MANAGER sobre MANAGER) e espelha os testes da 003. | Recomendação (usuário, 01/12/2026) |
| 10 | **Retenção e imutabilidade no banco.** | A) Sem expurgo; imutabilidade só pelo código (porta só de inserção); registrar como limitação no README. B) Gatilho no banco que impede `UPDATE`/`DELETE` na tabela de auditoria. | **A.** Mais simples e suficiente para o desafio; B pode entrar junto com a pendência da Fase 4 "usuário do banco sem superusuário". | Recomendação (usuário, 01/12/2026) |
| 11 | **Senhas da demonstração.** | A) Fixas, fictícias, no arquivo de configuração do perfil `demo` (`application-demo.yaml`) e no README. B) Em variáveis de ambiente, sem valor no repositório. | **A.** São credenciais públicas por definição (o avaliador precisa delas); ficam isoladas no perfil, nunca na configuração padrão (R004-10 CA-03), e o hook de segredos já permite dados fictícios do `demo` (seção 8.7). | Recomendação (usuário, 01/12/2026) |
