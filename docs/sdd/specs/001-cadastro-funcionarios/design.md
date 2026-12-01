# 001 — Cadastro de funcionários (Fase 2): design

- **Status:** aprovado em 28/11/2026
- **Requisitos:** `requirements.md` desta pasta (aprovado em 28/11/2026)
- **ADR relacionado:** `docs/adr/0001-spring-boot-3-5-16.md`

Convenções: "conferir" significa que o item deve ser confirmado na documentação oficial (ou no Maven Central / Docker Hub) pelo orquestrador ou pelo java-developer **antes** de ser usado. Nenhuma versão de biblioteca é fixada neste documento, exceto o Spring Boot 3.5.16 (decisão aprovada), que também deve ser confirmado no Maven Central na T01.

## Pacote base e organização

O pacote gerado pelo Initializr, `com.user.user_api`, tem underscore, o que foge à convenção de nomes de pacote Java e só existe porque o artefato tem hífen. **Proposta:** trocar para `com.user.userapi` (o `groupId` `com.user` continua igual). Como isso exige mover `UserApiApplication.java` e apagar as pastas antigas, é a tarefa explícita T02, com aprovação da ação destrutiva.

```
com.user.userapi
├── UserApiApplication                    (@SpringBootApplication, sem outras anotações)
├── domain.employee                       Java puro
├── application.employee
│   ├── port.in                           casos de uso (interfaces)
│   ├── port.out                          repositórios e gerador (interfaces)
│   ├── service                           implementações dos casos de uso (sem Spring)
│   └── (records de comando, critério e página; exceções de aplicação)
├── adapter.in.web                        controller, DTOs, validadores, tratamento de erros
├── adapter.out.persistence               entidades JPA, repositórios Spring Data, mapeador, adaptadores
└── infrastructure                        configuração: beans dos casos de uso, Clock, gerador, propriedades, OpenAPI
```

A application **não** usa anotações do Spring: os serviços são classes comuns, instanciadas por `@Bean` em `infrastructure.UseCaseConfiguration`. Isso mantém `application` dependente só de `domain` (constituição, seção 3).

## Modelo de domínio

Pacote `com.user.userapi.domain.employee`. Nenhuma importação de `org.springframework`, `jakarta.persistence`, `jakarta.servlet`, `jakarta.validation` ou `com.fasterxml.jackson`.

### Agregado `Employee` (raiz) — R001-01
| Atributo | Tipo | Observação |
|---|---|---|
| `id` | `EmployeeId` | funcional, gerada fora do agregado e recebida na criação |
| `name` | `String` | já normalizado (strip) e validado pelo próprio agregado |
| `email` | `Email` | objeto de valor |
| `department` | `Department` | objeto de valor (nome) |
| `role` | `Role` | enum |
| `status` | `EmployeeStatus` | enum |
| `createdAt`, `updatedAt` | `java.time.Instant` | vindos do `Clock` da application |
| `version` | `Long` | `null` enquanto não foi persistido; controlado pelo banco (`@Version` no adaptador) |

Métodos (sem setters, campos `private final` exceto `status`, `updatedAt` e `version`):
- `static Employee register(EmployeeId id, String name, Email email, Department department, Role role, Instant now)`: aplica `strip()` no nome, valida 2 a 100 caracteres (`String.length()`, mesma contagem do `@Size`), exige todos os argumentos não nulos, nasce `ACTIVE` com `createdAt = updatedAt = now` e `version = null`. Viola invariante → `InvalidEmployeeDataException(field, message)`. (R001-01 CA-01, R001-03)
- `void deactivate(Instant now)`: se `INACTIVE`, lança `EmployeeAlreadyInactiveException`; senão muda para `INACTIVE` e `updatedAt = now`. (R001-01 CA-02, CA-03)
- `static Employee restore(...)`: reconstitui um registro já persistido com todos os atributos (uso exclusivo do mapeador de persistência). Revalida os mesmos invariantes e não altera datas.
- Getters de leitura (`id()`, `name()`, ...). `equals`/`hashCode` pela funcional.

Métodos de renomear, transferir, mudar cargo e reativar **não** entram nesta fase (fora de escopo; sem código sem uso).

### Objetos de valor e enums
- **`EmployeeId`** (record): `value` com exatamente 9 dígitos, sem zero à esquerda (`^[1-9][0-9]{8}$`, faixa `100000000`–`999999999`). `static EmployeeId of(String)` lança `InvalidEmployeeDataException("id", ...)`; `static boolean isValid(String)` para a application decidir 404 sem exceção. (R001-02)
- **`Email`** (record): `static Email of(String raw, String allowedDomain)`.
  - Normaliza: `strip()` + `toLowerCase(Locale.ROOT)`; o domínio permitido também é normalizado assim.
  - Regras: máximo 254 caracteres; exatamente um `@`; parte local de 1 a 64 caracteres em `[a-z0-9._%+-]`, sem ponto no início/fim e sem `..`; parte do domínio **igual** ao domínio permitido (comparação exata de texto, o que rejeita `rh.itau-unibanco.com.br`, `itau-unibanco.com.br.evil.com` e `itauunibanco.com.br`).
  - `static boolean isAcceptable(String raw, String allowedDomain)` reutilizado pelo validador web, para que a regra exista em um só lugar.
  - Violação → `InvalidEmployeeDataException("email", ...)`. (R001-04)
- **`Department`** (record): `name` não nulo, não vazio, até 50 caracteres, **sem** normalização (correspondência exata). O domínio não conhece a lista: a pertença à lista é verificada pela application através da porta de saída `DepartmentRepository` (a lista vive na tabela `departments`, criada por migration). (R001-06)
- **`Role`** (enum): `TEAM_MEMBER`, `COORD`, `MANAGER`. Não existe `ADMIN`. (R001-07)
- **`EmployeeStatus`** (enum): `ACTIVE`, `INACTIVE`.

### Exceções de domínio
- `DomainException` (abstrata, `RuntimeException`).
- `InvalidEmployeeDataException(String field, String message)` → 400.
- `EmployeeAlreadyInactiveException` → 404 (mesma resposta de "inexistente", R001-11 CA-02).

### Relógio
`java.time.Clock` é Java puro. A application recebe um `Clock` no construtor e passa `Instant.now(clock)` aos métodos do agregado; o domínio recebe apenas `Instant`, o que deixa os testes de domínio triviais. Em produção: `Clock.systemUTC()` (bean em `infrastructure`).

## Casos de uso e portas

