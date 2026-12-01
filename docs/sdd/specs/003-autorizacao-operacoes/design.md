# 003 — Autorização e operações sobre funcionários (Fase 3): design

- **Status:** Aprovado pelo usuário em 01/12/2026 (opção A nas 8 dúvidas do requirements e nas 3 do design)
- **Requisitos:** `requirements.md` desta pasta (rascunho de 30/11/2026, 22 requisitos)
- **ADR relacionado:** `docs/adr/0003-politica-de-autorizacao-e-alcance-na-consulta.md` (status "Proposto")

Convenções:
- **"conferir"**: o item (classe, anotação ou comportamento de biblioteca) deve ser confirmado na documentação oficial da versão em uso (Spring Boot 3.5.16, Spring Security 6.5.11 e o Jackson do BOM) **antes** de ser usado. Se não existir como descrito, o design é ajustado, com aprovação, antes do código.
- **"a confirmar"**: valor que o orquestrador obtém do repositório (por exemplo, um hash de commit).
- "Decisão do design" marca escolhas internas e reversíveis. Nada aqui é decisão do usuário.
- Pacote base `com.user.userapi` (abreviado `…`).

## Respostas assumidas das dúvidas do requirements

O design assume a **opção A** (recomendação) das 8 dúvidas do requirements. Se o usuário escolher outra, os pontos abaixo mudam.

| Dúvida | Resposta assumida | Onde impacta neste design |
|---|---|---|
| 1 | `PATCH` 200 com o registro; `POST` 201, reativação 200 e redefinição 200 com o registro + senha temporária, no mesmo formato | "Contratos da API" (`EmployeeWithTemporaryPasswordResponse`); `UpdateEmployeeUseCase` devolve `Employee`; T14, T16 |
| 2 | 400 de formato antes de 404/403 | "Ordem dos passos" (passo 0 no adaptador web); `EmployeeControllerPatchTest#validationRunsBeforeUseCase`; T16 |
| 3 | `PATCH {}` → 400 | `UpdateEmployeeRequest#hasNoFields` + `EmptyUpdateRequestException`; T15 |
| 4 | Valores todos iguais: exige permissão de alterar o alvo (403 se não puder); senão 200 sem mudar data nem versão | `EmployeeAccessPolicy#decideUpdate` (regra "pode editar o alvo" antes dos campos); `UpdateEmployeeService` não grava sem mudança; T03, T09 |
| 5 | Mudança de cargo/departamento não revoga sessões | `UpdateEmployeeService` sem chamada ao `SessionRepository`; R003-15 garantido pelo `LoadAuthenticatedUserService` existente; T09, T21 |
| 6 | Redefinição e reativação zeram tentativas e removem bloqueio | `Account#resetPassword`; T02, T11 |
| 7 | 403 do `PATCH` com texto genérico | Texto único do 403 da política; T14 |
| 8 | Registro sem conta é inconsistência (500 genérico, nada gravado); volume do sandbox recriado com aprovação própria | `EmployeeAccountMissingException` na reativação e na redefinição; T11, T21, T22 |

## Visão geral

```
HTTP ──► Spring Security (só autentica e exige PASSWORD_OK; sem regra de cargo)
     ──► EmployeeController (@AuthenticationPrincipal AuthenticatedUser; Bean Validation = 400)
     ──► caso de uso (application) ──► carrega o alvo ──► EmployeeAccessPolicy (domínio puro)
                                                          ├─ NOT_VISIBLE → 404
                                                          ├─ FORBIDDEN   → 403
                                                          └─ ALLOWED     → unicidade/estado (409) → grava
GET /employees ──► EmployeeAccessPolicy.listingScope(ator, status) ──► ListingScope (dado puro)
              ──► EmployeeSpecifications (filtros AND alcance) ──► COUNT e página no PostgreSQL
```

O ator chega ao caso de uso como `AuthenticatedUser`, relido do banco a cada requisição pela spec 002 (R002-14). Por isso cargo e departamento usados pela política são sempre os atuais (R003-01 CA-04, R003-15), sem revogar sessões (Dúvida 5).

## Pacotes

```
…domain.employee          Employee (novos métodos com intenção), EmployeeUpdate, EmployeeField,
                          EmployeeAlreadyActiveException
…domain.account           Account#resetPassword; RevocationReason.PASSWORD_RESET
…domain.authorization     Actor, AccessDecision, ListingScope, EmployeeAccessPolicy        (novo, Java puro)
…application.account      TemporaryPassword; AuthenticatedUser#actor()
    port.out              TemporaryPasswordGenerator                                       (nova porta)
…application.employee     UpdateEmployeeCommand, EmployeeWithTemporaryPassword, AccessDecisions,
                          EmployeeOperationForbiddenException, EmployeeAccountMissingException
    port.in               GetEmployeeUseCase, UpdateEmployeeUseCase, ReactivateEmployeeUseCase,
                          ResetEmployeePasswordUseCase (novas); List/Register/Deactivate (assinaturas novas)
    port.out              EmployeeRepository#search(criteria, scope, page) (assinatura nova)
    service               GetEmployeeService, UpdateEmployeeService, ReactivateEmployeeService,
                          ResetEmployeePasswordService (novos); List/Register/Deactivate (alterados)
…adapter.in.web           EmployeeController (4 rotas novas), UpdateEmployeeRequest,
                          EmployeeWithTemporaryPasswordResponse, EmptyUpdateRequestException,
                          ApiExceptionHandler (handlers novos)
…adapter.in.web.validation TextPatterns (recebe NO_CONTROL_CHARACTERS)
…adapter.out.persistence  EmployeeSpecifications (alcance), EmployeePersistenceAdapter (search, update)
…adapter.out.security     SecureRandomTemporaryPasswordGenerator
…infrastructure           UseCaseConfiguration (beans novos); SecurityConfiguration sem mudança
src/main/resources/db/migration/V4__add_password_reset_revocation_reason.sql
```

## Modelo de domínio

