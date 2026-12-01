package com.user.userapi.adapter.in.web;

/**
 * {@code PATCH /employees/{id}} sem nenhum campo ({@code {}}): validação de entrada do adaptador web, não regra de
 * negócio (Dúvida 3 do requirements 003). O {@link ApiExceptionHandler} responde 400 sem {@code errors}.
 */
public class EmptyUpdateRequestException extends RuntimeException {

    public EmptyUpdateRequestException() {
        super("Corpo do PATCH sem nenhum campo.");
    }
}
