# 004 — Auditoria e perfil `demo` (Fase 3): design

- **Status:** Aprovado pelo usuário em 01/12/2026 (recomendação nas 3 dúvidas novas)
- **Requisitos:** `requirements.md` desta pasta (rascunho de 01/12/2026, 14 requisitos)
- **Depende de:** spec 003, lote 2 (serviços `RegisterEmployeeService`, `UpdateEmployeeService`, `DeactivateEmployeeService`, `ReactivateEmployeeService`, `ResetEmployeePasswordService` e migration V4) para começar; lote 3 da 003 (rotas `PATCH`, `reactivate`, `password-reset`) para os testes HTTP da auditoria.
- **ADR:** nenhum novo. As decisões são locais e reversíveis (tabela relacional só de inserção; carga do `demo` na subida); ficam registradas aqui.

Convenções:
- **"conferir"**: item de biblioteca (classe, anotação, comportamento) a confirmar na documentação oficial da versão em uso (Spring Boot 3.5.16 e o Hibernate/Spring Data do BOM) **antes** do uso. Se não existir como descrito, o design é ajustado, com aprovação, antes do código.
- **"a confirmar"**: valor que o orquestrador obtém do repositório (por exemplo, hash de commit).
- "Decisão do design" marca escolhas internas e reversíveis. Nada aqui é decisão do usuário.
- Pacote base `com.user.userapi` (abreviado `…`).

## Respostas assumidas das dúvidas do requirements

O design assume a **recomendação** das 11 dúvidas do requirements. Se o usuário escolher outra opção, os pontos abaixo mudam.

| Dúvida | Resposta assumida | Onde impacta neste design | Se a escolha for outra |
|---|---|---|---|
| 1 | A) Tabela no PostgreSQL, mesma transação | "Dados" (V5), porta `AuditTrail`, adaptador JPA | B/C: log estruturado não garante atomicidade (R004-03 deixaria de ser cumprido por B); C acrescenta um log depois do commit |
| 2 | A) Só os cinco eventos da seção 7.5 | Só os cinco serviços gravam; `AuditAction` com cinco valores; `AuditTrailIT#authenticationAndQueriesWriteNoRecord` | B: novos valores de ação, gravação também no `LoginService`, `LogoutService`, `RefreshSessionService`, `ChangePasswordService` e no bloqueio (o login precisaria do padrão "grava e depois lança") |
| 3 | A) Nome do campo + valor anterior e novo; senha só como indicação | `FieldChange(field, oldValue, newValue)`; tabela `audit_record_changes` com `old_value`/`new_value` | B: `FieldChange` só com o nome; colunas de valor somem da V5 |
| 4 | A) Tentativas negadas não entram | A gravação é o último passo dentro da transação, depois da política e das escritas; `AuditTrailIT#deniedAndInvalidRequestsWriteNoRecord` | B: gravação fora da transação de negócio (transação própria) e cuidado para não registrar alvo invisível |
| 5 | A) `PATCH` sem mudança efetiva não grava | `UpdateEmployeeService` só grava auditoria no ramo com mudança; `AuditRecord.employeeUpdated` recusa lista vazia | B: registro com lista vazia; a invariante "ao menos uma mudança" sai |
| 6 | **A) Funcionais geradas pelo sistema** (seção 4.3 sem exceção) | `SeedDemoDataService` usa o `EmployeeIdGenerator`; funcionais no log (INFO); roteiro do README ensina a copiá-las do log ou do banco | **B (funcionais fixas): muda uma regra aprovada (seção 4.3: "gerada pelo sistema com `SecureRandom`").** Efeitos: `application-demo.yaml` passa a ter as funcionais; o serviço grava os ids informados (sem gerador); R004-08 CA-03 e R004-11 CA-01 mudam de texto; o roteiro fica "copiar e colar"; risco novo: funcionais públicas e previsíveis, que precisariam de checagem de colisão com qualquer dado existente (mitigada pela regra "só em banco vazio"). Exige decisão explícita do usuário e registro na constitution/README como exceção do perfil `demo` |
| 7 | A) Carga antes do primeiro `ADMIN`, só em banco vazio; senão WARN e ignora | `DemoDataInitializer` com ordem anterior à do `FirstAdminInitializer`; mesmo lock consultivo; "Perfil demo" | B: carga cria o `ADMIN` de demonstração mesmo com outro `ADMIN`; C: exceção na subida em banco não vazio |
| 8 | A) `docker-compose.demo.yml` com `-f` e nome de projeto próprio | "Compose" | B: só documentação (`SPRING_PROFILES_ACTIVE=demo`), sem arquivo novo |
| 9 | A) Seis pessoas + `ADMIN` (TM, COORD, MANAGER em `Tecnologia` e em `Arquitetura`) | "Dados de demonstração" | B: quatro pessoas + `ADMIN`; roteiro igual |
| 10 | A) Sem expurgo; imutabilidade pelo código | Porta só com `append`; nenhuma restrição de `UPDATE`/`DELETE` no banco; limitação no README | B: V5 ganha função + gatilho `BEFORE UPDATE OR DELETE` que lança exceção |
| 11 | A) Senhas fixas fictícias em `application-demo.yaml` e no README | `DemoProperties`; `application-demo.yaml` | B: `APP_DEMO_EMPLOYEE_PASSWORD`/`APP_DEMO_ADMIN_PASSWORD` sem valor no repositório; `docker-compose.demo.yml` e README mudam |

## Visão geral

