# 002 — Contas de acesso e autenticação (Fase 3): design

- **Status:** Aprovado em 29/11/2026 (escrito em 29/11/2026; Dúvida 1 respondida pelo usuário: A)
- **Requisitos:** `requirements.md` desta pasta (aprovado em 29/11/2026). As respostas da tabela de dúvidas do requirements são seguidas sem reabrir.
- **ADR relacionado:** `docs/adr/0002-tokens-no-corpo-da-resposta.md` (R002-25, status "Proposto")

Convenções:
- **"conferir"**: o item (classe, método, propriedade ou comportamento de biblioteca) deve ser confirmado na documentação oficial da versão em uso (Spring Boot 3.5.16 e o Spring Security do BOM dele) pelo java-developer ou pelo orquestrador **antes** de ser usado. Se não existir como descrito, o design é ajustado (com aprovação) antes do código.
- Nenhuma versão de biblioteca é fixada aqui: todas as dependências novas são gerenciadas pelo BOM do Spring Boot 3.5.16 (a confirmar com `.\mvnw.cmd dependency:tree` na T15).
- "Decisão do design" marca escolhas internas e reversíveis deste documento. Nada aqui é decisão do usuário, exceto o que já está no requirements aprovado.

## Visão geral

```
POST /auth/login ──► AuthController ──► LoginUseCase ──► AccountRepository (SELECT ... FOR NO KEY UPDATE)
                                                     ├─► PasswordHasher (BCrypt)
                                                     ├─► SessionRepository (nova sessão + hash do refresh)
                                                     └─► AccessTokenIssuer (JWT RS256)

Qualquer rota protegida ──► BearerTokenAuthenticationFilter (Spring Security)
                            ├─► JwtDecoder (assinatura RS256, emissor, expiração; relógio injetado)
                            └─► AuthenticatedUserJwtConverter ──► LoadAuthenticatedUserUseCase
                                   (relê sessão, conta, situação, cargo e departamento no banco)
```

O access token só prova "quem" (`sub`) e "qual sessão" (`sid`). Todo o resto (sessão válida, conta ativa, troca obrigatória, cargo e departamento) é lido do banco a cada requisição (R002-14). Por isso o logout e as demais revogações valem na hora para o access token já emitido (R002-15).

## Pacotes

Pacote base `com.user.userapi` (abreviado `…`). Novos pacotes e classes principais:

```
…domain.account                 Java puro
    Account, AccountType, PasswordHash, PasswordPolicy, PasswordRuleViolation, LoginEligibility,
    FailedAttemptOutcome, Session, SessionId, RevocationReason, RefreshTokenHash, RefreshTokenEntry,
    InvalidAccountDataException
…application.shared.port.out    TransactionRunner
…application.account
    port.in     LoginUseCase, RefreshSessionUseCase, LogoutUseCase, ChangePasswordUseCase,
                LoadAuthenticatedUserUseCase, CreateFirstAdminUseCase
    port.out    AccountRepository, SessionRepository, PasswordHasher, RefreshTokenGenerator, AccessTokenIssuer
    service     LoginService, RefreshSessionService, LogoutService, ChangePasswordService,
                LoadAuthenticatedUserService, CreateFirstAdminService
    (records)   LoginCommand, ChangePasswordCommand, IssuedTokens, AuthenticatedUser
    (exceções)  InvalidCredentialsException, InvalidRefreshTokenException,
                PasswordChangeRequiredException, SessionNoLongerValidException,
                CurrentPasswordMismatchException, InvalidNewPasswordException,
                AccountIdAlreadyExistsException, FirstAdminConfigurationException
…adapter.in.web                 AuthController, LoginRequest, RefreshRequest, ChangePasswordRequest, TokenResponse
…adapter.in.web.validation      ValidPassword, ValidPasswordValidator
…adapter.in.web.security        AuthenticatedUserJwtConverter, AuthenticatedUserToken,
                                ProblemDetailAuthenticationEntryPoint, ProblemDetailAccessDeniedHandler,
                                ProblemDetailRequestRejectedHandler, ProblemResponses,
                                PublicAuthRoutesBearerTokenResolver
…adapter.out.persistence        AccountJpaEntity, SessionJpaEntity, RefreshTokenJpaEntity, repositórios Spring Data,
                                AccountJpaMapper, SessionJpaMapper, AccountPersistenceAdapter, SessionPersistenceAdapter
…adapter.out.security           BCryptPasswordHasher, SecureRandomRefreshTokenGenerator, JwtAccessTokenIssuer
…infrastructure                 SecurityConfiguration, JwtConfiguration, JwtProperties, RsaPrivateKeyLoader,
                                AdminBootstrapProperties, FirstAdminInitializer, SpringTransactionRunner,
                                UseCaseConfiguration (beans novos), OpenApiConfiguration (Bearer)
```

A application continua sem anotações do Spring; os serviços são instanciados em `UseCaseConfiguration`.

## Modelo de domínio

Pacote `…domain.account`. Sem `org.springframework`, `jakarta.*`, `org.hibernate`, `com.fasterxml.jackson` nem `com.nimbusds` (ArchUnit, R002-01 CA-03). Só JDK.

### Funcional da conta
A conta usa o objeto de valor existente `EmployeeId` (9 dígitos, `^[1-9][0-9]{8}$`) como funcional, inclusive para o `ADMIN`. **Decisão do design:** reaproveitar o objeto de valor evita duas regras iguais para a mesma funcional (seção 4.3: uma só funcional, única entre todas as contas). O nome `EmployeeId` é histórico; renomear para algo como `Funcional` mexeria em dezenas de arquivos da spec 001 sem ganho funcional e fica fora desta spec.

### Agregado `Account` (raiz) — R002-01, R002-02, R002-18, R002-20

| Atributo | Tipo | Observação |
|---|---|---|
| `id` | `EmployeeId` | funcional; imutável |
| `type` | `AccountType` | `EMPLOYEE` ou `ADMIN`; imutável |
| `passwordHash` | `PasswordHash` (pode ser ausente) | ausente = **sem senha utilizável** (R002-02 CA-02) |
| `passwordChangeRequired` | `boolean` | sempre `true` quando não há senha utilizável |
| `failedAttempts` | `int` | 0 a 4 (ao chegar a 5, bloqueia e volta a 0) |
| `lockedUntil` | `Instant` (pode ser `null`) | fim do bloqueio |
| `createdAt`, `updatedAt` | `Instant` | do `Clock` da application |

Constantes: `MAX_FAILED_ATTEMPTS = 5`, `LOCK_DURATION = Duration.ofMinutes(15)`.

Métodos com intenção (sem setters; campos mutáveis só `passwordHash`, `passwordChangeRequired`, `failedAttempts`, `lockedUntil`, `updatedAt`):
- `static Account newEmployeeAccount(EmployeeId id, Instant now)`: `EMPLOYEE`, sem senha utilizável, troca obrigatória, 0 tentativas. Uso: `POST /employees` (R002-02 CA-02).
- `static Account newAdmin(EmployeeId id, PasswordHash initialHash, Instant now)`: `ADMIN`, troca obrigatória (R002-21 CA-01).
- `static Account restore(...)`: reconstrução pelo mapeador; revalida invariantes.
- `boolean isLockedAt(Instant now)`: `lockedUntil != null && now.isBefore(lockedUntil)`. Às 10:15:00 de um bloqueio iniciado às 10:00:00, não está mais bloqueada (R002-20 CA-03).
- `boolean hasUsablePassword()`.
- `LoginEligibility loginEligibility(boolean holderActive, Instant now)`: `LOCKED`, `INACTIVE`, `NO_USABLE_PASSWORD` ou `ELIGIBLE`. `holderActive` é sempre `true` para `ADMIN`; para `EMPLOYEE`, é a situação do `Employee` (lida pela application). Só `ELIGIBLE` leva à verificação real da senha (R002-20 CA-07).
- `FailedAttemptOutcome registerFailedAttempt(Instant now)`: exige não estar bloqueada; incrementa; na 5ª falha define `lockedUntil = now + 15 min`, zera a contagem e devolve `LOCKED`; senão devolve `COUNTED` (R002-20 CA-01, CA-08).
- `void registerSuccessfulAuthentication(Instant now)`: zera a contagem e limpa `lockedUntil` (R002-05 CA-04, R002-20 CA-05).
- `void changePassword(PasswordHash newHash, Instant now)`: grava o novo hash, desliga a troca obrigatória, zera a contagem e o bloqueio (R002-16 CA-01, R002-20 CA-05). A regra "nova diferente da atual" precisa do texto da senha e do hasher, então é verificada pela application antes de chamar este método.
- `toString()` mostra só `id`, `type` e se há troca obrigatória; nunca o hash (R002-24 CA-03).

Invariantes: `failedAttempts` entre 0 e 4; sem senha utilizável ⇒ `passwordChangeRequired = true`; argumentos obrigatórios não nulos. Violação → `InvalidAccountDataException`.

A **situação ativa/inativa não é guardada na conta**: para `EMPLOYEE`, a fonte de verdade é `employees.status`; o `ADMIN` é sempre ativo. **Decisão do design:** evita dois campos de situação que poderiam divergir; a exclusão (spec 001) continua mudando só o `Employee`.

### Objetos de valor e enums
- **`AccountType`**: `EMPLOYEE`, `ADMIN`.
- **`PasswordHash`** (record): texto do hash (não vazio). `toString()` → `PasswordHash[***]`. O domínio não sabe calcular nem conferir o hash (porta `PasswordHasher`).
- **`PasswordPolicy`** (classe utilitária pura) — R002-18: `List<PasswordRuleViolation> violationsOf(String raw)`:
  - `TOO_SHORT`: menos de 12 caracteres; `TOO_LONG`: mais de 64 caracteres; `TOO_MANY_BYTES`: mais de 72 bytes em UTF-8; nulo → `TOO_SHORT`.
  - **Decisão do design:** "caractere" é contado em *code points* (`String.codePointCount`), para que um emoji conte como 1 caractere, como o usuário o percebe. O limite de 72 bytes do BCrypt é conferido à parte, com `getBytes(UTF_8).length` (R002-18 CA-03).
  - Cada violação tem mensagem fixa em português ("A senha deve ter pelo menos 12 caracteres.", "A senha deve ter no máximo 64 caracteres.", "A senha deve ter no máximo 72 bytes em UTF-8 (caracteres acentuados e emojis ocupam mais de 1 byte)."). Usada pelo validador web, pela troca de senha e pela criação do primeiro `ADMIN` (R002-21 CA-06), para que a regra exista num só lugar.
