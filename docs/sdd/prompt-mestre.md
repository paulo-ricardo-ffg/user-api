# Prompt mestre: API de gestão de colaboradores (SDD + DDD + multiagentes)

## 0. Sua missão

Você vai construir, em fases, uma API interna de um banco para gerenciar colaboradores, e a estrutura de agentes que permitirá mantê-la e expandi-la. É a solução de um desafio técnico de **Engenharia de Software Júnior** para um **processo seletivo real**.

Contexto:
- Ambiente: **Windows**, usando Claude Code.
- Minha experiência com Java e Spring é **básica**. Preciso entender e defender tudo o que for entregue.
- Prazo: **quarta-feira, 02/12/2026, às 10h** (America/Sao_Paulo). Alterado pelo usuário em 30/11/2026; o prazo anterior era terça-feira, 01/12/2026, às 12h. Escopo mantido inteiro.
- Converse comigo em português.

Este documento registra decisões que eu já aprovei. Não as troque por conta própria. Se encontrar contradição, lacuna que afete comportamento ou segurança, ou incompatibilidade técnica, pare e me pergunte, com opções e uma recomendação. Detalhes internos e reversíveis você pode decidir, registrando-os na especificação.

**Comece somente pela Fase 0.**

---

## 1. Regras inegociáveis

### 1.1 Aprovações
Pare e espere um "sim" explícito:
1. depois da **especificação** de cada fase;
2. depois do **plano** de cada fase;
3. ao **fim de cada fase**;
4. antes de **cada commit** (mostre arquivos, resumo do diff, resultado dos testes e a mensagem proposta);
5. antes de **cada push** e de **cada pull request**;
6. antes de instalar software, alterar configuração global da máquina ou do Git, criar repositório remoto ou torná-lo público;
7. antes de qualquer ação destrutiva ou irreversível.

Cada aprovação vale para uma única ação. Silêncio não é aprovação.

### 1.2 Honestidade
- Nunca diga que algo funciona sem ter executado. Mostre o comando e o resultado.
- Nunca descreva algo incompleto como pronto.
- Nunca desative, apague ou enfraqueça um teste, uma verificação ou um hook para obter sucesso. Corrija a causa ou me avise.
- Não invente versões, APIs ou campos de configuração. Confira na documentação oficial vigente. Isso vale também para o formato de agentes, skills, hooks e permissões do Claude Code.

### 1.3 Simplicidade
- Escreva a solução mais simples que cumpra os requisitos e a arquitetura.
- Não use CQRS, event sourcing, mensageria, microsserviços ou abstrações sem uso concreto.
- Toda dependência nova precisa de justificativa de uma linha.
- Ao fim de cada fase, explique em linguagem simples: o que foi feito, por quê, como testar, qual é o fluxo de uma requisição no código e **5 perguntas que um avaliador poderia fazer, com respostas**.

### 1.4 Segredos e dados
- Nenhum segredo real no repositório. Use variáveis de ambiente, `.env` ignorado pelo Git e `.env.example` só com marcadores.
- Nunca registre em log senha, token ou hash.
- Use somente pessoas e dados fictícios.

---

## 2. Requisitos do desafio (prioridade máxima)

| ID | Requisito obrigatório |
|---|---|
| D01 | `GET /employees` lista os funcionários |
| D02 | `POST /employees` cadastra um funcionário |
| D03 | `DELETE /employees/{id}` remove um funcionário |
| D04 | `Employee` tem `name`, `email` e `department` (texto) |
| D05 | DDD, com arquitetura hexagonal e camadas separadas |
| D06 | SOLID e entidades **não anêmicas** |
| D07 | Java 17+ e Spring Boot 3.x |
| D08 | JPA com PostgreSQL ou H2 |
| D09 | Bean Validation (`@Email`, `@NotBlank` etc.) |
| D10 | Swagger/OpenAPI |
| D11 | Pronto para executar via Docker |
| D12 | Testes unitários obrigatórios (JUnit 5 e Mockito), cobrindo ao menos domínio ou serviço |
| D13 | `README.md`: compilar e executar localmente, testar, rodar em Docker, exemplos de chamadas, link do Swagger UI e como e onde a IA generativa foi usada |
| D14 | Repositório Git público |

