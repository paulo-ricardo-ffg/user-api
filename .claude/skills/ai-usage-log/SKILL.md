---
name: ai-usage-log
description: Registra no AI_USAGE.md o uso real de IA (decisões, o que foi aceito, mudado ou rejeitado, otimizações, limitações). Use ao fim de cada tarefa relevante ou fase, ou quando o usuário aceitar, mudar ou rejeitar uma sugestão da IA.
---

# Registro de uso de IA

`AI_USAGE.md` é avaliado no desafio. Ele precisa ser **verdadeiro**: registre só o que realmente aconteceu nesta sessão ou em sessões anteriores documentadas.

## Seções do arquivo
1. Ferramentas usadas
2. Prompts mais efetivos
3. Decisões em que a IA ajudou
4. O que eu aceitei, mudei ou rejeitei
5. Otimizações
6. Limitações e como foram superadas

## Passos
1. Identifique o que aconteceu desde o último registro: sugestões da IA, decisões do usuário, erros da IA corrigidos, otimizações aplicadas.
2. Para cada item, escreva uma linha com data (DD/MM/AAAA), fase e fato concreto, na seção certa.
3. Escreva em primeira pessoa do autor ("aceitei", "mudei") apenas quando o usuário de fato decidiu. Decisões da IA aparecem como "a IA sugeriu/fez".
4. Mostre ao usuário o trecho adicionado.

## Proibido
- Inventar prompts, iterações, erros, ferramentas, otimizações ou limitações.
- Criar uma otimização ou limitação só para preencher a seção (deixe "Nenhuma registrada até o momento").
- Copiar exemplos do enunciado do desafio como se fossem do projeto.
- Gravar segredos, dados pessoais ou transcrições.

## Critérios de conclusão
- Todo item novo tem data, fase e fato verificável.
- Nenhum item contradiz o histórico do Git ou as specs.

## Exemplo curto
```
## O que eu aceitei, mudei ou rejeitei
- **29/11/2026 — Fase 2:** a IA sugeriu paginação por cursor; rejeitei e mantive `page`/`size`, como no prompt mestre.
```
