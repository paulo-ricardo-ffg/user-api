package com.user.userapi.adapter.in.web;

import com.user.userapi.adapter.in.web.validation.KnownDepartment;
import com.user.userapi.adapter.in.web.validation.TextPatterns;
import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.application.employee.EmployeeWithTemporaryPassword;
import com.user.userapi.application.employee.PageQuery;
import com.user.userapi.application.employee.PageResult;
import com.user.userapi.application.employee.RegisterEmployeeCommand;
import com.user.userapi.application.employee.UpdateEmployeeCommand;
import com.user.userapi.application.employee.port.in.DeactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.GetEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ListEmployeesUseCase;
import com.user.userapi.application.employee.port.in.ReactivateEmployeeUseCase;
import com.user.userapi.application.employee.port.in.RegisterEmployeeUseCase;
import com.user.userapi.application.employee.port.in.ResetEmployeePasswordUseCase;
import com.user.userapi.application.employee.port.in.UpdateEmployeeUseCase;
import com.user.userapi.domain.employee.Department;
import com.user.userapi.domain.employee.Employee;
import com.user.userapi.domain.employee.EmployeeStatus;
import com.user.userapi.domain.employee.Role;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.List;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints de funcionário. Converte DTOs em comandos e objetos de domínio em respostas; sem regra de negócio
 * aqui. As restrições dos parâmetros da query são verificadas pela validação de métodos nativa do Spring MVC
 * (sem {@code @Validated}).
 */
@RestController
@RequestMapping(EmployeeController.PATH)
@Tag(name = "Funcionários", description = "Cadastro, consulta, listagem, alteração, exclusão lógica, reativação e "
    + "redefinição de senha de funcionários, conforme a política de autorização por cargo e departamento")
public class EmployeeController {

    static final String PATH = "/employees";
    static final int DEFAULT_PAGE_SIZE = 20;

    /** Parâmetros da query mantidos no cabeçalho {@code Link} (page e size são substituídos). */
    private static final List<String> FILTER_PARAMS = List.of("name", "email", "department", "role", "status");

    private static final String PROBLEM_JSON = MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    /** Descrições comuns das respostas de erro no OpenAPI. */
    private static final String UNAUTHORIZED_DESCRIPTION =
        "Sem token, token inválido ou expirado, ou sessão revogada";
    private static final String PASSWORD_CHANGE_DESCRIPTION = "Troca de senha obrigatória pendente";
    private static final String POLICY_OR_PASSWORD_CHANGE_DESCRIPTION =
        "Operação não permitida pela política de autorização (cargo e departamento de quem chama), ou troca de "
            + "senha obrigatória pendente";
    private static final String NOT_FOUND_DESCRIPTION =
        "Funcionário inexistente, inativo, fora do que você pode consultar ou funcional inválida (mesma resposta "
            + "para todos os casos)";
    private static final String UNSUPPORTED_MEDIA_DESCRIPTION = "Content-Type diferente de application/json";
    private static final String INTERNAL_ERROR_DESCRIPTION = "Erro interno genérico";

    private final RegisterEmployeeUseCase registerEmployeeUseCase;
    private final ListEmployeesUseCase listEmployeesUseCase;
    private final DeactivateEmployeeUseCase deactivateEmployeeUseCase;
    private final GetEmployeeUseCase getEmployeeUseCase;
    private final UpdateEmployeeUseCase updateEmployeeUseCase;
    private final ReactivateEmployeeUseCase reactivateEmployeeUseCase;
    private final ResetEmployeePasswordUseCase resetEmployeePasswordUseCase;

    public EmployeeController(RegisterEmployeeUseCase registerEmployeeUseCase,
                              ListEmployeesUseCase listEmployeesUseCase,
                              DeactivateEmployeeUseCase deactivateEmployeeUseCase,
                              GetEmployeeUseCase getEmployeeUseCase,
                              UpdateEmployeeUseCase updateEmployeeUseCase,
                              ReactivateEmployeeUseCase reactivateEmployeeUseCase,
                              ResetEmployeePasswordUseCase resetEmployeePasswordUseCase) {
        this.registerEmployeeUseCase = Objects.requireNonNull(registerEmployeeUseCase, "registerEmployeeUseCase");
        this.listEmployeesUseCase = Objects.requireNonNull(listEmployeesUseCase, "listEmployeesUseCase");
        this.deactivateEmployeeUseCase = Objects.requireNonNull(deactivateEmployeeUseCase,
            "deactivateEmployeeUseCase");
        this.getEmployeeUseCase = Objects.requireNonNull(getEmployeeUseCase, "getEmployeeUseCase");
        this.updateEmployeeUseCase = Objects.requireNonNull(updateEmployeeUseCase, "updateEmployeeUseCase");
        this.reactivateEmployeeUseCase = Objects.requireNonNull(reactivateEmployeeUseCase,
            "reactivateEmployeeUseCase");
        this.resetEmployeePasswordUseCase = Objects.requireNonNull(resetEmployeePasswordUseCase,
            "resetEmployeePasswordUseCase");
    }