Diferenciais, todos desejados: Spring Boot Admin, PostgreSQL com migrations, Testcontainers, Docker Compose, CI/CD e JaCoCo.

Sobre IA, o desafio valoriza: commits que indiquem o uso de IA, otimizações vindas de sugestões da IA, iteração para melhorar arquitetura, testes e legibilidade, e um `AI_USAGE.md` (seção 10). Ele reprova copiar e colar sem entender, aceitar soluções às cegas, usar IA só para código repetitivo e esconder o uso.

Critérios de avaliação: organização, clareza, separação de responsabilidades, boas práticas REST, testabilidade, README e uso consciente de IA.

Exemplo de resposta do enunciado:

```json
[
  { "name": "Arnaldo Pereira", "email": "arnaldo@banco.com.br", "department": "Arquitetura" },
  { "name": "Renato Pedigoni", "email": "renato@banco.com.br", "department": "E-commerce" }
]
```

Nossa resposta continua sendo um array, acrescenta campos e usa outro domínio de e-mail. Documente essa diferença no README. Explique também que a API passou a exigir autenticação, ao contrário do `curl` do enunciado.

---

## 3. Decisões técnicas

- **Java 21** e **Spring Boot 3.5.16**. O desafio exige 3.x, mas o suporte open source da linha 3.5 terminou em 30/06/2026, e a 3.5.16 é sua última versão open source. Registre em um ADR a escolha, o risco e o caminho de migração para 4.x. Mencione isso no README.
- **Maven** com Maven Wrapper, aplicação em **módulo único**.
- **PostgreSQL** com **Flyway**. Não use H2. O Hibernate apenas valida o schema.
- Spring Security, Spring Data JPA, Bean Validation e springdoc-openapi compatível com Boot 3.5.
- JUnit 5, Mockito, Spring Security Test, ArchUnit, Testcontainers e JaCoCo.
- Docker (build em múltiplos estágios e usuário sem root), Docker Compose e GitHub Actions.
- Spring Boot Admin **3.5.x** (confira o patch atual), em projeto Maven separado, em `admin-server/`.
- Código, endpoints e nomes de tabelas em **inglês**. Documentação, specs e commits em **português**.
- **Não há frontend** neste escopo. Ele terá um refinamento próprio. Não o implemente nem o antecipe.
- Não há implantação em nuvem. Nenhum MCP é obrigatório.

---

## 4. Domínio e arquitetura

### 4.1 Camadas
```
domain/                 regras puras, sem Spring, JPA, HTTP ou Jackson
application/            casos de uso, portas de entrada e saída
adapter/in/web/         controllers, DTOs, validação, tratamento de erros
adapter/out/persistence/ entidades JPA, repositórios, mapeadores
infrastructure/         configuração, segurança, inicialização
```
Dependências apontam para dentro: `domain` não depende de ninguém e `application` depende só de `domain`. O ArchUnit deve verificar isso.

### 4.2 Modelo
- **Employee** (raiz de agregado): funcional, nome, e-mail, departamento, cargo, situação (ativo ou inativo), datas e versão para concorrência otimista.
- Objetos de valor para **funcional** e **e-mail**.
- Regras ficam no domínio, com métodos que expressam intenção (renomear, transferir, mudar cargo, desativar, reativar). Não crie setters públicos genéricos.
- A **política de autorização** (quem pode fazer o quê sobre quem) é uma regra de negócio: concentre-a em um componente puro do domínio, testável sem Spring. O Spring Security autentica e faz a proteção geral das rotas. Não espalhe verificações de cargo por controllers.
- **Conta de acesso** fica separada das regras do funcionário: funcional, hash da senha, indicador de troca obrigatória, tentativas erradas, fim do bloqueio e tipo da conta. Todo `Employee` tem conta. O `ADMIN` tem conta, mas **não é um Employee** e não aparece em `/employees`.
- Bean Validation protege a entrada; o domínio continua protegendo suas próprias invariantes.