Pacote `com.user.userapi.application.employee`.

| Caso de uso | Porta de entrada | Portas de saída |
|---|---|---|
| Cadastrar funcionário (R001-02, 03, 04, 05, 06, 07, 08) | `RegisterEmployeeUseCase#register(RegisterEmployeeCommand): Employee` | `EmployeeRepository`, `DepartmentRepository`, `EmployeeIdGenerator`, `Clock` |
| Listar funcionários (R001-09, 10) | `ListEmployeesUseCase#list(EmployeeSearchCriteria, PageQuery): PageResult<Employee>` | `EmployeeRepository` |
| Desativar funcionário (R001-11) | `DeactivateEmployeeUseCase#deactivate(String id): void` | `EmployeeRepository`, `Clock` |
| Verificar departamento (validação de entrada, R001-06, R001-09 CA-07) | `DepartmentQuery#exists(String name): boolean` | `DepartmentRepository` |

Portas de saída (interfaces em `port.out`):
- `EmployeeRepository`: `boolean existsById(EmployeeId)`, `boolean existsByEmail(Email)` (todas as situações, inclusive inativos), `Optional<Employee> findById(EmployeeId)`, `Employee saveNew(Employee)`, `Employee update(Employee)`, `PageResult<Employee> search(EmployeeSearchCriteria, PageQuery)`.
- `DepartmentRepository`: `boolean existsByName(String)`.
- `EmployeeIdGenerator`: `EmployeeId next()`. Tem uso concreto: é a costura que permite testar colisões (R001-02 CA-02, CA-03).

Records de aplicação:
- `RegisterEmployeeCommand(String name, String email, String department, Role role)`.
- `EmployeeSearchCriteria(String name, String email, String department, Role role, EmployeeStatus status)`; `status` nulo vira `ACTIVE`; textos em branco viram "sem filtro".
- `PageQuery(int page, int size)`: valida `page >= 0` e `1 <= size <= 100` (defesa; a web já valida).
- `PageResult<T>(List<T> items, long totalElements, int page, int size)` com `totalPages()`.

Fluxo do cadastro (`RegisterEmployeeService`):
1. Constrói `Email.of(command.email(), emailDomain)` e `new Department(...)`; nome é validado em `Employee.register`.
2. `departmentRepository.existsByName` falso → `InvalidEmployeeDataException("department", ...)` (400).
3. `employeeRepository.existsByEmail` verdadeiro → `EmailAlreadyInUseException` (409). Na Fase 3, a verificação de autorização entrará **antes** deste passo (constituição, seção 6).
4. Até **10** tentativas: `id = generator.next()`; se `existsById(id)`, tenta de novo; senão `Employee.register(..., Instant.now(clock))` e `saveNew`. Se `saveNew` lançar `EmployeeIdAlreadyExistsException` (colisão em corrida, detectada pela PK), conta como tentativa e repete.
5. Esgotadas as tentativas → `EmployeeIdGenerationException` (500 genérico); nada foi gravado. (R001-02 CA-03)

Fluxo da desativação (`DeactivateEmployeeService`): `EmployeeId.isValid(id)` falso → `EmployeeNotFoundException` (404, R001-11 CA-03); `findById` vazio ou `status == INACTIVE` → `EmployeeNotFoundException`; `employee.deactivate(now)`; `update(employee)`. A linha nunca é apagada (R001-11 CA-04).

Fluxo da listagem (`ListEmployeesService`): normaliza o critério (padrão `ACTIVE`) e delega a `search`. Filtro, contagem e paginação acontecem no banco (R001-10 CA-05).

Transações: a application não usa `@Transactional` (seria dependência de Spring). Cada operação do adaptador roda na transação do próprio repositório Spring Data. A consistência é garantida pelo banco: PK da funcional, unicidade do e-mail, FK do departamento e `@Version` para a concorrência otimista. É suficiente para estes três fluxos, que gravam uma única linha.

### Exceções de aplicação e mapeamento HTTP
| Exceção | Camada | HTTP |
|---|---|---|
| `InvalidEmployeeDataException` | domain | 400, com `errors` = [{field, message}] |
| `EmployeeAlreadyInactiveException` | domain | 404 |
| `EmployeeNotFoundException` | application | 404 |
| `EmailAlreadyInUseException` | application | 409 |
| `EmployeeConcurrentUpdateException` | application | 409 (R001-11 CA-05) |
| `EmployeeIdAlreadyExistsException` | application (lançada pelo adaptador) | tratada no laço de tentativas; se escapar, 500 |
| `EmployeeIdGenerationException` | application | 500 genérico |
| Qualquer outra exceção | — | 500 genérico; stack trace só no log do servidor |

## Contratos da API

Sem autenticação nesta fase. Todos os erros em `application/problem+json`.

| Método e rota | Requisição | Respostas (status e corpo) |
|---|---|---|
| `POST /employees` | JSON `{ "name", "email", "department", "role" }`, todos obrigatórios. Qualquer outra propriedade (inclusive `id` e `status`) → 400 | **201** + `Location: /employees/{id}` + `EmployeeResponse`; **400** validação / JSON malformado / propriedade desconhecida; **409** e-mail já cadastrado; **500** genérico |
| `GET /employees` | Query: `name` (contém, sem caixa, até 100), `email` (contém, sem caixa, até 254), `department` (exato, da lista), `role` (`TEAM_MEMBER`/`COORD`/`MANAGER`), `status` (`ACTIVE` padrão / `INACTIVE`), `page` (padrão 0, ≥ 0), `size` (padrão 20, 1–100) | **200** + array de `EmployeeResponse` (pode ser `[]`) + `X-Total-Count`, `X-Page`, `X-Page-Size`, `Link`; **400** parâmetro inválido |
| `DELETE /employees/{id}` | — | **204** sem corpo; **404** inexistente, já inativo ou formato inválido; **409** colisão de versão |

`EmployeeResponse`: `{ "id": "123456789", "name": "Ana Souza", "email": "ana.souza@itau-unibanco.com.br", "department": "Tecnologia", "role": "TEAM_MEMBER", "status": "ACTIVE" }`.

