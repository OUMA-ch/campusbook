package com.campusbook.page;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.campusbook.error.InvalidRequestException;

class PageQueryTest {

    @Test
    void defaultIsTheFirst20NewestFirst() {
        Pageable pageable = new PageQuery(null, null).newestFirst();

        assertThat(pageable.getPageNumber()).isZero();
        assertThat(pageable.getPageSize()).isEqualTo(20);
        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "id"));
    }

    @Test
    void sizeCanBe100() {
        assertThat(new PageQuery(3, 100).newestFirst().getPageSize()).isEqualTo(100);
    }

    @ParameterizedTest
    @CsvSource({"0, 0", "0, -1", "0, 101", "-1, 20", "2147483647, 100"})
    void invalidPageIsRefused(int page, int size) {
        assertThatThrownBy(() -> new PageQuery(page, size).newestFirst())
                .isInstanceOf(InvalidRequestException.class);
    }
}