```
Operação auditável (spec 003)
  TransactionRunner.inTransaction(() -> {
      carrega → política (404/403) → validações (409) → escritas de negócio
      → auditTrail.append(AuditRecord.xxx(...))      ← último passo, mesma transação
  })                                                 ← commit: negócio + auditoria, ou nada

Subida com perfil demo (ApplicationRunner, antes do primeiro ADMIN)
  WARN "perfil demo ativo" → SeedDemoDataService: lock consultivo do ADMIN → banco vazio?
      sim → 6 funcionários + contas + ADMIN de demonstração (sem troca obrigatória), sem auditoria
      não → WARN "carga ignorada"
  → FirstAdminInitializer (existsAdmin = true depois da carga: nada a fazer)
```

## Pacotes

```
…domain.audit             AuditRecord, AuditAction, AuditActor, AuditedField, FieldChange,
                          EmployeeSnapshot, InvalidAuditRecordException                    (novo, Java puro)
…domain.account           Account.newDemoAccount (fábrica nova)
…application.audit.port.out   AuditTrail                                                 (nova porta, só append)
…application.account      AuthenticatedUser#auditActor()
    port.out              AccountRepository#existsAny()                                    (método novo)
…application.employee.port.out EmployeeRepository#existsAny()                             (método novo)
…application.employee.service   Register/Update/Deactivate/Reactivate/ResetEmployeePasswordService
                                (recebem AuditTrail no construtor)
…application.demo         DemoPerson, DemoSeedCommand, DemoSeedResult, SeededEmployee,
                          DemoConfigurationException
    port.in               SeedDemoDataUseCase
    service               SeedDemoDataService
…adapter.out.persistence  AuditRecordJpaEntity, FieldChangeEmbeddable, AuditRecordJpaRepository,
                          AuditTrailPersistenceAdapter; Account/EmployeePersistenceAdapter#existsAny
…infrastructure           UseCaseConfiguration (AuditTrail nos cinco serviços; ordem do FirstAdminInitializer),
                          DemoConfiguration (@Profile("demo")), DemoProperties, DemoDataInitializer
src/main/resources/db/migration/V5__create_audit_records.sql
src/main/resources/application-demo.yaml
docker-compose.demo.yml
```

## Modelo de domínio

### Auditoria (`…domain.audit`) — R004-01 a R004-04

Java puro (depende de `domain.employee`, `domain.account` e da JDK). Registro imutável; não há método de alteração.

**`AuditAction`** (enum): `EMPLOYEE_CREATED`, `EMPLOYEE_UPDATED`, `EMPLOYEE_DELETED`, `EMPLOYEE_REACTIVATED`, `EMPLOYEE_PASSWORD_RESET` (decisão interna do requirements; Dúvida 2).

**`AuditActor`** (record): `EmployeeId id`, `AccountType type` (ambos obrigatórios). O `ADMIN` entra com o próprio id e tipo `ADMIN`, sem depender de `Employee` (R004-02 CA-06).

**`AuditedField`** (enum): `NAME`, `EMAIL`, `DEPARTMENT`, `ROLE`, `STATUS`, `PASSWORD`.

**`FieldChange`** (record): `AuditedField field`, `String oldValue`, `String newValue` (Dúvida 3).
Invariantes (`InvalidAuditRecordException`, estende `DomainException`):
- `PASSWORD` → `oldValue` e `newValue` **nulos** (só indica a redefinição; R004-02 CA-05, R004-04).
- Demais campos → `newValue` não nulo; `oldValue` nulo só na criação; `oldValue ≠ newValue`.
- Valores com no máximo 254 caracteres (o maior campo auditado, `email`, tem 254 na V1).
- Fábricas: `FieldChange.of(field, old, new)`, `FieldChange.initial(field, value)`, `FieldChange.passwordReset()`.

**`EmployeeSnapshot`** (record): `EmployeeId id`, `String name`, `String email`, `String department`, `Role role`, `EmployeeStatus status`; `static EmployeeSnapshot of(Employee)`. Cópia imutável dos valores, porque o `Employee` é mutável: o serviço tira a foto "antes" depois da política e antes dos métodos com intenção.

**`AuditRecord`** (classe final, construtor privado): `AuditActor actor`, `AuditAction action`, `EmployeeId target`, `Instant occurredAt`, `List<FieldChange> changes` (cópia imutável, **não vazia**, sem campo repetido). Fábricas com intenção, uma por ação:

| Fábrica | Mudanças gravadas | Critério |
|---|---|---|
| `employeeCreated(actor, EmployeeSnapshot created, now)` | `NAME`, `EMAIL`, `DEPARTMENT`, `ROLE`, `STATUS` com `old = null` e o valor inicial | R004-02 CA-03 |
| `employeeUpdated(actor, EmployeeSnapshot before, EmployeeSnapshot after, now)` | Só os campos com valor diferente entre `before` e `after` (`NAME`, `EMAIL`, `DEPARTMENT`, `ROLE`), com anterior e novo. Ids diferentes ou nenhuma diferença → `InvalidAuditRecordException` | R004-02 CA-02; R004-06 CA-03 (defesa) |
| `employeeDeleted(actor, EmployeeId target, now)` | `STATUS`: `ACTIVE` → `INACTIVE` | R004-02 CA-04 |
| `employeeReactivated(actor, EmployeeId target, now)` | `STATUS`: `INACTIVE` → `ACTIVE` | R004-02 CA-04 |
| `employeePasswordReset(actor, EmployeeId target, now)` | `PASSWORD` sem valores | R004-02 CA-05 |

Decisão do design: a criação e a reativação também geram senha temporária, mas o registro não traz `PASSWORD` nelas; a ação já implica a emissão da senha (documentado no README). Isso mantém o CA-04 literal ("o campo alterado é `status`").

Sem segredos por construção (R004-04 CA-03): nenhum tipo do pacote tem campo de senha, hash ou token; `toString()` de `AuditRecord` mostra só ação, ator (id e tipo) e alvo (sem nome/e-mail, para não levar dado pessoal a log por acidente).

