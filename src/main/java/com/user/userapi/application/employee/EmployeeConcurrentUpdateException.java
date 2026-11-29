package com.user.userapi.application.employee;

/**
 * The employee was changed by another operation between reading and saving (optimistic locking).
 */
public class EmployeeConcurrentUpdateException extends RuntimeException {

    public EmployeeConcurrentUpdateException() {
        super("O funcionário foi alterado por outra operação. Tente novamente.");
    }
}
