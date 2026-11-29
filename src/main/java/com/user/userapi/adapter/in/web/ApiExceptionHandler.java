package com.user.userapi.adapter.in.web;

import com.fasterxml.jackson.databind.exc.PropertyBindingException;
import com.user.userapi.application.employee.EmailAlreadyInUseException;
import com.user.userapi.application.employee.EmployeeConcurrentUpdateException;
import com.user.userapi.application.employee.EmployeeNotFoundException;
import com.user.userapi.domain.employee.EmployeeAlreadyInactiveException;
import com.user.userapi.domain.employee.InvalidEmployeeDataException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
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
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every error into Problem Details ({@code application/problem+json}).
 *
 * <p>Responses only carry texts written here: messages of infrastructure exceptions, class names, SQL and
 * stack traces never reach the client. Every 400 has the title {@value #BAD_REQUEST_TITLE}; validation errors
 * carry the property {@code errors} = [{field, message}] with all problems found.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    static final String BAD_REQUEST_TITLE = "Requisição inválida";
    static final String VALIDATION_DETAIL = "Um ou mais campos são inválidos.";
    static final String UNREADABLE_DETAIL = "O corpo da requisição está ausente ou não é um JSON válido.";
    static final String NOT_ALLOWED_DETAIL = "A requisição contém campos não permitidos.";
    static final String NOT_ALLOWED_MESSAGE = "campo não permitido";
    static final String INVALID_VALUE_MESSAGE = "Valor inválido.";
    static final String NOT_FOUND_TITLE = "Recurso não encontrado";
    static final String NOT_FOUND_DETAIL = "Funcionário não encontrado.";
    static final String CONFLICT_TITLE = "Conflito";
    static final String EMAIL_IN_USE_DETAIL = "E-mail já cadastrado.";
    static final String CONCURRENT_UPDATE_DETAIL = "O funcionário foi alterado por outra operação. Tente novamente.";
    static final String INTERNAL_ERROR_TITLE = "Erro interno";
    static final String INTERNAL_ERROR_DETAIL = "Erro interno. Tente novamente mais tarde.";

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** One validation problem: the field (or query parameter) and a message written by us. */
    public record FieldViolation(String field, String message) {
    }

    // ---- 400: Spring MVC exceptions (overrides of ResponseEntityExceptionHandler) ----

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
        String property = unknownProperty(ex);
        ProblemDetail problem = property == null
            ? badRequest(UNREADABLE_DETAIL, null)
            : badRequest(NOT_ALLOWED_DETAIL, List.of(new FieldViolation(property, NOT_ALLOWED_MESSAGE)));
        return handleExceptionInternal(ex, problem, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** Every other 400 produced by Spring MVC also gets the common title. */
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

    // ---- Domain and application exceptions ----

    @ExceptionHandler(InvalidEmployeeDataException.class)
    ResponseEntity<ProblemDetail> handleInvalidEmployeeData(InvalidEmployeeDataException ex) {
        return respond(badRequest(VALIDATION_DETAIL, List.of(new FieldViolation(ex.field(), ex.getMessage()))));
    }

    /** Missing and already inactive employees get the very same answer (no information leak). */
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
     * Anything else (including id generation exhausted): generic 500. The stack trace goes only to the server
     * log, with the method and path; the request body and the query string are never logged.
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex, HttpServletRequest request) {
        LOG.error("Erro inesperado ao processar {} {}", request.getMethod(), request.getRequestURI(), ex);
        return respond(problem(HttpStatus.INTERNAL_SERVER_ERROR, INTERNAL_ERROR_TITLE, INTERNAL_ERROR_DETAIL));
    }

    // ---- Helpers ----

    private static ResponseEntity<ProblemDetail> respond(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus()).body(problem);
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

    /** Name of the unknown JSON property that made the body unreadable, or {@code null}. */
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

    /** The public name of a request parameter (the one the client sends). */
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
