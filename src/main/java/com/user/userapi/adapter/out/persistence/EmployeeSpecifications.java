package com.user.userapi.adapter.out.persistence;

import com.user.userapi.application.employee.EmployeeSearchCriteria;
import com.user.userapi.domain.authorization.ListingScope;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.data.jpa.domain.Specification;

/**
 * Monta a {@link Specification} da busca: os filtros informados e o alcance do ator, tudo combinado com AND.
 * Filtros de texto são "contém, ignorando maiúsculas/minúsculas", com os curingas do LIKE escapados; os demais
 * são exatos.
 * <p>
 * O alcance ({@link ListingScope}, ADR 0003) vira {@code id = self OR (role IN roles AND department = d)}; alcance
 * vazio vira um predicado sempre falso. Como entra com AND, nenhum filtro amplia o alcance (R003-04 CA-05), e a mesma
 * especificação serve à página e à contagem (R003-04 CA-06 a CA-08).
 */
final class EmployeeSpecifications {

    static final char ESCAPE = '\\';

    private EmployeeSpecifications() {
    }

    static Specification<EmployeeJpaEntity> matching(EmployeeSearchCriteria criteria, ListingScope scope) {
        Objects.requireNonNull(criteria, "criteria");
        Objects.requireNonNull(scope, "scope");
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
            predicates.add(withinScope(cb, root, scope));
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    /** {@code id = self OR (role IN roles [AND department = d])}; sem nenhum dos dois, sempre falso. */
    private static Predicate withinScope(CriteriaBuilder cb, Root<EmployeeJpaEntity> root, ListingScope scope) {
        List<Predicate> alternatives = new ArrayList<>(2);
        if (scope.self() != null) {
            alternatives.add(cb.equal(root.get("id"), scope.self().value()));
        }
        if (!scope.roles().isEmpty()) {
            Predicate byRole = root.get("role").in(scope.roles());
            alternatives.add(scope.department() == null
                ? byRole
                : cb.and(byRole, cb.equal(root.get("department"), scope.department().name())));
        }
        // cb.or() sem argumentos é a disjunção vazia: sempre falsa (alcance vazio, total 0).
        return alternatives.isEmpty() ? cb.disjunction() : cb.or(alternatives.toArray(Predicate[]::new));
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
