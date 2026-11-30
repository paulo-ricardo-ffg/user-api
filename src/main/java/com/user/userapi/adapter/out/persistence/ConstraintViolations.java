package com.user.userapi.adapter.out.persistence;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

/** Identificação da restrição violada pelo nome informado pelo Hibernate, usada na tradução de erros do banco. */
final class ConstraintViolations {

    private ConstraintViolations() {
    }

    /** Nome da constraint violada informado pelo Hibernate, ou {@code null} quando desconhecido. */
    static String nameOf(DataIntegrityViolationException violation) {
        Throwable cause = violation;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException hibernateViolation) {
                return hibernateViolation.getConstraintName();
            }
            cause = cause.getCause() == cause ? null : cause.getCause();
        }
        return null;
    }
}