### `Employee` — métodos com intenção (R003-08 a R003-12)
Os campos `name`, `email`, `department` e `role` deixam de ser `final` (continuam privados, sem setters). Métodos novos, todos exigem `now` não nulo, atualizam `updatedAt` e recusam funcionário inativo com `EmployeeAlreadyInactiveException` (defesa; a application nunca chega a chamá-los sobre inativo):
- `rename(String name, Instant now)`: mesma validação do cadastro (`validName`: 2 a 100 após `strip`, sem `\p{Cc}`).
- `changeEmail(Email email, Instant now)`.
- `transferTo(Department department, Instant now)`.
- `changeRole(Role role, Instant now)`.
- `reactivate(Instant now)`: `INACTIVE` → `ACTIVE`; se já ativo, `EmployeeAlreadyActiveException` (409). Não usa a checagem de inativo acima.
- `Set<EmployeeField> changedFields(EmployeeUpdate update)`: consulta pura; devolve só os campos enviados **e** diferentes do atual. Comparação: nome após `strip` (o mesmo que seria gravado), e-mail pelo valor já normalizado (`Email` sempre normalizado), departamento por igualdade de `Department`, cargo por igualdade de enum (R003-10 CA-02 a CA-04).

**`EmployeeUpdate`** (record): `String name`, `Email email`, `Department department`, `Role role`; `null` = campo não enviado. Invariante: ao menos um não nulo (`InvalidEmployeeDataException`; defesa, porque o `{}` já é recusado na web).
**`EmployeeField`** (enum): `NAME`, `EMAIL`, `DEPARTMENT`, `ROLE`.
**`EmployeeAlreadyActiveException`** estende `DomainException`.

A application aplica só os campos de `changedFields`, chamando o método com intenção de cada um, **depois** da política. Assim um campo proibido nunca deixa alteração parcial (R003-10 CA-01).

### `Account` — R003-07, R003-12, R003-13
- `static Account newEmployeeAccount(EmployeeId id, PasswordHash temporaryHash, Instant now)` **substitui** a fábrica sem senha: `EMPLOYEE`, hash da senha temporária, troca obrigatória, 0 tentativas (R003-07 CA-05). A fábrica antiga deixa de ter uso e é removida (ver "Impacto nos testes").
- `void resetPassword(PasswordHash temporaryHash, Instant now)`: grava o hash, **liga** a troca obrigatória, zera tentativas e remove o bloqueio (Dúvida 6). Funciona também em conta sem senha utilizável (contas criadas na 002, R003-14 CA-03).
- `RevocationReason.PASSWORD_RESET` (novo valor; exige a V4).

### Política de autorização (`…domain.authorization`) — R003-01, R003-02, R003-06, R003-09 a R003-12, R003-16, R003-17

Java puro: depende só de `domain.employee` e da JDK. Sem estado; métodos estáticos (como `PasswordPolicy`). **Única fonte** das regras de cargo e departamento.

**`Actor`** (record): `EmployeeId id`, `boolean admin`, `Role role`, `Department department` (os dois últimos nulos só para o `ADMIN`). Fábricas `Actor.admin(EmployeeId)` e `Actor.employee(EmployeeId, Role, Department)`; `boolean isSelf(Employee target)`.

**`AccessDecision`** (enum): `ALLOWED`, `NOT_VISIBLE` (→ 404), `FORBIDDEN` (→ 403).

**`ListingScope`** (record): `EmployeeId self` (pode ser nulo), `Set<Role> roles` (cópia imutável, pode ser vazio), `Department department` (nulo = qualquer). Significado: `id = self OU (role ∈ roles E (department nulo OU department = d))`. `boolean includes(Employee)` implementa exatamente esse predicado em memória; é a mesma regra que a `Specification` traduz para SQL. `boolean isEmpty()`: sem `self` e sem `roles`.

**Dois alcances base** (seção 5; o alcance por departamento vale só para o COORD):

| Ator | `visibleScope` (consultar ativos) | `manageableScope` (gerenciar outras pessoas) |
|---|---|---|
| `TEAM_MEMBER` | `self` | vazio |
| `COORD` de *d* | `self` + `{TEAM_MEMBER}` em *d* | `{TEAM_MEMBER}` em *d* |
| `MANAGER` | `self` + todos os cargos | `{TEAM_MEMBER, COORD}` |
| `ADMIN` | todos os cargos | todos os cargos |

Regras derivadas (todas em `EmployeeAccessPolicy`):
- `canView(actor, target)` = `target.isActive() && visibleScope(actor).includes(target)`.
- `canManage(actor, target)` = `!actor.isSelf(target) && manageableScope(actor).includes(target)` (independe da situação; usado na reativação de inativos).
- `ListingScope listingScope(Actor, EmployeeStatus status)` = `ACTIVE` → `visibleScope`; `INACTIVE` → `manageableScope` (inativos só para quem os gerencia; R003-02 CA-05, R003-04 CA-04). O `self` nunca entra no alcance de inativos (quem está autenticado está ativo).

Decisões por operação:

```
decideView(actor, target):          canView ? ALLOWED : NOT_VISIBLE
decideDeactivate / decidePasswordReset(actor, target):
    !canView → NOT_VISIBLE; canManage → ALLOWED; senão FORBIDDEN      (si mesmo: FORBIDDEN)
decideReactivate(actor, target):
    target ativo:   !canView → NOT_VISIBLE; canManage → ALLOWED (a application responde 409); senão FORBIDDEN
    target inativo: canManage → ALLOWED; senão NOT_VISIBLE
decideCreate(actor, role, department):
    ADMIN → ALLOWED; MANAGER → role ≠ MANAGER; COORD → role = TEAM_MEMBER e department = actor.department;
    TEAM_MEMBER → FORBIDDEN                                            (nunca NOT_VISIBLE)
decideUpdate(actor, target, EmployeeUpdate update):
    !canView → NOT_VISIBLE
    changed = target.changedFields(update)
    si mesmo:
        actor.role = TEAM_MEMBER → FORBIDDEN            (não edita nada de si; vale também sem mudança: Dúvida 4)
        ROLE ∈ changed → FORBIDDEN                       (o próprio cargo é sempre proibido)
        DEPARTMENT ∈ changed e actor.role ≠ MANAGER → FORBIDDEN
        → ALLOWED                                        (nome e e-mail: COORD e MANAGER)
    outra pessoa:
        !canManage → FORBIDDEN                           (vale também sem mudança: Dúvida 4)
        DEPARTMENT ∈ changed e !(admin ou MANAGER) → FORBIDDEN
        ROLE ∈ changed e !canAssignRole(actor, target.role, update.role) → FORBIDDEN
        → ALLOWED
canAssignRole(actor, atual, novo) = admin ou (MANAGER e atual ≠ MANAGER e novo ≠ MANAGER)
```

