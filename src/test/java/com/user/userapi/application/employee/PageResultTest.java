package com.user.userapi.application.employee;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PageResultTest {

    // R001-10 CA-02: 45 itens com size 20 -> 3 páginas (usado para montar o link "last")
    @ParameterizedTest
    @CsvSource({
        "45, 20, 3",
        "40, 20, 2",
        "41, 20, 3",
        "0, 20, 0",
        "1, 100, 1",
        "100, 100, 1",
        "101, 100, 2"
    })
    void computesTotalPages(long totalElements, int size, int expectedPages) {
        PageResult<String> result = new PageResult<>(List.of(), totalElements, 0, size);

        assertThat(result.totalPages()).isEqualTo(expectedPages);
    }

    @Test
    void exposesItemsTotalPageAndSize() {
        PageResult<String> result = new PageResult<>(List.of("a", "b"), 45, 1, 20);

        assertThat(result.items()).containsExactly("a", "b");
        assertThat(result.totalElements()).isEqualTo(45);
        assertThat(result.page()).isEqualTo(1);
        assertThat(result.size()).isEqualTo(20);
    }
}
