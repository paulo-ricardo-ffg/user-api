package com.user.userapi.adapter.in.web.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.security.web.firewall.RequestRejectedHandler;

/**
 * 400 em Problem Details para requisições recusadas pelo firewall do Spring Security ({@code StrictHttpFirewall},
 * mantido com o padrão): por exemplo, {@code ;} (parâmetros de matriz), barra codificada ou caractere de controle no
 * caminho ou nos cabeçalhos. A recusa acontece antes do Spring MVC; sem este handler, o padrão do Spring Security
 * responderia um 400 sem corpo, fora do formato da API (R001-12).
 *
 * <p>Usa o título comum dos 400 da API e um texto fixo; a mensagem da exceção (que descreve o trecho recusado) nunca
 * é usada.
 */
public final class ProblemDetailRequestRejectedHandler implements RequestRejectedHandler {

    static final String TITLE = "Requisição inválida";
    static final String DETAIL = "A requisição contém caracteres ou trechos não permitidos.";

    private final ObjectMapper objectMapper;

    public ProblemDetailRequestRejectedHandler(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       RequestRejectedException requestRejectedException) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        // Sem instance: a URI recusada não é ecoada na resposta.
        ProblemResponses.writeWithoutInstance(objectMapper, response, HttpStatus.BAD_REQUEST.value(), TITLE, DETAIL);
    }
}