### `Account.newDemoAccount` — R004-08 CA-02

`static Account newDemoAccount(EmployeeId id, AccountType type, PasswordHash hash, Instant now)`: hash obrigatório, **troca não obrigatória**, 0 tentativas, sem bloqueio. Única fábrica que cria conta sem troca obrigatória; usada só pela carga do `demo`. As invariantes do construtor continuam valendo (hash presente). O `ck_accounts_employee_link` da V3 continua garantindo `EMPLOYEE` com funcionário e `ADMIN` sem.

## Casos de uso e portas

| Caso de uso | Porta de entrada | Portas de saída |
|---|---|---|
| Cadastrar, alterar, excluir, reativar, redefinir (spec 003) | as mesmas da 003, sem mudança de assinatura | as da 003 + **`AuditTrail`** |
| Carga do `demo` (R004-08, R004-09) | `SeedDemoDataUseCase#seedIfEmpty(DemoSeedCommand): DemoSeedResult` | `AccountRepository`, `EmployeeRepository`, `DepartmentRepository`, `EmployeeIdGenerator`, `PasswordHasher`, `TransactionRunner`, `Clock` |

### Porta `AuditTrail` (R004-05 CA-02)

```java
package com.user.userapi.application.audit.port.out;
public interface AuditTrail {
    /** Grava o registro na transação em curso; falha se não houver transação aberta. */
    void append(AuditRecord record);
}
```
Um único método. Não existe porta de leitura, alteração ou exclusão (nem rota; R004-05 CA-03). `ArchitectureTest#auditTrailOnlyAppends` garante que a interface declara só `append`.

### `AuthenticatedUser#auditActor()`
`new AuditActor(accountId, type)`. Funciona para `ADMIN` e `EMPLOYEE`.

### Como cada serviço grava (R004-01, R004-03, R004-06)

Regra comum: **a chamada a `auditTrail.append` é o último passo dentro do mesmo `transactionRunner.inTransaction`**, depois da política, das verificações (404/403/409) e das escritas de negócio, e antes do commit. Toda exceção anterior (inclusive 409 de versão ou de e-mail na gravação) impede a auditoria; toda falha na auditoria desfaz o negócio. Nenhum valor de senha, hash ou token é passado às fábricas (elas não aceitam).

| Serviço | Onde | Registro |
|---|---|---|
| `RegisterEmployeeService` | Dentro da transação de cada tentativa de funcional, depois de `saveNew` e `accountRepository.insert`. Colisão de funcional desfaz a tentativa inteira, inclusive a auditoria (que nem chega a ser chamada) | `employeeCreated(actor.auditActor(), EmployeeSnapshot.of(inserted), now)` |
| `UpdateEmployeeService` | No ramo com mudanças: `before = EmployeeSnapshot.of(employee)` logo depois da política e das verificações; aplica os métodos com intenção; `saved = employeeRepository.update(employee)`; depois `append`. Ramo sem mudança (`changed.isEmpty()`) retorna sem auditoria (Dúvida 5) | `employeeUpdated(actor, before, EmployeeSnapshot.of(saved), now)` |
| `DeactivateEmployeeService` | Depois de `update` e `revokeAllActiveByAccount` | `employeeDeleted(actor, employeeId, now)` |
| `ReactivateEmployeeService` | Depois de `accountRepository.update(account)` | `employeeReactivated(actor, employeeId, now)` |
| `ResetEmployeePasswordService` | Depois de `revokeAllActiveByAccount(..., PASSWORD_RESET, now)` | `employeePasswordReset(actor, employeeId, now)` |

O instante é o mesmo `now` da operação (mesmo `Clock`), gravado em UTC (`timestamptz`; R004-02 CA-01).

O `EmployeeController` e o `ApiExceptionHandler` não mudam: falha na auditoria é exceção não tratada → 500 genérico existente (R004-03 CA-01, CA-02: "resposta não é 2xx").

### Carga do `demo` — `SeedDemoDataService` (R004-08, R004-09, R004-11)

`DemoSeedCommand(List<DemoPerson> people, String employeePassword, String adminPassword)`, `toString()` mascarado; `DemoPerson(String name, String emailLocalPart, String department, Role role)`.

Passos:
1. **Validação sem eco** (como o `CreateFirstAdminService`): lista não vazia; cada senha cumpre `PasswordPolicy` (senão `DemoConfigurationException` com o nome da propriedade e as regras violadas, **nunca o valor**); departamentos existem (`DepartmentRepository`); e-mail montado como `Email.of(localPart + "@" + emailDomain, emailDomain)` (R004-08 CA-03).
2. **Hash** das duas senhas uma vez, fora da transação (2 × BCrypt).
3. **Transação** (até 3 tentativas em colisão de chave, como na R002-21 CA-08):
   1. `accountRepository.acquireAdminCreationLock()`: o **mesmo** lock consultivo do primeiro `ADMIN`. Serializa duas instâncias `demo` (R004-09 CA-04) e também uma instância `demo` com outra sem o perfil.
   2. Banco vazio = `!accountRepository.existsAny() && !employeeRepository.existsAny()` (ver Dúvida nova 1). Não vazio → `DemoSeedResult.Skipped`.
   3. Para cada pessoa: funcional livre (gerador `SecureRandom`; livre em `employees` e `accounts` e ainda não usada nesta carga; até 10 sorteios) → `Employee.register(...)` → `saveNew` → `accountRepository.insert(Account.newDemoAccount(id, EMPLOYEE, employeeHash, now))`.
   4. `ADMIN` de demonstração: funcional livre → `insert(Account.newDemoAccount(id, ADMIN, adminHash, now))`.
   5. Devolve `DemoSeedResult.Seeded(List<SeededEmployee(id, name, role, department)>, EmployeeId adminId)`.