### Adaptador web (`adapter.in.web`)
- **`EmployeeController`**: três métodos; recebe as portas de entrada por construtor; converte DTO ↔ comando/domínio; não contém regra de negócio.
- **`CreateEmployeeRequest`** (record) com Bean Validation (D09). O construtor compacto aplica `strip()` (null-safe) em `name` e `email` **antes** da validação, para que `@Size` e `@Email` vejam o valor normalizado (R001-03 CA-02/CA-03, R001-04 CA-02). `department` não é aparado (correspondência exata).
  - `name`: `@NotBlank`, `@Size(min = 2, max = 100)`.
  - `email`: `@NotBlank`, `@Size(max = 254)`, `@Email`, `@CorporateEmail`.
  - `department`: `@NotBlank`, `@KnownDepartment`.
  - `role`: `String` com `@NotBlank` e `@Pattern(regexp = "TEAM_MEMBER|COORD|MANAGER")`. É `String` (e não o enum) para que um valor inválido gere erro **de campo** junto com os demais, em vez de falha de desserialização que interromperia a validação (R001-07 CA-02, R001-08 CA-04).
  - Mensagens explícitas em português no atributo `message`, para não depender da localização padrão.
- **Validadores customizados** (anotação + `ConstraintValidator`), para que **todos** os erros de campo saiam em um único 400 (R001-08 CA-04), inclusive domínio de e-mail e departamento:
  - `@CorporateEmail` / `CorporateEmailValidator`: recebe o domínio configurado (`app.employee.email-domain`) por injeção e delega para `Email.isAcceptable`. Nulo ou em branco é considerado válido (o `@NotBlank` já reporta).
  - `@KnownDepartment` / `KnownDepartmentValidator`: recebe `DepartmentQuery` por injeção. Nulo ou em branco é válido. Usado também no parâmetro `department` do `GET` (R001-09 CA-07).
  - A injeção de dependências em `ConstraintValidator` depende da fábrica de validadores do Spring usada pela autoconfiguração do Boot (**conferir** na documentação do Spring Framework / Boot 3.5, seção de Bean Validation).
  - A application continua revalidando departamento e e-mail (defesa em profundidade; o domínio protege as próprias invariantes).
- **Rejeição de propriedades desconhecidas** (R001-02 CA-04, R001-08 CA-02): configurar `spring.jackson.deserialization.fail-on-unknown-properties: true` no `application.yaml` (o Jackson configurado pelo Spring desativa essa falha por padrão). **Conferir** a propriedade na documentação do Boot 3.5 ("Customize the Jackson ObjectMapper"). `@JsonIgnoreProperties(ignoreUnknown = false)` **não** é suficiente, porque `false` é o valor padrão da anotação e não sobrepõe a configuração global do `ObjectMapper` (conferir na documentação do Jackson). Como o DTO não tem `id` nem `status`, ambos caem nessa regra. Efeito global aceito: o único corpo JSON de entrada da Fase 2 é o do `POST`, e o PATCH da Fase 3 exige o mesmo comportamento.
- **`GET`**: parâmetros explícitos `@RequestParam` (não `Pageable`), porque o Spring Data Web **limita silenciosamente** um `size` acima do máximo em vez de recusar, e o CA-03 de R001-10 exige 400. `page` com `@Min(0)`, `size` com `@Min(1) @Max(100)`, `name` com `@Size(max = 100)`, `email` com `@Size(max = 254)`, `department` com `@KnownDepartment`. `role` e `status` são vinculados diretamente aos enums do domínio: valor desconhecido (inclusive `ADMIN` ou minúsculas) gera erro de conversão → 400. A validação de parâmetros de método é nativa do Spring MVC 6.1+ e lança `HandlerMethodValidationException` (**conferir** na documentação do Spring Framework 6.2, "Validation" em Web MVC).
- **Cabeçalhos de paginação** (`PaginationHeaders`, classe utilitária do adaptador, testável sem Spring MVC):
  - `X-Total-Count` = total filtrado; `X-Page` = página pedida; `X-Page-Size` = tamanho pedido.
  - `Link` (RFC 8288) com referências **relativas** à rota e todos os filtros preservados: `first` (página 0) e `last` (`max(0, totalPages - 1)`) sempre; `prev` se `page > 0`; `next` se `page < last`. Exemplo para 45 itens, `page=1&size=20`: `</employees?page=0&size=20>; rel="first", </employees?page=0&size=20>; rel="prev", </employees?page=2&size=20>; rel="next", </employees?page=2&size=20>; rel="last"`.
  - A URL é montada a partir do caminho e da query da requisição atual, substituindo só `page` e `size`, com codificação correta (teste com nome contendo espaço e acento).
  - Referências relativas evitam montar URLs a partir do cabeçalho `Host` sem proxy configurado.
- **`Location`** do `POST`: relativo, `/employees/{id}`, igual ao texto do R001-08 CA-01. Observação: o `GET /employees/{id}` só existe na Fase 3; até lá, o `Location` aponta para uma rota que só aceita `DELETE` e responde 405 ao `GET` (R001-12 CA-03). Isso entra nas limitações do README.
- **`ApiExceptionHandler`** (`@RestControllerAdvice` estendendo `ResponseEntityExceptionHandler`), sempre devolvendo `ProblemDetail`:
  - `MethodArgumentNotValidException` e `HandlerMethodValidationException` → 400, `title` "Requisição inválida", propriedade `errors` = lista `{ "field", "message" }` com **todos** os erros (R001-08 CA-04, R001-12 CA-02).
  - `HttpMessageNotReadableException` → 400. Se a causa for propriedade desconhecida, `errors` traz `{ "field": "<nome>", "message": "campo não permitido" }`; se for JSON malformado, só `detail` genérico, sem a mensagem do Jackson (R001-08 CA-03).
  - `MethodArgumentTypeMismatchException` → 400 com o nome do parâmetro.
  - Exceções de domínio/aplicação conforme a tabela acima.
  - `Exception` → 500, `detail` "Erro interno. Tente novamente mais tarde."; registra o stack trace no log (nível ERROR), sem corpo da requisição.
  - Nunca copia `getMessage()` de exceções de infraestrutura para a resposta (R001-12 CA-01). As mensagens das exceções de domínio/aplicação são escritas por nós, em português, e não contêm dados internos.
  - O `Content-Type: application/problem+json` é definido pelo Spring ao serializar `ProblemDetail` (comportamento coberto pelos testes web).
- **OpenAPI** (R001-14): springdoc-openapi com Swagger UI. Anotações `@Operation`, `@ApiResponse` (com esquema `ProblemDetail` para 400/404/409/500), `@Parameter` e `@Header` para os cabeçalhos de paginação e `Location`. Título e descrição em `infrastructure.OpenApiConfiguration` (bean `OpenAPI`), avisando que a versão não tem segurança. Caminhos padrão do springdoc (`/swagger-ui.html` e `/v3/api-docs`): **conferir** na documentação do springdoc.