Valor igual ao atual não está em `changed`, então nunca gera 403 por campo (R003-10 CA-03, CA-04), mas a operação continua exigindo poder editar o alvo (Dúvida 4). Um único campo proibido devolve `FORBIDDEN` para a requisição inteira (R003-10 CA-01).

O `ADMIN` não é `Employee`: sua funcional nunca é encontrada em `employees`, então toda rota `/employees/{id}` sobre ela responde 404 antes da política (R003-16 CA-01, CA-02).

## Casos de uso e portas

| Caso de uso | Porta de entrada | Portas de saída |
|---|---|---|
| Consultar por id (R003-05) | `GetEmployeeUseCase#get(AuthenticatedUser, String id): Employee` | `EmployeeRepository` |
| Listar (R003-04) | `ListEmployeesUseCase#list(AuthenticatedUser, EmployeeSearchCriteria, PageQuery): PageResult<Employee>` | `EmployeeRepository` |
| Cadastrar (R003-06, R003-07) | `RegisterEmployeeUseCase#register(AuthenticatedUser, RegisterEmployeeCommand): EmployeeWithTemporaryPassword` | `EmployeeRepository`, `AccountRepository`, `DepartmentRepository`, `EmployeeIdGenerator`, `TemporaryPasswordGenerator`, `PasswordHasher`, `TransactionRunner`, `Clock` |
| Alterar (R003-08 a R003-10) | `UpdateEmployeeUseCase#update(AuthenticatedUser, String id, UpdateEmployeeCommand): Employee` | `EmployeeRepository`, `DepartmentRepository`, `TransactionRunner`, `Clock` |
| Excluir (R003-11) | `DeactivateEmployeeUseCase#deactivate(AuthenticatedUser, String id)` | como na 002 |
| Reativar (R003-12) | `ReactivateEmployeeUseCase#reactivate(AuthenticatedUser, String id): EmployeeWithTemporaryPassword` | `EmployeeRepository`, `AccountRepository`, `TemporaryPasswordGenerator`, `PasswordHasher`, `TransactionRunner`, `Clock` |
| Redefinir senha (R003-13) | `ResetEmployeePasswordUseCase#resetPassword(AuthenticatedUser, String id): EmployeeWithTemporaryPassword` | `EmployeeRepository`, `AccountRepository`, `SessionRepository`, `TemporaryPasswordGenerator`, `PasswordHasher`, `TransactionRunner`, `Clock` |

Apoio na application:
- `AuthenticatedUser#actor()`: `ADMIN` → `Actor.admin(accountId)`; `EMPLOYEE` → `Actor.employee(accountId, role, department)`.
- `AccessDecisions.enforce(AccessDecision)`: `NOT_VISIBLE` → `EmployeeNotFoundException` (o mesmo 404 de inexistente); `FORBIDDEN` → `EmployeeOperationForbiddenException`; `ALLOWED` → nada.
- `UpdateEmployeeCommand(String name, String email, String department, Role role)`: nulos = não enviados. O serviço converte em `EmployeeUpdate` (`Email.of(raw, domínio)`, `new Department(...)`).
- `TemporaryPassword(String value)`: valida `PasswordPolicy.violationsOf(value).isEmpty()` (senão `IllegalStateException` sem o valor); `toString()` → `TemporaryPassword[***]`.
- `EmployeeWithTemporaryPassword(Employee employee, TemporaryPassword temporaryPassword)`: `toString()` mascarado.
- `EmployeeOperationForbiddenException` (403), `EmployeeAccountMissingException` (inconsistência, 500 genérico; mensagem fixa sem dado sensível).
- Porta nova `TemporaryPasswordGenerator#generate(): TemporaryPassword` (em `application.account.port.out`).

### Ordem dos passos por operação (R003-03)

Passo 0, comum a todas: Bean Validation e leitura do JSON no adaptador web (400), sem chamar o caso de uso (Dúvida 2). Funcional com formato inválido → 404 no caso de uso, antes de qualquer consulta.

| Operação | Transação | Passos |
|---|---|---|
| `GET /employees/{id}` | não | `findById` → ausente ou inativo → 404 → `decideView` → 404 se não visível → 200 |
| `GET /employees` | não | `scope = listingScope(actor, criteria.status())` → `search(criteria, scope, page)` |
| `POST /employees` | por tentativa (como na 002) | departamento existe (400, validação) → `decideCreate` (403) → `existsByEmail` (409) → `generate()` + `hash()` **uma vez**, fora da transação → laço de funcional: `saveNew` + `accountRepository.insert(newEmployeeAccount(id, hash, now))` |
| `PATCH /employees/{id}` | sim | `findById` → 404 se ausente/inativo → `decideUpdate` (404/403) → departamento novo existe (400; defesa, a web já valida) → se `EMAIL ∈ changed` e `existsByEmail` → 409 → sem mudanças: devolve o registro sem gravar (data e versão intactas; Dúvida 4) → aplica `rename`/`changeEmail`/`transferTo`/`changeRole` só nos campos mudados → `update` (versão → 409) |
| `DELETE /employees/{id}` | sim | `findById` → 404 → `decideDeactivate` (404/403) → `deactivate` → `update` → `revokeAllActiveByAccount(EMPLOYEE_DEACTIVATED)` |
| `POST /employees/{id}/reactivate` | sim | `findByIdForUpdate` do **funcionário** (qualquer situação; decisão do usuário em 01/12/2026, achado E1: mesma ordem de travas da redefinição, funcionário → conta, para evitar deadlock) → 404 → `decideReactivate` (404/403) → ativo → 409 (`EmployeeAlreadyActiveException`) → `findByIdForUpdate` da conta → ausente → `EmployeeAccountMissingException` (500, nada gravado) → `generate()` + `hash()` → `employee.reactivate` → `update` (versão → 409) → `account.resetPassword` → `accountRepository.update` |
| `POST /employees/{id}/password-reset` | sim | `findByIdForUpdate` do **funcionário** (`PESSIMISTIC_WRITE`; decisão do usuário em 01/12/2026, achado S1 da revisão de segurança) → 404 se ausente/inativo → `decidePasswordReset` (404/403; si mesmo → 403) → `findByIdForUpdate` da conta → ausente → 500 → `generate()` + `hash()` → `account.resetPassword` → `update` → `revokeAllActiveByAccount(alvo, PASSWORD_RESET)` |