4. **Sem auditoria**: a carga não é operação da API e o serviço nem recebe `AuditTrail` (R004-08 CA-04, Dúvida 2).

Idempotência (R004-09 CA-02): no reinício, o banco já tem contas → `Skipped`; nada é alterado.

## Contratos da API

Nenhuma rota nova nem alterada. Não há endpoint de auditoria (R004-05 CA-03): `GET /audit` com qualquer conta autenticada cai no 404 de rota inexistente existente; o OpenAPI não lista rota de auditoria. Respostas das rotas da 003 continuam iguais; a única diferença observável é o 500 genérico quando a gravação da auditoria falha.

## Dados

### Migration `V5__create_audit_records.sql` (R004-05)
V1 a V4 não são editadas. Nenhum `INSERT`.

```sql
-- Auditoria das operações de gestão de funcionários (spec 004). A aplicação só insere; não há consulta pela API.
-- Ator e alvo guardados pela funcional, sem chave estrangeira: o ADMIN não é funcionário e o registro não depende
-- do ciclo de vida do alvo.
CREATE TABLE audit_records (
    id           BIGINT       GENERATED ALWAYS AS IDENTITY,
    occurred_at  TIMESTAMPTZ  NOT NULL,
    actor_id     VARCHAR(9)   NOT NULL,
    actor_type   VARCHAR(20)  NOT NULL,
    action       VARCHAR(40)  NOT NULL,
    target_id    VARCHAR(9)   NOT NULL,
    CONSTRAINT pk_audit_records PRIMARY KEY (id),
    CONSTRAINT ck_audit_records_actor_id_format CHECK (actor_id ~ '^[1-9][0-9]{8}$'),
    CONSTRAINT ck_audit_records_target_id_format CHECK (target_id ~ '^[1-9][0-9]{8}$'),
    CONSTRAINT ck_audit_records_actor_type CHECK (actor_type IN ('EMPLOYEE', 'ADMIN')),
    CONSTRAINT ck_audit_records_action CHECK (action IN ('EMPLOYEE_CREATED', 'EMPLOYEE_UPDATED',
        'EMPLOYEE_DELETED', 'EMPLOYEE_REACTIVATED', 'EMPLOYEE_PASSWORD_RESET'))
);

-- Consulta direta por alvo, feita por quem administra o banco.
CREATE INDEX ix_audit_records_target ON audit_records (target_id, occurred_at);

CREATE TABLE audit_record_changes (
    audit_record_id  BIGINT        NOT NULL,
    position         INTEGER       NOT NULL,
    field            VARCHAR(20)   NOT NULL,
    old_value        VARCHAR(254),
    new_value        VARCHAR(254),
    CONSTRAINT pk_audit_record_changes PRIMARY KEY (audit_record_id, position),
    CONSTRAINT fk_audit_record_changes_record FOREIGN KEY (audit_record_id) REFERENCES audit_records (id),
    CONSTRAINT ck_audit_record_changes_field CHECK (field IN ('NAME', 'EMAIL', 'DEPARTMENT', 'ROLE', 'STATUS',
        'PASSWORD')),
    -- A redefinição de senha nunca guarda valor (R004-04).
    CONSTRAINT ck_audit_record_changes_password_without_values CHECK (
        field <> 'PASSWORD' OR (old_value IS NULL AND new_value IS NULL)),
    CONSTRAINT ck_audit_record_changes_new_value CHECK (field = 'PASSWORD' OR new_value IS NOT NULL)
);
```

Decisão do design: tabela filha em vez de `jsonb`. Mantém o mapeamento JPA simples (sem tipo JSON no Hibernate), restrições verificáveis no banco (inclusive "senha sem valor") e consulta SQL direta legível no README.

### Adaptador JPA
- `AuditRecordJpaEntity` (`audit_records`; `@Id @GeneratedValue(strategy = IDENTITY)`), com `@ElementCollection` de `FieldChangeEmbeddable` em `@CollectionTable(name = "audit_record_changes", joinColumns = @JoinColumn(name = "audit_record_id"))` e `@OrderColumn(name = "position")` (**conferir** o mapeamento com `ddl-auto: validate`, em especial o tipo da coluna de ordem `INTEGER`).
- `AuditRecordJpaRepository extends JpaRepository<AuditRecordJpaEntity, Long>` (uso interno do adaptador; a restrição "só inserir" é da porta).
- `AuditTrailPersistenceAdapter implements AuditTrail`: `@Transactional(propagation = Propagation.MANDATORY)` (como o `findByIdForUpdate` existente): auditoria fora de transação falha em vez de gravar sozinha. Usa `saveAndFlush`, para que violação de restrição apareça dentro do bloco do `TransactionRunner`. Mapeamento domínio → entidade num `AuditRecordJpaMapper` (só nesse sentido).

### Métodos novos nos repositórios
- `AccountRepository#existsAny()`: `repository.count() > 0` (ou `existsBy` equivalente; decisão do implementador).
- `EmployeeRepository#existsAny()`: idem para `employees`.

### Testes que limpam tabelas
`AccountPersistenceAdapterIT` e `SessionPersistenceAdapterIT` fazem `TRUNCATE refresh_tokens, sessions, accounts, employees`. A auditoria não tem chave estrangeira para essas tabelas, então os `TRUNCATE` continuam válidos.

## Perfil `demo` (R004-07 a R004-11)

