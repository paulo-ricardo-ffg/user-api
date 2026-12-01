package com.user.userapi.adapter.in.web.validation;

/**
 * Expressões regulares compartilhadas pela validação de entrada da API (corpos e parâmetros da query).
 */
public final class TextPatterns {

    /** Texto sem caracteres de controle ({@code \p{Cc}}), como NUL, tabulação e quebra de linha. */
    public static final String NO_CONTROL_CHARACTERS = "[^\\p{Cc}]*";

    /**
     * Texto com ao menos um caractere que não é espaço. Usado nos campos opcionais do {@code PATCH}: ausente é
     * permitido, mas presente e em branco é inválido. {@code (?s)} faz o {@code .} aceitar também quebras de linha,
     * para que a mensagem de "obrigatório" não se confunda com a de caractere de controle.
     */
    public static final String NOT_BLANK = "(?s).*\\S.*";

    private TextPatterns() {
    }
}