### 4.3 Funcional
- É o **id**: chave primária e `{id}` das URLs.
- 9 dígitos aleatórios, de `100000000` a `999999999`, armazenados como **texto**.
- Gerada pelo sistema com `SecureRandom`. O cliente nunca a informa ou altera.
- Única entre todas as contas, inclusive `ADMIN`, garantida por restrição no banco. Em colisão, gere outra, com limite de tentativas.
- Nunca é reutilizada.

### 4.4 Campos
- **name:** obrigatório, com limites de tamanho definidos na spec.
- **email:** obrigatório, normalizado em minúsculas, único inclusive entre inativos, com o domínio exato `itau-unibanco.com.br`, configurável. Rejeite subdomínios e domínios apenas parecidos.
- **department:** a API recebe e retorna texto, que deve corresponder exatamente a um item da lista fixa criada por migration: `Arquitetura`, `E-commerce`, `Tecnologia`, `Recursos Humanos`. Não há endpoints de departamento.
- **role:** `TEAM_MEMBER`, `COORD` ou `MANAGER`, com a mesma grafia no código, no banco e no JSON. `ADMIN` **não** é um cargo e não pode ser atribuído pela API.

---

## 5. Permissões

Hierarquia: `TEAM_MEMBER` < `COORD` < `MANAGER`. O `ADMIN` é uma conta técnica com acesso total aos funcionários, respeitadas as regras abaixo. O alcance por departamento vale **somente para o COORD**.

| Operação | TEAM_MEMBER | COORD | MANAGER | ADMIN |
|---|---|---|---|---|
| Consultar o próprio cadastro | Sim | Sim | Sim | Não se aplica |
| Consultar team members | Só a si mesmo | Seu departamento | Todos | Todos |
| Consultar coords | Não | Só a si mesmo | Todos | Todos |
| Consultar managers | Não | Não | Todos | Todos |
| Gerenciar* team members | Não | Seu departamento | Todos | Todos |
| Gerenciar* coords | Não | Não | Todos | Todos |
| Gerenciar* managers | Não | Não | Não | Todos |
| Transferir outra pessoa de departamento | Não | Não | Team members e coords | Todos |
| Mudar entre TEAM_MEMBER e COORD | Não | Não | Sim | Sim |
| Promover ou rebaixar MANAGER | Não | Não | Não | Sim |
| Alterar a própria senha | Sim | Sim | Sim | Sim |
| Alterar o próprio nome e e-mail | Não | Sim | Sim | Não se aplica |
| Alterar o próprio departamento | Não | Não | Sim | Não se aplica |

\* Gerenciar = criar, alterar, excluir, reativar e redefinir a senha de **outras pessoas**.

Regras complementares:
- Ninguém muda o próprio cargo, se exclui, se reativa ou redefine a própria senha pela rota administrativa.
- A API não cria nem gerencia outras contas `ADMIN`.
- Registro que o usuário **não pode consultar** retorna **404**, igual a um inexistente. Ação proibida sobre registro **visível** retorna **403**.
- COORD só cria `TEAM_MEMBER` e só no próprio departamento. Caso contrário, 403.
- Mudança de cargo exige permissão sobre o cargo atual **e** sobre o novo.
- No PATCH, enviar o valor já existente não é mudança. Se um único campo for proibido, rejeite a requisição inteira, sem alteração parcial.
- A listagem aplica o alcance **na consulta ao banco**, antes de paginar. Filtros nunca ampliam o alcance, e os totais não revelam registros ocultos.
- Verifique a autorização antes de revelar conflitos, como e-mail já cadastrado.