Notas:
- **Trava do alvo na redefinição (decisão do usuário em 01/12/2026, revisão de segurança S1):** a redefinição não grava o funcionário, então a versão otimista não detecta um PATCH (mudança de cargo ou departamento) ou um `DELETE` concorrente. Por isso o alvo é lido com `EmployeeRepository#findByIdForUpdate` (`PESSIMISTIC_WRITE`) dentro da transação: a política decide sobre o estado confirmado, e uma alteração concorrente espera o commit ou é vista antes da decisão. Teste: `ResetEmployeePasswordServiceTest#readsTargetWithLockInsideTransaction` e `EmployeePersistenceAdapterIT#findByIdForUpdateLocksRow`.
- **Sem efeito em erro (R003-03 CA-06):** toda exceção dentro do `TransactionRunner` desfaz a transação; as verificações acontecem antes de qualquer escrita. Diferente do login, aqui não há gravação que precise sobreviver a um erro, então não se usa o padrão "grava e depois lança".
- **BCrypt depois da autorização** (reativação e redefinição): o hash (custo 10, cerca de 0,1 s) só é calculado depois de 404/403/409, com a linha da conta travada. Evita gastar CPU com requisições negadas. **Decisão do design.** No cadastro, o hash é calculado fora da transação, depois da política e do e-mail.
- **Reativações simultâneas (R003-12 CA-09):** as duas leem o funcionário inativo com a mesma versão; a segunda a gravar recebe colisão de versão (`EmployeeConcurrentUpdateException`, 409) ou, se ler depois do commit da primeira, vê o registro ativo (409). Em ambos os casos a transação perdedora é desfeita, inclusive a senha da conta.
- **Redefinição revoga só as sessões do alvo** (R003-13 CA-03, CA-07): o alvo nunca é o ator (si mesmo → 403).
- **Mudança de cargo/departamento:** nenhuma revogação (Dúvida 5).

### Alterações nos serviços existentes
- `ListEmployeesService`: recebe o ator e calcula o alcance; continua sem transação.
- `RegisterEmployeeService`: ganha `TemporaryPasswordGenerator` e `PasswordHasher` no construtor; o comentário "Fase 3" vira a chamada à política; devolve `EmployeeWithTemporaryPassword`.
- `DeactivateEmployeeService`: recebe o ator; a política entra entre o carregamento e a escrita (o comentário "Fase 3" sai).

## Contratos da API

Todos os erros em `application/problem+json` (padrão existente). Todas as rotas exigem Bearer com `PASSWORD_OK` (401 sem autenticação válida; 403 de troca obrigatória da 002, R002-19), sem mudança no `SecurityConfiguration`.

| Método e rota | Requisição | Respostas |
|---|---|---|
| `GET /employees` | filtros e paginação da 001 | **200** array + cabeçalhos; alcance aplicado (R003-04) |
| `GET /employees/{id}` | — | **200** `EmployeeResponse`; **404** inexistente, formato inválido, inativo, não visível ou do `ADMIN` |
| `POST /employees` | `CreateEmployeeRequest` (sem mudança) | **201** + `Location` + `EmployeeWithTemporaryPasswordResponse` + `Cache-Control: no-store`; **400**; **403** criação proibida; **409** e-mail já cadastrado (só se permitido) |
| `PATCH /employees/{id}` | `application/json`, `UpdateEmployeeRequest` | **200** `EmployeeResponse` atualizado; **400** formato, campo desconhecido, `id`, `status`, `null`, `{}`; **403** proibido; **404**; **409** e-mail já cadastrado ou colisão de versão |
| `DELETE /employees/{id}` | — | **204**; **403** (si mesmo ou não gerencia); **404**; **409** colisão de versão |
| `POST /employees/{id}/reactivate` | sem corpo (ignorado) | **200** `EmployeeWithTemporaryPasswordResponse` + `no-store`; **403**; **404**; **409** já ativo ou colisão de versão |
| `POST /employees/{id}/password-reset` | sem corpo (ignorado) | **200** `EmployeeWithTemporaryPasswordResponse` + `no-store`; **403**; **404** |

**`EmployeeWithTemporaryPasswordResponse`** (Dúvida 1; formato plano, ver Dúvida nova 1): os seis campos de `EmployeeResponse` + `temporaryPassword`. `toString()` mascara a senha.

```json
{
  "id": "123456789",
  "name": "Ana Souza",
  "email": "ana.souza@itau-unibanco.com.br",
  "department": "Tecnologia",
  "role": "TEAM_MEMBER",
  "status": "ACTIVE",
  "temporaryPassword": "q3YpX7mK2bN9vR4tL8wZ"
}
```
(exemplo fictício; o OpenAPI usa um valor claramente fictício.)

**`UpdateEmployeeRequest`** (classe, não record — conferido na T15 em 01/12/2026 no jackson-databind 2.21.4: num record, `@JsonSetter(nulls = Nulls.FAIL)` também recusa o campo **ausente**, porque o construtor recebe `null`; a classe usa construtor sem argumentos com `@JsonCreator` e setters privados com `Nulls.FAIL`, que só rodam para campo presente; o `strip` fica nos setters e o vazio é `hasNoFields()`, para o Jackson não ver uma propriedade `empty`; contrato HTTP inalterado): `name`, `email`, `department`, `role`, todos `String` opcionais, com as mesmas regras do `CreateEmployeeRequest` exceto `@NotBlank` (ausente é permitido): tamanho, `@Pattern(TextPatterns.NO_CONTROL_CHARACTERS)`, `@Email` + `@CorporateEmail`, `@KnownDepartment`, `@Pattern("TEAM_MEMBER|COORD|MANAGER")` (logo `role=ADMIN` → 400, R003-16 CA-03). Texto presente mas em branco → 400 com a mesma mensagem de "obrigatório" do cadastro (`@Pattern("(?s).*\\S.*")`). Construtor compacto faz `strip` de `name` e `email`, como no cadastro.
- **`null` explícito → 400:** `@JsonSetter(nulls = Nulls.FAIL)` em cada componente (**conferir** suporte em componentes de record no Jackson do BOM). O `ApiExceptionHandler` reconhece a `InvalidNullException` (**conferir** o nome da classe) na causa da `HttpMessageNotReadableException` e responde 400 com `errors` = [{campo, "O valor não pode ser nulo."}]. Alternativa, se o Jackson não suportar: o design é ajustado (com aprovação) para receber `JsonNode`.
- Campo desconhecido, `id` e `status` → 400 pelo `fail-on-unknown-properties` global (existente).
- `{}` → `isEmpty()` verdadeiro → o controller lança `EmptyUpdateRequestException` (adaptador web) → 400 sem `errors`, `detail` "Informe ao menos um dos campos: name, email, department ou role." (Dúvida 3). Validação de entrada, não regra de negócio.