    @Operation(summary = "Cadastra um funcionário",
        description = "Cria um funcionário ativo, com conta de acesso e senha temporária. A funcional (id) é gerada "
            + "pelo sistema; qualquer propriedade além de name, email, department e role (inclusive id e status) é "
            + "rejeitada com 400. Quem pode criar: ADMIN qualquer cargo; MANAGER TEAM_MEMBER ou COORD; COORD só "
            + "TEAM_MEMBER no próprio departamento. A senha temporária aparece só nesta resposta (Cache-Control: "
            + "no-store) e deve ser trocada no primeiro acesso.")
    @ApiResponse(responseCode = "201", description = "Funcionário cadastrado, com a senha temporária",
        headers = {
            @Header(name = HttpHeaders.LOCATION, description = "Caminho relativo do recurso criado",
                schema = @Schema(type = "string", example = "/employees/123456789")),
            @Header(name = HttpHeaders.CACHE_CONTROL, description = "Sempre no-store (a resposta tem senha)",
                schema = @Schema(type = "string", example = "no-store"))},
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = EmployeeWithTemporaryPasswordResponse.class)))
    @ApiResponse(responseCode = "400",
        description = "Validação, JSON malformado ou propriedade não permitida (lista em errors)",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409",
        description = "E-mail já cadastrado (inclusive por funcionário inativo); só depois da autorização",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = UNAUTHORIZED_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = POLICY_OR_PASSWORD_CHANGE_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "415", description = UNSUPPORTED_MEDIA_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "500", description = INTERNAL_ERROR_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<EmployeeWithTemporaryPasswordResponse> create(
        @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser actor,
        @Valid @RequestBody CreateEmployeeRequest request) {
        EmployeeWithTemporaryPassword result = registerEmployeeUseCase.register(actor, new RegisterEmployeeCommand(
            request.name(), request.email(), request.department(), Role.valueOf(request.role())));
        // A senha temporária aparece só nesta resposta, que não pode ficar em cache (R003-07 CA-01, R003-18 CA-01).
        return ResponseEntity.created(URI.create(PATH + "/" + result.employee().id().value()))
            .cacheControl(CacheControl.noStore())
            .body(EmployeeWithTemporaryPasswordResponse.from(result));
    }

    @Operation(summary = "Lista funcionários",
        description = "Retorna um array simples, paginado e ordenado por nome e funcional. Sem status, lista só "
            + "os ativos. Filtros combinados se somam (E). Só aparecem os registros que você pode consultar "
            + "(TEAM_MEMBER: só o próprio; COORD: o próprio e os TEAM_MEMBER do seu departamento; MANAGER e ADMIN: "
            + "todos); inativos só para quem os gerencia. Total, páginas e links contam só esse alcance.")
    @ApiResponse(responseCode = "200", description = "Página de funcionários (pode ser vazia)",
        headers = {
            @Header(name = PaginationHeaders.TOTAL_COUNT, description = "Total de registros filtrados",
                schema = @Schema(type = "integer")),
            @Header(name = PaginationHeaders.PAGE, description = "Página pedida (começa em 0)",
                schema = @Schema(type = "integer")),
            @Header(name = PaginationHeaders.PAGE_SIZE, description = "Tamanho de página pedido",
                schema = @Schema(type = "integer")),
            @Header(name = HttpHeaders.LINK,
                description = "Links relativos (RFC 8288) first, prev, next e last, preservando os filtros",
                schema = @Schema(type = "string"))},
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            array = @ArraySchema(schema = @Schema(implementation = EmployeeResponse.class))))
    @ApiResponse(responseCode = "400", description = "Parâmetro inválido (lista em errors)",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = UNAUTHORIZED_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = PASSWORD_CHANGE_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "500", description = INTERNAL_ERROR_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping
    public ResponseEntity<List<EmployeeResponse>> list(
        @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser actor,

        @Parameter(description = "Nome contém (sem diferenciar maiúsculas e minúsculas), até 100 caracteres")
        @RequestParam(name = "name", required = false)
        @Size(max = 100, message = "O filtro de nome deve ter no máximo 100 caracteres.")
        @Pattern(regexp = TextPatterns.NO_CONTROL_CHARACTERS,
            message = "O filtro de nome não pode conter caracteres de controle.") String name,

        @Parameter(description = "E-mail contém (sem diferenciar maiúsculas e minúsculas), até 254 caracteres")
        @RequestParam(name = "email", required = false)
        @Size(max = 254, message = "O filtro de e-mail deve ter no máximo 254 caracteres.")
        @Pattern(regexp = TextPatterns.NO_CONTROL_CHARACTERS,
            message = "O filtro de e-mail não pode conter caracteres de controle.") String email,

        @Parameter(description = "Departamento exato, da lista",
            schema = @Schema(allowableValues = {"Arquitetura", "E-commerce", "Tecnologia", "Recursos Humanos"}))
        @RequestParam(name = "department", required = false)
        @Size(max = Department.MAX_LENGTH, message = "O departamento deve ter no máximo 50 caracteres.")
        @KnownDepartment String department,

        @Parameter(description = "Cargo exato")
        @RequestParam(name = "role", required = false) Role role,

        @Parameter(description = "Situação (padrão ACTIVE)")
        @RequestParam(name = "status", required = false) EmployeeStatus status,

        @Parameter(description = "Página, começando em 0")
        @RequestParam(name = "page", defaultValue = "0")
        @Min(value = 0, message = "A página deve ser maior ou igual a 0.") int page,

        @Parameter(description = "Tamanho da página, de 1 a 100 (padrão 20)")
        @RequestParam(name = "size", defaultValue = "" + DEFAULT_PAGE_SIZE)
        @Min(value = 1, message = "O tamanho da página deve estar entre 1 e 100.")
        @Max(value = PageQuery.MAX_SIZE, message = "O tamanho da página deve estar entre 1 e 100.") int size,

        @Parameter(hidden = true) HttpServletRequest request) {

        PageResult<Employee> result = listEmployeesUseCase.list(actor,
            new EmployeeSearchCriteria(name, email, department, role, status), new PageQuery(page, size));

        // Caminho fixo da rota, e não request.getRequestURI(): parâmetros de matriz ou outra grafia do caminho
        // nunca chegam ao Link (design, correção 5).
        HttpHeaders headers = PaginationHeaders.of(PATH, filterParams(request), result);
        List<EmployeeResponse> body = result.items().stream().map(EmployeeResponse::from).toList();
        return ResponseEntity.ok().headers(headers).body(body);
    }

    @Operation(summary = "Consulta um funcionário pela funcional",
        description = "Devolve o registro ativo, se você puder consultá-lo (TEAM_MEMBER: só o próprio; COORD: o "
            + "próprio e os TEAM_MEMBER do seu departamento; MANAGER e ADMIN: todos). Inexistente, inativo, fora "
            + "do seu alcance ou com funcional inválida: o mesmo 404.")
    @ApiResponse(responseCode = "200", description = "Funcionário encontrado",
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = EmployeeResponse.class)))
    @ApiResponse(responseCode = "401", description = UNAUTHORIZED_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = PASSWORD_CHANGE_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = NOT_FOUND_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "500", description = INTERNAL_ERROR_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{id}")
    public ResponseEntity<EmployeeResponse> get(
        @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser actor,
        @Parameter(description = "Funcional (9 dígitos)", example = "123456789") @PathVariable("id") String id) {
        return ResponseEntity.ok(EmployeeResponse.from(getEmployeeUseCase.get(actor, id)));
    }

    @Operation(summary = "Altera dados de um funcionário",
        description = "Altera só os campos enviados (name, email, department, role); ao menos um é obrigatório, "
            + "null não é aceito e id, status ou qualquer outra propriedade dão 400. O formato é validado antes de "
            + "tudo (400); depois vêm 404, 403 e por fim 409. Se um único campo não for permitido, nada muda (403). "
            + "Valores iguais aos atuais não mudam nada, mas ainda exigem permissão de alterar o registro.")
    @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = UpdateEmployeeRequest.class)))
    @ApiResponse(responseCode = "200", description = "Funcionário com os dados atuais",
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = EmployeeResponse.class)))
    @ApiResponse(responseCode = "400",
        description = "Validação, null, objeto vazio, JSON malformado ou propriedade não permitida",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = UNAUTHORIZED_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = POLICY_OR_PASSWORD_CHANGE_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = NOT_FOUND_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409",
        description = "E-mail já cadastrado ou registro alterado por outra operação ao mesmo tempo",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "415", description = UNSUPPORTED_MEDIA_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "500", description = INTERNAL_ERROR_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PatchMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<EmployeeResponse> update(
        @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser actor,
        @Parameter(description = "Funcional (9 dígitos)", example = "123456789") @PathVariable("id") String id,
        @Valid @RequestBody UpdateEmployeeRequest request) {
        // O Jackson (null, propriedade desconhecida) e a Bean Validation já rodaram; o {} também é formato
        // inválido e é recusado aqui, antes do caso de uso (Dúvida 2 e Dúvida 3 do requirements).
        if (request.hasNoFields()) {
            throw new EmptyUpdateRequestException();
        }
        Role role = request.role() == null ? null : Role.valueOf(request.role());
        Employee updated = updateEmployeeUseCase.update(actor, id,
            new UpdateEmployeeCommand(request.name(), request.email(), request.department(), role));
        return ResponseEntity.ok(EmployeeResponse.from(updated));
    }

    @Operation(summary = "Desativa um funcionário (exclusão lógica)",
        description = "Muda a situação para INACTIVE; o registro nunca é apagado e as sessões da pessoa são "
            + "encerradas. Ninguém exclui a si mesmo. Funcional inexistente, já inativa, fora do seu alcance ou com "
            + "formato inválido responde 404.")
    @ApiResponse(responseCode = "204", description = "Funcionário desativado")
    @ApiResponse(responseCode = "404", description = NOT_FOUND_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409", description = "Registro alterado por outra operação ao mesmo tempo",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "401", description = UNAUTHORIZED_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = POLICY_OR_PASSWORD_CHANGE_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "500", description = INTERNAL_ERROR_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivate(
        @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser actor,
        @Parameter(description = "Funcional (9 dígitos)", example = "123456789") @PathVariable("id") String id) {
        deactivateEmployeeUseCase.deactivate(actor, id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Reativa um funcionário inativo",
        description = "Volta o registro para ACTIVE com a mesma funcional e emite uma senha temporária nova (troca "
            + "obrigatória no primeiro acesso); tentativas e bloqueio da conta são zerados. Corpo ignorado. A "
            + "senha temporária aparece só nesta resposta (Cache-Control: no-store).")
    @ApiResponse(responseCode = "200", description = "Funcionário reativado, com a senha temporária",
        headers = @Header(name = HttpHeaders.CACHE_CONTROL, description = "Sempre no-store (a resposta tem senha)",
            schema = @Schema(type = "string", example = "no-store")),
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = EmployeeWithTemporaryPasswordResponse.class)))
    @ApiResponse(responseCode = "401", description = UNAUTHORIZED_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = POLICY_OR_PASSWORD_CHANGE_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404",
        description = "Funcionário inexistente, fora do seu alcance ou funcional inválida (mesma resposta)",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "409",
        description = "Funcionário já ativo ou registro alterado por outra operação ao mesmo tempo",
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "500", description = INTERNAL_ERROR_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/{id}/reactivate")
    public ResponseEntity<EmployeeWithTemporaryPasswordResponse> reactivate(
        @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser actor,
        @Parameter(description = "Funcional (9 dígitos)", example = "123456789") @PathVariable("id") String id) {
        return withTemporaryPassword(reactivateEmployeeUseCase.reactivate(actor, id));
    }

    @Operation(summary = "Redefine a senha de um funcionário",
        description = "Emite uma senha temporária nova (troca obrigatória no próximo acesso), zera tentativas e "
            + "bloqueio e encerra todas as sessões da pessoa. Ninguém redefine a própria senha por esta rota (use "
            + "POST /auth/change-password). Corpo ignorado. A senha temporária aparece só nesta resposta "
            + "(Cache-Control: no-store).")
    @ApiResponse(responseCode = "200", description = "Senha redefinida, com a senha temporária",
        headers = @Header(name = HttpHeaders.CACHE_CONTROL, description = "Sempre no-store (a resposta tem senha)",
            schema = @Schema(type = "string", example = "no-store")),
        content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
            schema = @Schema(implementation = EmployeeWithTemporaryPasswordResponse.class)))
    @ApiResponse(responseCode = "401", description = UNAUTHORIZED_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "403", description = POLICY_OR_PASSWORD_CHANGE_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = NOT_FOUND_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "500", description = INTERNAL_ERROR_DESCRIPTION,
        content = @Content(mediaType = PROBLEM_JSON, schema = @Schema(implementation = ProblemDetail.class)))
    @PostMapping("/{id}/password-reset")
    public ResponseEntity<EmployeeWithTemporaryPasswordResponse> resetPassword(
        @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser actor,
        @Parameter(description = "Funcional (9 dígitos)", example = "123456789") @PathVariable("id") String id) {
        return withTemporaryPassword(resetEmployeePasswordUseCase.resetPassword(actor, id));
    }

    /** 200 com a senha temporária, que nunca pode ficar em cache (R003-18 CA-01). */
    private static ResponseEntity<EmployeeWithTemporaryPasswordResponse> withTemporaryPassword(
        EmployeeWithTemporaryPassword result) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .body(EmployeeWithTemporaryPasswordResponse.from(result));
    }

    private static MultiValueMap<String, String> filterParams(HttpServletRequest request) {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        for (String name : FILTER_PARAMS) {
            String[] values = request.getParameterValues(name);
            if (values != null) {
                params.addAll(name, List.of(values));
            }
        }
        return params;
    }
}
