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

## O que eu aceitei, mudei ou rejeitei
- **Planejamento (28/11/2026):** aceitei parte das recomendações da IA e mudei outras: alcance do COORD por departamento; visibilidade por cargo; autoedição a partir de COORD; grafia `TEAM_MEMBER`; domínio do e-mail; acesso total do ADMIN; refresh token de 4 horas; e autorização antes de cada commit.
- **Fase 0:** a IA levantou como dúvida a autoedição do MANAGER. Pedi que ela conferisse na documentação; a própria definição de "gerenciar" (sobre outras pessoas) resolveu a questão.
- **Fase 1:** pedi que as datas da documentação e dos status das specs usem o formato DD/MM/AAAA.
- **28/11/2026 — Fase 1:** pedi que a IA descrevesse em português os comandos que executa. A IA passou a escrever em português a descrição de cada comando.
- **28/11/2026 — fim da Fase 1:** a IA apresentou o resumo da fase depois de rodar de novo os testes dos hooks (56 casos, 0 falhas); aprovei o fim da Fase 1.

## Otimizações
_Nenhuma registrada até o momento._

## Limitações e como foram superadas
- **28/11/2026:** a sessão do Claude Code não enxergava variáveis de ambiente alteradas depois de aberta; o PATH foi recarregado do registro nos comandos de verificação.
- **28/11/2026 — Fase 1, hooks:** a primeira versão dos hooks escrita pela IA tinha falhas, encontradas por revisão e por testes antes da ativação: (1) a regra de segredos usava `\bpassword\b`, que não detectava `DB_PASSWORD=...` e daria falso positivo em código como `request.password()`; (2) o hook de confirmação não detectava `git -C "pasta com espaços" commit`; (3) um JSON inválido fazia o script sair com código 1, que o Claude Code trata como não bloqueante. As três foram corrigidas, e a bateria de testes passou sem falhas.
- **28/11/2026 — Fase 1, confirmação de commit:** a IA configurou commit, push e PR para pedir confirmação ("ask"), como a documentação descreve. No teste ao vivo, nenhuma janela apareceu, nem em manual mode. A IA não declarou a proteção como funcionando: relatou a falha, consultou a documentação e propôs alternativas. Escolhi bloquear esses comandos para a IA; depois da minha aprovação no chat, eu mesmo executo o commit com `!`. O bloqueio foi testado ao vivo nas ferramentas PowerShell e Bash.
- **28/11/2026 — Fase 1, agente da sessão principal:** uma sessão retomada do Claude Code continuou com o prompt padrão, em vez do orquestrador. Abri uma sessão nova (não retomada), e nela o `orchestrator` carregou como agente da sessão principal.
- **28/11/2026 — Fase 1, idioma da interface:** o rótulo das execuções (por exemplo, "Ran 1 shell command") é um texto fixo da interface do Claude Code, e a IA não consegue traduzi-lo. Como alternativa, a descrição de cada comando passou a ser escrita em português.