- **`LoginEligibility`**, **`FailedAttemptOutcome`** (`COUNTED`, `LOCKED`): enums.
- **`SessionId`** (record com `UUID`): `static SessionId newRandom()` (`UUID.randomUUID()`, que usa `SecureRandom`), `static Optional<SessionId> parse(String)`.
- **`RefreshTokenHash`** (record com texto hexadecimal de 64 caracteres): `static RefreshTokenHash of(String rawToken)` calcula SHA-256 com `java.security.MessageDigest` (JDK). **Decisão do design:** SHA-256 sem sal basta porque o refresh token tem 256 bits aleatórios (não é adivinhável como uma senha); BCrypt seria lento sem ganho e impediria a busca pelo hash.
- **`RefreshTokenEntry`** (record): `hash`, `sessionId`, `issuedAt`, `usedAt` (pode ser `null`), com `isUsed()`.
- **`RevocationReason`**: `LOGOUT`, `PASSWORD_CHANGED`, `REFRESH_REUSE`, `ACCOUNT_LOCKED`, `EMPLOYEE_DEACTIVATED`. A spec 003 acrescenta `PASSWORD_RESET`.

### Agregado `Session` — R002-07, R002-11, R002-15
Agregado separado da conta (referencia a conta pela funcional), porque é criado, girado e revogado sem alterar a conta, e a concorrência da rotação fica restrita à sessão.

| Atributo | Tipo | Observação |
|---|---|---|
| `id` | `SessionId` | vai no claim `sid` do access token |
| `accountId` | `EmployeeId` | dono da sessão |
| `startedAt` | `Instant` | instante do login (R002-05 CA-04) |
| `expiresAt` | `Instant` | `startedAt + 4 h`; nunca muda (R002-11) |
| `revokedAt`, `revocationReason` | `Instant`, `RevocationReason` | ambos nulos ou ambos preenchidos |

Constantes: `DURATION = Duration.ofHours(4)`, `ACCESS_TOKEN_MAX_TTL = Duration.ofMinutes(15)`.

Métodos:
- `static Session open(SessionId id, EmployeeId accountId, Instant now)`.
- `boolean isActiveAt(Instant now)`: não revogada e `now.isBefore(expiresAt)`. Às 14:00:00 de uma sessão iniciada às 10:00:00, já não está ativa; às 13:59:59, está (R002-11 CA-01, CA-02).
- `Instant accessTokenExpiry(Instant now)`: `min(now + 15 min, expiresAt)` (R002-07 CA-02: refresh às 13:50:00 → expiração 14:00:00).
- `void revoke(RevocationReason reason, Instant now)`: idempotente (já revogada não muda).
- `restore(...)`.

Os refresh tokens de uma sessão (o atual e os já trocados) ficam numa tabela própria (ver "Dados"); a rotação usa uma atualização condicional no banco, e não um campo em memória, porque é ela que garante a segurança em concorrência (R002-13).

## Casos de uso e portas

Pacote `…application.account` (e `…application.shared.port.out`).

| Caso de uso | Porta de entrada | Portas de saída |
|---|---|---|
| Login (R002-05, 06, 07, 09, 20) | `LoginUseCase#login(LoginCommand): IssuedTokens` | `AccountRepository`, `EmployeeRepository`, `SessionRepository`, `PasswordHasher`, `RefreshTokenGenerator`, `AccessTokenIssuer`, `TransactionRunner`, `Clock` |
| Rotação do refresh (R002-10 a 13, 19) | `RefreshSessionUseCase#refresh(String refreshToken): IssuedTokens` | `SessionRepository`, `AccountRepository`, `EmployeeRepository`, `RefreshTokenGenerator`, `AccessTokenIssuer`, `TransactionRunner`, `Clock` |
| Logout (R002-15) | `LogoutUseCase#logout(AuthenticatedUser)` | `SessionRepository`, `Clock` |
| Troca da própria senha (R002-16, 18, 20) | `ChangePasswordUseCase#changePassword(AuthenticatedUser, ChangePasswordCommand)` | `AccountRepository`, `EmployeeRepository`, `SessionRepository`, `PasswordHasher`, `TransactionRunner`, `Clock` |
| Usuário autenticado a cada requisição (R002-14) | `LoadAuthenticatedUserUseCase#load(String subject, String sessionId): Optional<AuthenticatedUser>` | `SessionRepository`, `AccountRepository`, `EmployeeRepository`, `Clock` |
| Primeiro `ADMIN` (R002-21) | `CreateFirstAdminUseCase#createIfAbsent(String initialPassword): Optional<EmployeeId>` | `AccountRepository`, `EmployeeRepository`, `EmployeeIdGenerator`, `PasswordHasher`, `TransactionRunner`, `Clock` |
| Cadastro de funcionário, alterado (R002-02, 03) | `RegisterEmployeeUseCase` (existente) | + `AccountRepository`, `TransactionRunner` |
| Exclusão de funcionário, alterada (R002-17) | `DeactivateEmployeeUseCase` (existente) | + `SessionRepository`, `TransactionRunner` |

### Portas de saída
- **`TransactionRunner`** (`application.shared.port.out`): `<T> T inTransaction(Supplier<T> work)`. Uso concreto: cinco fluxos precisam gravar mais de uma linha de forma atômica (funcionário + conta; exclusão + revogação; falha + bloqueio + revogação; troca de senha + revogação; rotação). Implementação: `infrastructure.SpringTransactionRunner` com `TransactionTemplate` (spring-tx, já presente). Exceção de execução dentro do bloco desfaz a transação. Substitui a decisão da spec 001 "sem transação na application", que valia para fluxos de uma linha.
- **`AccountRepository`**: `boolean existsById(EmployeeId)`, `boolean existsAdmin()`, `Optional<Account> findById(EmployeeId)` (leitura simples), `Optional<Account> findByIdForUpdate(EmployeeId)` (lock de linha; exige transação), `void insert(Account)` (PK repetida → `AccountIdAlreadyExistsException`), `void update(Account)`, `void acquireAdminCreationLock()` (exige transação).
- **`SessionRepository`**: `void insert(Session)`, `Optional<Session> findById(SessionId)`, `boolean revoke(SessionId, RevocationReason, Instant)` (só se ainda não revogada), `int revokeAllActiveByAccount(EmployeeId, RevocationReason, Instant)`, `void addRefreshToken(SessionId, RefreshTokenHash, Instant issuedAt)`, `Optional<RefreshTokenEntry> findRefreshToken(RefreshTokenHash)`, `boolean markRefreshTokenUsed(RefreshTokenHash, Instant now)` (atualização condicional: `true` só para quem marcou primeiro).
- **`PasswordHasher`**: `PasswordHash hash(String raw)`, `boolean matches(String raw, PasswordHash hash)`, `void verifyAgainstDummy(String raw)` (gasta o mesmo tempo de uma verificação real contra um hash fictício; R002-06 CA-03).
- **`RefreshTokenGenerator`**: `String generate()`. Costura para testar sem aleatoriedade.
- **`AccessTokenIssuer`**: `String issue(EmployeeId subject, SessionId sessionId, Instant issuedAt, Instant expiresAt)`.
- Reaproveitadas: `EmployeeRepository#findById/existsById`, `EmployeeIdGenerator#next`.

### Records de aplicação
Todos com `toString()` que mascara senha e token (R002-24 CA-03):
- `LoginCommand(String id, String password)`.
- `ChangePasswordCommand(String currentPassword, String newPassword)`.
- `IssuedTokens(String accessToken, Instant accessTokenExpiresAt, String refreshToken, Instant sessionExpiresAt, boolean passwordChangeRequired)`.
- `AuthenticatedUser(EmployeeId accountId, SessionId sessionId, AccountType type, Role role, Department department, boolean passwordChangeRequired)`; `role` e `department` são `null` para o `ADMIN`. Sem segredo; o `toString()` padrão serve.

### Padrão "grava a falha e só depois responde"
Login, refresh e troca de senha precisam **confirmar** gravações mesmo quando a resposta é de erro (contagem de tentativas, bloqueio, revogação por reutilização). Lançar a exceção dentro do `TransactionRunner` desfaria essas gravações. Por isso o bloco transacional devolve um resultado (`sealed interface` interna ao serviço, por exemplo `LoginOutcome.Success` / `LoginOutcome.Failure`), e a exceção que vira 401/400/403 é lançada **depois** do commit. Teste unitário de cada serviço confere que a gravação acontece antes da exceção (`TransactionRunner` falso que executa o bloco e registra a ordem).

### Fluxo do login (`LoginService`) — R002-05, 06, 20
1. `now = Instant.now(clock)`.
2. Se `!EmployeeId.isValid(id)` → `hasher.verifyAgainstDummy(password)` → `InvalidCredentialsException`.
3. Em transação:
   1. `account = accountRepository.findByIdForUpdate(id)` (`SELECT ... FOR NO KEY UPDATE`). Ausente → verificação fictícia → falha.
   2. `holderActive = type == ADMIN || employeeRepository.findById(id).map(Employee::isActive).orElse(false)`.
   3. `account.loginEligibility(holderActive, now)` diferente de `ELIGIBLE` → verificação fictícia → falha, **sem contar tentativa** e sem mudar nada (R002-20 CA-07).
   4. Senha fora da `PasswordPolicy` (R002-06 CA-04, inclusive mais de 72 bytes) → verificação fictícia, e **conta como tentativa errada** (nenhuma senha gravada viola a política, então é certamente errada). Senão, `hasher.matches(password, hash)`.
   5. Errada → `account.registerFailedAttempt(now)`; `update`; se `LOCKED` → `sessionRepository.revokeAllActiveByAccount(id, ACCOUNT_LOCKED, now)` (Dúvida 5 = B) e log `WARN` "Conta {funcional} bloqueada por 15 minutos" → resultado `Failure`.
   6. Certa → `account.registerSuccessfulAuthentication(now)`; `update`; `session = Session.open(SessionId.newRandom(), id, now)`; `insert`; `raw = refreshTokenGenerator.generate()`; `addRefreshToken(session.id(), RefreshTokenHash.of(raw), now)`; `access = issuer.issue(id, session.id(), now, session.accessTokenExpiry(now))` → `Success(IssuedTokens)`.
4. Depois do commit: `Failure` → `InvalidCredentialsException` (sempre a mesma, sem motivo). `Success` → devolve os tokens.

Concorrência das tentativas (R002-20 CA-06): o `SELECT ... FOR NO KEY UPDATE` serializa as tentativas da mesma conta; nenhuma contagem se perde. A verificação BCrypt acontece com a linha travada (custo 10, ver "Decisões internas"); isso só serializa logins da **mesma** conta, o que é aceitável.

Tempo de resposta (R002-06 CA-03): todo caminho de falha passa por uma verificação BCrypt real ou fictícia. O caminho "senha errada" ainda grava a contagem (uma escrita a mais); a diferença residual de tempo é registrada nos riscos.

