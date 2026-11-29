package com.user.userapi.application.employee;

/**
 * Página pedida (a partir de zero) e tamanho da página (de 1 a 100).
 */
public record PageQuery(int page, int size) {

    public static final int MAX_SIZE = 100;

    public PageQuery {
        if (page < 0) {
            throw new IllegalArgumentException("A página deve ser maior ou igual a 0.");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new IllegalArgumentException("O tamanho da página deve estar entre 1 e 100.");
        }
    }
}