### Adaptador de persistência (`adapter.out.persistence`)
- **`EmployeeJpaEntity`** (`@Entity`, tabela `employees`): `@Id String id`; `name`; `email`; `department` (`String`, coluna com FK; sem relacionamento JPA, para evitar join desnecessário); `@Enumerated(EnumType.STRING) role` e `status` (reutiliza os enums do domínio); `createdAt`, `updatedAt` (`Instant`); `@Version Long version` (tipo **wrapper**, para que `null` indique entidade nova e o Spring Data faça `persist`). Construtor protegido sem argumentos (exigência do JPA) e construtor completo; sem setters públicos.
- **`DepartmentJpaEntity`** (tabela `departments`, `@Id String name`) e `DepartmentJpaRepository extends JpaRepository<DepartmentJpaEntity, String>`. Também garante que o `ddl-auto=validate` confira a tabela.
- **`EmployeeJpaRepository`** `extends JpaRepository<EmployeeJpaEntity, String>, JpaSpecificationExecutor<EmployeeJpaEntity>`, com `existsByEmail(String)`.
- **`EmployeeSpecifications`**: monta a `Specification` só com os filtros presentes, combinados com E (R001-09 CA-05):
  - `name` e `email`: `lower(coluna) like lower(:termo)` com `%termo%`, escapando `\`, `%` e `_` do termo e declarando o caractere de escape.
  - `department`, `role`, `status`: igualdade.
- **Paginação e ordenação**: `PageRequest.of(page, size, Sort.by(ASC, "name").and(Sort.by(ASC, "id")))` (R001-10 CA-04); `findAll(spec, pageable)` executa a consulta paginada e a contagem filtrada no banco (CA-05).
- **`EmployeeJpaMapper`**: `toEntity(Employee)` e `toDomain(EmployeeJpaEntity)` (via `Employee.restore`). A entidade JPA nunca sai do adaptador.
- **`EmployeePersistenceAdapter`** implementa `EmployeeRepository`:
  - `saveNew`: `saveAndFlush`; em `DataIntegrityViolationException`, identifica a restrição pelo nome (causa `org.hibernate.exception.ConstraintViolationException#getConstraintName()`, **conferir** na documentação do Hibernate 6): `uk_employees_email` → `EmailAlreadyInUseException` (R001-05 CA-03); `pk_employees` → `EmployeeIdAlreadyExistsException`; outra → relança (500 genérico). A comparação do nome deve ignorar maiúsculas/minúsculas.
  - `update`: `saveAndFlush`; `OptimisticLockingFailureException` (Spring) → `EmployeeConcurrentUpdateException` (R001-11 CA-05).
  - `search`: specification + page request; converte `Page` em `PageResult`.
- **`DepartmentPersistenceAdapter`** implementa `DepartmentRepository` com `existsById`.

## Dados

Migration nova: `src/main/resources/db/migration/V1__create_departments_and_employees.sql` (primeira do projeto; depois de commitada, nunca é editada).

```sql
CREATE TABLE departments (
    name VARCHAR(50) NOT NULL,
    CONSTRAINT pk_departments PRIMARY KEY (name)
);

INSERT INTO departments (name) VALUES
    ('Arquitetura'), ('E-commerce'), ('Tecnologia'), ('Recursos Humanos');

CREATE TABLE employees (
    id          VARCHAR(9)   NOT NULL,
    name        VARCHAR(100) NOT NULL,
    email       VARCHAR(254) NOT NULL,
    department  VARCHAR(50)  NOT NULL,
    role        VARCHAR(20)  NOT NULL,
    status      VARCHAR(20)  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    version     BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT pk_employees PRIMARY KEY (id),
    CONSTRAINT uk_employees_email UNIQUE (email),
    CONSTRAINT fk_employees_department FOREIGN KEY (department) REFERENCES departments (name),
    CONSTRAINT ck_employees_id_format CHECK (id ~ '^[1-9][0-9]{8}$'),
    CONSTRAINT ck_employees_name_length CHECK (char_length(name) BETWEEN 2 AND 100),
    CONSTRAINT ck_employees_email_lowercase CHECK (email = lower(email)),
    CONSTRAINT ck_employees_role CHECK (role IN ('TEAM_MEMBER', 'COORD', 'MANAGER')),
    CONSTRAINT ck_employees_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX ix_employees_status_name_id ON employees (status, name, id);
```

Notas:
- A funcional é `VARCHAR(9)` com `CHECK`, e não `CHAR(9)`: o tipo `char` aparece como `bpchar` no PostgreSQL e o `ddl-auto=validate` do Hibernate espera `varchar` para `String`, o que faria a aplicação falhar ao subir.
- O e-mail único (inclusive inativos) vale por restrição simples, porque o domínio grava sempre minúsculas e o `CHECK` impede outra forma (R001-05).
- O índice `(status, name, id)` atende à listagem padrão (`status = 'ACTIVE'` ordenada por nome e funcional). Buscas por "contém" não usam índice B-tree; com o volume esperado, isso é aceitável (sem extensão `pg_trgm`).
- Os tipos esperados pelo `validate` (`TIMESTAMPTZ` ↔ `Instant`, `VARCHAR` ↔ enum `STRING`, `BIGINT` ↔ `Long`) devem ser confirmados na primeira subida (T22/T23); divergência é corrigida no SQL **antes** do commit da migration.
- A Fase 3 criará a tabela de contas em migration nova (`V2__...`), gerando contas para os registros existentes, sem editar a `V1`.

## Configuração

`src/main/resources/application.yaml` (nenhum segredo, nenhum valor padrão de senha):

```yaml
spring:
  application:
    name: user-api
  datasource:
    url: ${DB_URL:jdbc:postgresql://localhost:5432/user_api}
    username: ${DB_USERNAME}
    password: ${DB_PASSWORD}
  jpa:
    hibernate:
      ddl-auto: validate
    open-in-view: false
  jackson:
    deserialization:
      fail-on-unknown-properties: true   # conferir na doc do Boot 3.5
app:
  employee:
    email-domain: ${APP_EMPLOYEE_EMAIL_DOMAIN:itau-unibanco.com.br}
```

