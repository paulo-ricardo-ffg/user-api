package com.user.userapi.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * T13: department membership is an exact lookup by primary key (R001-06).
 */
@ExtendWith(MockitoExtension.class)
class DepartmentPersistenceAdapterTest {

    @Mock
    private DepartmentJpaRepository repository;

    // R001-06 CA-01, CA-02: exact match, no normalization of the given name
    @Test
    void existsByNameUsesExactPrimaryKeyLookup() {
        when(repository.existsById("Tecnologia")).thenReturn(true);
        when(repository.existsById("tecnologia")).thenReturn(false);
        DepartmentPersistenceAdapter adapter = new DepartmentPersistenceAdapter(repository);

        assertThat(adapter.existsByName("Tecnologia")).isTrue();
        assertThat(adapter.existsByName("tecnologia")).isFalse();
    }
}