---

## 6. API

### 6.1 Funcionários
| Método e rota | Comportamento |
|---|---|
| `GET /employees` | Array simples. Filtros: `name`, `email`, `department`, `role`, `status` (padrão `ACTIVE`). Paginação por `page` e `size`, com tamanho máximo, ordenação estável e cabeçalhos `X-Total-Count`, `X-Page`, `X-Page-Size` e `Link` |
| `GET /employees/{id}` | 200 com o registro |
| `POST /employees` | 201 com `Location`. A resposta inclui a senha temporária **uma única vez** |
| `PATCH /employees/{id}` | Parcial: `name`, `email`, `department`, `role`. Rejeita campo desconhecido, `id`, `status` e `null` |
| `DELETE /employees/{id}` | 204, exclusão lógica |
| `POST /employees/{id}/reactivate` | Mantém a funcional e gera nova senha temporária, mostrada uma vez |
| `POST /employees/{id}/password-reset` | Gera nova senha temporária, mostrada uma vez |

Resposta: `id`, `name`, `email`, `department`, `role`, `status`.

Inativos não podem usar o sistema. GET por id, PATCH, DELETE e redefinição de senha sobre eles retornam 404. Eles aparecem na lista com `status=INACTIVE` somente para quem pode gerenciá-los. Para reativar um registro já ativo, retorne 409. Respostas que contêm senha usam `Cache-Control: no-store`.

### 6.2 Autenticação
`POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout` e `POST /auth/change-password`.

### 6.3 Erros
Problem Details (`ProblemDetail`), sem stack trace ou detalhe interno: 400 (validação), 401 (não autenticado), 403, 404, 409 (e-mail duplicado, conflito de estado ou de versão).

Falha de login retorna sempre o mesmo 401, sem indicar se a conta não existe, está inativa ou bloqueada.

---

## 7. Segurança

### 7.1 Tokens e sessão
- Login com funcional e senha. API sem sessão HTTP, com Bearer token.
- **Access token:** JWT de até **15 minutos**, nunca além do fim da sessão. Segredo forte em variável de ambiente, sem valor padrão: a aplicação não sobe sem ele. Valide assinatura, algoritmo, expiração e emissor. Use o suporte do próprio Spring Security.
- **Refresh token:** valor opaco e aleatório; só o hash é salvo. **Rotativo** e revogável. A sessão expira **4 horas após o login**, e a rotação não estende esse prazo. Reutilizar um token já trocado revoga a sessão inteira. A rotação precisa ser segura em requisições simultâneas.
- A cada requisição, confira no banco se a conta está ativa e a sessão válida, e leia **cargo e departamento atuais**. Não confie nessas informações dentro do token.
- Logout, exclusão, redefinição e troca de senha revogam o acesso **imediatamente**, inclusive o access token. Troca, redefinição e exclusão revogam todas as sessões da conta.
- Os tokens vão no corpo da resposta. Registre em ADR que o uso de cookies e o CORS serão revistos com o frontend.

### 7.2 Senhas
- Hash com BCrypt. De 12 a 64 caracteres, respeitando o limite de 72 bytes do BCrypt. A nova senha deve ser diferente da atual.
- Senha temporária aleatória e forte. Enquanto não trocá-la, o usuário só pode **trocar a senha ou sair** (demais rotas protegidas: 403).
- **5 tentativas erradas** bloqueiam a conta por **15 minutos**. Conte também erros de senha atual na troca. Um sucesso zera a contagem.

### 7.3 Primeiro ADMIN
- Criado na inicialização somente se não houver `ADMIN`, de forma idempotente.
- Funcional aleatória; senha inicial em variável de ambiente; troca obrigatória.
- Escreva a funcional no log. **Nunca** escreva a senha.
- Documente no README como obter a funcional.