- O Flyway usa a localização padrão `classpath:db/migration` (sem propriedade extra).
- `app.employee.email-domain` é lido por `infrastructure.EmployeeProperties` (`@ConfigurationProperties(prefix = "app.employee")`, record com `emailDomain` não vazio) e passado ao `RegisterEmployeeService`; o `CorporateEmailValidator` recebe o mesmo valor por injeção.
- Sem `spring.jpa.show-sql` e sem log de SQL com parâmetros.
- `.env.example` (raiz), só marcadores:
  ```
  POSTGRES_DB=user_api
  POSTGRES_USER=<defina-um-usuario>
  POSTGRES_PASSWORD=<defina-uma-senha>
  APP_EMPLOYEE_EMAIL_DOMAIN=itau-unibanco.com.br
  APP_PORT=8080
  DB_HOST_PORT=5432
  ```
  O `.env` real continua ignorado pelo Git (conferir no `.gitignore` atual).

## Docker

- **`Dockerfile`** multiestágio (R001-15 CA-02):
  1. `build`: imagem oficial Eclipse Temurin JDK 21 (tag **conferir** no Docker Hub); copia `mvnw`, `.mvn/` e `pom.xml`; baixa dependências (camada em cache); copia `src/`; `sh mvnw -B -DskipTests package`. Os testes não rodam no build da imagem porque já rodam em `.\mvnw.cmd verify` (e no CI da Fase 4); isso não desativa nenhum teste.
  2. `runtime`: Eclipse Temurin JRE 21 (tag **conferir**); cria usuário e grupo de sistema sem privilégios; copia só o JAR; `USER` não root; `EXPOSE 8080`; `ENTRYPOINT ["java", "-jar", "/app/app.jar"]`.
- **`.dockerignore`**: `target/`, `.git/`, `.env`, `.claude/`, `docs/`, `*.md` (exceto o necessário ao build, que é nenhum).
- **`.gitattributes`**: `mvnw text eol=lf` e `*.sh text eol=lf`, para o wrapper não quebrar no Linux do container quando o clone for feito no Windows; o Dockerfile usa `sh mvnw`, sem depender do bit de execução.
- **`docker-compose.yml`**:
  - `db`: imagem oficial `postgres` com versão maior fixa (**conferir** a linha atual suportada); `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` do `.env`, com a forma obrigatória `${POSTGRES_PASSWORD:?defina POSTGRES_PASSWORD no .env}` (**conferir** a sintaxe de interpolação na documentação do Compose); volume nomeado; porta `${DB_HOST_PORT:-5432}:5432` para a execução local da aplicação fora do Docker; `healthcheck` com `pg_isready -U ${POSTGRES_USER} -d ${POSTGRES_DB}`.
  - `app`: `build: .`; `depends_on: db: condition: service_healthy`; `DB_URL=jdbc:postgresql://db:5432/${POSTGRES_DB}`, `DB_USERNAME`, `DB_PASSWORD` e `APP_EMPLOYEE_EMAIL_DOMAIN` vindos do `.env`; porta `${APP_PORT:-8080}:8080`.
  - Sem healthcheck da aplicação nesta fase: exigiria Actuator e um cliente HTTP dentro da imagem JRE (presença de `curl`/`wget` não garantida). O `depends_on` com o healthcheck do banco resolve a ordem de subida. Actuator entra na Fase 5, protegido.

## Segurança
- **Fase 2 sem autenticação nem autorização** (decisão do requisito). Qualquer cliente lista, cadastra e desativa, e vê inativos com `status=INACTIVE`. O README e a descrição do OpenAPI avisam isso em destaque. A política de autorização pura do domínio entra na Fase 3; os casos de uso já têm um ponto claro para recebê-la (antes da verificação de e-mail duplicado e antes de revelar existência no DELETE).
- **Segredos:** credenciais do banco só por variável de ambiente; `application.yaml` sem senha nem valor padrão de senha; `.env.example` só com marcadores; `.env` ignorado pelo Git.
- **Logs:** não registrar corpo de requisição, e-mail nem dados pessoais; o log de cadastro/desativação registra no máximo a funcional. Stack trace só no log do servidor, nunca na resposta.
- **Ameaças consideradas:**
  - *Mass assignment* (cliente definindo `id`/`status`): bloqueado pela falha em propriedade desconhecida.
  - *Vazamento de detalhes internos:* handler global devolve mensagens próprias; 500 genérico.
  - *Enumeração por formato de id:* id malformado responde 404, igual a inexistente.
  - *Injeção em LIKE:* parâmetros via Criteria API (sem concatenação de SQL) e escape de `%`/`_`.
  - *Abuso de paginação:* `size` máximo 100, filtros de texto com tamanho máximo.
  - *Host header injection* em `Location`/`Link`: referências relativas.
  - *Container:* usuário sem root; imagem final só com JRE e o JAR.

## Dependências novas

O `pom.xml` do Initializr (Boot 4.2.0) é reescrito com parent `spring-boot-starter-parent` **3.5.16** (confirmar no Maven Central). Saem: H2, `spring-boot-h2console`, Lombok e Actuator (este volta na Fase 5) e os starters modulares do Boot 4 (`*-webmvc`, `*-flyway`, `*-test` específicos), que não existem na linha 3.5.

| Dependência | Justificativa (uma linha) |
|---|---|
| `spring-boot-starter-web` | Spring MVC + Jackson + Tomcat embutido para a API REST (na linha 3.5 o starter se chama `web`). |
| `spring-boot-starter-data-jpa` | JPA/Hibernate e Spring Data (repositórios, `Specification`, paginação no banco), exigido por D08. |
| `spring-boot-starter-validation` | Bean Validation nos DTOs, exigido por D09. |
| `org.flywaydb:flyway-core` | Migrations versionadas; o schema nasce só delas (R001-13); versão gerida pelo Boot. |
| `org.flywaydb:flyway-database-postgresql` | Módulo de suporte ao PostgreSQL, separado do core nas versões recentes do Flyway; versão gerida pelo Boot. |
| `org.postgresql:postgresql` (runtime) | Driver JDBC do banco escolhido; versão gerida pelo Boot. |
| `org.springdoc:springdoc-openapi-starter-webmvc-ui` | OpenAPI + Swagger UI (D10); versão da linha compatível com Boot 3.5 a **conferir** na tabela de compatibilidade do springdoc / Maven Central. |
| `spring-boot-starter-test` (test) | JUnit 5, Mockito, AssertJ e MockMvc para testes unitários e web (D12). |
| `com.tngtech.archunit:archunit-junit5` (test) | Verifica as regras de camadas no build (R001-01 CA-04); versão a **conferir** no Maven Central. |
| `org.jacoco:jacoco-maven-plugin` (plugin) | Mede a cobertura em `verify` (relatório apenas, sem `check` nesta fase); versão a **conferir** no Maven Central. |

