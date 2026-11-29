package com.user.userapi.adapter.out.persistence;

import com.user.userapi.application.employee.EmployeeSearchCriteria;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/**
 * Monta a {@link Specification} da busca: só os filtros informados, combinados com AND.
 * Filtros de texto são "contém, ignorando maiúsculas/minúsculas", com os curingas do LIKE escapados; os demais
 * são exatos.
 */
final class EmployeeSpecifications {

    static final char ESCAPE = '\\';

    private EmployeeSpecifications() {
    }

    static Specification<EmployeeJpaEntity> matching(EmployeeSearchCriteria criteria) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (criteria.name() != null) {
                predicates.add(containsIgnoringCase(cb, root, "name", criteria.name()));
            }
            if (criteria.email() != null) {
                predicates.add(containsIgnoringCase(cb, root, "email", criteria.email()));
            }
            if (criteria.department() != null) {
                predicates.add(cb.equal(root.get("department"), criteria.department()));
            }
            if (criteria.role() != null) {
                predicates.add(cb.equal(root.get("role"), criteria.role()));
            }
            // O status nunca é nulo: EmployeeSearchCriteria usa ACTIVE quando ele não é informado.
            predicates.add(cb.equal(root.get("status"), criteria.status()));
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static Predicate containsIgnoringCase(CriteriaBuilder cb, Root<EmployeeJpaEntity> root, String attribute,
                                                  String term) {
        return cb.like(cb.lower(root.get(attribute)), containsPattern(term), ESCAPE);
    }

    /** {@code %term%} em minúsculas, com {@code \}, {@code %} e {@code _} tratados literalmente. */
    static String containsPattern(String term) {
        String escaped = term.toLowerCase(Locale.ROOT)
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