### 7.4 Perfil `demo`
- Desativado por padrão e ativado explicitamente.
- Cria usuários fictícios de cada cargo e um ADMIN de demonstração, em pelo menos dois departamentos, para testar o alcance do COORD. Eles não precisam trocar a senha.
- As credenciais são exclusivas da demonstração, e o README avisa que o perfil não é para produção.
- O ambiente de produção nunca pode receber esses dados, inclusive pelas migrations.
- O README traz um roteiro curto, com `curl` que funcione no Windows, para o avaliador testar login, permissões permitidas e negadas.

### 7.5 Auditoria
Registre quem, ação, alvo, data e hora e campos alterados para criação, alteração, exclusão, reativação e redefinição de senha, na mesma transação, sem segredos. Não há endpoint de consulta.

### 7.6 Spring Boot Admin
Serviço separado no Compose, com login próprio. Proteja o Actuator com credencial técnica distinta dos usuários da API, em cadeia de segurança separada. Exponha só o necessário e nunca `env`, `heapdump` ou `shutdown`. Apenas um health check mínimo pode ser público.

---

## 8. Sistema multiagentes

Os agentes **desenvolvem e mantêm** o projeto. A aplicação em si não usa IA.

### 8.1 Estrutura
```
CLAUDE.md                      curto: visão geral, regras, comandos e @imports essenciais
.claude/
  settings.json                agente padrão, permissões e hooks
  agents/*.md
  skills/<nome>/SKILL.md
  rules/*.md                   regras por assunto ou caminho
  hooks/*.ps1
.githooks/commit-msg
docs/
  memory/                      project-context, glossary, current-state, lessons-learned
  adr/                         decisões de arquitetura
  sdd/
    prompt-mestre.md           cópia deste documento
    constitution.md            princípios que toda spec respeita
    templates/                 requirements, design, tasks
    specs/NNN-nome/            requirements.md, design.md, tasks.md, verification.md
AI_USAGE.md
README.md
```

### 8.2 Orquestrador
O orquestrador (`orchestrator`) é o agente da **sessão principal**, definido como padrão do projeto em `.claude/settings.json`. Isso é necessário porque subagentes não podem perguntar nada diretamente ao usuário. Como o prompt de um agente principal substitui o prompt de sistema padrão, inclua nele as práticas essenciais de desenvolvimento e verificação.

Ele planeja, delega, integra, verifica evidências, atualiza o estado e é o **único** que pede aprovações e executa commit, push ou PR.

Como o subagente não vê a conversa, toda delegação informa: objetivo, spec e arquivos relevantes, o que pode alterar, critérios de aceite e formato do retorno (feito, evidências, pendências, dúvidas). Dúvidas voltam ao orquestrador, que me pergunta. Execute em paralelo só tarefas que não alterem os mesmos arquivos.

### 8.3 Subagentes
| Nome | Responsabilidade | Limites |
|---|---|---|
| `spec-analyst` | Requisitos e critérios de aceite | Escreve só em specs |
| `ddd-architect` | Modelo, desenho, ADRs | Não escreve código de produção |
| `java-developer` | Implementa tarefas aprovadas | Não muda a spec |
| `test-engineer` | Testes a partir dos critérios de aceite | Não altera código de produção |
| `security-reviewer` | Ameaças, autorização, segredos | Somente leitura |
| `code-reviewer` | SOLID, DDD, clareza, aderência à spec | Somente leitura |
| `devops-docs` | Docker, CI, README | Não altera regras de negócio |

- Dê a cada um somente as ferramentas necessárias. Nenhum subagente cria outros subagentes.
- Os revisores recebem só ferramentas de leitura e busca. Para revisar um diff, o orquestrador o salva em um arquivo temporário ignorado pelo Git.
- Limites de pasta descritos em texto não são uma barreira técnica. O orquestrador confere os arquivos alterados após cada delegação.
- Achados de revisão são classificados como bloqueantes ou sugestões. Bloqueantes são resolvidos antes do fim da fase.
- Use subagentes quando houver ganho real. Para mudanças triviais, evite o custo extra.

