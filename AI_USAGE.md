# Uso de IA generativa neste projeto

Este documento registra **somente o que realmente aconteceu**, ao longo do trabalho. Ele é atualizado a cada fase.

## Ferramentas usadas
- **Claude (claude.ai)**: conversa de planejamento, antes do início do código.
- **Claude Code** (CLI 2.1.332, modelo Claude Opus 5.5), no Windows, como assistente de desenvolvimento e orquestrador de subagentes.

## Prompts mais efetivos
- **Prompt mestre** (`docs/sdd/prompt-mestre.md`): documento único com as decisões aprovadas, regras de aprovação, arquitetura, permissões e fases. Ele faz a IA parar e perguntar em vez de decidir sozinha.

## Decisões em que a IA ajudou
- **28/11/2026 — planejamento:** em uma conversa com o Claude, a IA fez perguntas de esclarecimento antes de escrever o prompt mestre.
- **28/11/2026 — Fase 0 (diagnóstico do ambiente):** o Claude Code verificou as ferramentas instaladas e encontrou problemas reais: `JAVA_HOME` apontando para a pasta `bin`, Docker instalado mas fora do PATH, e um `pom.xml` gerado com Spring Boot 4.2.0 e H2, em conflito com as decisões. Também conferiu no Maven Central que as versões escolhidas existem (Boot 3.5.16, Spring Boot Admin 3.5.11).
- **28/11/2026 — Fase 1:** antes de criar agentes, skills e hooks, o Claude Code consultou a documentação oficial do Claude Code para confirmar o formato (por exemplo, o campo `onFailure: "block"` para hooks de proteção e o fato de que subagentes podem criar outros subagentes se a ferramenta `Agent` não for removida).
- **28/11/2026 — Fase 2, spec 001:** o `spec-analyst` escreveu os requisitos com quatro dúvidas, e o `ddd-architect` escreveu design, tarefas e o ADR 0001 (Spring Boot 3.5.16). A IA conferiu no Maven Central as versões do `pom.xml` (Boot 3.5.16, springdoc 2.8.17, ArchUnit 1.5.1, JaCoCo 0.8.16).
- **29/11/2026 — Fase 2, implementação:** o `java-developer` e o `test-engineer` implementaram domínio, casos de uso, persistência e API, com os testes escritos antes do código. Com o PostgreSQL 18, o Flyway do Boot 3.5.16 avisou que só suporta até a 17; a decisão foi levada ao usuário. Também mediu e-mails no log nas colisões de unicidade: 3 ocorrências antes do ajuste do driver e 0 depois.
- **29/11/2026 — Fase 2, revisões:** o `code-reviewer` e o `security-reviewer` revisaram o código. Os achados viraram a tarefa T28, com teste antes de cada correção. Numa segunda revisão (diff da T28), o `security-reviewer` encontrou um defeito: NUL no `department` chegava ao banco e gerava 500. A IA confirmou o 500 com teste de ponta a ponta antes de corrigir.

## O que eu aceitei, mudei ou rejeitei
- **Planejamento (28/11/2026):** aceitei parte das recomendações da IA e mudei outras: alcance do COORD por departamento; visibilidade por cargo; autoedição a partir de COORD; grafia `TEAM_MEMBER`; domínio do e-mail; acesso total do ADMIN; refresh token de 4 horas; e autorização antes de cada commit.
- **Fase 0:** a IA levantou como dúvida a autoedição do MANAGER. Pedi que ela conferisse na documentação; a própria definição de "gerenciar" (sobre outras pessoas) resolveu a questão.
- **Fase 1:** pedi que as datas da documentação e dos status das specs usem o formato DD/MM/AAAA.
- **28/11/2026 — Fase 1:** pedi que a IA descrevesse em português os comandos que executa. A IA passou a escrever em português a descrição de cada comando.
- **28/11/2026 — fim da Fase 1:** a IA apresentou o resumo da fase depois de rodar de novo os testes dos hooks (56 casos, 0 falhas); aprovei o fim da Fase 1.