### Ativação e proteção contra uso acidental
1. **Desativado por padrão:** `application.yaml`, `docker-compose.yml` e `.env.example` não citam o perfil nem senha de demonstração (R004-10 CA-03). Os beans da carga ficam numa `@Configuration` com `@Profile("demo")` (`DemoConfiguration`): sem o perfil, nem a classe de propriedades é vinculada.
2. **Ativação explícita:** `--spring.profiles.active=demo` ou, no Compose, o arquivo `docker-compose.demo.yml` passado com `-f` (Dúvida 8).
3. **Aviso sempre:** ao subir com o perfil, `WARN` "Perfil demo ATIVO: cria pessoas e credenciais públicas de demonstração. Não use em produção." (R004-10 CA-02), emitido no início do `DemoDataInitializer#run`, mesmo quando a carga é ignorada.
4. **Só em banco vazio:** em banco com qualquer conta ou funcionário, nada é criado e há `WARN` "Carga do perfil demo ignorada: o banco não está vazio." (R004-09 CA-03). Um banco de produção nunca está vazio depois da primeira subida (o primeiro `ADMIN` é criado nela), então ativar o perfil por engano sobre dados reais não cria credenciais conhecidas.
5. **Fora das migrations:** dados só pelo código da carga (R004-10 CA-01; `MigrationFilesTest#noMigrationInsertsEmployeesOrAccounts`).

### Ordem em relação ao primeiro `ADMIN` (Dúvida 7)
- `DemoDataInitializer implements ApplicationRunner, Ordered` com `getOrder() = 0`.
- `FirstAdminInitializer` passa a implementar `Ordered` com `getOrder() = 100` (constante `ORDER`).
- O Spring Boot executa os `ApplicationRunner` em ordem (`Ordered`/`@Order`) (**conferir** em `SpringApplication#callRunners` da versão 3.5.16).
- Banco vazio com `demo`: a carga cria o `ADMIN` de demonstração; o `FirstAdminInitializer` encontra `existsAdmin() = true` e não exige `APP_SECURITY_ADMIN_INITIAL_PASSWORD` (R004-09 CA-01; comportamento existente da R002-21 CA-03).
- Banco não vazio com `demo`: carga ignorada; o primeiro `ADMIN` segue a regra normal da 002.

### Configuração: `src/main/resources/application-demo.yaml` (Dúvidas 9 e 11)
```yaml
app:
  demo:
    # Credenciais PÚBLICAS de demonstração (seção 7.4). Nunca use este perfil em produção.
    employee-password: <valor fictício, 12 a 64 caracteres, definido na T12>
    admin-password: <valor fictício, 12 a 64 caracteres, definido na T12>
    people:
      - { name: ..., email-local-part: ..., department: Tecnologia, role: TEAM_MEMBER }
      # ... seis pessoas, tabela abaixo
```
Os dois valores de senha são escolhidos na T12, claramente fictícios (prefixo `Demo-`), cumprem o R002-18 e são copiados para o README. Uma senha para todas as pessoas e outra para o `ADMIN`, para o roteiro ficar curto (decisão do design).

`DemoProperties` (`@ConfigurationProperties("app.demo")`, record com lista de records; **conferir** o vínculo por construtor de lista de records): **sem Bean Validation nas senhas**, porque o relatório de falha de vínculo do Boot mostra o valor rejeitado; a validação fica no serviço, sem eco. `toString()` mascara as senhas.

### Dados de demonstração (Dúvida 9; nomes fictícios)

| Rótulo no roteiro | Nome | `email-local-part` | Departamento | Cargo |
|---|---|---|---|---|
| `TM-T` | Tiago Moreira | `tiago.moreira` | Tecnologia | `TEAM_MEMBER` |
| `COORD-T` | Carla Teixeira | `carla.teixeira` | Tecnologia | `COORD` |
| `MGR-T` | Marcos Tavares | `marcos.tavares` | Tecnologia | `MANAGER` |
| `TM-A` | Tânia Azevedo | `tania.azevedo` | Arquitetura | `TEAM_MEMBER` |
| `COORD-A` | Caio Almeida | `caio.almeida` | Arquitetura | `COORD` |
| `MGR-A` | Mariana Assis | `mariana.assis` | Arquitetura | `MANAGER` |
| `ADMIN` | (conta técnica, sem funcionário) | — | — | — |

Cobre R004-08 CA-01: `COORD-T` com `TM-T` no próprio departamento e `TM-A` fora dele; dois `MANAGER`.

### Logs da carga (R004-11)
`DemoDataInitializer` registra, a partir do `DemoSeedResult` (como o `FirstAdminInitializer`):
- `INFO` por pessoa: "Demo: funcional {} | {} | {} | {}" (funcional, nome, cargo, departamento);
- `INFO` "Demo: ADMIN de demonstração, funcional {}";
- nunca senha nem hash (os valores só existem em `DemoProperties`/`DemoSeedCommand`, com `toString` mascarado, e no `PasswordHasher`).

### Compose: `docker-compose.demo.yml` (Dúvida 8)
```yaml
# Sobreposição SÓ para demonstração (perfil demo, seção 7.4). Não use em produção.
# Uso: docker compose -p userapi-demo -f docker-compose.yml -f docker-compose.demo.yml up --build -d
services:
  app:
    environment:
      SPRING_PROFILES_ACTIVE: demo
```
O nome de projeto próprio (`-p userapi-demo`) dá um volume próprio (`userapi-demo_db-data`), então o banco começa vazio e não se mistura com o ambiente normal. As portas são as do arquivo base: o README avisa para parar o outro ambiente ou mudar `APP_PORT`/`DB_HOST_PORT` no `.env`. O `.env` continua exigido (usuário/senha do banco e chave do JWT); `APP_SECURITY_ADMIN_INITIAL_PASSWORD` pode ficar vazio no `demo`.

## README (R004-12, R004-13)