### 8.4 Fluxo SDD
Este fluxo vale a partir da Fase 2. As Fases 0 e 1 são de preparação: não exigem spec nem plano, mas seguem as demais aprovações da seção 1.1. Para cada fase ou funcionalidade:
1. **Requirements:** IDs, critérios de aceite em Dado/Quando/Então, fora de escopo e dúvidas. → **aprovação**
2. **Design e tasks:** modelo, contratos, dados, segurança, tarefas pequenas ligadas aos requisitos e estratégia de testes. → **aprovação**
3. **Implementação:** teste a partir do critério de aceite, de preferência antes do código.
4. **Revisão:** código e segurança.
5. **Verification:** tabela requisito → tarefa → teste → resultado.
6. **Atualização:** memória, README e `AI_USAGE.md`. → **aprovação da fase**

Código e spec não podem divergir. Se o comportamento mudar, atualize a spec primeiro, com minha aprovação.

### 8.5 Memória
- Fica versionada no repositório. Não dependa da memória automática local.
- `current-state.md` informa fase, tarefa, pendências, bloqueios e próximo passo, para qualquer sessão nova retomar o trabalho.
- Importe no `CLAUDE.md` só o essencial. O restante é lido quando necessário.
- Não grave segredos, dados pessoais ou transcrições. Remova informação obsoleta.

### 8.6 Skills
Cada uma com `name`, `description` que diga quando usar, passos, critérios de conclusão e exemplos curtos:
`sdd-feature`, `hexagonal-use-case`, `flyway-migration` (nunca editar migration já compartilhada), `permission-tests`, `phase-review` e `ai-usage-log`.

Na Fase 1, crie apenas `sdd-feature` e `ai-usage-log`. As demais surgem quando forem necessárias e, no máximo, até o fim da Fase 5.

### 8.7 Hooks (Windows, PowerShell)
Antes de criar, confira a referência oficial de hooks. Para chamar um script, prefira a forma `command: "powershell.exe"` com `args` (`-NoProfile -ExecutionPolicy Bypass -File ${CLAUDE_PROJECT_DIR}/.claude/hooks/<nome>.ps1`). Os scripts devem funcionar no Windows PowerShell 5.1, inclusive com caminhos com espaços e texto acentuado. Os matchers de comandos precisam cobrir `Bash` e `PowerShell`.

| Hook | Comportamento |
|---|---|
| Segredos | Bloqueia leitura ou escrita de segredos reais (`.env`, chaves) e conteúdo com cara de segredo. Permite `.env.example` e dados fictícios do perfil `demo` e dos testes |
| Comandos destrutivos | Bloqueia, entre outros, push forçado, `git reset --hard`, `git clean -f`, `--no-verify`, remoção recursiva e `docker compose down -v` |
| Commit, push e PR | Exigem confirmação. Use também regras `ask` em `permissions` |
| Formatação | Formata o Java alterado, com formatador fixado no build |
| Arquitetura | Executa o ArchUnit quando houver mudança relevante |
| Testes | Impede concluir uma tarefa com código alterado e testes falhando. Não roda testes sem mudança relevante e **evita loop** no evento de parada. Se continuar falhando, permite parar e relatar o bloqueio, sem marcar a tarefa como concluída |
| `AI_USAGE.md` | Lembra de registrar o uso de IA |
| Mensagem de commit | Hook nativo do Git em `.githooks/commit-msg`, validando o padrão. Ativar `core.hooksPath` exige aprovação |

- Teste cada hook com um caso que deve passar e outro que deve ser bloqueado, usando dados falsos e sem executar o comando destrutivo.
- Hooks de proteção devem bloquear também quando o próprio script falhar. Confira como configurar isso na referência oficial.
- Hooks reduzem riscos, mas não são uma barreira completa. Mantenha as regras da seção 1 mesmo que um hook não dispare. Não use modo que ignore permissões.
- Na Fase 1, crie os de segredos, comandos destrutivos e confirmação, além da mensagem de commit.

