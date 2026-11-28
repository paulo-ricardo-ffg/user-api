# Contexto do projeto

API interna de um banco (fictício) para gerenciar colaboradores. É a solução de um desafio técnico de Engenharia de Software Júnior, para um processo seletivo real.

- **Prazo:** terça-feira, 01/12/2026, às 12h (America/Sao_Paulo).
- **Fonte de verdade:** `docs/sdd/prompt-mestre.md` (cópia do prompt aprovado) e `docs/sdd/constitution.md`.
- **Autor:** experiência básica com Java e Spring. Tudo precisa ser explicável e defensável numa entrevista.
- **Idioma:** conversa, documentação, specs e commits em português; código, endpoints e tabelas em inglês.

## Stack decidida
Java 21, Spring Boot 3.5.16 (última 3.5 open source; ADR pendente), Maven Wrapper, módulo único, PostgreSQL + Flyway (sem H2), Spring Security, Spring Data JPA, Bean Validation, springdoc-openapi, JUnit 5, Mockito, ArchUnit, Testcontainers, JaCoCo, Docker, Docker Compose, GitHub Actions, Spring Boot Admin 3.5.x em `admin-server/`.

## Ambiente (verificado em 28/11/2026)
- Windows 11, PowerShell 5.1, Git 2.56.1, Claude Code 2.1.332.
- JDK 21.0.12.1 em `JAVA_HOME`; o `java` do PATH do sistema ainda é o 25 (não afeta o Maven).
- Docker Desktop 29.9.3 instalado por usuário; Compose v5.7.1.
- GitHub via SSH (conta `paulo-ricardo-ffg`, confirmada pelo autor). Sem `gh` CLI.

## Fases
0 diagnóstico · 1 estrutura de agentes · 2 requisitos obrigatórios (primeira versão entregável) · 3 segurança · 4 qualidade · 5 complementos.
