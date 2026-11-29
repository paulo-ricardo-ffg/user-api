package com.user.userapi.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.application.employee.PageResult;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/**
 * T18: pagination headers (R001-10), built without Spring MVC.
 */
class PaginationHeadersTest {

    private static final String PATH = "/employees";
    private static final Pattern LINK = Pattern.compile("<([^>]*)>; rel=\"([a-z]+)\"");

    private static PageResult<String> page(long total, int page, int size) {
        return new PageResult<>(Collections.nCopies((int) Math.min(size, Math.max(0, total - (long) page * size)), "x"),
            total, page, size);
    }

    /** rel -> URI, in the order they appear in the header. */
    private static Map<String, String> links(HttpHeaders headers) {
        String header = headers.getFirst(HttpHeaders.LINK);
        assertThat(header).isNotNull();
        Map<String, String> links = new LinkedHashMap<>();
        Matcher matcher = LINK.matcher(header);
        while (matcher.find()) {
            links.put(matcher.group(2), matcher.group(1));
        }
        return links;
    }

    private static String path(String uri) {
        int question = uri.indexOf('?');
        return question < 0 ? uri : uri.substring(0, question);
    }

    /** Decoded query parameters of a relative URI. */
    private static Map<String, String> query(String uri) {
        Map<String, String> params = new LinkedHashMap<>();
        int question = uri.indexOf('?');
        if (question < 0) {
            return params;
        }
        for (String pair : uri.substring(question + 1).split("&")) {
            int equals = pair.indexOf('=');
            String key = URLDecoder.decode(pair.substring(0, equals), StandardCharsets.UTF_8);
            String value = URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8);
            params.put(key, value);
        }
        return params;
    }

    // R001-10 CA-02: exact example from the design (45 items, page=1, size=20, no filters)
    @Test
    void matchesDesignExampleForFortyFiveItems() {
        HttpHeaders headers = PaginationHeaders.of(PATH, new LinkedMultiValueMap<>(), page(45, 1, 20));

        assertThat(headers.getFirst(HttpHeaders.LINK)).isEqualTo(
            "</employees?page=0&size=20>; rel=\"first\", "
                + "</employees?page=0&size=20>; rel=\"prev\", "
                + "</employees?page=2&size=20>; rel=\"next\", "
                + "</employees?page=2&size=20>; rel=\"last\"");
        assertThat(headers.getFirst("X-Total-Count")).isEqualTo("45");
        assertThat(headers.getFirst("X-Page")).isEqualTo("1");
        assertThat(headers.getFirst("X-Page-Size")).isEqualTo("20");
    }

    // R001-10 CA-02: first/prev/next/last preserve every filter and replace only page and size
    @Test
    void buildsFirstPrevNextLastPreservingFilters() {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add("name", "sou");
        params.add("department", "Tecnologia");
        params.add("role", "COORD");
        params.add("status", "ACTIVE");
        params.add("page", "1");
        params.add("size", "10");

        Map<String, String> links = links(PaginationHeaders.of(PATH, params, page(35, 1, 10)));

        assertThat(links.keySet()).containsExactly("first", "prev", "next", "last");
        Map<String, String> expectedPages = Map.of("first", "0", "prev", "0", "next", "2", "last", "3");
        links.forEach((rel, uri) -> {
            assertThat(path(uri)).as(rel).isEqualTo(PATH);
            Map<String, String> query = query(uri);
            assertThat(query).as(rel).containsEntry("name", "sou")
                .containsEntry("department", "Tecnologia")
                .containsEntry("role", "COORD")
                .containsEntry("status", "ACTIVE")
                .containsEntry("page", expectedPages.get(rel))
                .containsEntry("size", "10")
                .hasSize(6);
        });
    }

    // R001-10: first page has no prev; last page has no next
    @Test
    void omitsPrevOnFirstPageAndNextOnLastPage() {
        Map<String, String> first = links(PaginationHeaders.of(PATH, new LinkedMultiValueMap<>(), page(45, 0, 20)));
        Map<String, String> last = links(PaginationHeaders.of(PATH, new LinkedMultiValueMap<>(), page(45, 2, 20)));

        assertThat(first.keySet()).containsExactly("first", "next", "last");
        assertThat(query(first.get("next"))).containsEntry("page", "1");
        assertThat(query(first.get("last"))).containsEntry("page", "2");
        assertThat(last.keySet()).containsExactly("first", "prev", "last");
        assertThat(query(last.get("prev"))).containsEntry("page", "1");
    }

    // R001-09 CA-02 / design: empty result -> last points to page 0, no prev/next
    @Test
    void emptyResultPointsLastToPageZero() {
        HttpHeaders headers = PaginationHeaders.of(PATH, new LinkedMultiValueMap<>(), page(0, 0, 20));

        Map<String, String> links = links(headers);
        assertThat(links.keySet()).containsExactly("first", "last");
        assertThat(query(links.get("first"))).containsEntry("page", "0").containsEntry("size", "20");
        assertThat(query(links.get("last"))).containsEntry("page", "0").containsEntry("size", "20");
        assertThat(headers.getFirst("X-Total-Count")).isEqualTo("0");
        assertThat(headers.getFirst("X-Page")).isEqualTo("0");
        assertThat(headers.getFirst("X-Page-Size")).isEqualTo("20");
    }

    // Design ("Decisões internas"): page beyond the last -> last keeps pointing to the real last page
    // R001-10 CA-06 (revisão de 29/11/2026): prev never goes past the real last page (min(page - 1, last))
    @Test
    void pageBeyondLastKeepsRealLastPage() {
        Map<String, String> links = links(PaginationHeaders.of(PATH, new LinkedMultiValueMap<>(), page(45, 5, 20)));

        assertThat(links).doesNotContainKey("next");
        assertThat(query(links.get("last"))).containsEntry("page", "2");
        assertThat(query(links.get("prev"))).containsEntry("page", "2");
    }

    // R001-10 CA-06: a huge page (offset above Integer.MAX_VALUE) keeps prev and last on the real last page
    @Test
    void hugePageKeepsPrevAndLastOnRealLastPage() {
        PageResult<String> result = new PageResult<>(List.of(), 45, 21474837, 100);

        HttpHeaders headers = PaginationHeaders.of(PATH, new LinkedMultiValueMap<>(), result);

        Map<String, String> links = links(headers);
        assertThat(links.keySet()).containsExactly("first", "prev", "last");
        assertThat(query(links.get("prev"))).containsEntry("page", "0");
        assertThat(query(links.get("last"))).containsEntry("page", "0");
        assertThat(headers.getFirst("X-Total-Count")).isEqualTo("45");
        assertThat(headers.getFirst("X-Page")).isEqualTo("21474837");
    }

    // Design: filter values with space, accent and reserved characters are encoded and decode back
    @Test
    void encodesFilterValues() {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add("name", "João Souza");
        params.add("email", "a&b=c");
        params.add("department", "Recursos Humanos");

        Map<String, String> links = links(PaginationHeaders.of(PATH, params, page(45, 1, 20)));

        links.forEach((rel, uri) -> {
            assertThat(uri).as(rel).doesNotContain(" ").doesNotContain("ã");
            assertThat(uri.chars().allMatch(c -> c < 128)).as(rel + " is ASCII").isTrue();
            assertThat(query(uri)).as(rel)
                .containsEntry("name", "João Souza")
                .containsEntry("email", "a&b=c")
                .containsEntry("department", "Recursos Humanos")
                .hasSize(5);
        });
    }

    // Design: references are relative (never built from the Host header)
    @Test
    void linksAreRelative() {
        List<String> uris = List.copyOf(
            links(PaginationHeaders.of(PATH, new LinkedMultiValueMap<>(), page(45, 1, 20))).values());

        assertThat(uris).allSatisfy(uri -> assertThat(uri).startsWith("/employees?").doesNotContain("://"));
    }
}