Textos novos (constantes do `ApiExceptionHandler`):

| Situação | Status | `title` | `detail` |
|---|---|---|---|
| Política nega (`EmployeeOperationForbiddenException`) | 403 | "Acesso negado" | "Você não tem permissão para esta operação." (Dúvida 7; distinto do 403 de troca obrigatória) |
| Reativação de ativo (`EmployeeAlreadyActiveException`) | 409 | "Conflito" | "O funcionário já está ativo." |
| `PATCH {}` | 400 | "Requisição inválida" | "Informe ao menos um dos campos: name, email, department ou role." |
| `null` em campo do `PATCH` | 400 | "Requisição inválida" | "Um ou mais campos são inválidos." + `errors` |
| Inexistente, inativo, não visível, `ADMIN` | 404 | existente: "Recurso não encontrado" | existente: "Funcionário não encontrado." (o mesmo handler para todos, R003-19 CA-02) |
| E-mail em uso / colisão de versão | 409 | existentes | existentes |
| `EmployeeAccountMissingException` | 500 | genérico existente | genérico existente |

`Cache-Control: no-store` com `ResponseEntity...cacheControl(CacheControl.noStore())` nas três respostas com senha (o mesmo usado no `AuthController`; R003-18 CA-01).

`EmployeeController` recebe o ator com `@AuthenticationPrincipal AuthenticatedUser actor` (já usado pelo `AuthController`) e só repassa ao caso de uso. Nenhuma leitura de `role()`/`department()` do ator fora da application (ArchUnit, R003-01 CA-03).

`NO_CONTROL_CHARACTERS` sai do `EmployeeController` para `adapter.in.web.validation.TextPatterns` (entrada herdada), usado pelo `CreateEmployeeRequest`, pelo `UpdateEmployeeRequest` e pelos filtros da listagem.

## Dados

### Migration `V4__add_password_reset_revocation_reason.sql`
V1, V2 e V3 não são editadas. Nenhum `INSERT`.

```sql
ALTER TABLE sessions DROP CONSTRAINT ck_sessions_revocation_reason;
ALTER TABLE sessions ADD CONSTRAINT ck_sessions_revocation_reason CHECK (revocation_reason IS NULL OR revocation_reason IN
    ('LOGOUT', 'PASSWORD_CHANGED', 'REFRESH_REUSE', 'ACCOUNT_LOCKED', 'EMPLOYEE_DEACTIVATED', 'PASSWORD_RESET'));
```

Nenhuma coluna nova: a senha temporária usa `accounts.password_hash` e `password_change_required`; a reativação usa `employees.status`.

### Alcance na consulta (R003-04)
- `EmployeeRepository#search(EmployeeSearchCriteria, ListingScope, PageQuery)`.
- `EmployeeSpecifications.matching(criteria, scope)`: `AND` dos filtros da 001 com o predicado do alcance:
  - `self` → `id = :self`; `roles` não vazio → `role IN (:roles)` e, se houver, `department = :d`; os dois juntos com `OR`; alcance vazio → `cb.disjunction()` (sempre falso, total 0).
- A **mesma** `Specification` vai para `findAll(spec, pageRequest)` e para o `count(spec)` do atalho de página enorme (R001-10 CA-06), então o total e o `Link` contam só o alcance (R003-04 CA-06, CA-07). Filtros só se somam com `AND`: nunca ampliam o alcance (CA-05).
- CA-08 (alcance na consulta, antes da paginação): comprovado no PostgreSQL pelos totais e páginas sem lacunas do CA-06/CA-07 (um filtro em memória depois do `LIMIT` daria totais e páginas errados) e por teste unitário do adaptador que confere que página e contagem recebem a especificação com alcance.
- Sem índice novo: o volume do desafio não exige.

### `EmployeePersistenceAdapter#update`
Passa a traduzir violação de `uk_employees_email` em `EmailAlreadyInUseException` (corrida entre o `existsByEmail` e a gravação no `PATCH`), além da colisão de versão já existente.

## Segurança

### Senha temporária (R003-07, R003-18)
- **Geração:** `adapter.out.security.SecureRandomTemporaryPasswordGenerator`: 20 caracteres de `[A-Za-z0-9]` com `SecureRandom#nextInt(62)` (distribuição uniforme), cerca de 119 bits; cumpre o R002-18 (12 a 64 caracteres, 20 bytes). Decisão interna do requirements.
- **Armazenamento:** só o hash BCrypt (`PasswordHasher`, custo 10) em `accounts.password_hash`.
- **Entrega única:** só no corpo da resposta de sucesso de `POST /employees`, `reactivate` e `password-reset`, com `no-store`. Nenhuma outra rota a devolve (as demais usam `EmployeeResponse`).
- **Troca obrigatória:** `password_change_required = true`; o R002-19 já limita o usuário a trocar a senha ou sair.
- **Nunca em log, Problem Details ou `toString`:** `TemporaryPassword`, `EmployeeWithTemporaryPassword` e `EmployeeWithTemporaryPasswordResponse` com `toString()` mascarado; nenhuma exceção carrega o valor; nenhum log novo nestes fluxos. O 500 genérico continua registrando só método e caminho.

### Ameaças consideradas
| Ameaça | Mitigação |
|---|---|
| Enumeração de funcionais por diferença 403/404 | Não visível = inexistente (mesmo handler, mesmo corpo); 403 só para alvo visível (R003-19 CA-02) |
| Revelar e-mail de registro oculto | Política antes da unicidade no `POST` e no `PATCH` (R003-03 CA-03 a CA-05) |
| Vazamento por totais e paginação | Alcance dentro da `Specification` usada na página e na contagem |
| Filtros que ampliam o alcance | Filtros combinados com `AND` ao alcance |
| Cargo/departamento antigos no token | Política usa o `AuthenticatedUser` relido do banco (R002-14) |
| Escalada pelo `PATCH` (próprio cargo, promover a MANAGER, alteração parcial) | `decideUpdate` campo a campo, tudo ou nada |
| Senha temporária exposta | Entrega única, `no-store`, hash BCrypt, `toString` mascarado |
| Sessões do alvo após redefinição | Revogação de todas na mesma transação (`PASSWORD_RESET`) |
| Verificação de cargo espalhada | ArchUnit proíbe adaptadores e infraestrutura de lerem `role()`/`department()` do ator e de usarem a política |
| Custo de BCrypt em requisição negada | Hash só depois da autorização |

