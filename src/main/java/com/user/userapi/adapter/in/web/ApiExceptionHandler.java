package com.user.userapi.adapter.in.web;

import com.fasterxml.jackson.databind.PropertyName;
import com.fasterxml.jackson.databind.exc.InvalidNullException;
import com.fasterxml.jackson.databind.exc.PropertyBindingException;
import com.user.userapi.application.account.CurrentPasswordMismatchException;
import com.user.userapi.application.account.InvalidCredentialsException;
import com.user.userapi.application.account.InvalidNewPasswordException;
import com.user.userapi.application.account.InvalidRefreshTokenException;
import com.user.userapi.application.account.PasswordChangeRequiredException;
import com.user.userapi.application.account.SessionNoLongerValidException;
import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeConcurrentUpdateException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.application.employee.EmployeeOperationForbiddenException;
import com.user.userapi.domain.employee.EmployeeAlreadyActiveException;
import com.user.userapi.domain.employee.EmployeeAlreadyInactiveException;
import com.user.userapi.domain.employee.InvalidEmployeeDataException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Converte todo erro em Problem Details ({@code application/problem+json}).
 *
 * <p>As respostas só levam textos escritos aqui: mensagens de exceções de infraestrutura, nomes de classes, SQL
 * e stack traces nunca chegam ao cliente. Todo 400 tem o título {@value #BAD_REQUEST_TITLE}; erros de validação
 * trazem a propriedade {@code errors} = [{field, message}] com todos os problemas encontrados.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    static final String BAD_REQUEST_TITLE = "Requisição inválida";
    static final String VALIDATION_DETAIL = "Um ou mais campos são inválidos.";
    static final String UNREADABLE_DETAIL = "O corpo da requisição está ausente ou não é um JSON válido.";
    static final String NOT_ALLOWED_DETAIL = "A requisição contém campos não permitidos.";
    static final String NOT_ALLOWED_MESSAGE = "campo não permitido";
    static final String INVALID_VALUE_MESSAGE = "Valor inválido.";
    static final String NULL_VALUE_MESSAGE = "O valor não pode ser nulo.";
    static final String EMPTY_UPDATE_DETAIL = "Informe ao menos um dos campos: name, email, department ou role.";
    static final String NOT_FOUND_TITLE = "Recurso não encontrado";
    static final String NOT_FOUND_DETAIL = "Funcionário não encontrado.";
    static final String ROUTE_NOT_FOUND_DETAIL = "A rota solicitada não existe.";
    static final String METHOD_NOT_ALLOWED_TITLE = "Método não permitido";
    static final String METHOD_NOT_ALLOWED_DETAIL = "O método %s não é aceito nesta rota.";
    static final String METHOD_NOT_ALLOWED_GENERIC_DETAIL = "O método não é aceito nesta rota.";
    static final String UNSUPPORTED_MEDIA_TYPE_TITLE = "Tipo de mídia não suportado";
    static final String UNSUPPORTED_MEDIA_TYPE_DETAIL = "O tipo de conteúdo da requisição não é aceito nesta rota.";
    static final String NOT_ACCEPTABLE_TITLE = "Formato de resposta indisponível";
    static final String NOT_ACCEPTABLE_DETAIL =
        "Não é possível responder no formato solicitado. Use application/json.";
    static final String CONFLICT_TITLE = "Conflito";
    static final String EMAIL_IN_USE_DETAIL = "E-mail já cadastrado.";
    static final String CONCURRENT_UPDATE_DETAIL = "O funcionário foi alterado por outra operação. Tente novamente.";
    /** Título do 500 genérico; público porque o entry point da cadeia de segurança usa o mesmo texto. */
    public static final String INTERNAL_ERROR_TITLE = "Erro interno";
    /** Detalhe do 500 genérico; público porque o entry point da cadeia de segurança usa o mesmo texto. */
    public static final String INTERNAL_ERROR_DETAIL = "Erro interno. Tente novamente mais tarde.";
    static final String UNAUTHORIZED_TITLE = "Não autenticado";
    static final String LOGIN_FAILED_DETAIL = "Funcional ou senha inválidos.";
    static final String REFRESH_FAILED_DETAIL = "Sessão inválida ou expirada. Faça login novamente.";
    static final String SESSION_INVALID_DETAIL = "Autenticação ausente, inválida ou expirada.";
    static final String FORBIDDEN_TITLE = "Acesso negado";
    static final String POLICY_FORBIDDEN_DETAIL = "Você não tem permissão para esta operação.";
    static final String ALREADY_ACTIVE_DETAIL = "O funcionário já está ativo.";
    static final String REFRESH_PASSWORD_CHANGE_DETAIL =
        "A troca de senha é obrigatória. Faça login novamente e troque a senha.";
    static final String CURRENT_PASSWORD_FIELD = "currentPassword";
    static final String CURRENT_PASSWORD_MISMATCH_MESSAGE = "Senha atual incorreta.";
    static final String NEW_PASSWORD_FIELD = "newPassword";

    /** Valor do {@code WWW-Authenticate} de todo 401, sem parâmetros de erro (design 002, "Contratos da API"). */
    static final String BEARER_CHALLENGE = "Bearer";

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** Só ecoa o método na resposta se for um nome simples (letras maiúsculas), nunca texto arbitrário. */
    private static final Pattern SAFE_METHOD = Pattern.compile("[A-Z]{1,20}");

    /** Um problema de validação: o campo (ou parâmetro da query) e uma mensagem escrita por nós. */
    public record FieldViolation(String field, String message) {
    }

    // ---- 400: exceções do Spring MVC (sobrescritas de ResponseEntityExceptionHandler) ----

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        List<FieldViolation> errors = new ArrayList<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.add(new FieldViolation(error.getField(), messageOf(error)));
        }
        return handleExceptionInternal(ex, badRequest(VALIDATION_DETAIL, errors), headers, HttpStatus.BAD_REQUEST,
            request);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
                                                                            HttpHeaders headers,
                                                                            HttpStatusCode status,
                                                                            WebRequest request) {
        List<FieldViolation> errors = new ArrayList<>();
        for (ParameterValidationResult result : ex.getParameterValidationResults()) {
            String parameter = parameterName(result.getMethodParameter());
            for (MessageSourceResolvable error : result.getResolvableErrors()) {
                errors.add(new FieldViolation(parameter, messageOf(error)));
            }
        }
        return handleExceptionInternal(ex, badRequest(VALIDATION_DETAIL, errors), headers, HttpStatus.BAD_REQUEST,
            request);
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
                                                        HttpStatusCode status, WebRequest request) {
        String parameter = ex instanceof MethodArgumentTypeMismatchException mismatch
            ? mismatch.getName() : ex.getPropertyName();
        ProblemDetail problem = parameter == null
            ? badRequest(VALIDATION_DETAIL, null)
            : badRequest(VALIDATION_DETAIL, List.of(new FieldViolation(parameter, INVALID_VALUE_MESSAGE)));
        return handleExceptionInternal(ex, problem, headers, HttpStatus.BAD_REQUEST, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        ProblemDetail problem;
        String nullField = explicitNullField(ex);
        if (nullField != null) {
            // null explícito num campo do PATCH (R003-08 CA-03): 400 no campo, como os demais erros de validação.
            problem = badRequest(VALIDATION_DETAIL, List.of(new FieldViolation(nullField, NULL_VALUE_MESSAGE)));
        } else {
            String property = unknownProperty(ex);
            problem = property == null
                ? badRequest(UNREADABLE_DETAIL, null)
                : badRequest(NOT_ALLOWED_DETAIL, List.of(new FieldViolation(property, NOT_ALLOWED_MESSAGE)));
        }
        return handleExceptionInternal(ex, problem, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** {@code PATCH {}}: 400 sem {@code errors} (R003-08 CA-04, Dúvida 3). */
    @ExceptionHandler(EmptyUpdateRequestException.class)
    ResponseEntity<ProblemDetail> handleEmptyUpdate(EmptyUpdateRequestException ex) {
        return respond(badRequest(EMPTY_UPDATE_DETAIL, null));
    }

    // ---- 404 e 405: rota inexistente ou método não aceito (R001-12 CA-03) ----

    /** Rota que não existe: 404 com título e texto nossos, sem mencionar recurso estático. */
    @Override
    protected ResponseEntity<Object> handleNoResourceFoundException(NoResourceFoundException ex,
                                                                    HttpHeaders headers, HttpStatusCode status,
                                                                    WebRequest request) {
        ProblemDetail problem = problem(HttpStatus.NOT_FOUND, NOT_FOUND_TITLE, ROUTE_NOT_FOUND_DETAIL);
        return handleExceptionInternal(ex, problem, headers, HttpStatus.NOT_FOUND, request);
    }

    /**
     * Rota que existe, mas não aceita o método: 405 com título e texto nossos. Os {@code headers} recebidos já
     * trazem o {@code Allow} com os métodos aceitos, preenchido pelo Spring, e são repassados sem alteração.
     */
    @Override
    protected ResponseEntity<Object> handleHttpRequestMethodNotSupported(HttpRequestMethodNotSupportedException ex,
                                                                         HttpHeaders headers,
                                                                         HttpStatusCode status,
                                                                         WebRequest request) {
        String method = ex.getMethod();
        String detail = method != null && SAFE_METHOD.matcher(method).matches()
            ? METHOD_NOT_ALLOWED_DETAIL.formatted(method)
            : METHOD_NOT_ALLOWED_GENERIC_DETAIL;
        ProblemDetail problem = problem(HttpStatus.METHOD_NOT_ALLOWED, METHOD_NOT_ALLOWED_TITLE, detail);
        return handleExceptionInternal(ex, problem, headers, HttpStatus.METHOD_NOT_ALLOWED, request);
    }

    // ---- 415 e 406: tipo de mídia (R005-06) ----

    /**
     * Corpo com {@code Content-Type} não aceito pela rota (ou ausente): 415 com texto fixo, sem ecoar o tipo enviado
     * pelo cliente. O texto é genérico porque nem toda rota aceita só {@code application/json}. Os {@code headers}
     * recebidos trazem o {@code Accept} (e o {@code Accept-Patch}, quando houver) com os tipos aceitos pelo servidor,
     * preenchidos pelo Spring, e são repassados sem alteração.
     */
    @Override
    protected ResponseEntity<Object> handleHttpMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex,
                                                                     HttpHeaders headers, HttpStatusCode status,
                                                                     WebRequest request) {
        ProblemDetail problem = problem(HttpStatus.UNSUPPORTED_MEDIA_TYPE, UNSUPPORTED_MEDIA_TYPE_TITLE,
            UNSUPPORTED_MEDIA_TYPE_DETAIL);
        return handleExceptionInternal(ex, problem, headers, HttpStatus.UNSUPPORTED_MEDIA_TYPE, request);
    }

    /**
     * {@code Accept} incompatível com os formatos da rota: 406 com texto fixo, sem ecoar o tipo pedido. O corpo sai
     * em {@code application/problem+json}, porque o Spring recorre aos tipos de Problem Details quando o corpo é um
     * {@link ProblemDetail} e o {@code Accept} do cliente não é atendido por nenhum conversor (Dúvida 11 = A).
     */
    @Override
    protected ResponseEntity<Object> handleHttpMediaTypeNotAcceptable(HttpMediaTypeNotAcceptableException ex,
                                                                      HttpHeaders headers, HttpStatusCode status,
                                                                      WebRequest request) {
        ProblemDetail problem = problem(HttpStatus.NOT_ACCEPTABLE, NOT_ACCEPTABLE_TITLE, NOT_ACCEPTABLE_DETAIL);
        return handleExceptionInternal(ex, problem, headers, HttpStatus.NOT_ACCEPTABLE, request);
    }

    /** Todo outro 400 gerado pelo Spring MVC também recebe o título comum. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problem
            && statusCode.value() == HttpStatus.BAD_REQUEST.value()) {
            problem.setTitle(BAD_REQUEST_TITLE);
        }
        return response;
    }

    // ---- Exceções de domínio e de aplicação ----

    @ExceptionHandler(InvalidEmployeeDataException.class)
    ResponseEntity<ProblemDetail> handleInvalidEmployeeData(InvalidEmployeeDataException ex) {
        return respond(badRequest(VALIDATION_DETAIL, List.of(new FieldViolation(ex.field(), ex.getMessage()))));
    }

    /** Funcionário inexistente e já inativo recebem exatamente a mesma resposta (sem vazar informação). */
    @ExceptionHandler({EmployeeNotFoundException.class, EmployeeAlreadyInactiveException.class})
    ResponseEntity<ProblemDetail> handleNotFound(RuntimeException ex) {
        return respond(problem(HttpStatus.NOT_FOUND, NOT_FOUND_TITLE, NOT_FOUND_DETAIL));
    }

    @ExceptionHandler(EmailAlreadyInUseException.class)
    ResponseEntity<ProblemDetail> handleEmailInUse(EmailAlreadyInUseException ex) {
        return respond(problem(HttpStatus.CONFLICT, CONFLICT_TITLE, EMAIL_IN_USE_DETAIL));
    }

    @ExceptionHandler(EmployeeConcurrentUpdateException.class)
    ResponseEntity<ProblemDetail> handleConcurrentUpdate(EmployeeConcurrentUpdateException ex) {
        return respond(problem(HttpStatus.CONFLICT, CONFLICT_TITLE, CONCURRENT_UPDATE_DETAIL));
    }

    /**
     * A política de autorização negou a operação (R003-19 CA-01): texto genérico (Dúvida 7), distinto do 403 de
     * troca obrigatória de senha, sem dados do alvo nem da regra.
     */
    @ExceptionHandler(EmployeeOperationForbiddenException.class)
    ResponseEntity<ProblemDetail> handlePolicyForbidden(EmployeeOperationForbiddenException ex) {
        return respond(problem(HttpStatus.FORBIDDEN, FORBIDDEN_TITLE, POLICY_FORBIDDEN_DETAIL));
    }

    /** Reativação de um funcionário que já está ativo (R003-12 CA-03, R003-19 CA-03). */
    @ExceptionHandler(EmployeeAlreadyActiveException.class)
    ResponseEntity<ProblemDetail> handleAlreadyActive(EmployeeAlreadyActiveException ex) {
        return respond(problem(HttpStatus.CONFLICT, CONFLICT_TITLE, ALREADY_ACTIVE_DETAIL));
    }

    // ---- Autenticação (spec 002): textos fixos, nunca a mensagem da exceção (R002-24 CA-01) ----

    /** Todo caso de falha do login recebe exatamente a mesma resposta (R002-06 CA-01, CA-02). */
    @ExceptionHandler(InvalidCredentialsException.class)
    ResponseEntity<ProblemDetail> handleInvalidCredentials(InvalidCredentialsException ex) {
        return unauthorized(LOGIN_FAILED_DETAIL);
    }

    @ExceptionHandler(InvalidRefreshTokenException.class)
    ResponseEntity<ProblemDetail> handleInvalidRefreshToken(InvalidRefreshTokenException ex) {
        return unauthorized(REFRESH_FAILED_DETAIL);
    }

    /** Sessão que deixou de valer entre o filtro e o caso de uso: mesmo texto do 401 da cadeia de segurança. */
    @ExceptionHandler(SessionNoLongerValidException.class)
    ResponseEntity<ProblemDetail> handleSessionNoLongerValid(SessionNoLongerValidException ex) {
        return unauthorized(SESSION_INVALID_DETAIL);
    }

    /** Refresh durante a troca obrigatória de senha (R002-19 CA-04). */
    @ExceptionHandler(PasswordChangeRequiredException.class)
    ResponseEntity<ProblemDetail> handlePasswordChangeRequired(PasswordChangeRequiredException ex) {
        return respond(problem(HttpStatus.FORBIDDEN, FORBIDDEN_TITLE, REFRESH_PASSWORD_CHANGE_DETAIL));
    }

    /** Senha atual errada na troca (R002-16 CA-04): 400 no campo da senha atual, inclusive quando bloqueia. */
    @ExceptionHandler(CurrentPasswordMismatchException.class)
    ResponseEntity<ProblemDetail> handleCurrentPasswordMismatch(CurrentPasswordMismatchException ex) {
        return respond(badRequest(VALIDATION_DETAIL,
            List.of(new FieldViolation(CURRENT_PASSWORD_FIELD, CURRENT_PASSWORD_MISMATCH_MESSAGE))));
    }

    /** Nova senha fora das regras ou igual à atual (R002-16 CA-05, R002-18): uma mensagem por regra. */
    @ExceptionHandler(InvalidNewPasswordException.class)
    ResponseEntity<ProblemDetail> handleInvalidNewPassword(InvalidNewPasswordException ex) {
        List<FieldViolation> errors = ex.messages().stream()
            .map(message -> new FieldViolation(NEW_PASSWORD_FIELD, message))
            .toList();
        return respond(badRequest(VALIDATION_DETAIL, errors));
    }

    /**
     * Qualquer outro erro (inclusive tentativas de gerar funcional esgotadas): 500 genérico. O stack trace vai
     * só para o log do servidor, com o método e o caminho; o corpo da requisição e a query nunca são registrados.
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        LOG.error("Erro inesperado ao processar {} {}", request.getMethod(), request.getRequestURI(), ex);
        return respond(problem(HttpStatus.INTERNAL_SERVER_ERROR, INTERNAL_ERROR_TITLE, INTERNAL_ERROR_DETAIL));
    }

    // ---- Auxiliares ----

    private static ResponseEntity<ProblemDetail> respond(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus()).body(problem);
    }

    private static ResponseEntity<ProblemDetail> unauthorized(String detail) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
            .header(HttpHeaders.WWW_AUTHENTICATE, BEARER_CHALLENGE)
            .body(problem(HttpStatus.UNAUTHORIZED, UNAUTHORIZED_TITLE, detail));
    }

    private static ProblemDetail problem(HttpStatus status, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        return problem;
    }

    private static ProblemDetail badRequest(String detail, List<FieldViolation> errors) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, BAD_REQUEST_TITLE, detail);
        if (errors != null && !errors.isEmpty()) {
            problem.setProperty("errors", List.copyOf(errors));
        }
        return problem;
    }

    private static String messageOf(MessageSourceResolvable error) {
        String message = error.getDefaultMessage();
        return message == null || message.isBlank() ? INVALID_VALUE_MESSAGE : message;
    }

    /**
     * Nome do campo que recebeu {@code null} explícito proibido por {@code @JsonSetter(nulls = Nulls.FAIL)}, ou
     * {@code null}. Só o nome simples da propriedade (o mesmo que o cliente enviou) chega à resposta.
     */
    private static String explicitNullField(HttpMessageNotReadableException ex) {
        Throwable cause = ex.getCause();
        while (cause != null) {
            if (cause instanceof InvalidNullException invalidNull) {
                PropertyName name = invalidNull.getPropertyName();
                return name == null || name.getSimpleName().isEmpty() ? null : name.getSimpleName();
            }
            cause = cause.getCause() == cause ? null : cause.getCause();
        }
        return null;
    }

    /** Nome da propriedade JSON desconhecida que tornou o corpo ilegível, ou {@code null}. */
    private static String unknownProperty(HttpMessageNotReadableException ex) {
        Throwable cause = ex.getCause();
        while (cause != null) {
            if (cause instanceof PropertyBindingException binding) {
                return binding.getPropertyName();
            }
            cause = cause.getCause() == cause ? null : cause.getCause();
        }
        return null;
    }

    /** O nome público de um parâmetro da requisição (o que o cliente envia). */
    private static String parameterName(MethodParameter parameter) {
        RequestParam requestParam = parameter.getParameterAnnotation(RequestParam.class);
        if (requestParam != null && !requestParam.name().isEmpty()) {
            return requestParam.name();
        }
        PathVariable pathVariable = parameter.getParameterAnnotation(PathVariable.class);
        if (pathVariable != null && !pathVariable.name().isEmpty()) {
            return pathVariable.name();
        }
        String name = parameter.getParameterName();
        return name == null ? "parameter" : name;
    }
}