| `org.testcontainers:postgresql` (test) | PostgreSQL real e descartável nos testes de integração do adaptador e do contexto (Dúvida 1 = B); versão gerida pelo BOM do Boot 3.5 (**conferir**). |
| `org.testcontainers:junit-jupiter` (test) | Integração do ciclo de vida dos containers com o JUnit 5 (`@Testcontainers`/`@Container`); versão gerida pelo BOM do Boot (**conferir**). |
| `org.springframework.boot:spring-boot-testcontainers` (test) | `@ServiceConnection` liga o datasource ao container sem propriedades manuais (**conferir** na doc do Boot 3.5, "Testcontainers"). |
| `maven-failsafe-plugin` (plugin) | Roda os `*IT` na fase `integration-test`/`verify`, separado do `test`; versão gerida pelo parent do Boot (**conferir**). |

Sem Spring Security nesta fase. Testcontainers antecipado da Fase 4 só para o adaptador de persistência e o teste de contexto (Dúvida 1 = B); GitHub Actions e metas do JaCoCo continuam na Fase 4.

## Estratégia de testes

| Tipo | O que cobre | Ferramenta |
|---|---|---|
| Unitário de domínio | `Employee` (register, deactivate, restore, nome), `EmployeeId`, `Email` (normalização, domínio exato, subdomínio, parecidos, domínio configurável), `Department`, `Role` | JUnit 5 + AssertJ, sem Spring |
| Unitário de application | Cadastro (fluxo feliz, departamento inválido, e-mail duplicado ativo/inativo, colisão de funcional, esgotamento das 10 tentativas sem gravar, relógio fixo), desativação (sucesso, inexistente, inativo, formato inválido, conflito de versão), listagem (padrão `ACTIVE`, repasse de filtros e página) | JUnit 5 + Mockito, `Clock.fixed`, sem Spring |
| Unitário de infraestrutura | Gerador de funcional: 9 dígitos e faixa (com `RandomGenerator` controlado nos limites e amostragem com `SecureRandom`) | JUnit 5 |
| Unitário do adaptador de persistência | Tradução de `DataIntegrityViolationException` por nome de restrição (e-mail → 409, PK → nova tentativa), `OptimisticLockingFailureException` → 409, `PageRequest` com ordenação `name`, `id`, desativação faz `update` e nunca `delete`, mapeador ida e volta | JUnit 5 + Mockito (repositórios Spring Data mockados), sem Spring |
| Unitário web auxiliar | `PaginationHeaders` (first/prev/next/last, filtros preservados e codificados, página vazia), validadores `CorporateEmail` e `KnownDepartment` | JUnit 5 + Mockito |
| Web (contrato) | Status, corpo, `Location`, cabeçalhos de paginação, Bean Validation com lista completa de erros, propriedade desconhecida, `id`/`status` no corpo, JSON malformado, parâmetros inválidos, `application/problem+json` sem detalhe interno (inclusive 500), 404/409 | `@WebMvcTest` + MockMvc, casos de uso e `DepartmentQuery` mockados (`@MockitoBean`, **conferir** no Spring Framework 6.2) |
| Arquitetura | `domain` sem Spring/JPA/Servlet/Jackson/Bean Validation e sem depender de `application`/adapters; `application` só de `domain` e JDK; adapters não dependem entre si; ninguém de dentro depende de `infrastructure` | ArchUnit (`@AnalyzeClasses`), sem Spring |
| Integração do adaptador de persistência (`EmployeePersistenceAdapterIT`) | Contra PostgreSQL real com a migration V1: e-mail duplicado (inclusive inativo) → `EmailAlreadyInUseException`; duas gravações concorrentes com o mesmo e-mail (duas threads + `CountDownLatch`) → uma grava e a outra recebe `EmailAlreadyInUseException`; PK duplicada → `EmployeeIdAlreadyExistsException`; bloqueio otimista real (duas cópias do mesmo registro, a segunda `update` falha) → `EmployeeConcurrentUpdateException`; filtros "contém" sem caixa, filtros exatos combinados, ordenação `name`+`id` com nomes repetidos, `totalElements` filtrado, desativação mantém a linha; `departments` tem exatamente os 4 itens | Testcontainers (`postgres`) + `@DataJpaTest` com `@AutoConfigureTestDatabase(replace = NONE)` e `@ServiceConnection` (**conferir** a combinação na doc do Boot 3.5) |
| Contexto (`UserApiApplicationIT`) | Substitui o `UserApiApplicationTests` do Initializr: sobe a aplicação inteira com PostgreSQL real, Flyway aplica a V1 e o Hibernate valida o schema (`ddl-auto=validate`); uma chamada `POST` + `GET` + `DELETE` ponta a ponta via MockMvc | Testcontainers + `@SpringBootTest` + `@ServiceConnection` |
| Fumaça no Docker Compose | Subida do zero (Flyway + `validate`), 4 departamentos, CRUD real, filtros e paginação no banco, contagem filtrada, ordenação com nomes repetidos, unicidade do e-mail pela restrição, Swagger/`/v3/api-docs` com 3 operações, usuário não root na imagem | Script PowerShell `scripts/smoke-test.ps1` + comandos `docker compose exec db psql` e `docker inspect`, saída registrada em `verification.md` |

Os testes unitários não sobem o Spring (R001-16 CA-02). Execução:
- `.\mvnw.cmd test`: unitários, web e ArchUnit (Surefire), **sem** banco nem Docker.
- `.\mvnw.cmd verify`: tudo acima mais os `*IT` (Failsafe) com Testcontainers; **exige o Docker Desktop em execução**. O README deve dizer isso. Sem Docker, os `*IT` falham (não são pulados nem desativados).

### Critérios que dependem do banco real (Testcontainers antecipado, Dúvida 1 = B)

