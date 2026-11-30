package com.user.userapi.adapter.in.web.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;

/**
 * Escreve um Problem Details ({@code application/problem+json}) direto na resposta, fora do Spring MVC (os erros da
 * cadeia de segurança acontecem antes do controller). Só leva textos fixos escritos nos componentes de segurança:
 * nunca a mensagem da exceção nem detalhes da biblioteca de JWT (R002-24 CA-01).
 */
final class ProblemResponses {

    private ProblemResponses() {
    }

    static void write(ObjectMapper objectMapper, HttpServletRequest request, HttpServletResponse response,
                      int status, String title, String detail) throws IOException {
        write(objectMapper, instanceOf(request), response, status, title, detail);
    }

    /**
     * Sem {@code instance}: usado quando a própria URI foi recusada pelo firewall, para não ecoar na resposta o
     * trecho recusado.
     */
    static void writeWithoutInstance(ObjectMapper objectMapper, HttpServletResponse response, int status,
                                     String title, String detail) throws IOException {
        write(objectMapper, (String) null, response, status, title, detail);
    }

    private static void write(ObjectMapper objectMapper, String instance, HttpServletResponse response, int status,
                              String title, String detail) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "about:blank");
        body.put("title", title);
        body.put("status", status);
        body.put("detail", detail);
        if (instance != null) {
            body.put("instance", instance);
        }
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), body);
    }

    /** O caminho da requisição, como o Spring MVC faz no {@code instance}; omitido se não for uma URI válida. */
    private static String instanceOf(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null || uri.isEmpty()) {
            return null;
        }
        try {
            return URI.create(uri).toString();
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }
}