### Riscos residuais
- Duas redefinições simultâneas da mesma conta: o lock da conta as serializa; as duas respondem 200 e só a última senha vale (ver Dúvida nova 3).
- A senha temporária trafega na resposta: depende de TLS na frente da aplicação (limitação do README, como os tokens no ADR 0002).
- Registros de sandbox sem conta respondem 500 na reativação e na redefinição (Dúvida 8).

## Dependências novas

| Dependência | Justificativa (uma linha) |
|---|---|
| Nenhuma | `SecureRandom` (JDK), Jackson, Bean Validation, Spring Data JPA e Spring Security já estão no projeto |

## Estratégia de testes

| Tipo | O que cobre | Ferramenta |
|---|---|---|
| Unitário de domínio | `Employee` (métodos com intenção, `changedFields`, reativação), `EmployeeUpdate`, `Account#resetPassword` e nova fábrica, `ListingScope#includes`, `EmployeeAccessPolicy` por regra e pela **matriz do R003-17** | JUnit 5 + AssertJ, `@ParameterizedTest`/`@CsvSource`, sem Spring |
| Unitário de application | Os sete serviços: ordem 404 → 403 → 409, nada gravado em erro, hash só depois da autorização, revogação na redefinição, sem gravação quando não há mudança, conta ausente | JUnit 5 + Mockito, `RecordingTransactionRunner`, `Clock.fixed`, política real (pura) |
| Arquitetura | Política em `domain.authorization` só com domínio e JDK; adaptadores e infraestrutura sem `AuthenticatedUser.role()/department()` e sem `EmployeeAccessPolicy` | ArchUnit |
| Unitário de adaptadores | Gerador de senha temporária; `EmployeePersistenceAdapter` (mesma especificação na página e no atalho; tradução do e-mail no `update`); `UpdateEmployeeRequest` | JUnit 5 + Mockito / Bean Validation |
| Web (contrato) | Rotas novas, `temporaryPassword` + `no-store`, 400 antes do caso de uso, 403/404/409 em Problem Details, 405 em outro método | `@WebMvcTest` + `ValidBearerTestConfiguration` (existente), casos de uso com `@MockitoBean` |
| Integração de persistência | Alcance antes da paginação, atalho de página enorme, filtros, alcance vazio, e-mail duplicado no `update`, V4 aceita `PASSWORD_RESET` | Testcontainers `postgres:17-alpine` |
| Ponta a ponta | Subconjunto da matriz por HTTP, listagem, senha temporária, reativação, redefinição, mudanças com token antigo, logs | `@SpringBootTest(RANDOM_PORT)` + `AuthFixtures`/`AuthHttp` + `MutableClock` + `OutputCaptureExtension` |
| Fumaça | Compose com a porta em todas as interfaces; operações novas | `scripts/smoke-test.ps1` |

**Tabela de permissões dos testes (R003-17, constitution 5):** o `EmployeeAccessPolicyMatrixTest` e o `AuthorizationMatrixIT` têm os valores esperados **digitados a partir da matriz do R003-17 e da seção 5 do prompt mestre**, nunca gerados a partir da política. Células (ator `TM-T`, `COORD-T`, `MGR-T`, `ADMIN` × alvo `SI`, `TM-T`, `TM-A`, `COORD-T`, `COORD-A`, `MGR-A`, ativo e inativo):
- `VIEW`, `DELETE`, `PASSWORD_RESET`, `REACTIVATE` (alvo ativo e inativo);
- `UPDATE_NAME`, `UPDATE_EMAIL`, `UPDATE_DEPARTMENT`, `UPDATE_ROLE` (para cada par atual→novo possível do alvo), `UPDATE_SAME_VALUES` (Dúvida 4);
- `CREATE` (4 linhas da tabela de criação).

Esperado em `ALLOWED`/`FORBIDDEN`/`NOT_VISIBLE`, com a tradução HTTP da tabela "Tradução em códigos por operação". O teste-engenheiro escreve o `@CsvSource` **antes** de olhar a implementação da T03 (T04 pode correr em paralelo).

Apoio de teste: `AuthFixtures` (existente) cria as pessoas do cenário (`employee(false, role, department)`) e passa a oferecer `employeeWithoutAccount(...)` só para o caso da Dúvida 8, inserido por `JdbcTemplate`.

### Matriz requisito → teste