| Critério | Teste automatizado | Complemento |
|---|---|---|
| R001-05 CA-03 (cadastro simultâneo) | `EmployeePersistenceAdapterIT#concurrentSameEmailSavesOnlyOne` (banco real) + `EmployeePersistenceAdapterTest` (tradução) + teste web (409) | Fumaça: dois `POST` paralelos → um 201 e um 409 |
| R001-11 CA-05 (colisão de versão) | `EmployeePersistenceAdapterIT#staleVersionUpdateIsRejected` + teste web (409) | — |
| R001-11 CA-04 (linha permanece) | `EmployeePersistenceAdapterIT#deactivateKeepsRow` | Fumaça (`psql`) |
| R001-13 CA-01 (Flyway + validate) | `UserApiApplicationIT#contextLoadsWithMigrationsAndValidate` | Fumaça: subida no Compose |
| R001-06 CA-03 (4 departamentos) | `EmployeePersistenceAdapterIT#departmentsHaveExactlyFourItems` | — |
| R001-09 CA-03 a CA-06, R001-10 CA-04, CA-05 (filtros, ordenação, contagem no banco) | `EmployeePersistenceAdapterIT#filtersCombineAndCountOnlyFiltered`, `#containsFiltersIgnoreCase`, `#sortsByNameThenIdWithRepeatedNames` | Fumaça: 45 cadastros e cabeçalhos (R001-10 CA-02) |
| R001-15 (Docker/Compose) | — | Fumaça no Compose e `docker inspect` (não automatizável no `verify`) |

## Decisões internas
- Pacote base `com.user.userapi` (troca do `com.user.user_api`, tarefa T02).
- Application sem anotações do Spring; beans montados em `infrastructure.UseCaseConfiguration`.
- Sem `@Transactional` na application; cada gravação é uma linha, protegida por restrições do banco e `@Version`.
- Domínio recebe `Instant`; a application usa `Clock` injetado (`Clock.systemUTC()` em produção).
- Nome: `strip()` e contagem por `String.length()`; sem outras restrições de caracteres.
- E-mail: parte local `[a-z0-9._%+-]`, 1 a 64 caracteres, sem ponto nas pontas nem `..`; domínio comparado por igualdade exata.
- Departamento: sem aparar espaços; correspondência exata com a tabela.
- `role` no `POST` como `String` com `@Pattern`; no `GET`, `role` e `status` como enums (erro de conversão → 400).
- Filtros de texto vazios são ignorados; `name` até 100 e `email` até 254 caracteres; busca "contém" com escape de `%`, `_` e `\`.
- Página além da última: 200 com `[]` e cabeçalhos coerentes (`last` continua apontando para a última página real).
- `Location` e `Link` relativos.
- Mensagens de erro em português, explícitas nas anotações.
- Colisão de funcional: verificação prévia com `existsById` **e** tratamento da violação de PK na gravação, ambas contando no limite de 10 tentativas.
- Nomes de restrições fixos (`pk_employees`, `uk_employees_email`, `fk_employees_department`), usados pelo adaptador para traduzir erros.
- Sem Actuator e sem healthcheck da aplicação no Compose nesta fase.
- `-DskipTests` só no build da imagem; os testes rodam no `verify`.
- Imagens (conferidas no Docker Hub, T21): `eclipse-temurin:21-jdk-noble` / `21-jre-noble` e `postgres:17-alpine`. Em 29/11/2026 o usuário trocou a 18 pela 17: o Flyway 11.7.2 (BOM do Boot 3.5.16) avisava que só suporta até o PostgreSQL 17. A linha 17 tem suporte até 08/11/2029. O Compose e os testes Testcontainers usam a mesma imagem, e o volume do Compose fica em `/var/lib/postgresql/data`.
- Driver JDBC com `logServerErrorDetail=false` (via `spring.datasource.hikari.data-source-properties`; decisão do usuário em 29/11/2026). Sem isso, numa colisão de unicidade o Hibernate registrava o detalhe do PostgreSQL, `Key (email)=(...)`, com o e-mail. A mensagem continua com o nome da restrição, que o adaptador usa para traduzir o erro em 409. Evidência: 3 ocorrências de `Key (email)` no log do build antes da mudança e 0 depois, com os testes de concorrência passando.
- Detalhes fixados na escrita dos testes (28/11/2026, decisões do orquestrador): `PageQuery` inválido lança `IllegalArgumentException`; `Department` nulo, vazio, só com espaços ou com mais de 50 caracteres lança `InvalidEmployeeDataException("department", ...)`; argumento nulo em `Employee.register` é testado só pelo tipo da exceção; em `EmployeeSearchCriteria`, texto em branco vira `null` e texto preenchido não é aparado; `InvalidEmployeeDataException` expõe `field()`; `Employee.restore(id, name, email, department, role, status, createdAt, updatedAt, version)`; `RegisterEmployeeService(EmployeeRepository, DepartmentRepository, EmployeeIdGenerator, Clock, String emailDomain)`; `SecureRandomEmployeeIdGenerator` tem também um construtor com `java.util.random.RandomGenerator` (para testar os limites).
- Detalhes fixados na escrita dos testes web e de persistência (29/11/2026, decisões do orquestrador): todo 400 usa `title` "Requisição inválida" e `errors` = [{field, message}] (no GET, `field` é o nome do parâmetro, inclusive em erro de conversão); propriedade desconhecida gera `{field, "campo não permitido"}`; JSON malformado, corpo vazio ou array no lugar de objeto geram 400 sem `errors`; textos de 404/409 são nossos, e o 404 de inativo é idêntico ao de inexistente; `Content-Type` não JSON no POST responde 4xx (415 do Spring); `UserApiApplicationIT` usa HTTP real (`TestRestTemplate`). O `CorporateEmailValidator` recebe o domínio por `@Value("${app.employee.email-domain}")` (o adaptador não pode depender de `infrastructure`, regra do ArchUnit); o controller não usa `@Validated`.
- **Correções da revisão (aprovadas pelo usuário em 29/11/2026; tarefa T28):**
  1. Página com deslocamento acima de `Integer.MAX_VALUE` (`(long) page * size`): o adaptador devolve `PageResult` vazio com o total real, e o resultado é 200 com `[]` (R001-10 CA-06). `PaginationHeaders` limita `prev` a `min(page - 1, last)`.
  2. `ApiExceptionHandler` trata `NoResourceFoundException` como 404 com título e texto nossos, e `HttpRequestMethodNotSupportedException` como 405 com título e texto nossos, em português, mantendo o cabeçalho `Allow` que o Spring preenche com os métodos aceitos (R001-12 CA-03; 405 ajustado pelo usuário em 29/11/2026).
  3. `department` com `@Size(max = 50)` no DTO e no parâmetro do `GET`. O `KnownDepartmentValidator` recusa acima de 50 sem consultar a porta (R001-06 CA-04).
  4. Compose: porta da aplicação em `127.0.0.1:${APP_PORT:-8080}:8080` nesta fase (R001-15 CA-04). Volta a todas as interfaces na Fase 3.
  5. `Link` montado a partir da constante `/employees`, e não de `request.getRequestURI()`. **Alterado na spec 002 (decisão do usuário em 30/11/2026):** com o Spring Security, o `StrictHttpFirewall` (padrão) recusa `;` na URI antes do Spring MVC; `GET /employees;x=y` passa a responder **400 em Problem Details** ("Requisição inválida", sem ecoar a URI) pelo `ProblemDetailRequestRejectedHandler`, em vez de 200. O `Link` continua montado da constante (o teste `EmployeeControllerListTest#linkUsesFixedPathEvenWithMatrixParameters` confere as duas coisas).
  6. Caracteres de controle (`\p{Cc}`) no `name` (DTO e domínio) e nos filtros `name`/`email`: 400 (R001-03 CA-04, R001-09 CA-08), só se o teste confirmar que hoje geram 500. Se não confirmar, os dois CAs saem da spec. **Confirmado em 29/11/2026:** os testes de ponta a ponta novos, rodados sobre o código do commit `67af979` (cópia em pasta temporária, PostgreSQL real), mostraram 500 com NUL no `name` e nos filtros, e a quebra de linha no `name` era gravada (201). A verificação no `name` usa a regex `[^\p{Cc}]*` no adaptador e `Character.CONTROL` no domínio, que não pode depender do adaptador.
  7. `application.yaml`: `server.error.include-stacktrace: never`, `include-message: never`, `include-binding-errors: never` e `include-exception: false` (nomes a conferir na documentação do Boot 3.5).
  8. Testes: DELETE com nomes corretos e formato inválido de ponta a ponta; `UserApiApplicationIT` filtrando pelo e-mail do próprio teste; teste que compara o `@Pattern` de `role` com `Role.values()`; caminho do controller em `@RequestMapping(PATH)`; condição sempre verdadeira de `status` removida em `EmployeeSpecifications`.
