---
paths:
  - "src/**/*.java"
---

# Regras de arquitetura para código Java

- Pacotes: `domain`, `application`, `adapter.in.web`, `adapter.out.persistence`, `infrastructure`.
- `domain`: Java puro. Proibido importar `org.springframework`, `jakarta.persistence`, `jakarta.servlet`, `com.fasterxml.jackson`.
- `application`: depende só de `domain`. Casos de uso implementam portas de entrada; acessam o mundo externo por portas de saída (interfaces).
- Entidades de domínio não são anêmicas: sem setters públicos genéricos; métodos com intenção (`rename`, `transferTo`, `changeRole`, `deactivate`, `reactivate`).
- Entidades JPA ficam em `adapter.out.persistence` e são convertidas por mapeadores. Nunca exponha entidade JPA na API.
- A política de autorização é um componente puro do domínio. Nada de verificação de cargo espalhada em controllers.
- Bean Validation protege a entrada (DTOs); o domínio protege as próprias invariantes.
- Comentários e Javadoc em português do Brasil, inclusive nos testes; identificadores continuam em inglês.
- Toda dependência nova exige justificativa de uma linha no `design.md` da spec.
- Depois de mudar código, rode `.\mvnw.cmd verify` e mostre o resultado.