### Seção "Perfil demo (somente demonstração)"
1. Aviso em destaque: não é para produção; credenciais públicas.
2. Subida a partir de um clone limpo: `.env` como na seção do Compose; `docker compose -p userapi-demo -f docker-compose.yml -f docker-compose.demo.yml up --build -d`.
3. Credenciais: as duas senhas de `application-demo.yaml`.
4. Funcionais (Dúvida 6): `docker compose -p userapi-demo logs app | Select-String "Demo:"`; alternativa, se o log já não estiver disponível: `docker compose -p userapi-demo exec db psql -U <usuário> -d user_api -c "SELECT id, name, role, department FROM employees ORDER BY department, role"` e `... -c "SELECT id FROM accounts WHERE type = 'ADMIN'"`. O roteiro guarda as funcionais em variáveis do PowerShell (`$tmT`, `$coordT`, `$mgrT`, `$tmA`, `$mgrA`, `$admin`).
5. Roteiro com `curl.exe` no Windows PowerShell 5.1, com o status esperado ao lado (R004-12 CA-02):

| # | Comando | Esperado |
|---|---|---|
| 1 | Login do `ADMIN` de demonstração e de `COORD-T`, `MGR-T` | 200 (sem troca obrigatória) |
| 2 | `COORD-T`: `GET /employees` | 200, só `COORD-T` e `TM-T` |
| 3 | `COORD-T`: `GET /employees/$tmA` | 404 |
| 4 | `COORD-T`: `POST /employees` com `role=COORD` | 403 |
| 5 | `MGR-T`: `DELETE /employees/$mgrA` | 403 |
| 6 | `MGR-T`: `PATCH /employees/$tmT` com `name` novo | 200 |
| 7 | (opcional) `psql`: últimos registros de `audit_records` + `audit_record_changes` | o registro do passo 6, ator `MGR-T` |

Os corpos JSON seguem o padrão já usado no README (bytes UTF-8 em arquivo temporário, para evitar o problema de aspas do PowerShell 5.1 com `curl.exe`). O roteiro inteiro é executado num ambiente novo e a saída registrada na verification (R004-12 CA-03).

### Seção "Auditoria"
O que é auditado (cinco operações), o que cada registro guarda (ator: funcional e tipo; ação; alvo; instante UTC; campos com valor anterior e novo; redefinição só como indicação), que não guarda senha, hash nem token, que é gravado na mesma transação da operação, que tentativas negadas e `PATCH` sem mudança não geram registro, que não há endpoint (consulta direta no banco, exemplo `psql`) e, em "Limitações", que não há retenção/expurgo nem bloqueio de `UPDATE`/`DELETE` no banco (Dúvida 10).

## Segurança

| Ameaça | Mitigação |
|---|---|
| Segredo na auditoria | Tipos do domínio sem campo de segredo; `PASSWORD` sem valor por invariante e por `CHECK` no banco; teste procura a senha temporária e o hash nas colunas (R004-04) |
| Auditoria "perdida" ou órfã | Mesma transação; adaptador `MANDATORY`; `saveAndFlush`; testes com falha forçada por gatilho no banco (R004-03) |
| Registro de tentativa contra alvo invisível (vazamento por auditoria) | Gravação só depois da política e das escritas (R004-06) |
| Adulteração da auditoria pela aplicação | Porta só com `append`; nenhum código de alteração/exclusão (ArchUnit). Pelo banco: limitação aceita (Dúvida 10) |
| Credenciais `demo` em produção | Perfil desligado por padrão; ativação explícita; WARN; carga só em banco vazio; nada em migration; Compose padrão sem perfil |
| Senha `demo` em log | Validação sem eco, sem Bean Validation nas senhas, `toString` mascarado, teste com log capturado (R004-11 CA-02) |
| Duas instâncias `demo` simultâneas | Lock consultivo do primeiro `ADMIN` + verificação de vazio dentro do lock (R004-09 CA-04) |
| Dados pessoais da auditoria em log | `AuditRecord#toString` sem nome/e-mail; nenhum log novo nos serviços |

### Riscos residuais
- `application-demo.yaml` vai dentro do JAR/imagem: alguém pode ativar o perfil num banco novo de produção. Mitigação: WARN + documentação; a primeira subida sem o perfil já torna o banco não vazio.
- Auditoria sem proteção no banco contra `UPDATE`/`DELETE` (quem tem acesso ao banco pode alterá-la) — Dúvida 10; fica para a pendência da Fase 4 "usuário do banco sem superusuário".
- Crescimento sem expurgo (aceitável no volume do desafio).
- A auditoria guarda nome e e-mail (anterior e novo): dados fictícios no desafio; em produção exigiria política de privacidade (registrar em Limitações).

## Dependências novas

| Dependência | Justificativa (uma linha) |
|---|---|
| Nenhuma | JPA, Flyway, Spring Boot (perfis, `ConfigurationProperties`), Testcontainers e `OutputCaptureExtension` já estão no projeto |

## Estratégia de testes

