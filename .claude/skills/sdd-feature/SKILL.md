---
name: sdd-feature
description: Fluxo Spec-Driven Development para criar ou mudar uma funcionalidade ou fase deste projeto (requirements → design e tasks → implementação → revisão → verificação → atualização). Use sempre que for começar uma funcionalidade, fase ou mudança de comportamento a partir da Fase 2.
---

# Fluxo SDD

Vale a partir da Fase 2. Cada funcionalidade vive em `docs/sdd/specs/NNN-nome/` (NNN com 3 dígitos, nome em kebab-case, em português).

## Passos

1. **Preparar**
   - Leia `docs/memory/current-state.md`, `docs/sdd/constitution.md` e as seções relevantes de `docs/sdd/prompt-mestre.md`.
   - Escolha o próximo número livre em `docs/sdd/specs/`.

2. **Requirements** (delegar ao `spec-analyst` ou fazer direto, se pequeno)
   - Copie `docs/sdd/templates/requirements.md`.
   - IDs `R<NNN>-<nn>`, critérios Dado/Quando/Então, fora de escopo, dúvidas com opções e recomendação.
   - **Pare e peça aprovação.** Registre "aprovado em DD/MM/AAAA" no status.

3. **Design e tasks** (delegar ao `ddd-architect`)
   - Copie `design.md` e `tasks.md` dos templates.
   - Modelo, contratos, dados, segurança, dependências novas (uma linha de justificativa cada), estratégia de testes.
   - Tarefas pequenas, cada uma ligada a requisitos e a um teste.
   - **Pare e peça aprovação.**

4. **Implementação** (delegar ao `java-developer` e ao `test-engineer`)
   - Teste a partir do critério de aceite, de preferência antes do código.
   - Toda delegação informa: objetivo, spec e arquivos, o que pode alterar, critérios de aceite, formato do retorno.
   - Depois de cada delegação, confira os arquivos alterados (`git status`).
   - `.\mvnw.cmd verify` precisa passar.

5. **Revisão**
   - Salve o diff: `git diff > .review/NNN.diff` (para arquivos novos, use `git add -N` antes ou `git diff --cached`).
   - Delegue ao `code-reviewer` e ao `security-reviewer` (quando houver impacto de segurança), passando o caminho do diff.
   - Resolva todos os **bloqueantes**. Sugestões: aplique ou registre por que não.

6. **Verification**
   - Copie `docs/sdd/templates/verification.md`: tabela requisito → critério → tarefa → teste → resultado, com o comando executado e números reais.

7. **Atualização**
   - `docs/memory/current-state.md`, `README.md` e `AI_USAGE.md` (skill `ai-usage-log`).
   - **Pare e peça aprovação da fase/funcionalidade.** Depois, proponha o commit (arquivos, resumo do diff, testes, mensagem em `.review/commit-msg.txt`) e espere outra aprovação. O usuário executa `! git commit -F .review/commit-msg.txt` (a IA é bloqueada pelo hook de publicação).

## Critérios de conclusão
- requirements, design, tasks e verification existem e estão aprovados/preenchidos;
- todos os critérios de aceite têm teste que passou, com evidência;
- revisão sem bloqueantes;
- memória, README e `AI_USAGE.md` atualizados;
- código e spec não divergem.

## Exemplo curto
```
docs/sdd/specs/001-cadastro-funcionarios/
  requirements.md   R001-01: POST /employees cadastra funcionário
                    CA-01: Dado um e-mail válido do domínio configurado,
                           quando envio POST /employees, então recebo 201 com Location.
  design.md         Employee (agregado), RegisterEmployeeUseCase, V1__create_employee.sql
  tasks.md          T01 domínio Employee | T02 caso de uso | T03 controller | T04 migration
  verification.md   R001-01 | CA-01 | T03 | EmployeeControllerTest#createReturns201 | ✅
```
