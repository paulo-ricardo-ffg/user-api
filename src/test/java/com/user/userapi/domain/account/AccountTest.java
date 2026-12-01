package com.user.userapi.domain.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.user.userapi.domain.employee.DomainException;
import com.user.userapi.domain.employee.EmployeeId;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class AccountTest {

    private static final EmployeeId ID = EmployeeId.of("123456789");
    private static final Instant CREATED = Instant.parse("2026-11-30T09:00:00Z");
    private static final Instant T10_00 = Instant.parse("2026-11-30T10:00:00Z");
    /** Textos fictícios no formato de hash BCrypt; não correspondem a senhas reais. */
    private static final PasswordHash HASH = new PasswordHash("$2a$10$" + "a".repeat(53));
    private static final PasswordHash OTHER_HASH = new PasswordHash("$2a$10$" + "b".repeat(53));

    private static Account employeeWithPassword(int failedAttempts) {
        return Account.restore(ID, AccountType.EMPLOYEE, HASH, false, failedAttempts, null, CREATED, CREATED);
    }

    private static void failTimes(Account account, int times, Instant now) {
        for (int i = 0; i < times; i++) {
            account.registerFailedAttempt(now);
        }
    }

    /** Conta EMPLOYEE criada na spec 002: sem senha utilizável e com troca obrigatória (R003-14 CA-03). */
    private static Account employeeWithoutUsablePassword() {
        return Account.restore(ID, AccountType.EMPLOYEE, null, true, 0, null, CREATED, CREATED);
    }

    // R002-01 CA-01 e R003-07 CA-05 (substitui o R002-02 CA-02): conta EMPLOYEE com todos os campos, hash da senha
    // temporária e troca obrigatória
    @Test
    void newEmployeeAccountHasTemporaryPasswordAndRequiresChange() {
        Account account = Account.newEmployeeAccount(ID, HASH, CREATED);

        assertThat(account.id()).isEqualTo(ID);
        assertThat(account.type()).isEqualTo(AccountType.EMPLOYEE);
        assertThat(account.passwordHash()).contains(HASH);
        assertThat(account.hasUsablePassword()).isTrue();
        assertThat(account.passwordChangeRequired()).isTrue();
        assertThat(account.failedAttempts()).isZero();
        assertThat(account.lockedUntil()).isEmpty();
        assertThat(account.createdAt()).isEqualTo(CREATED);
        assertThat(account.updatedAt()).isEqualTo(CREATED);
        assertThat(account.loginEligibility(true, CREATED)).isEqualTo(LoginEligibility.ELIGIBLE);
        assertThatThrownBy(() -> Account.newEmployeeAccount(ID, null, CREATED))
            .isInstanceOf(InvalidAccountDataException.class);
    }

    // R003-13 CA-01, CA-06 e R003-12: grava o hash temporário, liga a troca obrigatória, zera contagem e bloqueio
    @Test
    void resetPasswordSetsHashRequiresChangeAndClearsLock() {
        Account account = employeeWithPassword(4);
        account.registerFailedAttempt(T10_00);
        assertThat(account.isLockedAt(T10_00.plusSeconds(60))).isTrue();
        Instant later = T10_00.plusSeconds(60);

        account.resetPassword(OTHER_HASH, later);

        assertThat(account.passwordHash()).contains(OTHER_HASH);
        assertThat(account.passwordChangeRequired()).isTrue();
        assertThat(account.failedAttempts()).isZero();
        assertThat(account.lockedUntil()).isEmpty();
        assertThat(account.isLockedAt(later)).isFalse();
        assertThat(account.updatedAt()).isEqualTo(later);
        assertThat(account.createdAt()).isEqualTo(CREATED);
        assertThat(account.loginEligibility(true, later)).isEqualTo(LoginEligibility.ELIGIBLE);

        Account withAttempts = employeeWithPassword(3);
        withAttempts.resetPassword(OTHER_HASH, later);
        assertThat(withAttempts.failedAttempts()).isZero();
        assertThatThrownBy(() -> withAttempts.resetPassword(null, later))
            .isInstanceOf(InvalidAccountDataException.class);
        assertThatThrownBy(() -> withAttempts.resetPassword(HASH, null))
            .isInstanceOf(InvalidAccountDataException.class);
        assertThat(withAttempts.passwordHash()).contains(OTHER_HASH);
    }

    // R003-14 CA-03: conta da spec 002 sem senha utilizável passa a ter a senha temporária
    @Test
    void resetPasswordWorksOnAccountWithoutUsablePassword() {
        Account account = employeeWithoutUsablePassword();
        assertThat(account.loginEligibility(true, T10_00)).isEqualTo(LoginEligibility.NO_USABLE_PASSWORD);

        account.resetPassword(HASH, T10_00);

        assertThat(account.hasUsablePassword()).isTrue();
        assertThat(account.passwordHash()).contains(HASH);
        assertThat(account.passwordChangeRequired()).isTrue();
        assertThat(account.loginEligibility(true, T10_00)).isEqualTo(LoginEligibility.ELIGIBLE);
    }

    // R002-21 CA-01: ADMIN nasce com o hash inicial e troca obrigatória
    @Test
    void newAdminRequiresPasswordChange() {
        Account admin = Account.newAdmin(ID, HASH, CREATED);

        assertThat(admin.type()).isEqualTo(AccountType.ADMIN);
        assertThat(admin.passwordHash()).contains(HASH);
        assertThat(admin.hasUsablePassword()).isTrue();
        assertThat(admin.passwordChangeRequired()).isTrue();
        assertThat(admin.failedAttempts()).isZero();
        assertThat(admin.lockedUntil()).isEmpty();
        assertThat(admin.loginEligibility(true, CREATED)).isEqualTo(LoginEligibility.ELIGIBLE);
        assertThatThrownBy(() -> Account.newAdmin(ID, null, CREATED)).isInstanceOf(InvalidAccountDataException.class);
    }

    // R004-08 CA-02: conta de demonstração (funcionário ou ADMIN) nasce com o hash, sem troca obrigatória
    @Test
    void newDemoAccountDoesNotRequirePasswordChange() {
        for (AccountType type : AccountType.values()) {
            Account account = Account.newDemoAccount(ID, type, HASH, CREATED);

            assertThat(account.id()).isEqualTo(ID);
            assertThat(account.type()).isEqualTo(type);
            assertThat(account.passwordHash()).contains(HASH);
            assertThat(account.hasUsablePassword()).isTrue();
            assertThat(account.passwordChangeRequired()).isFalse();
            assertThat(account.failedAttempts()).isZero();
            assertThat(account.lockedUntil()).isEmpty();
            assertThat(account.createdAt()).isEqualTo(CREATED);
            assertThat(account.updatedAt()).isEqualTo(CREATED);
            assertThat(account.loginEligibility(true, CREATED)).isEqualTo(LoginEligibility.ELIGIBLE);
        }
    }

    // R004-08 CA-02: sem hash não há conta de demonstração (seria conta sem senha e sem troca obrigatória)
    @Test
    void newDemoAccountRequiresHash() {
        for (AccountType type : AccountType.values()) {
            assertThatThrownBy(() -> Account.newDemoAccount(ID, type, null, CREATED))
                .isInstanceOf(InvalidAccountDataException.class);
        }
        assertThatThrownBy(() -> Account.newDemoAccount(null, AccountType.ADMIN, HASH, CREATED))
            .isInstanceOf(InvalidAccountDataException.class);
        assertThatThrownBy(() -> Account.newDemoAccount(ID, null, HASH, CREATED))
            .isInstanceOf(InvalidAccountDataException.class);
        assertThatThrownBy(() -> Account.newDemoAccount(ID, AccountType.ADMIN, HASH, null))
            .isInstanceOf(InvalidAccountDataException.class);
    }

    // R002-20 CA-01, CA-08: a 5ª falha bloqueia por 15 minutos a partir dela e zera a contagem
    @Test
    void fifthFailureLocksForFifteenMinutesAndResetsCount() {
        Account account = employeeWithPassword(0);

        for (int i = 1; i <= 4; i++) {
            assertThat(account.registerFailedAttempt(T10_00.minusSeconds(60))).isEqualTo(FailedAttemptOutcome.COUNTED);
            assertThat(account.failedAttempts()).isEqualTo(i);
            assertThat(account.isLockedAt(T10_00)).isFalse();
        }

        assertThat(account.registerFailedAttempt(T10_00)).isEqualTo(FailedAttemptOutcome.LOCKED);
        assertThat(account.failedAttempts()).isZero();
        assertThat(account.lockedUntil()).contains(T10_00.plus(Duration.ofMinutes(15)));
        assertThat(account.isLockedAt(T10_00)).isTrue();
        assertThat(account.updatedAt()).isEqualTo(T10_00);
        assertThat(Account.MAX_FAILED_ATTEMPTS).isEqualTo(5);
        assertThat(Account.LOCK_DURATION).isEqualTo(Duration.ofMinutes(15));
    }

    // R002-20 CA-03, CA-07, CA-08: bloqueado às 10:14:59, livre às 10:15:00; 4 novos erros não bloqueiam, o 5º sim
    @Test
    void lockEndsAtFifteenMinutes() {
        Account account = employeeWithPassword(4);
        account.registerFailedAttempt(T10_00);

        assertThat(account.isLockedAt(T10_00.plus(Duration.ofMinutes(5)))).isTrue();
        assertThat(account.isLockedAt(Instant.parse("2026-11-30T10:14:59Z"))).isTrue();
        Instant t10_15 = Instant.parse("2026-11-30T10:15:00Z");
        assertThat(account.isLockedAt(t10_15)).isFalse();
        assertThat(account.loginEligibility(true, t10_15)).isEqualTo(LoginEligibility.ELIGIBLE);

        failTimes(account, 4, t10_15);
        assertThat(account.failedAttempts()).isEqualTo(4);
        assertThat(account.isLockedAt(t10_15)).isFalse();

        assertThat(account.registerFailedAttempt(t10_15)).isEqualTo(FailedAttemptOutcome.LOCKED);
        assertThat(account.lockedUntil()).contains(Instant.parse("2026-11-30T10:30:00Z"));
    }

    // R002-20 CA-02, CA-07: conta bloqueada não é elegível, a tentativa não pode ser contada e nada muda
    @Test
    void lockedAccountIsNotEligible() {
        Account account = employeeWithPassword(4);
        account.registerFailedAttempt(T10_00);
        Instant t10_05 = T10_00.plus(Duration.ofMinutes(5));

        assertThat(account.loginEligibility(true, t10_05)).isEqualTo(LoginEligibility.LOCKED);
        assertThat(account.loginEligibility(false, t10_05)).isEqualTo(LoginEligibility.LOCKED);
        assertThatThrownBy(() -> account.registerFailedAttempt(t10_05))
            .isInstanceOf(InvalidAccountDataException.class);
        assertThat(account.failedAttempts()).isZero();
        assertThat(account.lockedUntil()).contains(T10_00.plus(Duration.ofMinutes(15)));
        assertThat(account.updatedAt()).isEqualTo(T10_00);
    }

    // R002-20 CA-07: elegibilidade nos casos de titular inativo e de ADMIN (sempre ativo)
    @Test
    void eligibilityConsidersHolderStatusOnlyForEmployees() {
        assertThat(employeeWithPassword(0).loginEligibility(false, T10_00)).isEqualTo(LoginEligibility.INACTIVE);
        assertThat(employeeWithPassword(0).loginEligibility(true, T10_00)).isEqualTo(LoginEligibility.ELIGIBLE);
        assertThat(Account.newEmployeeAccount(ID, HASH, CREATED).loginEligibility(false, T10_00))
            .isEqualTo(LoginEligibility.INACTIVE);
        assertThat(employeeWithoutUsablePassword().loginEligibility(false, T10_00))
            .isEqualTo(LoginEligibility.INACTIVE);
        assertThat(Account.newAdmin(ID, HASH, CREATED).loginEligibility(false, T10_00))
            .isEqualTo(LoginEligibility.ELIGIBLE);
    }

    // R002-05 CA-04 e R002-20 CA-05: sucesso zera a contagem; depois, 4 erros não bloqueiam
    @Test
    void successResetsCount() {
        Account account = employeeWithPassword(3);

        account.registerSuccessfulAuthentication(T10_00);

        assertThat(account.failedAttempts()).isZero();
        assertThat(account.lockedUntil()).isEmpty();
        assertThat(account.updatedAt()).isEqualTo(T10_00);
        failTimes(account, 4, T10_00);
        assertThat(account.isLockedAt(T10_00)).isFalse();
    }

    // R002-16 CA-01 e R002-20 CA-05: troca grava o hash novo, desliga a troca obrigatória, zera contagem e bloqueio
    @Test
    void changePasswordClearsFlagCountAndLock() {
        Account admin = Account.restore(ID, AccountType.ADMIN, HASH, true, 3,
            T10_00.minusSeconds(1), CREATED, CREATED);
        Instant later = T10_00.plusSeconds(30);

        admin.changePassword(OTHER_HASH, later);

        assertThat(admin.passwordHash()).contains(OTHER_HASH);
        assertThat(admin.passwordChangeRequired()).isFalse();
        assertThat(admin.failedAttempts()).isZero();
        assertThat(admin.lockedUntil()).isEmpty();
        assertThat(admin.updatedAt()).isEqualTo(later);
        assertThat(admin.createdAt()).isEqualTo(CREATED);
        assertThatThrownBy(() -> admin.changePassword(null, later)).isInstanceOf(InvalidAccountDataException.class);
    }

    // Design: conta sem senha utilizável ganha senha pela troca
    @Test
    void changePasswordGivesUsablePasswordToEmployeeAccount() {
        Account account = employeeWithoutUsablePassword();

        account.changePassword(HASH, T10_00);

        assertThat(account.hasUsablePassword()).isTrue();
        assertThat(account.loginEligibility(true, T10_00)).isEqualTo(LoginEligibility.ELIGIBLE);
    }

    // Design: restore e as fábricas revalidam as invariantes
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidStates")
    void rejectsInvalidState(String description, Runnable call) {
        assertThatThrownBy(call::run)
            .isInstanceOf(InvalidAccountDataException.class)
            .isInstanceOf(DomainException.class);
    }

    static Stream<Arguments> invalidStates() {
        return Stream.of(
            Arguments.of("contagem negativa", (Runnable) () ->
                Account.restore(ID, AccountType.EMPLOYEE, HASH, false, -1, null, CREATED, CREATED)),
            Arguments.of("contagem igual a 5", (Runnable) () ->
                Account.restore(ID, AccountType.EMPLOYEE, HASH, false, 5, null, CREATED, CREATED)),
            Arguments.of("sem senha e sem troca obrigatória", (Runnable) () ->
                Account.restore(ID, AccountType.EMPLOYEE, null, false, 0, null, CREATED, CREATED)),
            Arguments.of("id nulo", (Runnable) () ->
                Account.restore(null, AccountType.EMPLOYEE, HASH, false, 0, null, CREATED, CREATED)),
            Arguments.of("tipo nulo", (Runnable) () ->
                Account.restore(ID, null, HASH, false, 0, null, CREATED, CREATED)),
            Arguments.of("criação nula", (Runnable) () ->
                Account.restore(ID, AccountType.EMPLOYEE, HASH, false, 0, null, null, CREATED)),
            Arguments.of("atualização nula", (Runnable) () ->
                Account.restore(ID, AccountType.EMPLOYEE, HASH, false, 0, null, CREATED, null)),
            Arguments.of("fábrica EMPLOYEE com id nulo", (Runnable) () ->
                Account.newEmployeeAccount(null, HASH, CREATED)),
            Arguments.of("fábrica EMPLOYEE com instante nulo", (Runnable) () ->
                Account.newEmployeeAccount(ID, HASH, null)),
            Arguments.of("fábrica EMPLOYEE com hash nulo", (Runnable) () ->
                Account.newEmployeeAccount(ID, null, CREATED)),
            Arguments.of("redefinição com instante nulo", (Runnable) () ->
                employeeWithPassword(0).resetPassword(HASH, null)),
            Arguments.of("fábrica ADMIN com instante nulo", (Runnable) () -> Account.newAdmin(ID, HASH, null)),
            Arguments.of("falha com instante nulo", (Runnable) () -> employeeWithPassword(0).registerFailedAttempt(null)),
            Arguments.of("sucesso com instante nulo", (Runnable) () ->
                employeeWithPassword(0).registerSuccessfulAuthentication(null)),
            Arguments.of("troca com instante nulo", (Runnable) () -> employeeWithPassword(0).changePassword(HASH, null)),
            Arguments.of("elegibilidade com instante nulo", (Runnable) () ->
                employeeWithPassword(0).loginEligibility(true, null)));
    }

    // Design: restore mantém todos os atributos
    @Test
    void restoreKeepsState() {
        Instant lockedUntil = T10_00.plus(Duration.ofMinutes(15));
        Account account = Account.restore(ID, AccountType.EMPLOYEE, HASH, true, 0, lockedUntil, CREATED, T10_00);

        assertThat(account.id()).isEqualTo(ID);
        assertThat(account.type()).isEqualTo(AccountType.EMPLOYEE);
        assertThat(account.passwordHash()).contains(HASH);
        assertThat(account.passwordChangeRequired()).isTrue();
        assertThat(account.failedAttempts()).isZero();
        assertThat(account.lockedUntil()).contains(lockedUntil);
        assertThat(account.createdAt()).isEqualTo(CREATED);
        assertThat(account.updatedAt()).isEqualTo(T10_00);
    }

    // R002-01 CA-02: sem setters públicos genéricos
    @Test
    void hasNoPublicSetters() {
        List<String> setters = Arrays.stream(Account.class.getMethods())
            .filter(method -> Modifier.isPublic(method.getModifiers()))
            .map(Method::getName)
            .filter(name -> name.startsWith("set"))
            .toList();

        assertThat(setters).isEmpty();
    }

    // R002-01 CA-02: o estado é encapsulado (todos os campos de instância são privados)
    @Test
    void instanceFieldsArePrivate() {
        List<String> nonPrivate = Arrays.stream(Account.class.getDeclaredFields())
            .filter(field -> !Modifier.isStatic(field.getModifiers()))
            .filter(field -> !field.isSynthetic())
            .filter(field -> !Modifier.isPrivate(field.getModifiers()))
            .map(Field::getName)
            .toList();

        assertThat(nonPrivate).isEmpty();
    }

    // R002-24 CA-03: toString mostra funcional, tipo e troca obrigatória, nunca o hash
    @Test
    void toStringHidesHash() {
        Account account = Account.newAdmin(ID, HASH, CREATED);

        assertThat(account.toString())
            .isEqualTo("Account[id=123456789, type=ADMIN, passwordChangeRequired=true]")
            .doesNotContain(HASH.value())
            .doesNotContain("$2a$");
    }

    // Design: igualdade só pela funcional
    @Test
    void equalityIsById() {
        Account first = Account.newEmployeeAccount(ID, HASH, CREATED);
        Account sameId = Account.newAdmin(ID, OTHER_HASH, T10_00);
        Account otherId = Account.newEmployeeAccount(EmployeeId.of("987654321"), HASH, CREATED);

        assertThat(first).isEqualTo(sameId).hasSameHashCodeAs(sameId);
        assertThat(first).isNotEqualTo(otherId);
    }
}