### Fluxo do refresh (`RefreshSessionService`) — R002-10 a 13, 19
Entrada: o refresh token recebido. Em transação:
1. `hash = RefreshTokenHash.of(raw)`; `entry = sessionRepository.findRefreshToken(hash)`. Ausente → `Failure(INVALID)` (inexistente ou malformado: R002-10 CA-02).
2. `session = findById(entry.sessionId())`.
3. `entry.isUsed()` → **reutilização**: `revoke(session, REFRESH_REUSE, now)` → `Failure(INVALID)` (R002-12 CA-01).
4. `!session.isActiveAt(now)` → `Failure(INVALID)` (revogada ou passou das 4 h: R002-10 CA-02, R002-11 CA-01).
5. Conta: `ADMIN` ou funcionário ativo; senão `Failure(INVALID)` (R002-10 CA-03).
6. `account.passwordChangeRequired()` → `Failure(PASSWORD_CHANGE_REQUIRED)`, sem girar o token (R002-19 CA-04, Dúvida 7 = B).
7. `claimed = markRefreshTokenUsed(hash, now)` — `UPDATE refresh_tokens SET used_at = :now WHERE token_hash = :hash AND used_at IS NULL`. Zero linhas → outra requisição girou o mesmo token ao mesmo tempo → tratada como reutilização (Dúvida 3 = A): `revoke(session, REFRESH_REUSE, now)` → `Failure(INVALID)` (R002-13 CA-02).
8. Novo refresh: `addRefreshToken(session.id(), RefreshTokenHash.of(novo), now)`; novo access token com `session.accessTokenExpiry(now)` → `Success`.

Depois do commit: `INVALID` → `InvalidRefreshTokenException` (401); `PASSWORD_CHANGE_REQUIRED` → `PasswordChangeRequiredException` (403); `Success` → tokens.

**Mecanismo de concorrência (R002-13):** a atualização condicional do passo 7. No PostgreSQL (nível *read committed*, padrão), duas transações que atualizam a mesma linha se serializam pelo lock de linha: a segunda espera a primeira terminar e reavalia o `WHERE` sobre a versão confirmada; como `used_at` já não é nulo, ela atualiza 0 linhas. Assim, no máximo uma requisição recebe tokens (CA-01), e a perdedora revoga a sessão, invalidando também os tokens da vencedora (CA-02). Defesa adicional no banco: índice único parcial `ux_refresh_tokens_one_current (session_id) WHERE used_at IS NULL`, que torna impossível existir dois refresh tokens não usados na mesma sessão (CA-03); a vencedora marca o antigo como usado antes de inserir o novo, na mesma transação.

### Fluxo do logout (`LogoutService`) — R002-15
`sessionRepository.revoke(user.sessionId(), LOGOUT, now)`. Se a sessão já tiver sido revogada entre a autenticação e esta chamada, a operação não muda nada e a resposta continua 204 (idempotente). Só a sessão do token é revogada (R002-15 CA-04). O access token deixa de valer na próxima requisição porque `LoadAuthenticatedUserUseCase` encontra a sessão revogada (CA-02).

### Fluxo da troca de senha (`ChangePasswordService`) — R002-16, 18, 20
Em transação:
1. `account = findByIdForUpdate(user.accountId())`; `session = findById(user.sessionId())`; sessão não ativa → `Failure(SESSION_INVALID)` (cobre a corrida com bloqueio, logout ou exclusão entre o filtro e o caso de uso). Conta `EMPLOYEE` com funcionário ausente ou inativo em `employeeRepository.findById` → `Failure(SESSION_INVALID)`, sem contar tentativa (R002-16 CA-08, decisão do usuário em 30/11/2026); o `ADMIN` não passa por essa checagem.
2. Senha atual fora da política ou `!matches(current, hash)` → `account.registerFailedAttempt(now)`; `update`; se `LOCKED` → `revokeAllActiveByAccount(id, ACCOUNT_LOCKED, now)` → `Failure(CURRENT_PASSWORD_MISMATCH)` (R002-16 CA-04, R002-20 CA-04).
3. Nova senha com violações da `PasswordPolicy` → `Failure(NEW_PASSWORD_INVALID, violações)` (defesa; a web já valida, R002-18 CA-01 a CA-03).
4. `matches(new, hash)` → `Failure(NEW_PASSWORD_SAME_AS_CURRENT)` (R002-18 CA-04). Não conta tentativa (a senha atual estava certa) e não zera a contagem (a troca não foi concluída).
5. `account.changePassword(hasher.hash(new), now)`; `update`; `revokeAllActiveByAccount(id, PASSWORD_CHANGED, now)` → `Success` (R002-16 CA-01, CA-02).

Depois do commit: `SESSION_INVALID` → `SessionNoLongerValidException` (401); `CURRENT_PASSWORD_MISMATCH` → `CurrentPasswordMismatchException` (400 no campo `currentPassword`); `NEW_PASSWORD_*` → `InvalidNewPasswordException` (400 no campo `newPassword`).

**Decisão do design:** quando o erro de senha atual é o 5º e bloqueia a conta, a resposta continua sendo o mesmo 400 do CA-04 (sem aviso, R002-20 CA-10); a sessão já foi revogada, e a próxima requisição recebe 401.

### Usuário autenticado a cada requisição (`LoadAuthenticatedUserService`) — R002-14
Entrada: `sub` e `sid` do JWT já validado.
1. `EmployeeId.isValid(sub)` e `SessionId.parse(sid)`; inválidos → vazio.
2. `session = findById(sid)`; ausente, `!isActiveAt(now)` ou `session.accountId() != sub` → vazio.
3. `account = accountRepository.findById(sub)`; ausente → vazio.
4. `EMPLOYEE`: `employee = employeeRepository.findById(sub)`; ausente ou inativo → vazio. Cargo e departamento vêm **deste** registro (R002-14 CA-03, CA-04).
5. Devolve `AuthenticatedUser(..., account.passwordChangeRequired())`.

São três leituras por chave primária por requisição, sem lock. Vazio vira 401 (ver "Integração com o Spring Security").

### Primeiro `ADMIN` (`CreateFirstAdminService`) — R002-21
Até 3 tentativas, cada uma em **uma transação inteira** com os passos abaixo. Se o `insert` do passo 5 lançar `AccountIdAlreadyExistsException` (um cadastro de funcionário gravou a mesma funcional entre a verificação e a gravação), a transação é desfeita e a tentativa seguinte recomeça do passo 1; a repetição fica fora da transação porque, no PostgreSQL, uma violação de restrição invalida a transação em curso. Esgotadas as 3 → `FirstAdminConfigurationException("Não foi possível criar o ADMIN: a funcional sorteada colidiu com outro cadastro em 3 tentativas seguidas.")` (R002-21 CA-08, decisão do usuário em 30/11/2026; o limite 3 é decisão interna).

Em cada transação:
1. `accountRepository.acquireAdminCreationLock()` — `SELECT pg_advisory_xact_lock(<constante>)`: lock consultivo do PostgreSQL, liberado no fim da transação. Duas instâncias subindo juntas executam este bloco uma de cada vez (R002-21 CA-04).
2. `existsAdmin()` → devolve vazio, sem exigir a variável e sem tocar na senha existente (CA-03).
3. Senha inicial ausente ou em branco → `FirstAdminConfigurationException("A variável de ambiente APP_SECURITY_ADMIN_INITIAL_PASSWORD é obrigatória enquanto não existir conta ADMIN.")`. Com violações da `PasswordPolicy` → mesma exceção, com o nome da variável e as mensagens das regras violadas (CA-06). Nunca inclui o valor.
4. Até 10 tentativas: `id = generator.next()`; repete se `accountRepository.existsById(id) || employeeRepository.existsById(id)` (os registros de sandbox sem conta também ocupam funcionais). Esgotadas → `FirstAdminConfigurationException("Não foi possível gerar uma funcional livre para o ADMIN.")`.
5. `insert(Account.newAdmin(id, hasher.hash(password), now))` → devolve `id`.

**Decisão do design:** lock consultivo em vez de um índice único "só um ADMIN". O índice impediria o `ADMIN` de demonstração da spec 004, e as migrations não podem variar por perfil (seção 7.4). O lock garante a idempotência sem limitar o número de contas `ADMIN` no schema.

`infrastructure.FirstAdminInitializer` (`ApplicationRunner`) chama o caso de uso na subida e, se uma conta foi criada, registra em `INFO`: `Primeiro ADMIN criado. Funcional: 123456789. Faça login com a senha inicial e troque a senha.` (CA-02). A exceção do caso de uso interrompe a subida da aplicação (exceção em `ApplicationRunner` faz o `SpringApplication.run` falhar; **conferir** na documentação do Boot 3.5, "Using the ApplicationRunner or CommandLineRunner").

### Alterações nos casos de uso da spec 001
- **`RegisterEmployeeService`** (R002-02 CA-02, R002-03 CA-01, CA-03): o laço de até 10 tentativas passa a verificar `employeeRepository.existsById(id) || accountRepository.existsById(id)` e, para cada tentativa, abre **uma** transação com `employeeRepository.saveNew(employee)` + `accountRepository.insert(Account.newEmployeeAccount(id, now))`. Colisão de PK em qualquer das duas tabelas (`EmployeeIdAlreadyExistsException` ou `AccountIdAlreadyExistsException`) desfaz a transação inteira e conta como tentativa. A transação é por tentativa, e não em volta do laço: no PostgreSQL, uma violação de restrição invalida a transação em curso. A ordem atual (departamento → e-mail → funcional) não muda; a política de autorização entra na spec 003.
- **`DeactivateEmployeeService`** (R002-17 CA-01): em uma transação, `employee.deactivate(now)` + `update` + `sessionRepository.revokeAllActiveByAccount(id, EMPLOYEE_DEACTIVATED, now)`. Registros de sandbox sem conta: a revogação afeta 0 linhas. O `DELETE` da funcional do `ADMIN` continua 404, porque o `ADMIN` não está em `employees` (R002-02 CA-04).
- Os construtores mudam; `UseCaseConfiguration` e os testes unitários existentes (`RegisterEmployeeServiceTest`, `DeactivateEmployeeServiceTest`) são ajustados para os novos colaboradores, **sem remover nenhuma asserção**.

### Exceções e mapeamento HTTP

| Exceção | Camada | HTTP |
|---|---|---|
| `InvalidCredentialsException` | application | 401 uniforme do login |
| `InvalidRefreshTokenException` | application | 401 |
| `SessionNoLongerValidException` | application | 401 |
| `PasswordChangeRequiredException` | application | 403 (refresh durante a troca obrigatória) |
| `CurrentPasswordMismatchException` | application | 400, `errors` = [{`currentPassword`, "Senha atual incorreta."}] |
| `InvalidNewPasswordException` | application | 400, `errors` = [{`newPassword`, mensagem da regra}] |
| `AccountIdAlreadyExistsException` | application (lançada pelo adaptador) | tratada no laço; se escapar, 500 |
| `FirstAdminConfigurationException` | application | não chega à API: interrompe a subida |
| `InvalidAccountDataException` | domain | 500 genérico (erro de programação ou dado corrompido) |
| Falha de autenticação no filtro (sem token, token inválido, sessão/conta inválida) | Spring Security | 401 pelo `ProblemDetailAuthenticationEntryPoint` |
| Autenticado com troca obrigatória em rota que exige senha em dia | Spring Security | 403 pelo `ProblemDetailAccessDeniedHandler` |

## Contratos da API

Todos os erros em `application/problem+json`, com `type`, `title`, `status`, `detail` e `instance` (padrão do `ProblemDetail`), textos em português, sem `errors` nos 401/403. Todo 401 traz `WWW-Authenticate: Bearer` **sem** `error_description` (para não vazar a mensagem da biblioteca de JWT, R002-24 CA-01).