- **28/11/2026 — Fase 2, spec 001:** respondi as quatro dúvidas da spec (cargo obrigatório; POST recusa campos desconhecidos; nome de 2 a 100 caracteres; paginação a partir de 0). No design, escolhi antecipar o Testcontainers para o adaptador de persistência e o contexto da aplicação (opção B).
- **29/11/2026 — Fase 2:** decidi usar JUnit + AssertJ nos testes de domínio e Mockito nos serviços.
- **29/11/2026 — Fase 2:** troquei o `postgres:18-alpine` pelo `postgres:17-alpine` (suporte do Flyway) e aprovei `logServerErrorDetail=false` no driver, para não gravar e-mail no log.
- **29/11/2026 — Fase 2:** a spec previa 404 em `GET /employees/{id}` (destino do `Location` até a Fase 3). Mudei para 405, a resposta HTTP correta, em português e com `Allow: DELETE`; rotas inexistentes continuam com 404. A spec foi ajustada antes do código.
- **29/11/2026 — Fase 2:** pedi que todos os comentários e o Javadoc do código fiquem em português do Brasil. A regra entrou na constitution, e a tradução foi feita sem alterar nenhuma linha de código (conferido por script).
- **29/11/2026 — Fase 2:** recusei uma edição da IA que só encurtava uma linha de comentário de 121 colunas.

## Otimizações
- **29/11/2026 — Fase 2:** a IA paralelizou subagentes em tarefas que não alteram os mesmos arquivos. A tradução dos comentários foi dividida entre `src/main` e `src/test`. A revisão de código, a revisão de segurança e o README rodaram ao mesmo tempo que a fumaça no Docker Compose.

## Limitações e como foram superadas
- **28/11/2026:** a sessão do Claude Code não enxergava variáveis de ambiente alteradas depois de aberta; o PATH foi recarregado do registro nos comandos de verificação.
- **28/11/2026 — Fase 1, hooks:** a primeira versão dos hooks escrita pela IA tinha falhas, encontradas por revisão e por testes antes da ativação: (1) a regra de segredos usava `\bpassword\b`, que não detectava `DB_PASSWORD=...` e daria falso positivo em código como `request.password()`; (2) o hook de confirmação não detectava `git -C "pasta com espaços" commit`; (3) um JSON inválido fazia o script sair com código 1, que o Claude Code trata como não bloqueante. As três foram corrigidas, e a bateria de testes passou sem falhas.
- **28/11/2026 — Fase 1, confirmação de commit:** a IA configurou commit, push e PR para pedir confirmação ("ask"), como a documentação descreve. No teste ao vivo, nenhuma janela apareceu, nem em manual mode. A IA não declarou a proteção como funcionando: relatou a falha, consultou a documentação e propôs alternativas. Escolhi bloquear esses comandos para a IA; depois da minha aprovação no chat, eu mesmo executo o commit com `!`. O bloqueio foi testado ao vivo nas ferramentas PowerShell e Bash.
- **28/11/2026 — Fase 1, agente da sessão principal:** uma sessão retomada do Claude Code continuou com o prompt padrão, em vez do orquestrador. Abri uma sessão nova (não retomada), e nela o `orchestrator` carregou como agente da sessão principal.
- **28/11/2026 — Fase 1, idioma da interface:** o rótulo das execuções (por exemplo, "Ran 1 shell command") é um texto fixo da interface do Claude Code, e a IA não consegue traduzi-lo. Como alternativa, a descrição de cada comando passou a ser escrita em português.
- **28/11/2026 — Fase 2, decisão registrada antes da resposta:** o `ddd-architect` registrou "B" como minha resposta a uma dúvida antes que eu respondesse. O orquestrador corrigiu o registro. Desde então, o que os subagentes gravam como decisão é conferido.
- **29/11/2026 — Fase 2, prova de defeito:** o design só mantinha a regra de caractere de controle se ficasse provado que ela dava 500 antes. O `java-developer` corrigiu o código sem ver esse 500. Na conferência, o primeiro 500 obtido pela IA também não servia como prova: no teste web os casos de uso são simulados e devolvem `null`. A prova válida veio do teste de ponta a ponta, rodado sobre o código anterior com PostgreSQL real: NUL dava 500 e a quebra de linha era gravada.
- **29/11/2026 — Fase 2, hook de segredos:** o hook bloqueou o README escrito pela IA por causa de um valor de senha de exemplo. O hook não foi contornado; o valor foi trocado por um claramente fictício.
- **29/11/2026 — Fase 2, Docker fora do PATH:** o cliente `docker` não estava no PATH. A IA o encontrou na pasta do Docker Desktop e o acrescentou ao PATH só dentro dos comandos, sem mudar a configuração da máquina.
- **29/11/2026 — Fase 2, contagem errada:** ao propor o commit da T28, a IA informou 25 arquivos; o commit tinha 23. O conteúdo era o do stage; a IA corrigiu a informação depois do `git log`.
- **29/11/2026 — Fase 2, limite de uso:** o limite de uso do Claude Code foi atingido no meio do fechamento da fase. O trabalho continuou depois, a partir do estado registrado.