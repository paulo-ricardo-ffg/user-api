# 0002 — Tokens no corpo da resposta, sem cookies nem CORS até o frontend

- **Status:** Aceito em 29/11/2026 (aprovado junto com o design da spec 002)
- **Data:** 29/11/2026
- **Requisitos relacionados:** R002-05, R002-10, R002-22, R002-23, R002-25 (prompt mestre, seção 7.1)

## Contexto
- A spec 002 cria a autenticação da API: login com funcional e senha, access token JWT de até 15 minutos e refresh token opaco e rotativo, com sessão de 4 horas (seção 7.1 do prompt mestre).
- A seção 7.1 determina que **os tokens vão no corpo da resposta** e que o uso de cookies e o CORS sejam revistos com o frontend.
- **Não há frontend neste escopo** (seção 3): ele terá um refinamento próprio. Os clientes atuais são o Swagger UI, `curl` e os testes automatizados.
- A API não guarda sessão HTTP: cada requisição protegida traz `Authorization: Bearer <access token>`, e a sessão de negócio (revogação, 4 horas) é conferida no banco a cada requisição.

## Decisão
1. `POST /auth/login` e `POST /auth/refresh` devolvem o access token e o refresh token **no corpo JSON** (`accessToken`, `refreshToken` e metadados), com `Cache-Control: no-store`.
2. O access token é enviado pelo cliente no cabeçalho `Authorization: Bearer`. O refresh token é enviado no corpo de `POST /auth/refresh`.
3. A API **não emite cookies** (nem de sessão, nem de token) e não cria sessão HTTP.
4. **Não há configuração de CORS:** o navegador continua aplicando a política de mesma origem, e chamadas de outra origem feitas por navegador são recusadas por ele.
5. A proteção contra CSRF do Spring Security fica desligada, porque não há credencial enviada automaticamente pelo navegador (sem cookie de autenticação); o cabeçalho `Authorization` só é enviado quando o cliente o define.
6. Cookies, CORS e o local de armazenamento dos tokens no cliente serão decididos no refinamento do frontend, com um ADR novo que substitui este.

## Alternativas consideradas
| Alternativa | Por que não agora |
|---|---|
| Refresh token em cookie `HttpOnly`, `Secure`, `SameSite=Strict`, e access token no corpo | Protege o refresh token contra leitura por script (XSS), mas exige proteção contra CSRF na rota de refresh, decisão sobre domínio e caminho do cookie e configuração de CORS com credenciais. Tudo isso depende de onde o frontend será servido, que ainda não existe. Contraria a seção 7.1 nesta fase. |
| Os dois tokens em cookies `HttpOnly` | Mesmos custos da opção anterior, mais CSRF em todas as rotas protegidas. Atrapalha `curl` e Swagger, os únicos clientes atuais. |
| *Backend for frontend* (BFF) guardando os tokens no servidor | Mais um serviço e outra sessão para manter, sem frontend que o justifique (seção 1.3, simplicidade). |
| Liberar CORS para qualquer origem já agora | Abriria a API a chamadas de páginas de terceiros sem necessidade; não há origem conhecida para autorizar. |

## Consequências
- Clientes não navegador (`curl`, Swagger UI, testes) funcionam sem configuração extra; o README mostra o fluxo login → Bearer → refresh → logout.
- O cliente é responsável por guardar os tokens. Um frontend que os guardasse em `localStorage` ficaria exposto a roubo por XSS; por isso a decisão sobre armazenamento e cookies fica explicitamente para o refinamento do frontend.
- Sem cookies, a API não é vulnerável a CSRF, e a desativação do CSRF do Spring Security é segura enquanto esta decisão valer. Se cookies forem adotados no futuro, o CSRF precisa ser reavaliado no mesmo ADR.
- Respostas com tokens não são guardadas em cache (`Cache-Control: no-store`), e tokens nunca aparecem em log (R002-24).
- A revogação imediata (logout, troca de senha, bloqueio, exclusão) não depende de onde o token está guardado, porque a sessão é conferida no banco a cada requisição.

## Riscos e mitigação
| Risco | Mitigação |
|---|---|
| Token guardado de forma insegura por um cliente futuro (XSS) | Access token curto (até 15 min), refresh rotativo com detecção de reutilização, sessão de 4 horas e revogação imediata. Decisão de armazenamento obrigatória no refinamento do frontend. |
| Token exposto em log de proxy ou de servidor | Tokens só no corpo e no cabeçalho `Authorization` (nunca na URL); a API não registra corpo nem cabeçalhos de requisição. |
| Resposta com token guardada em cache intermediário | `Cache-Control: no-store` no login e no refresh (R002-23). |
| Frontend precisar de CORS antes de um novo ADR | Qualquer configuração de CORS ou de cookies exige spec e ADR novos, com aprovação; até lá, a política de mesma origem do navegador continua valendo. |

## Quando revisar
No refinamento do frontend, ou antes de qualquer cliente de navegador em outra origem consumir a API.