- **Revisão do diff da T28 (29/11/2026):**
  - Bloqueante de segurança resolvido: NUL no `department` (POST e filtro) chegava ao banco e gerava 500, contrariando o R001-06 CA-02. O `KnownDepartmentValidator` recusa caractere de controle (`Character.CONTROL`, o mesmo `\p{Cc}`) antes de consultar a porta. O teste de ponta a ponta confirmou o 500 antes da correção.
  - O `strip()` (R001-03 CA-03) roda antes da checagem de caractere de controle: `\t`, `\n` e `\r` nas pontas são removidos, e o CA-04 vale para o nome já aparado (`"Ana\nSouza"` → 400; `"Ana Souza\n"` → gravado como `"Ana Souza"`). NUL nas pontas continua 400, porque não é espaço em branco.
  - `Employee.restore` também recusa nome com caractere de controle. Uma linha gravada antes da T28 com esse caractere (só possível em volumes locais antigos) passa a gerar erro ao ser lida; a solução é recriar o volume local (ação destrutiva, com aprovação). Um `CHECK` na coluna é avaliado na Fase 4.
  - `department` acima de 50 caracteres gera dois erros no mesmo campo (`@Size` e `@KnownDepartment`); mantido, pois cumpre o R001-06 CA-04.
  - Fase 3: mover `NO_CONTROL_CHARACTERS` do controller para `adapter.in.web.validation` quando surgirem os novos DTOs.
- Achados adiados (revisão de 29/11/2026): validar nome e cargo antes das consultas ao banco e as orientações de segurança para a Fase 3 (ordem carregar → 404 → 403 no DELETE; alcance da listagem separado dos filtros; unicidade e existência só no caso de uso, depois da política; `toString` mascarado em records com segredo; liberação explícita do Swagger). Para a Fase 4 ou para as limitações do README: limite de tamanho do corpo, chave JSON duplicada, checksum do Maven Wrapper e usuário do banco sem superusuário. O log ERROR do Hibernate em colisões de unicidade é mantido, pela visibilidade de erros SQL reais; ele não contém dados pessoais.
- ArchUnit: as regras que partem dos adaptadores usam `allowEmptyShould(true)` **temporariamente**, enquanto os pacotes estão vazios; o `allowEmptyShould` é removido ao concluir a T15.
- Porta do banco no Compose publicada só em `127.0.0.1` (decisão do orquestrador em 28/11/2026, sugerida pelo `devops-docs`): a execução local continua funcionando e o banco não fica exposto na rede.
- Testes de integração com sufixo `IT`, executados pelo Failsafe no `verify`; `UserApiApplicationTests` do Initializr é substituído por `UserApiApplicationIT` (Dúvida 2 = B).
- Imagem do PostgreSQL nos testes igual à do Compose (mesma versão maior, a **conferir**), para que teste e execução usem o mesmo banco.

## Dúvidas
| # | Dúvida | Opções | Recomendação | Resposta |
|---|---|---|---|---|
| 1 | Os critérios que dependem do PostgreSQL real (R001-05 CA-03, R001-11 CA-05, R001-13 CA-01, R001-06 CA-03 e o comportamento de filtros/ordenação/contagem no banco) ficam só com testes de tradução de exceção + fumaça manual no Compose? | A) Sim, como está neste design; prova automatizada na Fase 4 (spec inalterada). B) Antecipar Testcontainers **só** para um teste de integração do adaptador de persistência e um teste de contexto (exige ajustar o "Fora de escopo" da spec, aprovar a dependência e ter o Docker ligado no `verify`). | **B**, se o cronograma de domingo permitir (cerca de 1 a 2 h): sem ele, cerca de dez critérios ficam só com evidência manual, e o R001-11 CA-05 não tem prova real nenhuma. Se o tempo apertar, A, com a lacuna registrada na `verification.md`. | B (28/11/2026, escolhida pelo usuário). Depende do ajuste do `requirements.md` (T00) |
| 2 | O teste `UserApiApplicationTests#contextLoads` do Initializr sobe o contexto completo e exige banco; sem banco, o `verify` falha. | A) Removê-lo na T02 (ação destrutiva, com aprovação), registrando que a subida do contexto é verificada pela fumaça no Compose e, na Fase 4, por teste com Testcontainers. B) Mantê-lo e reescrevê-lo com Testcontainers (só se a Dúvida 1 for B). C) Mantê-lo como está (o `verify` quebra sem banco). | Seguir a Dúvida 1: **B** se lá for B; senão **A**. C não é aceitável. Nenhuma das opções enfraquece um teste de requisito: o teste atual não verifica nenhum critério. | B (28/11/2026, consequência da Dúvida 1): reescrito como `UserApiApplicationIT` com Testcontainers |