| Método e rota | Requisição | Respostas (status e corpo) |
|---|---|---|
| `POST /auth/login` (pública) | JSON `{ "id": "123456789", "password": "..." }`; ambos obrigatórios (`@NotNull`), sem outra validação de formato; propriedade desconhecida → 400 | **200** + `TokenResponse` + `Cache-Control: no-store`, sem `Set-Cookie`; **400** JSON malformado, corpo vazio, propriedade desconhecida ou campo ausente; **401** uniforme |
| `POST /auth/refresh` (pública) | JSON `{ "refreshToken": "..." }` (`@NotNull`) | **200** + `TokenResponse` + `Cache-Control: no-store`; **400** corpo inválido; **401** token inexistente, usado, de sessão revogada/expirada ou de conta inativa; **403** troca de senha obrigatória |
| `POST /auth/logout` | `Authorization: Bearer <access>`; corpo ignorado | **204**; **401** sem token, token inválido ou sessão revogada |
| `POST /auth/change-password` | `Authorization: Bearer <access>`; JSON `{ "currentPassword": "...", "newPassword": "..." }`; `currentPassword` `@NotNull`; `newPassword` `@NotNull` + `@ValidPassword` | **204**; **400** corpo inválido, senha atual incorreta (`currentPassword`), nova fora das regras ou igual à atual (`newPassword`); **401** sem token, token inválido ou sessão revogada |
| `GET/POST /employees`, `DELETE /employees/{id}` | `Authorization: Bearer <access>` | contratos da spec 001, mais **401** sem autenticação válida e **403** troca de senha obrigatória |

`TokenResponse`:
```json
{
  "accessToken": "eyJ...",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "refreshToken": "q3Yp...",
  "sessionExpiresAt": "2026-11-30T14:00:00Z",
  "passwordChangeRequired": false
}
```
- `expiresIn`: segundos até a expiração do access token (no máximo 900; menos quando a sessão termina antes, R002-07 CA-02).
- `sessionExpiresAt`: fim da sessão (ISO-8601, UTC); o refresh deixa de funcionar nesse instante.
- `passwordChangeRequired`: informa o cliente de que só poderá trocar a senha ou sair (R002-19). Só aparece depois de uma autenticação bem-sucedida; não revela nada a terceiros.
- `toString()` do record mascara os dois tokens.

Textos fixos (constantes no `ApiExceptionHandler` e nos componentes de segurança):

| Situação | `title` | `detail` |
|---|---|---|
| 401 do login (todos os casos do R002-06 CA-01) | "Não autenticado" | "Funcional ou senha inválidos." |
| 401 do refresh | "Não autenticado" | "Sessão inválida ou expirada. Faça login novamente." |
| 401 do filtro (sem token, token inválido/expirado, sessão revogada, conta inativa) e da troca com sessão inválida | "Não autenticado" | "Autenticação ausente, inválida ou expirada." |
| 403 troca obrigatória em rota protegida | "Acesso negado" | "A troca de senha é obrigatória. Use POST /auth/change-password ou faça logout." |
| 403 refresh com troca obrigatória | "Acesso negado" | "A troca de senha é obrigatória. Faça login novamente e troque a senha." |
| 400 | "Requisição inválida" (padrão existente) | conforme o caso, com `errors` |

**Decisão do design (nomes dos campos):** o login usa `"id"` porque, em toda a API, a funcional se chama `id` (URLs e `EmployeeResponse`); o OpenAPI descreve o campo como "funcional (9 dígitos)". Os demais nomes seguem o vocabulário usual de OAuth (`accessToken`, `refreshToken`, `tokenType`, `expiresIn`) em camelCase, como o resto do JSON da API.

### Adaptador web
- **`AuthController`** (`@RequestMapping("/auth")`), quatro métodos; recebe as portas de entrada; converte DTO ↔ comando; `ResponseEntity.ok().cacheControl(CacheControl.noStore())` no login e no refresh (R002-23). Logout e troca recebem o usuário com `@AuthenticationPrincipal AuthenticatedUser` (**conferir** que o principal do `AuthenticatedUserToken` é resolvido assim).
- **DTOs** (records, `toString()` mascarado): `LoginRequest(String id, String password)`, `RefreshRequest(String refreshToken)`, `ChangePasswordRequest(String currentPassword, String newPassword)`, `TokenResponse`.
- **`@ValidPassword` / `ValidPasswordValidator`** em `adapter.in.web.validation`: delega para `PasswordPolicy.violationsOf`; nulo é válido (o `@NotNull` já reporta); cada violação vira uma mensagem no campo. Só na troca de senha; o login não valida formato de senha (R002-06 CA-04).
- **`ApiExceptionHandler`**: novos `@ExceptionHandler` conforme a tabela de exceções. Os 401 do login usam sempre as mesmas constantes de texto, para que os corpos sejam idênticos (R002-06 CA-02).
- A propriedade desconhecida no corpo já gera 400 (configuração global da spec 001).

## Integração com o Spring Security

### Cadeia de filtros (`infrastructure.SecurityConfiguration`)
Um único `SecurityFilterChain`:
- `csrf` desativado: a API não usa cookie nem sessão; a autenticação vai no cabeçalho `Authorization`, que um navegador não envia sozinho a partir de outro site (ver ADR 0002).
- `sessionManagement(STATELESS)`; `httpBasic`, `formLogin`, `logout` e `requestCache` desativados (R002-22 CA-04).
- `authorizeHttpRequests`:
  - `POST /auth/login`, `POST /auth/refresh`: `permitAll` (CA-02).
  - `/swagger-ui.html`, `/swagger-ui/**`, `/v3/api-docs`, `/v3/api-docs/**`: `permitAll` (CA-03; caminhos padrão do springdoc já usados na spec 001).
  - `/error`: `permitAll` (despacho interno de erro do contêiner).
  - `POST /auth/logout`, `POST /auth/change-password`: `authenticated()` (R002-19 CA-02).
  - Qualquer outra requisição: `hasAuthority("PASSWORD_OK")` (negação por padrão; ver Dúvida 1).
- `oauth2ResourceServer(o -> o.jwt(j -> j.decoder(jwtDecoder).jwtAuthenticationConverter(converter)).bearerTokenResolver(resolver).authenticationEntryPoint(entryPoint).accessDeniedHandler(deniedHandler))` e `exceptionHandling` com o mesmo `entryPoint` e `deniedHandler`, para que a falta de token também saia em Problem Details.
- **Conferir** na documentação do Spring Security 6 (versão do BOM do Boot 3.5.16) os nomes exatos desses métodos de configuração em DSL lambda.

### Componentes (`adapter.in.web.security`)
- **`AuthenticatedUserJwtConverter`** implementa `Converter<Jwt, AbstractAuthenticationToken>`: lê só `sub` e `sid` do `Jwt` e chama `LoadAuthenticatedUserUseCase#load`. Vazio → lança `InvalidBearerTokenException` com texto genérico (a falha vira 401 pelo `entryPoint`; **conferir** que uma `AuthenticationException` lançada pelo conversor é tratada pelo `BearerTokenAuthenticationFilter` como falha de autenticação; o teste web `SecurityRulesWebTest#tokenOfRevokedSessionReturns401` prova o comportamento). Outros claims do token (por exemplo `role` ou `department` forjados) são ignorados (R002-14 CA-04). **Falha de infraestrutura** (decisão do usuário em 01/12/2026, revisão de segurança S2): uma exceção que não seja `AuthenticationException` (por exemplo, banco fora) é relançada como `AuthenticationServiceException`, sem expor a causa ao cliente. O `ProblemDetailAuthenticationEntryPoint` responde a ela com **500** em Problem Details genérico, sem `WWW-Authenticate`, porque não é falha de credencial e não deve levar o cliente a refazer o login. Por padrão, o `BearerTokenAuthenticationFilter` do Spring Security 6.5 relança `AuthenticationServiceException` (`AuthenticationEntryPointFailureHandler#rethrowAuthenticationServiceException = true`, conferido nas fontes 6.5.11). Por isso a `SecurityConfiguration` usa `withObjectPostProcessor` para instalar no filtro um `AuthenticationEntryPointFailureHandler(entryPoint)` com `setRethrowAuthenticationServiceException(false)`. As falhas de credencial continuam em 401. Testes: `AuthenticatedUserJwtConverterTest#infrastructureFailureBecomesAuthenticationServiceException`, `ProblemDetailAuthenticationEntryPointTest#authenticationServiceExceptionReturns500Problem`.
- **`AuthenticatedUserToken`** estende `AbstractAuthenticationToken`: principal = `AuthenticatedUser`; credenciais = `null` (o token não é guardado); autoridade `PASSWORD_OK` só quando `passwordChangeRequired == false`. Sem autoridades de cargo: a autorização por cargo e departamento é da política pura da spec 003, não do Spring Security.
- **`ProblemDetailAuthenticationEntryPoint`** (`AuthenticationEntryPoint`): 401, `WWW-Authenticate: Bearer`, corpo `ProblemDetail` serializado com o `ObjectMapper` do Spring, `Content-Type: application/problem+json`. Nunca usa a mensagem da exceção.
- **`ProblemDetailAccessDeniedHandler`** (`AccessDeniedHandler`): 403 com o texto da troca obrigatória. Nesta spec, a única negação no filtro é a falta de `PASSWORD_OK`; a spec 003 revisa o texto se surgirem outras.
- **`PublicAuthRoutesBearerTokenResolver`** (`BearerTokenResolver`): delega ao `DefaultBearerTokenResolver`, exceto em `POST /auth/login` e `POST /auth/refresh`, onde devolve `null`. Sem isso, um cliente que mandasse o access token expirado no cabeçalho ao chamar o refresh receberia 401 do filtro antes de chegar à rota pública. Token na query string continua desligado (padrão do `DefaultBearerTokenResolver`; **conferir**).
- **`ProblemDetailRequestRejectedHandler`** (`RequestRejectedHandler`, bean detectado pelo `WebSecurity`): o `StrictHttpFirewall` padrão continua ligado; a recusa (por exemplo `;`, `%2F` na URI) responde 400 em Problem Details, título "Requisição inválida", texto fixo "A requisição contém caracteres ou trechos não permitidos.", sem `instance` (não ecoa a URI). Decisão do usuário em 30/11/2026; altera a correção 5 da spec 001. `ProblemResponses` é o auxiliar que escreve o `application/problem+json` dos três tratadores.