| Requisito | Critérios | Testes principais | Tarefas |
|---|---|---|---|
| R003-01 | CA-01, CA-03 | `ArchitectureTest#authorizationPolicyDependsOnlyOnDomainAndJdk`, `#adaptersAndInfrastructureDoNotReadActorRoleOrDepartment`, `#onlyApplicationUsesAuthorizationPolicy`; revisão do `SecurityConfiguration` (só `PASSWORD_OK`) | T05, T25 |
| R003-01 | CA-02 | `EmployeeAccessPolicyMatrixTest` (sem Spring) | T04 |
| R003-01 | CA-04 | `AuthenticatedUserTest#actorUsesRoleAndDepartmentLoadedFromDatabase`; `AuthorizationMatrixIT#roleAndDepartmentChangesApplyToExistingToken` | T06, T19 |
| R003-02 | CA-01 a CA-05 | `EmployeeAccessPolicyTest#teamMemberSeesOnlySelf`, `#coordSeesSelfAndOwnDepartmentTeamMembers`, `#managerAndAdminSeeAllActive`, `#inactiveIsNeverVisibleForView`; `EmployeeAccessPolicyMatrixTest#viewMatrix`; `AuthorizationMatrixIT#viewCellsEndToEnd`, `#notVisibleAndMissingReturnIdenticalProblem` | T03, T04, T19 |
| R003-03 | CA-01 | `EmployeeControllerPatchTest#validationRunsBeforeUseCase` | T16 |
| R003-03 | CA-02 a CA-06 | `UpdateEmployeeServiceTest#notFoundBeforePolicy`, `#forbiddenBeforeEmailConflict`, `#emailConflictAfterPolicy`; `RegisterEmployeeServiceTest#forbiddenCreationThrowsBeforeEmailCheck`; `AuthorizationMatrixIT#forbiddenActionWithConflictReturns403Not409`, `#errorsChangeNothing` | T08, T09, T19 |
| R003-04 | CA-01 a CA-05 | `ListEmployeesServiceTest#passesScopeFromPolicyForStatus`; `EmployeePersistenceAdapterIT#filtersNeverWidenScope`; `ListingScopeIT#teamMemberListsOnlySelf`, `#coordListsSelfAndOwnDepartmentTeamMembers`, `#managerAndAdminListAllActive`, `#inactiveListingFollowsManagePermission`, `#filtersNeverWidenScope` | T07, T13, T20 |
| R003-04 | CA-06 a CA-08 | `EmployeePersistenceAdapterTest#pageAndShortcutCountUseSameScopedSpecification`; `EmployeePersistenceAdapterIT#scopeIsAppliedBeforePagination`, `#hugePageShortcutCountsOnlyScope`; `ListingScopeIT#paginationDoesNotLeakHiddenRecords`, `#hugePageKeepsScopedTotalAndLink` | T12, T13, T20 |
| R003-05 | CA-01 a CA-05 | `GetEmployeeServiceTest`; `EmployeeControllerGetByIdTest`; `UnknownRouteTest#putOnEmployeeRouteReturnsOurMethodNotAllowed`; `AuthorizationMatrixIT#viewCellsEndToEnd`; `EmployeeOperationsIT#locationOfCreatedEmployeeIsReadable` | T07, T16, T17, T19, T21 |
| R003-06 | CA-01 a CA-06 | `EmployeeAccessPolicyMatrixTest#createMatrix`; `RegisterEmployeeServiceTest#coordCreatesTeamMemberOnlyInOwnDepartment`; `AuthorizationMatrixIT#createCellsEndToEnd` | T04, T08, T19 |
| R003-07 | CA-01 a CA-05 | `RegisterEmployeeServiceTest#savesAccountWithTemporaryPasswordHashAndRequiredChange`; `EmployeeControllerPostTest#createdResponseHasTemporaryPasswordAndNoStore`; `SecureRandomTemporaryPasswordGeneratorTest`; `EmployeeOperationsIT#createdEmployeeLogsInWithTemporaryPasswordAndMustChange`, `#temporaryPasswordsDifferAndFollowPolicy`, `#temporaryPasswordNeverShownAgain` | T08, T12, T14, T21 |
| R003-08 | CA-01 a CA-07 | `UpdateEmployeeRequestTest`; `EmployeeControllerPatchTest`; `UpdateEmployeeServiceTest#appliesOnlyChangedFields`, `#versionConflictBecomesConcurrentUpdate`, `#normalizesEmailBeforeComparing`; `EmployeeOperationsIT#patchContractEndToEnd` | T09, T15, T16, T21 |
| R003-09 | CA-01 a CA-07 | `EmployeeAccessPolicyTest#selfUpdateRules`, `#transferRules`, `#roleChangeNeedsPermissionOverCurrentAndNewRole`; `EmployeeAccessPolicyMatrixTest#updateMatrix`; `AuthorizationMatrixIT#updateCellsEndToEnd` | T03, T04, T19 |
| R003-10 | CA-01 a CA-05 | `EmployeeTest#changedFieldsIgnoresEqualValues`; `EmployeeAccessPolicyTest#oneForbiddenFieldForbidsWholeUpdate`, `#allEqualValuesStillRequireEditPermission`; `UpdateEmployeeServiceTest#noChangesKeepsVersionAndTimestamp`, `#forbiddenFieldLeavesRecordUnchanged`; `AuthorizationMatrixIT#patchWithOneAllowedAndOneForbiddenFieldChangesNothing` | T01, T03, T09, T19 |
| R003-11 | CA-01 a CA-05 | `DeactivateEmployeeServiceTest#selfDeletionIsForbidden`, `#invisibleTargetIsNotFound`, `#visibleUnmanageableTargetIsForbidden`; `AuthorizationMatrixIT#deleteCellsEndToEnd`, `#nobodyDeletesSelf` | T10, T19 |
| R003-12 | CA-01 a CA-09 | `ReactivateEmployeeServiceTest`; `EmployeeControllerCredentialsTest#reactivateReturns200WithTemporaryPasswordAndNoStore`; `AuthorizationMatrixIT#reactivateCellsEndToEnd`; `EmployeeOperationsIT#reactivationIssuesNewPasswordAndOldTokensStayRevoked`, `#concurrentReactivationYieldsOne200AndOne409` | T11, T16, T19, T21 |
| R003-13 | CA-01 a CA-07 | `ResetEmployeePasswordServiceTest`; `EmployeeControllerCredentialsTest#passwordResetReturns200WithTemporaryPasswordAndNoStore`; `AuthorizationMatrixIT#passwordResetCellsEndToEnd`; `EmployeeOperationsIT#passwordResetRevokesTargetSessionsAndKeepsActorSessions`, `#passwordResetClearsLock` | T11, T16, T19, T21 |
| R003-14 | CA-01 a CA-03 | `EmployeeOperationsIT#createdEmployeeLogsInWithTemporaryPasswordAndMustChange`, `#employeeFromSpec002WithoutPasswordLogsInAfterReset`; `AuthorizationMatrixIT` (atores com login real) | T19, T21 |
| R003-15 | CA-01 a CA-04 | `AuthorizationMatrixIT#roleAndDepartmentChangesApplyToExistingToken` | T19 |
| R003-16 | CA-01 a CA-03 | `AuthorizationMatrixIT#adminIdIsNotFoundForEveryRoute`; `UpdateEmployeeRequestTest#roleAdminIsRejected` | T15, T19 |
| R003-17 | CA-01 | `EmployeeAccessPolicyMatrixTest` | T04 |
| R003-17 | CA-02 | `AuthorizationMatrixIT` | T19 |
| R003-17 | CA-03 | Revisão README × requirements (verification) | T23, T25 |
| R003-18 | CA-01 a CA-04 | `SensitiveToStringTest#temporaryPasswordRecordsAreMasked`; `EmployeeOperationsIT#credentialResponsesUseNoStore`, `#onlyBcryptHashIsStored`, `#logsNeverContainTemporaryPasswordsOrHashes` | T06, T14, T16, T21 |
| R003-19 | CA-01 a CA-03 | `ApiExceptionHandlerTest#policyForbiddenIs403DistinctFromPasswordChange`, `#alreadyActiveIs409`; `AuthorizationMatrixIT#notVisibleAndMissingReturnIdenticalProblem` | T14, T19 |
| R003-20 | CA-01 | `docker compose config` + revisão; fumaça | T22 |
| R003-21 | CA-01, CA-02 | `OpenApiDocumentIT#documentsEmployeeOperationsAndTemporaryPassword`; revisão do README | T18, T23 |
| R003-22 | CA-01 | `AuthorizationMatrixIT#coordInOtherDepartmentGets404`, `#coordCannotCreateOrPromoteCoord`, `#managerCannotManageAnotherManager`, `#nobodyChangesOwnRole`, `#nobodyDeletesSelf`, `#coordCannotChangeOwnDepartment`, `#patchWithOneAllowedAndOneForbiddenFieldChangesNothing`, `#roleAndDepartmentChangesApplyToExistingToken`; `ListingScopeIT#paginationDoesNotLeakHiddenRecords` | T19, T20 |
| R003-22 | CA-02 | Testes de domínio e application sem Spring (revisão na verification) | T25 |