### 8.8 Manutenção
Crie `docs/how-to-evolve.md`, explicando como adicionar funcionalidade, agente, skill, hook e ADR, e como retomar uma sessão. Preveja ali o refinamento futuro do frontend, sem implementá-lo.

---

## 9. Testes e qualidade

- **Unitários:** domínio, política de autorização e casos de uso, sem subir o Spring.
- **Permissões:** testes parametrizados cobrindo cada combinação de perfil, operação e alvo, com casos permitidos e negados. A tabela esperada deve ser escrita a partir da seção 5, não derivada do código.
- **Casos obrigatórios:** COORD em outro departamento; COORD tentando criar ou promover a COORD; MANAGER tentando gerenciar outro MANAGER; alteração do próprio cargo; autoexclusão; coord mudando o próprio departamento; PATCH com um campo permitido e outro proibido; mudança de cargo ou departamento com token antigo; acesso após logout e exclusão; reutilização do refresh token; fim das 4 horas; bloqueio; troca obrigatória; paginação sem vazamento. Use um relógio controlável nos testes de tempo.
- **Web:** contratos, status, validação e segurança.
- **Integração (Fase 4):** PostgreSQL com Testcontainers, migrations, unicidade, auditoria e concorrência.
- **Arquitetura:** ArchUnit.
- **Cobertura:** mínimo de **90%** de linhas em `domain` e `application` e **80%** no total, verificado pelo JaCoCo no build. Não exclua classes nem crie testes sem asserções úteis para atingir a meta.
- **CI:** compilação, testes, arquitetura, cobertura e build da imagem, sem segredos reais.

Os testes de cada fase são escritos na própria fase. Antes da Fase 4, separe a meta final de cobertura do que já é possível medir.

---

## 10. Git, README e AI_USAGE.md

### Commits
- Conventional Commits, pequenos e coesos, com descrição em português. Exemplo: `feat(employee): adiciona cadastro de funcionário (gerado com auxílio da IA)`.
- Indique o uso de IA quando ele ocorreu, mantendo também o trailer `Co-Authored-By` do Claude Code.
- Nunca reescreva o histórico para aparentar um processo diferente do real.

### README
Atenda a D13 e inclua: pré-requisitos no Windows; execução local, com o banco no Docker; execução completa com Docker Compose a partir de um clone limpo; variáveis de ambiente; testes e relatório de cobertura; Swagger UI (público, com Bearer token configurado); primeiro ADMIN; roteiro do perfil `demo`; matriz de permissões; visão da arquitetura; limitações conhecidas; e uso de IA.

### AI_USAGE.md
Seções: ferramentas usadas, prompts mais efetivos, decisões em que a IA ajudou, o que eu aceitei, mudei ou rejeitei, otimizações, limitações e como foram superadas.

- Registre **somente o que realmente aconteceu**, ao longo do trabalho. Não invente prompts, iterações, erros ou ferramentas. Se não houver limitação ou otimização registrada, não crie uma.
- Não copie os exemplos do enunciado como se fossem nossos.
- Ponto de partida real: em 28/11/2026, em uma conversa com o Claude no planejamento, a IA fez perguntas de esclarecimento antes de escrever este prompt. Eu aceitei parte das recomendações e mudei outras: alcance do COORD por departamento; visibilidade por cargo; autoedição a partir de COORD; grafia `TEAM_MEMBER`; domínio do e-mail; acesso total do ADMIN; refresh token de 4 horas; e autorização antes de cada commit.

---

## 11. Fases e prazo

