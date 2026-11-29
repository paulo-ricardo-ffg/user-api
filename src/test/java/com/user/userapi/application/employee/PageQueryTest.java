package com.user.userapi.application.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PageQueryTest {

    // R001-10 CA-01, CA-03: page >= 0, size entre 1 e 100 (inclusive)
    @ParameterizedTest
    @CsvSource({"0, 1", "0, 20", "0, 100", "5, 50"})
    void acceptsValidPageAndSize(int page, int size) {
        PageQuery query = new PageQuery(page, size);

        assertThat(query.page()).isEqualTo(page);
        assertThat(query.size()).isEqualTo(size);
    }

    // R001-10 CA-03 (defesa em profundidade): decisão -> IllegalArgumentException
    @ParameterizedTest
    @CsvSource({"-1, 20", "0, 0", "0, -1", "0, 101", "-5, 200"})
    void rejectsNegativePageAndSizeOutsideOneToHundred(int page, int size) {
        assertThatThrownBy(() -> new PageQuery(page, size)).isInstanceOf(IllegalArgumentException.class);
    }
}