## Impacto no código e nos testes existentes

Mudanças exigidas por requisitos desta spec (comportamento novo, não enfraquecimento). Nenhuma outra asserção é removida; o que muda fica registrado na `verification.md`.

| Teste existente | Mudança | Motivo |
|---|---|---|
| `AccountTest#newEmployeeAccountHasAllFieldsAndNoUsablePassword` | Substituído por `#newEmployeeAccountHasTemporaryPasswordAndRequiresChange`; o caso "sem senha utilizável" continua coberto via `restore` (contas da 002) | R003-07 substitui o R002-02 CA-02 |
| `RegisterEmployeeServiceTest` (todos) | Construtor com gerador e hasher; chamada com ator `ADMIN`; asserções existentes mantidas; a de "conta sem senha" passa a esperar o hash da senha temporária | R003-06, R003-07 |
| `DeactivateEmployeeServiceTest`, `ListEmployeesServiceTest` | Chamadas com ator; asserções mantidas | R003-04, R003-11 |
| `EmployeeAccountIT#everyCreatedEmployeeHasEmployeeAccountWithoutUsablePassword` | Renomeado para `#everyCreatedEmployeeHasEmployeeAccountWithTemporaryPassword`; passa a conferir hash BCrypt e troca obrigatória | R003-07 |
| `UnknownRouteTest` e `UserApiApplicationIT#getOnDeleteOnlyRouteReturnsOurMethodNotAllowedEndToEnd` | O 405 nosso (título, texto sem mensagem do Spring, `Allow`) passa a ser testado com `PUT /employees/{id}`; `Allow` contém `GET`, `PATCH`, `DELETE`. Métodos renomeados para `#putOnEmployeeRouteReturnsOurMethodNotAllowed(EndToEnd)` | R003-05 CA-04 (o 405 do `GET` deixa de existir) |
| `EmployeeController*Test` (001) | Mocks com o ator (`any(AuthenticatedUser.class)`); o `POST` passa a esperar `temporaryPassword` e `no-store` | R003-07 |
| `EmployeePersistenceAdapterIT` (001) | `search` com o alcance do `ADMIN` (`EmployeeAccessPolicy.listingScope(Actor.admin(..), status)`); asserções mantidas | R003-04 |
| `UserApiApplicationIT#contextLoadsWithMigrationsAndValidate` | Versões 1 a 4 | V4 |
| `MigrationUpgradeIT` | **Conferir** se o Flyway programático aplica até a última versão; se sim, fixar o alvo na V2 explicitamente, sem remover asserções | V4 |
| `ITs` da 002 que usam ator `EMPLOYEE` em `/employees` (ex.: `AuthenticationFlowIT#roleAndDepartmentAreReadFromDatabase`) | Conferir; se o esperado contrariar a matriz, ajustar ao R003-17 e registrar | R003-02, R003-04 |

Outros pontos:
- `SecurityConfiguration` não muda (rotas novas caem em `anyRequest().hasAuthority(PASSWORD_OK)`).
- `docker-compose.yml`: a porta da aplicação passa de `127.0.0.1:8080:8080` para `8080:8080`; a do banco continua em `127.0.0.1` (R003-20).
- `OpenApiConfiguration`: a descrição deixa de dizer que a autorização por cargo é pendente.
- Sandbox: recriar o volume do Compose é ação destrutiva, com aprovação própria do usuário na hora (Dúvida 8).

## Decisões internas
- Política com métodos estáticos e sem estado, em `domain.authorization`; alcances base (`visibleScope`, `manageableScope`) como única fonte das decisões e do filtro da listagem.
- `ListingScope` como dado puro, traduzido para SQL pela `Specification` (ADR 0003).
- `AccessDecision` com três valores; tradução para exceções num único auxiliar da application.
- `Employee#changedFields` como consulta pura; os métodos com intenção só são chamados depois da política.
- Fábrica `Account.newEmployeeAccount` passa a exigir o hash da senha temporária (a sem senha é removida).
- BCrypt da senha temporária depois da autorização; no cadastro, fora da transação.
- Resposta com senha temporária em formato plano, campo `temporaryPassword`.
- `{}` no `PATCH` tratado no adaptador web; `null` explícito via `Nulls.FAIL` (conferir).
- `NO_CONTROL_CHARACTERS` em `adapter.in.web.validation.TextPatterns`.
- Sem revogação na mudança de cargo/departamento; revogação `PASSWORD_RESET` na redefinição.

## Dúvidas
| # | Dúvida | Opções | Recomendação | Resposta |
|---|---|---|---|---|
| 1 | **Formato do corpo com senha temporária** (complementa a Dúvida 1 do requirements). | A) Plano: os seis campos do registro + `temporaryPassword`. B) Aninhado: `{ "employee": {...}, "temporaryPassword": "..." }`. | **A.** O cliente lê o registro do mesmo jeito que no `GET`; um campo a mais e só. | |
| 2 | **Tipo de mídia do `PATCH`.** | A) Só `application/json`, como o `POST` (outros → 415 do Spring, padronizado na Fase 4). B) Aceitar também `application/merge-patch+json` (RFC 7396). | **A.** Mais simples; o contrato (campos ausentes não mudam, `null` proibido) não é exatamente o do merge-patch, que usa `null` para apagar. | |
| 3 | **Duas redefinições de senha simultâneas da mesma conta.** | A) Serializar pelo lock da conta; as duas respondem 200 e só a última senha vale. B) Detectar e devolver 409 para a segunda. | **A.** Caso raro, feito por quem já gerencia o alvo; B exigiria versão na conta ou outra coluna, sem requisito que peça. | |
