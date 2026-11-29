# 0001 — Spring Boot 3.5.16 como base da aplicação

- **Status:** aceito em 28/11/2026 (aprovado junto com o design da spec 001)
- **Data:** 28/11/2026
- **Requisitos relacionados:** D07 (Java 17+ e Spring Boot 3.x), R001-18

## Contexto
- O desafio exige **Spring Boot 3.x** (D07). A linha atual do Spring Boot é a 4.x: o Spring Initializr gerou este projeto com o Boot 4.2.0 (ver o `pom.xml` original, com starters modulares como `spring-boot-starter-webmvc` e `spring-boot-starter-flyway`, que não existem na 3.5).
- Segundo o levantamento feito no planejamento (prompt mestre, seção 3), o **suporte open source da linha 3.5 terminou em 30/06/2026**, e a **3.5.16 é a última versão open source** dessa linha. Esses dois fatos devem ser reconferidos na página oficial de suporte do Spring Boot e no Maven Central antes da aprovação deste ADR (a confirmar pelo orquestrador).
- A 3.5 é a última linha 3.x; as anteriores também estão fora do suporte open source.
- A entrega é um desafio técnico com prazo curto (01/12/2026), sem implantação em produção.

## Decisão
Usar **Spring Boot 3.5.16** (parent `spring-boot-starter-parent`), com **Java 21**, Maven Wrapper e módulo único. As versões das dependências gerenciadas pelo Boot (Spring Framework, Hibernate, Flyway, driver PostgreSQL, Jackson) seguem o BOM da 3.5.16; bibliotecas fora do BOM (springdoc-openapi, ArchUnit, JaCoCo, Testcontainers) usam a versão compatível com a linha 3.5, confirmada no Maven Central.

## Alternativas consideradas
| Alternativa | Por que não |
|---|---|
| Spring Boot 4.x (o que o Initializr gerou) | Viola D07, que exige 3.x. Requisito do desafio tem precedência máxima (constituição, seção 1). |
| Linha 3.4 ou anterior | Também fora do suporte open source e mais antiga que a 3.5; nenhuma vantagem. |
| Suporte comercial estendido da linha 3.5 | Fora do alcance de um desafio técnico; não muda o código. Fica registrado como opção para um uso real. |

## Consequências
- Atende a D07 com a versão 3.x mais recente disponível.
- **Não haverá novas correções open source** (inclusive de segurança) para o Spring Boot 3.5 e, possivelmente, para partes do ecossistema alinhadas a ele. Vulnerabilidades descobertas depois de 30/06/2026 podem ficar sem correção nessa linha.
- O `pom.xml` do Initializr é reescrito (Boot 3.5.16, sem H2, h2console, Lombok e starters modulares do Boot 4).
- A documentação e os exemplos oficiais mais recentes tendem a mirar o Boot 4; propriedades e APIs usadas devem ser conferidas na documentação **da versão 3.5**.
- O README menciona esta decisão e o risco.

## Riscos e mitigação
| Risco | Mitigação |
|---|---|
| CVE em dependência sem correção na linha 3.5 | Projeto sem implantação real; dados fictícios. Na Fase 4, o CI pode incluir verificação de dependências, se houver tempo. Em uso real, migrar para 4.x ou contratar suporte estendido. |
| Biblioteca externa sem versão compatível com 3.5 | Escolher a última versão compatível documentada (ex.: springdoc da linha para Boot 3.x, a confirmar); não usar versões feitas para o Boot 4. |
| Confundir documentação do Boot 4 com a do 3.5 | Toda propriedade ou API nova é conferida na documentação da 3.5 e marcada no design quando ainda não foi conferida. |

## Caminho de migração para 4.x
A arquitetura hexagonal concentra o impacto da migração nos adaptadores e na infraestrutura:
1. **`domain` e `application`:** sem dependência de Spring, JPA ou Jackson (verificado pelo ArchUnit). Espera-se que não mudem.
2. **`pom.xml`:** trocar o parent para a 4.x e substituir os starters pelos equivalentes modulares (como os que o Initializr gerou: `spring-boot-starter-webmvc`, `spring-boot-starter-flyway` e starters de teste específicos); atualizar springdoc, ArchUnit, JaCoCo e Testcontainers para versões compatíveis (a confirmar no momento da migração).
3. **Adaptadores e infraestrutura:** revisar as mudanças da nova geração do ecossistema (Spring Framework 7, Jakarta EE mais recente, Hibernate e, possivelmente, Jackson 3 com outro pacote base), seguindo o guia oficial de migração do Spring Boot 4.0 (a confirmar). Se o pacote do Jackson mudar, atualizar também a regra do ArchUnit que proíbe Jackson no domínio.
4. **Testes:** `.\mvnw.cmd verify` completo (unitários, web, ArchUnit, Testcontainers) como critério de aceite da migração; os testes de contrato da API garantem que o comportamento externo não mudou.
5. **Banco:** as migrations Flyway não mudam; confirmar a compatibilidade da versão do Flyway com a do PostgreSQL usada.

A migração não faz parte deste desafio, porque D07 exige 3.x. Ela fica registrada como evolução recomendada no README (limitações conhecidas) e, na Fase 5, em `how-to-evolve.md`.