| Tipo | O que cobre | Ferramenta |
|---|---|---|
| Unitário de domínio | `AuditRecord` (fábricas, invariantes, sem segredos, `toString`), `FieldChange`, `EmployeeSnapshot`, `Account.newDemoAccount` | JUnit 5 + AssertJ, sem Spring |
| Unitário de application | Cinco serviços: auditoria dentro da transação e depois das escritas; nada em 404/403/409/sem mudança; ator `ADMIN`. `SeedDemoDataService`: lock, vazio, contas sem troca, e-mails, funcionais distintas, sem eco de senha, sem auditoria | JUnit 5 + Mockito, `RecordingTransactionRunner`, `RecordingAuditTrail` (novo em `support/`, registra `audit@tx`), `Clock.fixed` |
| Arquitetura | `domain.audit` puro; `AuditTrail` só com `append` | ArchUnit |
| Unitário de infraestrutura | `DemoDataInitializer` (WARN sempre, logs sem senha, ordem antes do primeiro `ADMIN`), `DemoProperties#toString`, `DemoConfiguration` restrita ao perfil | JUnit 5 + `OutputCaptureExtension` |
| Arquivos | Migrations (V4 intacta, V5 sem `INSERT`, nenhuma com dados de funcionário/conta); configuração padrão sem `demo` | JUnit 5 lendo os arquivos (`MigrationFilesTest`, `DemoConfigFilesTest`) |
| Integração de persistência | V5 válida com `validate`; registro e mudanças em ordem; restrições do banco; adaptador falha sem transação | Testcontainers `postgres:17-alpine` |
| Ponta a ponta (auditoria) | R004-01, 02, 04, 05 CA-03, 06 por HTTP; R004-03 com gatilho que faz o `INSERT` em `audit_records` falhar, e com `@MockitoSpyBean` (**conferir**) no `EmployeeRepository` para forçar a colisão de e-mail na gravação | `@SpringBootTest(RANDOM_PORT)` + `AuthFixtures`/`AuthHttp` + `MutableClock` + `JdbcTemplate` |
| Ponta a ponta (`demo`) | Sem perfil; perfil em banco vazio; login sem troca; reinício; banco não vazio; duas subidas simultâneas; logs | `ProgrammaticStartup` (bancos novos no mesmo contêiner) + `OutputCaptureExtension` |
| Compose e README | `docker compose config` com e sem a sobreposição; roteiro executado num ambiente novo | Execução manual registrada na verification |

Falha forçada (R004-03 CA-01, CA-02), decisão do design: o teste cria no banco do teste uma função PL/pgSQL e um gatilho `BEFORE INSERT ON audit_records` que fazem `RAISE EXCEPTION`, executa a operação e remove o gatilho no `@AfterEach`. Exercita o adaptador real, o `flush` e o rollback do PostgreSQL, sem dublê no código principal.

### Matriz requisito → teste

| Requisito | Critérios | Testes principais | Tarefas |
|---|---|---|---|
| R004-01 | CA-01, CA-02 | `AuditTrailIT#eachAuditableOperationWritesExactlyOneRecord`, `#coordCreationRecordsActorAndReturnedId`; testes `#audits…InsideTransaction` dos cinco serviços | T03, T07 |
| R004-01 | CA-03 | `AuditTrailIT#authenticationAndQueriesWriteNoRecord` | T07 |
| R004-02 | CA-01 a CA-06 | `AuditRecordTest` (fábricas); `AuditTrailIT#recordHasActorTypeTargetAndUtcInstant`, `#patchRecordsOnlyChangedFieldsWithOldAndNew`, `#creationRecordsInitialValues`, `#deleteAndReactivateRecordStatusChange`, `#passwordResetRecordsIndicatorWithoutValues`, `#adminActorIsRecordedAsAdmin` | T01, T07 |
| R004-03 | CA-01 a CA-03 | `AuditTransactionIT#auditFailureRollsBackPatch`, `#auditFailureRollsBackPasswordReset`, `#emailCollisionOnWriteLeavesNoRecord`; `AuditTrailPersistenceAdapterIT#failsWithoutTransaction`; unitários `#auditIsLastStepInsideTransaction` | T03, T06, T08 |
| R004-04 | CA-01, CA-02 | `AuditTrailIT#auditNeverContainsTemporaryPasswordOrHash`, `#logsNeverContainSecrets` | T07 |
| R004-04 | CA-03 | `AuditRecordTest#hasNoSecretFields`, `#toStringShowsOnlyActionActorAndTarget` | T01 |
| R004-05 | CA-01 | `MigrationFilesTest#v4IsUnchangedSince02d4575`, `#v5HasNoInsert`; `UserApiApplicationIT#contextLoadsWithMigrationsAndValidate` (1 a 5) | T04, T06 |
| R004-05 | CA-02 | `ArchitectureTest#auditTrailOnlyAppends` | T05 |
| R004-05 | CA-03 | `AuditTrailIT#auditRouteDoesNotExist`; `OpenApiDocumentIT#documentsNoAuditRoute` | T07 |
| R004-06 | CA-01 a CA-03 | `AuditTrailIT#deniedAndInvalidRequestsWriteNoRecord`, `#reactivatingActiveWritesNoRecord`, `#patchWithoutChangesWritesNoRecord`; unitários dos serviços | T03, T07 |
| R004-07 | CA-01, CA-03 | `DemoProfileIT#defaultStartupCreatesNoDemoData`, `#demoOnEmptyDatabaseSeedsPeopleAndAdmin` | T15 |
| R004-07 | CA-02 | `DemoConfigFilesTest#defaultConfigurationDoesNotActivateDemo`; `docker compose config` | T14, T16 |
| R004-08 | CA-01 a CA-04 | `AccountTest#newDemoAccountDoesNotRequirePasswordChange`; `SeedDemoDataServiceTest`; `DemoProfileIT#seededDataMatchesScenario`, `#everyDemoAccountLogsInWithoutRequiredChange`, `#seedWritesNoAudit` | T09, T10, T11, T15 |
| R004-09 | CA-01 a CA-04 | `SeedDemoDataServiceTest#skipsWhenDatabaseIsNotEmpty`, `#checksEmptinessInsideAdminLock`; `DemoProfileIT#demoOnEmptyDatabaseSeedsPeopleAndAdmin` (sem senha inicial), `#restartDoesNotDuplicate`, `#nonEmptyDatabaseSkipsWithWarning`, `#concurrentStartupsSeedOnce`; `DemoDataInitializerTest#runsBeforeFirstAdminInitializer` | T11, T13, T15 |
| R004-10 | CA-01 | `MigrationFilesTest#noMigrationInsertsEmployeesOrAccounts` | T14 |
| R004-10 | CA-02 | `DemoDataInitializerTest#warnsThatDemoProfileIsActive`; `DemoProfileIT#warnsThatProfileIsActive` | T13, T15 |
| R004-10 | CA-03 | `DemoConfigFilesTest#defaultConfigurationDoesNotActivateDemo`, `#defaultConfigurationHasNoDemoPassword` | T14 |
| R004-11 | CA-01, CA-02 | `DemoDataInitializerTest#logsIdRoleAndDepartmentOfEachPerson`, `#neverLogsPasswords`; `DemoPropertiesTest#toStringMasksPasswords`; `DemoProfileIT#logsShowIdsAndNeverPasswordsOrHashes` | T12, T13, T15 |
| R004-12 | CA-01 a CA-03 | Revisão do README; roteiro executado num ambiente novo (verification) | T17, T18 |
| R004-13 | CA-01 | Revisão do README | T17 |
| R004-14 | CA-01 a CA-03 | `.\mvnw.cmd verify` com os `*IT` acima, unitários e ArchUnit | T08, T15, T19 |