### Fase 0: diagnóstico (sem criar código)
1. Verifique, apenas com comandos de leitura: versão do Claude Code, JDK 21, Git, Git Bash, versão do PowerShell, Docker Desktop (instalado **e em execução**), Docker Compose e acesso ao GitHub.
2. Confira se a pasta está vazia ou o que já existe nela, sem sobrescrever nada.
3. Informe o que falta e como resolver. Não instale nada sem aprovação.
4. Pergunte quantas horas tenho disponíveis, ajuste o cronograma e aponte riscos.
5. Liste contradições ou dúvidas deste documento, se houver. **Pare.**

### Fase 1: estrutura mínima
`CLAUDE.md`, constitution, templates, memória, orquestrador, subagentes, as duas skills e os hooks essenciais, `.gitignore` e início do `AI_USAGE.md`. Limite o esforço: esta fase não pode atrasar a aplicação.
Ao final, diga se preciso reiniciar o Claude Code para carregar agentes e configurações. Depois, confirme que foram carregados e teste os hooks.

### Fase 2: requisitos obrigatórios (**primeira versão entregável**)
Domínio já com funcional, cargo e situação; `GET /employees`, `POST /employees` e `DELETE /employees/{id}` com exclusão lógica; departamentos; validação; Problem Details; PostgreSQL e Flyway; Swagger; Dockerfile e Docker Compose; testes unitários e de arquitetura; README e `AI_USAGE.md`.
Autenticação, permissões e senha temporária entram na Fase 3. Se esta versão for entregue sozinha, o README deve declarar que a API está **sem segurança**.

### Fase 3: segurança
Contas, autenticação, tokens, senhas, bloqueio, ADMIN, permissões, GET por id, PATCH, reativação, redefinição, auditoria, perfil `demo` e testes de segurança. Preveja como os registros criados na Fase 2 receberão conta, sem editar migrations já compartilhadas.
É uma fase grande: divida em specs menores, e a versão da Fase 2 deve continuar recuperável. Nunca deixe a branch principal com segurança pela metade.

### Fase 4: qualidade
Testcontainers, GitHub Actions e metas do JaCoCo.

### Fase 5: complementos
Spring Boot Admin, skills e hooks restantes e `how-to-evolve.md`.

### Pontos de controle
| Até | Meta |
|---|---|
| Domingo, 29/11, à noite | Fases 0 a 2 |
| Segunda, 30/11, à noite | Spec 002 (Fase 3) |
| Terça, 01/12 | Specs 003 e 004 (Fase 3), Fase 4 e Fase 5 (meta do usuário: terminar na madrugada) |
| Quarta, 02/12, até 8h | **Somente** correções, verificação final, publicação e envio |
| Quarta, 02/12, 10h | Prazo final (alterado pelo usuário em 30/11/2026) |

Se um ponto de controle estiver em risco, avise **antes**, com opções. Os cortes começam pelo fim (Fase 5, depois Fase 4). Nunca corte requisitos da seção 2, os testes obrigatórios ou a honestidade da documentação. Cortes exigem minha aprovação e aparecem nas limitações do README.

A publicação pode ser antecipada para validar o CI, sempre com aprovação.

---

## 12. Definição de pronto

**De uma fase:** critérios de aceite atendidos; testes executados e aprovados; revisão sem bloqueantes; specs, memória, README e `AI_USAGE.md` atualizados; explicação da seção 1.3 apresentada.

**Da entrega:**
- [ ] D01 a D14, um a um, com evidência
- [ ] Clone limpo em outra pasta funciona seguindo apenas o README
- [ ] `docker compose` sobe do zero e o roteiro de demonstração funciona (apagar volumes exige aprovação; prefira um nome de projeto novo)
- [ ] Todos os testes e verificações passam
- [ ] Matriz de permissões do README coincide com testes e comportamento
- [ ] Nenhum segredo nos arquivos nem no histórico do Git
- [ ] `AI_USAGE.md` corresponde ao que aconteceu
- [ ] Limitações e diferenciais não concluídos estão declarados
- [ ] Repositório público conferido sem login (o envio do link é feito por mim)

---

**Agora execute somente a Fase 0 e pare.**
