package com.user.userapi.adapter.in.web;

import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.account.ChangePasswordCommand;
import com.user.userapi.application.account.IssuedTokens;
import com.user.userapi.application.account.LoginCommand;
import com.user.userapi.application.account.port.in.ChangePasswordUseCase;
import com.user.userapi.application.account.port.in.LoginUseCase;
import com.user.userapi.application.account.port.in.LogoutUseCase;
import com.user.userapi.application.account.port.in.RefreshSessionUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Clock;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Rotas de autenticação (design 002, "Adaptador web"). Converte DTOs em comandos e tokens emitidos em
 * {@link TokenResponse}; sem regra de negócio aqui. Login e refresh são públicos; logout e troca de senha recebem o
 * usuário autenticado pela cadeia do Spring Security ({@code @AuthenticationPrincipal}).
 *
 * <p>Respostas com token levam {@code Cache-Control: no-store} (R002-23). Os erros dos casos de uso viram Problem
 * Details no {@link ApiExceptionHandler}.
 *
 * <p>OpenAPI: o requisito global {@code bearerAuth} vale para logout e troca de senha; login e refresh o anulam com
 * {@code @SecurityRequirements} vazio (rotas públicas, R002-22 CA-02, R002-26 CA-01).
 */
@RestController
@RequestMapping(AuthController.PATH)
@Tag(name = "Autenticação", description = "Login, renovação da sessão, logout e troca da própria senha")
public class AuthController {

    static final String PATH = "/auth";

    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    private final LoginUseCase loginUseCase;
    private final RefreshSessionUseCase refreshSessionUseCase;
    private final LogoutUseCase logoutUseCase;
    private final ChangePasswordUseCase changePasswordUseCase;
    private final Clock clock;

    public AuthController(LoginUseCase loginUseCase, RefreshSessionUseCase refreshSessionUseCase,
                          LogoutUseCase logoutUseCase, ChangePasswordUseCase changePasswordUseCase, Clock clock) {
        this.loginUseCase = Objects.requireNonNull(loginUseCase, "loginUseCase");
        this.refreshSessionUseCase = Objects.requireNonNull(refreshSessionUseCase, "refreshSessionUseCase");
        this.logoutUseCase = Objects.requireNonNull(logoutUseCase, "logoutUseCase");
        this.changePasswordUseCase = Objects.requireNonNull(changePasswordUseCase, "changePasswordUseCase");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Operation(summary = "Login com funcional e senha",
        description = "Rota pública. Abre uma sessão de 4 horas e devolve o access token (até 15 minutos) e o "
            + "refresh token. Qualquer falha de credencial (funcional inexistente, senha errada, conta bloqueada "
            + "ou inativa) responde o mesmo 401.")
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Sessão aberta; resposta com Cache-Control: no-store",
        headers = @Header(name = HttpHeaders.CACHE_CONTROL, description = "Sempre no-store",
            schema = @Schema(type = "string", example = "no-store")),
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = TokenResponse.class)))
    @ApiResponse(responseCode = "400",
        description = "JSON malformado, corpo vazio, propriedade desconhecida ou campo ausente (lista em errors)",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Funcional ou senha inválidos (resposta uniforme)",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "415", description = "Content-Type diferente de application/json",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        IssuedTokens tokens = loginUseCase.login(new LoginCommand(request.id(), request.password()));
        return noStore(tokens);
    }

    @Operation(summary = "Renova os tokens",
        description = "Rota pública. Troca o refresh token por um novo par; o anterior deixa de valer. Não estende "
            + "a sessão de 4 horas.")
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Novo par de tokens; resposta com Cache-Control: no-store",
        headers = @Header(name = HttpHeaders.CACHE_CONTROL, description = "Sempre no-store",
            schema = @Schema(type = "string", example = "no-store")),
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = TokenResponse.class)))
    @ApiResponse(responseCode = "400",
        description = "JSON malformado, corpo vazio, propriedade desconhecida ou campo ausente (lista em errors)",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401",
        description = "Refresh token inexistente ou já usado, sessão revogada ou expirada, ou conta inativa",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403",
        description = "Troca de senha obrigatória: faça login novamente e troque a senha",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "415", description = "Content-Type diferente de application/json",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping(path = "/refresh", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TokenResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return noStore(refreshSessionUseCase.refresh(request.refreshToken()));
    }

    @Operation(summary = "Encerra a sessão atual",
        description = "Exige Bearer token. Revoga só a sessão do access token enviado; o corpo da requisição é "
            + "ignorado. Também funciona durante a troca de senha obrigatória.")
    @ApiResponse(responseCode = "204", description = "Sessão encerrada")
    @ApiResponse(responseCode = "401", description = "Sem token, token inválido ou expirado, ou sessão revogada",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user) {
        logoutUseCase.logout(user);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Troca a própria senha",
        description = "Exige Bearer token e a senha atual; revoga todas as sessões da conta. Depois, faça login "
            + "com a nova senha. Também funciona durante a troca de senha obrigatória.")
    @ApiResponse(responseCode = "204", description = "Senha trocada; todas as sessões da conta foram encerradas")
    @ApiResponse(responseCode = "400",
        description = "Corpo inválido, senha atual incorreta (currentPassword) ou nova senha fora das regras ou "
            + "igual à atual (newPassword); lista em errors",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = "Sem token, token inválido ou expirado, ou sessão revogada",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "415", description = "Content-Type diferente de application/json",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping(path = "/change-password", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> changePassword(
        @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user,
        @Valid @RequestBody ChangePasswordRequest request) {
        changePasswordUseCase.changePassword(user,
            new ChangePasswordCommand(request.currentPassword(), request.newPassword()));
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<TokenResponse> noStore(IssuedTokens tokens) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(TokenResponse.from(tokens, clock));
    }
}
