package com.user.userapi.adapter.in.web;

import com.user.userapi.application.employee.PageResult;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import org.springframework.http.HttpHeaders;
import org.springframework.util.MultiValueMap;

/**
 * Cabeçalhos de paginação: {@code X-Total-Count}, {@code X-Page}, {@code X-Page-Size} e {@code Link} (RFC 8288).
 *
 * <p>As referências do Link são relativas à rota (nunca montadas a partir do cabeçalho {@code Host}). Todo
 * parâmetro da query recebido é mantido; só {@code page} e {@code size} são substituídos. Os valores usam
 * codificação percentual (UTF-8).
 */
final class PaginationHeaders {

    static final String TOTAL_COUNT = "X-Total-Count";
    static final String PAGE = "X-Page";
    static final String PAGE_SIZE = "X-Page-Size";

    private static final String PAGE_PARAM = "page";
    private static final String SIZE_PARAM = "size";

    private PaginationHeaders() {
    }

    static HttpHeaders of(String path, MultiValueMap<String, String> queryParams, PageResult<?> result) {
        int page = result.page();
        int size = result.size();
        int last = Math.max(0, result.totalPages() - 1);

        List<String> links = new ArrayList<>();
        links.add(link(path, queryParams, 0, size, "first"));
        if (page > 0) {
            // Página além da última: prev nunca passa da última página real (R001-10 CA-06).
            links.add(link(path, queryParams, Math.min(page - 1, last), size, "prev"));
        }
        if (page < last) {
            links.add(link(path, queryParams, page + 1, size, "next"));
        }
        links.add(link(path, queryParams, last, size, "last"));

        HttpHeaders headers = new HttpHeaders();
        headers.set(TOTAL_COUNT, Long.toString(result.totalElements()));
        headers.set(PAGE, Integer.toString(page));
        headers.set(PAGE_SIZE, Integer.toString(size));
        headers.set(HttpHeaders.LINK, String.join(", ", links));
        return headers;
    }

    private static String link(String path, MultiValueMap<String, String> queryParams, int page, int size,
                               String rel) {
        return "<" + uri(path, queryParams, page, size) + ">; rel=\"" + rel + "\"";
    }

    private static String uri(String path, MultiValueMap<String, String> queryParams, int page, int size) {
        StringJoiner query = new StringJoiner("&");
        for (Map.Entry<String, List<String>> entry : queryParams.entrySet()) {
            String name = entry.getKey();
            if (PAGE_PARAM.equals(name) || SIZE_PARAM.equals(name)) {
                continue;
            }
            for (String value : entry.getValue()) {
                query.add(encode(name) + "=" + encode(value == null ? "" : value));
            }
        }
        query.add(PAGE_PARAM + "=" + page);
        query.add(SIZE_PARAM + "=" + size);
        return path + "?" + query;
    }

    /** Codificação de formulário, com espaço como {@code %20} (um {@code +} literal já vira {@code %2B}). */
    private static String encode(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
