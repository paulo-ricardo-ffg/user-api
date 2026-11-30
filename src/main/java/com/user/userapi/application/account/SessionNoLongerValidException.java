package com.user.userapi.application.account;

/** A sessão do usuário autenticado deixou de ser válida entre a autenticação e o caso de uso. */
public class SessionNoLongerValidException extends RuntimeException {

    public SessionNoLongerValidException() {
        super("A sessão não é mais válida.");
    }
}