### Chave e JWT (`infrastructure.JwtConfiguration`)
- **Algoritmo:** **RS256** (RSA PKCS#1 v1.5 com SHA-256), chave RSA de **no mínimo 2048 bits**; o README orienta gerar 3072. **Decisão do design:** RSA em vez de EC porque a chave privada PKCS#8 é lida só com a JDK (`KeyFactory.getInstance("RSA")`) e a chave pública é derivada da própria chave privada (`RSAPrivateCrtKey` traz módulo e expoente público), o que dispensa uma segunda variável de ambiente (Dúvida 2: a forma de fornecer a chave pública ficou para o design). 2048 bits é o mínimo aceito pelo NIST até 2030.
- **`RsaPrivateKeyLoader`** (infraestrutura, testável sem Spring): recebe o texto da variável; aceita PKCS#8 em base64 numa linha e também o formato PEM completo (remove as linhas de cabeçalho e rodapé `BEGIN`/`END` e os espaços antes de decodificar). Falhas, sempre com `IllegalStateException` e mensagem fixa que cita a variável e **nunca** o valor (R002-08 CA-01, CA-03):
  - vazia ou só espaços: "A variável de ambiente APP_SECURITY_JWT_PRIVATE_KEY está vazia. Informe a chave privada RSA (PKCS#8, base64)."
  - base64 inválido, não PKCS#8, não RSA (inclusive chave EC) ou sem os parâmetros CRT: "APP_SECURITY_JWT_PRIVATE_KEY não contém uma chave privada RSA PKCS#8 válida."
  - menos de 2048 bits: "A chave de APP_SECURITY_JWT_PRIVATE_KEY tem menos de 2048 bits."
  - A exceção original da JDK **não** é encadeada como causa, para que nenhum trecho da entrada apareça no stack trace.
- **Variável ausente:** o `application.yaml` declara `${APP_SECURITY_JWT_PRIVATE_KEY}` **sem valor padrão**; sem a variável, a subida falha na resolução do placeholder com mensagem que cita o nome da variável (**conferir** o texto exato da falha no Boot 3.5; o teste `StartupFailureIT` confere que o nome aparece e que nenhuma chave aparece).
- **Sem Bean Validation na chave:** a falha de validação de `@ConfigurationProperties` imprime o valor da propriedade no relatório de erro do Boot (**conferir**); por isso a chave é validada só pelo `RsaPrivateKeyLoader`.
- **`JwtProperties`** (`@ConfigurationProperties(prefix = "app.security.jwt")`, record `privateKey`, `issuer`; `toString()` mascara a chave).
- **Encoder:** `NimbusJwtEncoder` com um `JWKSource` de uma `RSAKey` (Nimbus, vem com `spring-security-oauth2-jose`). **Conferir** construtor e montagem do `JWKSource` na documentação do Spring Security 6.
- **Decoder:** fábrica estática `JwtConfiguration.decoder(RSAPublicKey, String issuer, Clock clock)` (reutilizada pelos testes):
  - `NimbusJwtDecoder.withPublicKey(publicKey).signatureAlgorithm(SignatureAlgorithm.RS256).build()` — aceita só RS256 com a chave configurada, o que recusa `none`, HS256 com a chave pública como segredo e qualquer outra chave (R002-07 CA-04). **Conferir** a API do builder.
  - Validador: `DelegatingOAuth2TokenValidator` com `JwtIssuerValidator(issuer)` e `JwtTimestampValidator(Duration.ZERO)` com `setClock(clock)`. **Decisão do design:** tolerância de relógio zero (o padrão do Spring é 60 s), porque emissor e validador são o mesmo processo, e o relógio controlável dos testes precisa valer também na validação (R002-07 CA-03, R002-27 CA-02). **Conferir** construtor e `setClock` do `JwtTimestampValidator` e que o `NimbusJwtDecoder` não aplica uma verificação de tempo própria com o relógio do sistema.
- **Claims emitidos** (`adapter.out.security.JwtAccessTokenIssuer`, recebe o `JwtEncoder`): cabeçalho `alg=RS256`; `iss` = emissor; `sub` = funcional; `sid` = id da sessão; `iat` = agora; `exp` = `Session.accessTokenExpiry`. Nada de cargo, departamento, tipo ou nome.
- **Emissor:** `APP_SECURITY_JWT_ISSUER`, padrão `user-api` (não é segredo).
- **Autoconfiguração do Boot:** com um bean `JwtDecoder` próprio, a autoconfiguração do resource server não cria outro; a `UserDetailsServiceAutoConfiguration` não cria o usuário em memória que registra "Using generated security password" porque o módulo `spring-security-oauth2-resource-server` está no classpath (conferido em 30/11/2026 na documentação do Boot 3.5.16, "Spring Security"; o `AuthenticationFlowIT` confere que essa frase não aparece, porque seria uma senha no log).

### Cabeçalhos
- `Cache-Control: no-store` definido explicitamente no login e no refresh. O Spring Security também escreve cabeçalhos de cache em todas as respostas (padrão `no-cache, no-store, max-age=0, must-revalidate`) e a documentação (Spring Security 6.5, "Headers") diz que a aplicação pode sobrescrever o cabeçalho escrito pelo Spring; não afirma o inverso (conferido em 30/11/2026). Como os dois valores contêm `no-store`, o requisito vale em qualquer ordem; o teste confere que o valor contém `no-store`.
- Nenhum `Set-Cookie` em resposta alguma (R002-05 CA-02, R002-22 CA-04).
- Sem CORS configurado (ADR 0002).

## Dados

Migration nova: `src/main/resources/db/migration/V2__create_accounts_and_sessions.sql`, com a correção `V3__fix_accounts_employee_link_check.sql` (30/11/2026, decisão do usuário: a T14 mostrou que `employee_id = id` com `employee_id` nulo dá `NULL`, aceito pelo `CHECK`; a V3 recria `ck_accounts_employee_link` exigindo `employee_id IS NOT NULL`. A V2 já commitada não é editada). A `V1` não é editada (R002-04 CA-01). **Nenhum `INSERT`**: a migration não cria contas nem copia funcionários (Dúvidas 1 e 12); os registros de sandbox ficam sem conta e podem ser recriados à parte, com aprovação própria.

```sql
CREATE TABLE accounts (
    id                        VARCHAR(9)   NOT NULL,
    type                      VARCHAR(20)  NOT NULL,
    employee_id               VARCHAR(9),
    password_hash             VARCHAR(60),
    password_change_required  BOOLEAN      NOT NULL,
    failed_attempts           INTEGER      NOT NULL DEFAULT 0,
    locked_until              TIMESTAMPTZ,
    created_at                TIMESTAMPTZ  NOT NULL,
    updated_at                TIMESTAMPTZ  NOT NULL,
    CONSTRAINT pk_accounts PRIMARY KEY (id),
    CONSTRAINT fk_accounts_employee FOREIGN KEY (employee_id) REFERENCES employees (id),
    CONSTRAINT ck_accounts_id_format CHECK (id ~ '^[1-9][0-9]{8}$'),
    CONSTRAINT ck_accounts_type CHECK (type IN ('EMPLOYEE', 'ADMIN')),
    CONSTRAINT ck_accounts_employee_link CHECK (
        (type = 'EMPLOYEE' AND employee_id = id) OR (type = 'ADMIN' AND employee_id IS NULL)),
    CONSTRAINT ck_accounts_password_hash_length CHECK (password_hash IS NULL OR char_length(password_hash) = 60),
    CONSTRAINT ck_accounts_no_password_requires_change CHECK (password_hash IS NOT NULL OR password_change_required),
    CONSTRAINT ck_accounts_failed_attempts CHECK (failed_attempts BETWEEN 0 AND 4)
);

CREATE TABLE sessions (
    id                 UUID         NOT NULL,
    account_id         VARCHAR(9)   NOT NULL,
    started_at         TIMESTAMPTZ  NOT NULL,
    expires_at         TIMESTAMPTZ  NOT NULL,
    revoked_at         TIMESTAMPTZ,
    revocation_reason  VARCHAR(30),
    CONSTRAINT pk_sessions PRIMARY KEY (id),
    CONSTRAINT fk_sessions_account FOREIGN KEY (account_id) REFERENCES accounts (id),
    CONSTRAINT ck_sessions_expiry CHECK (expires_at > started_at),
    CONSTRAINT ck_sessions_revocation CHECK ((revoked_at IS NULL) = (revocation_reason IS NULL)),
    CONSTRAINT ck_sessions_revocation_reason CHECK (revocation_reason IS NULL OR revocation_reason IN
        ('LOGOUT', 'PASSWORD_CHANGED', 'REFRESH_REUSE', 'ACCOUNT_LOCKED', 'EMPLOYEE_DEACTIVATED'))
);

CREATE INDEX ix_sessions_account_active ON sessions (account_id) WHERE revoked_at IS NULL;

CREATE TABLE refresh_tokens (
    token_hash  VARCHAR(64)  NOT NULL,
    session_id  UUID         NOT NULL,
    issued_at   TIMESTAMPTZ  NOT NULL,
    used_at     TIMESTAMPTZ,
    CONSTRAINT pk_refresh_tokens PRIMARY KEY (token_hash),
    CONSTRAINT fk_refresh_tokens_session FOREIGN KEY (session_id) REFERENCES sessions (id),
    CONSTRAINT ck_refresh_tokens_hash_format CHECK (token_hash ~ '^[0-9a-f]{64}$')
);

CREATE UNIQUE INDEX ux_refresh_tokens_one_current ON refresh_tokens (session_id) WHERE used_at IS NULL;
```

Notas:
- **Funcional única entre todas as contas (R002-03 CA-02):** `pk_accounts`. Contas nunca são apagadas (a exclusão de funcionário é lógica), então a funcional nunca é reutilizada (CA-03). Os registros de sandbox sem conta não têm essa garantia no banco; os geradores de funcional consultam as duas tabelas (limitação decorrente da Dúvida 12).
- **"Todo `Employee` tem conta" (R002-02 CA-01):** garantido pela transação do cadastro, não por restrição: uma FK de `employees` para `accounts` exigiria alterar a tabela da `V1` e falharia nos bancos de sandbox. A FK `fk_accounts_employee` + `ck_accounts_employee_link` garantem o sentido inverso (toda conta `EMPLOYEE` aponta para um funcionário com a mesma funcional).
- `VARCHAR` e `INTEGER` pelos mesmos motivos da `V1` (o `ddl-auto=validate` espera `varchar` para `String` e `integer` para `int`). `UUID` ↔ `java.util.UUID` no Hibernate 6 com PostgreSQL: **conferir** na primeira subida (T14); divergência é corrigida no SQL antes do commit da migration.
- `ux_refresh_tokens_one_current`: no máximo um refresh token não usado por sessão (R002-13 CA-03).
- O índice parcial de sessões ativas atende a `revokeAllActiveByAccount`.
- **Crescimento:** sessões e refresh tokens usados não são apagados nesta spec (sem tarefa agendada). Fica nas limitações do README.

### Adaptador de persistência
- **Entidades:** `AccountJpaEntity` (`accounts`; `type` com `@Enumerated(STRING)` reutilizando `AccountType`; `employeeId` como `String`, sem relacionamento JPA), `SessionJpaEntity` (`sessions`; `@Id UUID`), `RefreshTokenJpaEntity` (`refresh_tokens`; `@Id String tokenHash`). Sem `@Version`: toda alteração de conta passa por `findByIdForUpdate`; sessões e tokens mudam por atualizações condicionais. Construtor protegido sem argumentos, sem setters públicos, como na spec 001. Inserção de entidade com id atribuído: usar `persist` via `EntityManager` ou `Persistable#isNew` para não fazer `merge` (**conferir** na documentação do Spring Data JPA; com `@Id` atribuído e sem `@Version`, `save` faria `merge`).
- **Repositórios Spring Data:**
  - `AccountJpaRepository`: `findByIdForUpdate` com `@Lock(LockModeType.PESSIMISTIC_WRITE)` e `@Query` (o Hibernate 6 gera `SELECT ... FOR NO KEY UPDATE` no PostgreSQL, confirmado na T14 por `AccountPersistenceAdapterIT#forUpdateSerializesConcurrentTransactions`; dois logins na mesma conta se serializam, e a conferência da FK ao gravar sessões não espera o lock); `existsByType(AccountType.ADMIN)`.
  - `SessionJpaRepository`: `@Modifying` `update ... set revokedAt, revocationReason where id = :id and revokedAt is null` (devolve `int`); idem por `accountId`.
  - `RefreshTokenJpaRepository`: `@Modifying` `update ... set usedAt = :now where tokenHash = :hash and usedAt is null` (devolve `int`).
  - Atualizações em lote com `@Modifying(flushAutomatically = true, clearAutomatically = true)` para não deixar entidades desatualizadas no contexto de persistência (**conferir**).
- **Lock consultivo:** `AccountPersistenceAdapter#acquireAdminCreationLock` executa `SELECT pg_advisory_xact_lock(:chave)` com `JdbcTemplate` (mesma conexão da transação gerenciada pelo `JpaTransactionManager`; **conferir**). A chave é uma constante `long` documentada no adaptador.
- **Transações:** os métodos de escrita dos adaptadores têm `@Transactional` (propagação padrão `REQUIRED`): entram na transação aberta pelo `TransactionRunner` ou abrem uma própria quando chamados sozinhos (exigência do `@Modifying`).
- **Tradução de erros:** `insert` de conta com violação de `pk_accounts` → `AccountIdAlreadyExistsException` (mesmo método de identificação por nome de restrição da spec 001). Outras violações são relançadas (500 genérico).
- **Mapeadores** `AccountJpaMapper` e `SessionJpaMapper`; as entidades JPA nunca saem do adaptador.

## Configuração e variáveis de ambiente

Acréscimos ao `src/main/resources/application.yaml`:

```yaml
app:
  security:
    jwt:
      # Chave privada RSA (PKCS#8, base64). Sem valor padrão: a aplicação não sobe sem ela (R002-08).
      private-key: ${APP_SECURITY_JWT_PRIVATE_KEY}
      issuer: ${APP_SECURITY_JWT_ISSUER:user-api}
    admin:
      # Só é exigida enquanto não existir conta ADMIN (R002-21).
      initial-password: ${APP_SECURITY_ADMIN_INITIAL_PASSWORD:}
```

| Variável | Obrigatória | Conteúdo |
|---|---|---|
| `APP_SECURITY_JWT_PRIVATE_KEY` | sempre | chave privada RSA ≥ 2048 bits, PKCS#8 em base64 (uma linha) |
| `APP_SECURITY_JWT_ISSUER` | não (padrão `user-api`) | emissor (`iss`) |
| `APP_SECURITY_ADMIN_INITIAL_PASSWORD` | só enquanto não houver `ADMIN` | senha inicial do primeiro `ADMIN` (12 a 64 caracteres, até 72 bytes) |

- `AdminBootstrapProperties` (`@ConfigurationProperties(prefix = "app.security.admin")`, record `initialPassword`, `toString()` mascarado).
- **`.env.example`**: `APP_SECURITY_JWT_PRIVATE_KEY=<cole-aqui-a-chave-privada-rsa-pkcs8-em-base64>` e `APP_SECURITY_ADMIN_INITIAL_PASSWORD=<defina-uma-senha-de-12-a-64-caracteres>` (só marcadores, R002-08 CA-02, R002-21 CA-07).
- **`docker-compose.yml`** (serviço `app`): `APP_SECURITY_JWT_PRIVATE_KEY: ${APP_SECURITY_JWT_PRIVATE_KEY:?defina APP_SECURITY_JWT_PRIVATE_KEY no .env}`, `APP_SECURITY_JWT_ISSUER: ${APP_SECURITY_JWT_ISSUER:-user-api}`, `APP_SECURITY_ADMIN_INITIAL_PASSWORD: ${APP_SECURITY_ADMIN_INITIAL_PASSWORD:-}`. A porta da aplicação **continua** em `127.0.0.1` até o fim da spec 003 (Dúvida 10 = A do requirements).
- **Formato em uma linha:** um valor PEM com quebras de linha é frágil em `.env` e no Compose; por isso o formato principal é base64 numa linha. O README mostra como gerar (`openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -outform DER -out jwt-private.der` e, no PowerShell, `[Convert]::ToBase64String([IO.File]::ReadAllBytes("jwt-private.der"))`), avisa para manter o arquivo fora do repositório e não traz chave alguma (R002-08 CA-04). O `.gitignore` passa a ignorar `*.der` e `*.pem` (conferir o `.gitignore` atual; o hook de segredos já bloqueia `*.pem`).

## Relógio controlável
- Produção: o bean `Clock.systemUTC()` já existente (`ClockConfiguration`). Todos os casos de uso novos, o `JwtTimestampValidator` e o emissor de JWT usam esse bean; nenhum código novo chama `Instant.now()` sem `Clock`.
- Testes unitários: `Clock.fixed` ou um `MutableClock` (classe de teste em `src/test/java/com/user/userapi/support/MutableClock.java`, estende `java.time.Clock`, com `setInstant(Instant)` e `advance(Duration)`).
- Testes de integração: `@TestConfiguration` com um `MutableClock` marcado `@Primary`; os testes avançam o relógio em vez de usar `sleep` (R002-27 CA-02). **Conferir** se o Spring Framework 6.2 oferece `@TestBean` como alternativa mais limpa.

## Segurança

### Dados sensíveis e logs (R002-24)
- Nunca vão para log nem para resposta de erro: senha (atual, nova, inicial), access token, refresh token, hash de senha, hash de refresh token, chave privada.
- `toString()` mascarado em: `LoginRequest`, `RefreshRequest`, `ChangePasswordRequest`, `TokenResponse`, `LoginCommand`, `ChangePasswordCommand`, `IssuedTokens`, `PasswordHash`, `JwtProperties`, `AdminBootstrapProperties`; `Account.toString()` sem o hash (R002-24 CA-03).
- Logs permitidos: funcional do primeiro `ADMIN` (`INFO`), bloqueio de conta com a funcional (`WARN`). A funcional não é segredo. Nenhum log por tentativa de login.
- O 500 genérico existente continua registrando só método e caminho; as exceções novas não carregam segredo na mensagem.
- O driver JDBC já está com `logServerErrorDetail=false` (spec 001): uma violação de restrição não registra valores de coluna (inclusive hashes).
- Nenhum log de depuração do Spring Security é ligado.

### Ameaças consideradas
| Ameaça | Mitigação |
|---|---|
| Enumeração de contas pelo login | 401 idêntico em todos os casos; BCrypt fictício nos caminhos sem verificação real (R002-06) |
| Força bruta | Bloqueio de 15 min na 5ª falha (R002-20); BCrypt custo 10 |
| Bloqueio provocado por terceiros derrubando sessões | Risco aceito no requirements (Dúvida 5 = B); contagem não cresce durante o bloqueio (Dúvida 14 = A) |
| Token roubado | Access token curto (≤ 15 min), revogação imediata por sessão (verificação no banco a cada requisição) |
| Refresh token roubado e reutilizado | Rotação com detecção de reutilização: revoga a sessão inteira (R002-12) |
| Corrida na rotação | Atualização condicional + índice único parcial (R002-13) |
| Falsificação de JWT (`none`, HS256 com a chave pública, outra chave, outro emissor) | Decoder fixo em RS256 com a chave pública configurada e validador de emissor (R002-07 CA-04) |
| Confiar em cargo/departamento do token | O token não os carrega; o conversor ignora claims extras e lê do banco (R002-14) |
| Vazamento de mensagem da biblioteca de JWT | Entry point próprio, sem `error_description` (R002-24) |
| CSRF | Sem cookie de autenticação; `Authorization` não é enviado automaticamente pelo navegador (ADR 0002) |
| Senha acima de 72 bytes truncada pelo BCrypt | Rejeitada na troca e na senha inicial; no login, recusada antes do BCrypt (R002-18) |
| Chave fraca ou ausente | Subida falha (R002-08) |
| Senha gerada pelo Boot no log | Bean `JwtDecoder` próprio desliga o usuário em memória; teste confere a ausência da frase |

### Riscos residuais
- Diferença pequena de tempo entre "senha errada" (grava a contagem) e "conta inexistente" (só BCrypt fictício).
- Sem limite de taxa por IP: um atacante pode consumir CPU com BCrypt no login. Limitação do README; avaliar na Fase 4.
- O lock de linha durante o BCrypt mantém uma conexão do pool ocupada por cerca de 0,1 s por login (custo 10). Aceitável para o volume do desafio.

## Dependências novas

| Dependência | Justificativa (uma linha) |
|---|---|
| `org.springframework.boot:spring-boot-starter-oauth2-resource-server` | Spring Security com o suporte nativo a resource server JWT (`JwtDecoder`/`NimbusJwtEncoder`, Nimbus) exigido pela seção 7.1 e pelo R002-07; traz também o `BCryptPasswordEncoder` (`spring-security-crypto`). Versão gerida pelo BOM do Boot 3.5.16 (**conferir** no `dependency:tree` que os módulos `spring-security-config`, `-web`, `-oauth2-resource-server` e `-oauth2-jose` vêm por ele; se `spring-security-config` não vier, acrescentar `spring-boot-starter-security`, também do BOM). |
| `org.springframework.security:spring-security-test` (test) | Integração do MockMvc com a cadeia do Spring Security nos testes web (prevista na seção 3 do prompt mestre); versão gerida pelo BOM. |

Nenhuma outra biblioteca: SHA-256, `SecureRandom`, base64 e leitura de PKCS#8 usam só a JDK.

## Estratégia de testes

| Tipo | O que cobre | Ferramenta |
|---|---|---|
| Unitário de domínio | `PasswordPolicy` (11/12/64/65 *code points*, 72/73 bytes, acentos e emojis, nulo), `Account` (fábricas, elegibilidade, 5ª falha bloqueia e zera, sucesso zera, sem contagem durante o bloqueio, fim do bloqueio às 10:15:00, troca, invariantes, sem setters públicos, `toString` sem hash), `Session` (4 h, `isActiveAt` às 13:59:59 e 14:00:00, `accessTokenExpiry` limitado ao fim, revogação idempotente), `RefreshTokenHash` (SHA-256 conhecido, formato), `SessionId` | JUnit 5 + AssertJ, sem Spring |
| Unitário de application | Os seis serviços novos e os dois alterados: cada caminho do login (incluindo verificação fictícia nos casos sem verificação real e a ordem "grava e depois lança"), refresh (inexistente, usado → revoga, sessão expirada/revogada, conta inativa, troca obrigatória → 403 sem girar, perdedora da corrida → revoga, sucesso), logout, troca (sessão inválida, senha atual errada conta e bloqueia e revoga, nova inválida, igual à atual, sucesso revoga todas), usuário autenticado (sessão revogada/expirada/de outra conta, funcionário inativo, cargo e departamento do banco), primeiro `ADMIN` (já existe, variável ausente/vazia/fora das regras com mensagem sem valor, colisão de funcional nas duas tabelas, sucesso), cadastro com conta na mesma transação e colisão na tabela de contas, exclusão que revoga sessões | JUnit 5 + Mockito, `Clock.fixed`/`MutableClock`, `TransactionRunner` falso que executa o bloco, sem Spring |
| Unitário de infraestrutura/adaptadores | `RsaPrivateKeyLoader` (vazia, lixo, chave EC, RSA de 1024 bits, PEM completo, base64 puro; mensagem cita a variável e não contém a entrada), `BCryptPasswordHasher` (hash começa com `$2`, 60 caracteres, `matches`, verificação fictícia), `SecureRandomRefreshTokenGenerator` (43 caracteres base64url, valores distintos), `JwtAccessTokenIssuer` + decoder de `JwtConfiguration` (RS256, `iss`, `sub`, `sid`, `exp`; recusa expirado, assinatura adulterada, outra chave, `none`, HS256 com a chave pública, outro emissor), conversor (ignora claims forjados; vazio → exceção de autenticação), validador `@ValidPassword`, `toString` mascarado de todos os records sensíveis, `FirstAdminInitializer` (log com a funcional e sem a senha) | JUnit 5 + Mockito; chaves RSA geradas no próprio teste (`KeyPairGenerator`), nunca gravadas em arquivo |
| Web (contrato) | `AuthController` (200 com corpo e `no-store`, sem `Set-Cookie`; 400 corpo malformado/vazio/propriedade desconhecida/campo ausente; 401 do login idênticos entre todos os casos; refresh 200/401/403; logout 204/401; troca 204/400 por campo/401) e `SecurityRulesWebTest` (401 sem token e com token inválido nas três rotas de funcionário, sem `error_description`; 403 com troca obrigatória; logout e troca permitidos com troca obrigatória; login e refresh públicos mesmo com `Authorization` expirado; Swagger público; sem sessão nem cookie). Os testes web existentes da spec 001 passam a mandar um Bearer válido | `@WebMvcTest` + MockMvc + configuração de teste que importa a cadeia real (`SecurityConfiguration`, conversor, entry point, handler) com decoder montado pela mesma fábrica de produção e chave gerada no teste; casos de uso mockados (`@MockitoBean`) |
| Arquitetura | Regras existentes + domínio e application sem `org.springframework.security..` e sem `com.nimbusds..` (R002-01 CA-03); `adapter.in.web.security` não depende de `adapter.out` | ArchUnit |
| Integração de persistência | `AccountPersistenceAdapterIT` (PK repetida → exceção; `FOR NO KEY UPDATE` serializa duas transações; `existsAdmin`; lock consultivo; restrições `ck_accounts_*`), `SessionPersistenceAdapterIT` (revogação condicional; `markRefreshTokenUsed` só uma vez em duas transações concorrentes; índice parcial recusa segundo token atual), `MigrationUpgradeIT` (banco migrado só com a `V1` + um funcionário de sandbox → aplica só a `V2`, nenhuma conta criada) | Testcontainers (`postgres:17-alpine`), `@DataJpaTest` sem transação de teste, como na spec 001; Flyway programático no `MigrationUpgradeIT` |
| Integração ponta a ponta | `AuthenticationFlowIT`, `PasswordAndLockoutIT`, `RefreshConcurrencyIT`, `EmployeeAccountIT`, `FirstAdminBootstrapIT`, `StartupFailureIT`, `OpenApiDocumentIT` e `UserApiApplicationIT` ajustado (ver matriz) | `@SpringBootTest(RANDOM_PORT)` + `TestRestTemplate` + Testcontainers + `MutableClock` `@Primary` + `OutputCaptureExtension` para os logs |
| Fumaça no Compose | Subida com as variáveis novas; funcional do `ADMIN` no log; login, troca obrigatória, nova senha, chamadas com Bearer, refresh, logout; os 61 checks da spec 001 passam a usar Bearer | `scripts/smoke-test.ps1`, saída na `verification.md` |

Apoio de teste comum (`src/test/java/com/user/userapi/support/`): `TestJwtKeys` (gera um par RSA 2048 por JVM e expõe a chave privada em base64 para `@DynamicPropertySource`), `MutableClock`, `TestSecurityProperties.register(DynamicPropertyRegistry)` (chave gerada e uma senha inicial de `ADMIN` claramente fictícia), `AuthFixtures` (insere contas de teste com `JdbcTemplate` e hash BCrypt de custo 4 calculado no teste, para não deixar os testes lentos; o BCrypt confere o custo gravado no próprio hash). A limpeza entre testes apaga, nesta ordem, `refresh_tokens`, `sessions`, `accounts`, `employees`.

Execução: `.\mvnw.cmd test` roda unitários, web e ArchUnit sem Docker; `.\mvnw.cmd verify` roda também os `*IT` (exige Docker Desktop ligado).

### Matriz requisito → teste

| Requisito | Critérios | Testes principais | Tarefas |
|---|---|---|---|
| R002-01 | CA-01, CA-02 | `AccountTest#newEmployeeAccountHasAllFieldsAndNoUsablePassword`, `#hasNoPublicSetters`, `#stateChangesOnlyThroughIntentMethods` | T02 |
| R002-01 | CA-03 | `ArchitectureTest#domainDoesNotDependOnSecurityOrJwtLibraries` | T04 |
| R002-02 | CA-01, CA-02 | `RegisterEmployeeServiceTest#savesEmployeeAndAccountInSameTransaction`, `#accountInsertFailureRollsBackEmployee`; `EmployeeAccountIT#everyCreatedEmployeeHasEmployeeAccountWithoutUsablePassword` | T11, T23 |
| R002-02 | CA-03, CA-04 | `EmployeeAccountIT#adminIsNeverListed`, `#deleteWithAdminIdReturns404AndKeepsAdmin` | T23 |
| R002-03 | CA-01, CA-03 | `RegisterEmployeeServiceTest#retriesWhenGeneratedIdBelongsToAnyAccount`, `#retriesWhenAccountPrimaryKeyCollides`; `EmployeeAccountIT#generatorReturningAdminIdGetsAnotherId` | T11, T23 |
| R002-03 | CA-02 | `AccountPersistenceAdapterIT#duplicateIdIsRejectedByPrimaryKey` | T14 |
| R002-04 | CA-01 | `MigrationFilesTest#v1IsUnchangedSinceCommit07728c8` + `git diff --exit-code 07728c8 -- src/main/resources/db/migration/V1__create_departments_and_employees.sql` (na verification) | T12, T29 |
| R002-04 | CA-02, CA-03 | `MigrationUpgradeIT#appliesOnlyV2OverExistingV1AndCreatesNoAccounts`; `UserApiApplicationIT#contextLoadsWithMigrationsAndValidate` (versões 1 e 2) | T14, T23 |
| R002-05 | CA-01 a CA-04 | `AuthControllerTest#loginReturnsTokensWithNoStoreAndNoCookie`, `#invalidLoginBodyReturns400`; `LoginServiceTest#successOpensSessionAndResetsAttempts`; `AuthenticationFlowIT#loginReturnsTokensAndCreatesSession` | T06, T17, T19 |
| R002-06 | CA-01, CA-02, CA-04 | `LoginServiceTest#everyFailureCaseThrowsSameException`; `AuthControllerTest#loginFailuresAreIdentical`; `AuthenticationFlowIT#loginFailuresAreIdenticalEndToEnd` | T06, T17, T19 |
| R002-06 | CA-03 | `LoginServiceTest#unknownOrInvalidIdRunsDummyVerification`, `#lockedInactiveOrPasswordlessRunsDummyVerification` | T06 |
| R002-07 | CA-01, CA-02 | `JwtAccessTokenIssuerTest#issuesRs256WithIssuerSubjectSessionAndExpiry`; `SessionTest#accessTokenExpiryNeverExceedsSessionEnd`; `AuthenticationFlowIT#refreshNearSessionEndCapsAccessTokenExpiry` | T03, T15, T19 |
| R002-07 | CA-03 a CA-05 | `JwtDecoderTest#rejectsExpiredTamperedOtherKeyNoneHmacAndOtherIssuer`; `SecurityRulesWebTest#invalidOrNonJwtBearerReturns401Problem`; `AuthenticationFlowIT#expiredAccessTokenReturns401` | T15, T16, T19 |
| R002-08 | CA-01, CA-03 | `RsaPrivateKeyLoaderTest`; `StartupFailureIT#failsWithoutJwtPrivateKeyNamingTheVariable` | T15, T22 |
| R002-08 | CA-02, CA-04 | Revisão de `application.yaml`, `.env.example`, `docker-compose.yml` e busca por marcadores de chave privada no repositório, sem resultado (verification); revisão do README | T18, T25, T27, T29 |
| R002-09 | CA-01, CA-02 | `SecureRandomRefreshTokenGeneratorTest`; `RefreshTokenHashTest`; `AuthenticationFlowIT#refreshTokenIsOpaqueAndOnlyItsHashIsStored` | T03, T15, T19 |
| R002-10 | CA-01 a CA-04 | `RefreshSessionServiceTest`; `AuthenticationFlowIT#refreshRotatesTokens`, `#refreshRejectsUnknownRevokedOrExpired`, `#refreshRejectedForInactiveAccount` | T07, T19 |
| R002-11 | CA-01 a CA-03 | `SessionTest#expiresFourHoursAfterLogin`; `AuthenticationFlowIT#rotationDoesNotExtendSession`, `#refreshOneSecondBeforeEndSucceeds`, `#accessTokenOfExpiredSessionIsRejected` | T03, T07, T19 |
| R002-12 | CA-01 a CA-04 | `RefreshSessionServiceTest#reusedTokenRevokesSession`; `AuthenticationFlowIT#reusedRefreshRevokesOnlyThatSession` | T07, T19 |
| R002-13 | CA-01 a CA-03 | `SessionPersistenceAdapterIT#markUsedSucceedsOnlyOnceAcrossConcurrentTransactions`, `#secondCurrentTokenForSessionIsRejected`; `RefreshConcurrencyIT#concurrentRefreshYieldsAtMostOneSuccessAndRevokesSession`; `RefreshSessionServiceTest#losingConcurrentRotationRevokesSession` | T07, T14, T21 |
| R002-14 | CA-01 a CA-04 | `LoadAuthenticatedUserServiceTest`; `AuthenticatedUserJwtConverterTest#ignoresRoleAndDepartmentClaims`; `AuthenticationFlowIT#deletedEmployeeTokenIsRejected`, `#forgedClaimsAreIgnored`, `#roleAndDepartmentAreReadFromDatabase` | T08, T16, T19 |
| R002-15 | CA-01 a CA-06 | `LogoutServiceTest`; `AuthControllerTest#logoutReturns204`; `AuthenticationFlowIT#logoutRevokesOnlyThatSession`; `SecurityRulesWebTest#logoutWithoutValidTokenReturns401` | T08, T16, T17, T19 |
| R002-16 | CA-01 a CA-08 | `ChangePasswordServiceTest` (CA-08: `#deletedEmployeeIsRejectedAsInvalidSession`, `#adminSkipsEmployeeCheck`); `AuthControllerTest#changePassword*`; `PasswordAndLockoutIT#changePasswordRevokesAllSessions`, `#adminChangesPassword` | T09, T17, T20 |
| R002-17 | CA-01, CA-02 | `DeactivateEmployeeServiceTest#revokesAllSessionsInSameTransaction`; `AuthenticationFlowIT#deletingEmployeeRevokesAllSessionsAndBlocksLogin` | T11, T19 |
| R002-18 | CA-01 a CA-05 | `PasswordPolicyTest`; `ValidPasswordValidatorTest`; `ChangePasswordServiceTest#rejectsNewPasswordEqualToCurrent`; `BCryptPasswordHasherTest`; `PasswordAndLockoutIT#storedPasswordIsBcryptHash`, `#passwordRulesEndToEnd` | T01, T09, T15, T17, T20 |
| R002-19 | CA-01 a CA-05 | `SecurityRulesWebTest#passwordChangeRequiredGets403OnEmployeeRoutes`, `#passwordChangeRequiredCanLogoutAndChangePassword`; `RefreshSessionServiceTest#refreshWithRequiredChangeIsForbiddenWithoutRotation`; `PasswordAndLockoutIT#mandatoryChangeFlow` | T07, T16, T20 |
| R002-20 | CA-01 a CA-10 | `AccountTest` (bloqueio); `LoginServiceTest#fifthFailureLocksAndRevokesAllSessions`, `#lockedAccountIsNotVerifiedNorCounted`; `ChangePasswordServiceTest#wrongCurrentPasswordCountsAndCanLock`; `PasswordAndLockoutIT#lockoutLifecycle`, `#concurrentWrongAttemptsAreAllCounted`, `#lockRevokesAllSessions`, `#responsesHaveNoLockWarning` | T02, T06, T09, T20 |
| R002-21 | CA-01, CA-03, CA-05, CA-06 | `CreateFirstAdminServiceTest`; `FirstAdminBootstrapIT#adminCreatedOnStartupCanLoginAndMustChangePassword`, `#restartKeepsExistingAdmin`; `StartupFailureIT#failsWithoutInitialPasswordWhenNoAdmin`, `#failsWithInvalidInitialPasswordNamingTheRule` | T10, T22 |
| R002-21 | CA-02 | `FirstAdminInitializerTest#logsIdNeverPassword`; `FirstAdminBootstrapIT` (log capturado) | T18, T22 |
| R002-21 | CA-04 | `FirstAdminBootstrapIT#concurrentBootstrapCreatesSingleAdmin` | T22 |
| R002-21 | CA-07 | Revisão do `.env.example` (verification) | T25, T29 |
| R002-21 | CA-08 | `CreateFirstAdminServiceTest#retriesInNewTransactionWhenAccountIdCollides`, `#failsAfterThreeCollidingTransactions` | T10 |
| R002-22 | CA-01 a CA-05 | `SecurityRulesWebTest`; `AuthenticationFlowIT#noSessionCookieIsEverSet`; `OpenApiDocumentIT#swaggerAndApiDocsArePublic` | T16, T19, T24 |
| R002-23 | CA-01 | `AuthControllerTest#loginAndRefreshUseNoStore`; `AuthenticationFlowIT#loginReturnsTokensAndCreatesSession` | T17, T19 |
| R002-24 | CA-01 | `SecurityRulesWebTest#authErrorsAreProblemJsonWithoutInternals`; `AuthControllerTest` (todos os erros) | T16, T17 |
| R002-24 | CA-02 | `AuthenticationFlowIT#logsNeverContainSecrets`, `PasswordAndLockoutIT#logsNeverContainSecrets`, `FirstAdminBootstrapIT` (log capturado) | T19, T20, T22 |
| R002-24 | CA-03 | `SensitiveToStringTest` (todos os records e propriedades mascarados) | T05, T15, T17, T18 |
| R002-25 | CA-01 | `docs/adr/0002-tokens-no-corpo-da-resposta.md` | T28 |
| R002-26 | CA-01, CA-02 | `OpenApiDocumentIT#documentsAuthRoutesAndBearerScheme`; revisão do README | T24, T27 |
| R002-27 | CA-01 a CA-03 | Suíte completa no `.\mvnw.cmd verify`; testes de tempo com `MutableClock`; unitários sem Spring | T29 |

## Impacto na spec 001 e no código existente
- **Testes web existentes** (`EmployeeController*Test`, `ApiExceptionHandlerTest`, `UnknownRouteTest`): com o Spring Security no classpath, o `@WebMvcTest` aplica segurança a todas as rotas. Eles passam a importar a configuração de segurança de teste e a enviar um Bearer válido (usuário com `PASSWORD_OK`). Nenhuma asserção é removida.
- **`UserApiApplicationIT`**: passa a autenticar com uma conta de teste; `contextLoadsWithMigrationsAndValidate` passa a esperar as versões 1 e 2. Rota inexistente e `GET /employees/{id}` (405) continuam testados com token (ver Dúvida 1).
- **`EmployeePersistenceAdapterIT`**: a limpeza de `employees` continua funcionando porque esse teste não cria contas; se passar a criar, vale a ordem de limpeza da seção de testes.
- **`OpenApiConfiguration`**: a descrição deixa de dizer "sem segurança" e passa a dizer que a API exige autenticação Bearer e que a autorização por cargo entra na spec 003.
- **Fumaça (`scripts/smoke-test.ps1`)**: todos os checks de `/employees` passam a usar Bearer (R001-15 CA-01 continua valendo com autenticação).
- **README:** o aviso "sem segurança" é substituído; a limitação "autorização por cargo pendente (spec 003)" é declarada.

## Pendências da Fase 3 (memória) — onde entram

| Pendência (`docs/memory/current-state.md`) | Spec | Motivo |
|---|---|---|
| Porta da aplicação volta a todas as interfaces só com autenticação ativa | 003 | Dúvida 10 = A do requirements: só com a autorização completa. |
| Ordem carregar → 404 → 403 | 003 | Depende da política de autorização, que é da 003. |
| Alcance dentro da `Specification` (inclusive no atalho de página enorme) | 003 | Alcance por cargo e departamento é autorização (003). |
| Unicidade e existência só depois da política | 003 | Sem política nesta spec; a 002 não altera a ordem atual do cadastro. |
| Mover `NO_CONTROL_CHARACTERS` para `adapter.in.web.validation` | 003 | Os DTOs de `/auth` não usam essa regra (funcional e token inválidos já dão 401; senha não tem restrição de caractere no R002-18); o `PATCH` da 003 é o primeiro uso novo. |
| `GET /employees/{id}` passa a existir (o 405 deixa de valer) | 003 | Está no "Fora de escopo" do requirements. |

## Decisões internas
- RS256, chave RSA ≥ 2048 bits; chave pública derivada da privada; uma única variável (`APP_SECURITY_JWT_PRIVATE_KEY`), em PKCS#8 base64 numa linha (PEM completo também aceito).
- Emissor padrão `user-api`, configurável por `APP_SECURITY_JWT_ISSUER`.
- Tolerância de relógio zero na validação do JWT; `Clock` do Spring em todo cálculo de tempo.
- Claims só `iss`, `sub`, `sid`, `iat`, `exp`.
- BCrypt custo **10**: padrão do `BCryptPasswordEncoder`, mínimo recomendado pelo OWASP e compatível com a verificação dentro do lock de linha. Constante única no `BCryptPasswordHasher`; reversível sem migração (o custo fica gravado em cada hash). A verificação fictícia usa um hash gerado na construção do adaptador, com o mesmo custo.
- Comportamento do `BCryptPasswordEncoder` com mais de 72 bytes na versão do Spring Security do BOM: **conferir**; o design não depende dele, porque senhas acima de 72 bytes nunca chegam ao encoder (recusadas antes) e a verificação fictícia usa um texto fixo quando a entrada passa de 72 bytes.
- Refresh token: 32 bytes de `SecureRandom`, base64url sem preenchimento (43 caracteres); guardado como SHA-256 em hexadecimal.
- Caracteres da senha contados em *code points*; bytes em UTF-8.
- Senha de login fora da política conta como tentativa errada (se a conta for elegível).
- Erro de senha atual que bloqueia a conta responde o mesmo 400.
- Conta sem campo de situação (vem de `employees.status`; `ADMIN` sempre ativo).
- Sem `@Version` nas tabelas novas: lock pessimista na conta e atualizações condicionais em sessão e token.
- Lock consultivo do PostgreSQL para o primeiro `ADMIN`, em vez de índice único.
- Primeiro `ADMIN`: colisão de PK na gravação repete a transação inteira, até 3 vezes (o tratamento é decisão do usuário em 30/11/2026; o limite 3 é interno).
- Troca de senha confere se o funcionário está ativo (decisão do usuário em 30/11/2026, R002-16 CA-08), além da checagem feita a cada requisição.
- `TransactionRunner` na application; transação por tentativa no cadastro.
- Autoridade única `PASSWORD_OK` no Spring Security; nenhuma autoridade de cargo.
- Rotas não listadas exigem autenticação (negação por padrão; Dúvida 1).
- Campo de login `id`; `TokenResponse` com `accessToken`, `tokenType`, `expiresIn`, `refreshToken`, `sessionExpiresAt`, `passwordChangeRequired`.
- Todo 401 com `WWW-Authenticate: Bearer`, sem parâmetros de erro.
- Funcional reaproveita o objeto de valor `EmployeeId`.

## Dúvidas
| # | Dúvida | Opções | Recomendação | Resposta |
|---|---|---|---|---|
| 1 | **Rotas desconhecidas sem token.** O R001-12 CA-03 (spec 001) diz que uma rota inexistente responde o nosso 404. Com segurança, a cadeia precisa decidir antes de saber se a rota existe. O requirements da 002 não trata do caso. | A) Negação por padrão: qualquer rota fora da lista pública exige autenticação. Sem token → 401; com token válido → o 404 (ou 405) de hoje. O R001-12 CA-03 continua valendo para requisições autenticadas, e os testes da 001 passam a mandar token. B) Listar as rotas protegidas uma a uma e liberar o resto (`anyRequest().permitAll()`), mantendo o 404 sem token. | **A.** É o padrão seguro: uma rota nova esquecida na lista nunca fica pública por engano, e a 003 acrescenta quatro rotas. B troca segurança por um detalhe de resposta em rota que não existe. Se aprovada, o R001-12 CA-03 ganha a observação "com autenticação válida" (ajuste de texto na spec 001, com aprovação). | 29/11/2026, usuário: A (e ajuste do R001-12 CA-03 aprovado) |