## Impacto no código e nos testes existentes

Mudanças exigidas por requisitos desta spec (comportamento novo, não enfraquecimento). Nenhuma asserção existente é removida; o que muda fica registrado na `verification.md`.

| Código/teste existente | Mudança | Motivo |
|---|---|---|
| `RegisterEmployeeService`, `UpdateEmployeeService`, `DeactivateEmployeeService`, `ReactivateEmployeeService`, `ResetEmployeePasswordService` | Construtor recebe `AuditTrail`; `append` como último passo da transação | R004-01, R004-03 |
| `*ServiceTest` desses cinco serviços (da 003) | Construtor com `RecordingAuditTrail` ou mock; asserções existentes mantidas; testes novos de auditoria | R004-01 |
| `UseCaseConfiguration` | Passa o `AuditTrail` aos cinco serviços | R004-01 |
| `FirstAdminInitializer` | Implementa `Ordered` (`ORDER = 100`); comportamento igual | R004-09 (Dúvida 7) |
| `AccountRepository`, `EmployeeRepository` e adaptadores | Método `existsAny()` | R004-09 |
| `UserApiApplicationIT#contextLoadsWithMigrationsAndValidate` | Versões 1 a 5 | V5 |
| `MigrationUpgradeIT` | Conferir que o alvo continua fixo (como ajustado na 003); sem remover asserções | V5 |
| `MigrationFilesTest` | Métodos novos (V4 intacta, V5 sem `INSERT`, nenhuma migration com dados de funcionário/conta) | R004-05, R004-10 |
| ITs da 003 que executam operações auditáveis (`AuthorizationMatrixIT`, `EmployeeOperationsIT`, `EmployeeAccountIT`) | Nenhuma mudança esperada: passam a gerar linhas em `audit_records`, que não são verificadas por eles | — |
| `README.md`, `docs/api/user-api.insomnia.json` | README ganha "Perfil demo" e "Auditoria"; Insomnia sem mudança (nenhuma rota nova) | R004-12, R004-13 |

## Decisões internas
- Domínio da auditoria em `domain.audit`, com registro imutável e fábricas por ação; `EmployeeSnapshot` para a foto "antes".
- Criação e reativação sem item `PASSWORD`; só a redefinição o tem.
- Tabela filha `audit_record_changes` em vez de `jsonb`; sem chave estrangeira para ator e alvo; índice por alvo.
- Adaptador com `Propagation.MANDATORY` e `saveAndFlush`.
- Falha forçada nos ITs por gatilho PL/pgSQL criado e removido pelo teste.
- `AuditRecord#toString` sem nome/e-mail.
- Carga do `demo` na application (`SeedDemoDataService`), com o mesmo lock consultivo do primeiro `ADMIN` e até 3 transações em colisão de chave.
- Uma senha para os funcionários de demonstração e outra para o `ADMIN` de demonstração.
- `Account.newDemoAccount` como única fábrica sem troca obrigatória.
- Ordem dos runners por `Ordered` (0 para a carga, 100 para o primeiro `ADMIN`).
- Sem Bean Validation nas senhas do `DemoProperties` (evita eco do valor no relatório de falha do Boot).
- Sem ADR novo.

## Dúvidas
| # | Dúvida | Opções | Recomendação | Resposta |
|---|---|---|---|---|
| 1 | **O que é "banco vazio" para a carga do `demo`.** O R004-09 diz "sem nenhuma conta"; um banco antigo (antes da 002) pode ter funcionários sem conta. | A) Sem contas **e** sem funcionários. B) Só sem contas (texto literal do R004-09). | **A.** Evita misturar demonstração com registros existentes e colisão de e-mail na carga. Se aprovada, o R004-09 CA-01/CA-03 passa a dizer "sem contas nem funcionários" (ajuste de texto no requirements). | Recomendação (usuário, 01/12/2026) |
| 2 | **Registro da reativação.** A reativação também emite senha temporária. | A) Só `STATUS` (texto literal do R004-02 CA-04). B) `STATUS` + `PASSWORD` sem valor. | **A.** A ação `EMPLOYEE_REACTIVATED` já implica a senha nova (README explica); mantém o CA-04 literal. | Recomendação (usuário, 01/12/2026) |
| 3 | **Evidência do roteiro do README (R004-12 CA-03).** | A) Execução manual dos comandos do README, saída colada na verification. B) Script `scripts/demo-walkthrough.ps1` que roda o roteiro e compara os status. | **A.** Sem código novo a manter; o roteiro é curto. B dá evidência repetível, se o prazo permitir. | Recomendação (usuário, 01/12/2026) |
