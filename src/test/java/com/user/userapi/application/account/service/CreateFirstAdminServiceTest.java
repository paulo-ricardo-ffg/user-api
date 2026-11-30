package com.user.userapi.application.account.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.user.userapi.application.account.AccountIdAlreadyExistsException;
import com.user.userapi.application.account.FirstAdminConfigurationException;
import com.user.userapi.application.account.port.out.AccountRepository;
import com.user.userapi.application.account.port.out.PasswordHasher;
import com.user.userapi.application.employee.port.out.EmployeeIdGenerator;
import com.user.userapi.application.employee.port.out.EmployeeRepository;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.employee.EmployeeId;
import com.user.userapi.support.RecordingTransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * Testes da criação do primeiro ADMIN (R002-21) sem Spring: repositórios, gerador e hasher dublês, transação
 * {@link RecordingTransactionRunner} e relógio fixo. Senhas e hashes são fictícios.
 */
@ExtendWith(MockitoExtension.class)
class CreateFirstAdminServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");
    private static final String VARIABLE = "APP_SECURITY_ADMIN_INITIAL_PASSWORD";
    private static final String PASSWORD = "senha-inicial-ficticia";
    private static final PasswordHash HASH = new PasswordHash("hash-inicial-ficticio");
    private static final EmployeeId FIRST = EmployeeId.of("111111111");
    private static final EmployeeId SECOND = EmployeeId.of("222222222");
    private static final EmployeeId THIRD = EmployeeId.of("333333333");

    @Mock
    private AccountRepository accountRepository;
    @Mock
    private EmployeeRepository employeeRepository;
    @Mock
    private EmployeeIdGenerator idGenerator;
    @Mock
    private PasswordHasher passwordHasher;

    private RecordingTransactionRunner transactionRunner;
    private CreateFirstAdminService service;

    @BeforeEach
    void setUp() {
        transactionRunner = new RecordingTransactionRunner();
        service = new CreateFirstAdminService(accountRepository, employeeRepository, idGenerator, passwordHasher,
            transactionRunner, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // R002-21 CA-01: conta ADMIN com funcional gerada, hash da senha inicial e troca obrigatória ligada
    @Test
    void createsAdminWithChangeRequired() {
        when(accountRepository.existsAdmin()).thenReturn(false);
        when(idGenerator.next()).thenReturn(FIRST);
        when(passwordHasher.hash(PASSWORD)).thenReturn(HASH);
        doAnswer(invocation -> {
            transactionRunner.record("account.insert");
            return null;
        }).when(accountRepository).insert(any());

        Optional<EmployeeId> created = service.createIfAbsent(PASSWORD);

        assertThat(created).contains(FIRST);
        ArgumentCaptor<Account> account = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).insert(account.capture());
        assertThat(account.getValue().id()).isEqualTo(FIRST);
        assertThat(account.getValue().type()).isEqualTo(AccountType.ADMIN);
        assertThat(account.getValue().passwordHash()).contains(HASH);
        assertThat(account.getValue().passwordChangeRequired()).isTrue();
        assertThat(account.getValue().failedAttempts()).isZero();
        assertThat(account.getValue().createdAt()).isEqualTo(NOW);
        assertThat(transactionRunner.events()).containsExactly("begin", "account.insert@tx", "commit");
    }

    // R002-21 CA-03: com ADMIN existente nada é criado e a variável nem é exigida (com ou sem valor)
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "curta", PASSWORD})
    void doesNothingWhenAdminExists(String initialPassword) {
        when(accountRepository.existsAdmin()).thenReturn(true);

        assertThat(service.createIfAbsent(initialPassword)).isEmpty();

        verify(accountRepository, never()).insert(any());
        verify(accountRepository, never()).update(any());
        verifyNoInteractions(idGenerator, passwordHasher, employeeRepository);
    }

    // R002-21 CA-04: o lock consultivo é obtido dentro da transação, antes de verificar se já existe ADMIN
    @Test
    void acquiresLockBeforeChecking() {
        doAnswer(invocation -> {
            transactionRunner.record("lock");
            return null;
        }).when(accountRepository).acquireAdminCreationLock();
        when(accountRepository.existsAdmin()).thenAnswer(invocation -> {
            transactionRunner.record("existsAdmin");
            return true;
        });

        service.createIfAbsent(PASSWORD);

        InOrder order = inOrder(accountRepository);
        order.verify(accountRepository).acquireAdminCreationLock();
        order.verify(accountRepository).existsAdmin();
        assertThat(transactionRunner.events()).containsExactly("begin", "lock@tx", "existsAdmin@tx", "commit");
    }

    // R002-21 CA-06: variável ausente, vazia ou em branco → falha que nomeia a variável
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\t\n"})
    void missingOrBlankPasswordFailsNamingVariable(String initialPassword) {
        when(accountRepository.existsAdmin()).thenReturn(false);

        assertThatThrownBy(() -> service.createIfAbsent(initialPassword))
            .isInstanceOf(FirstAdminConfigurationException.class)
            .hasMessage("A variável de ambiente APP_SECURITY_ADMIN_INITIAL_PASSWORD é obrigatória enquanto não "
                + "existir conta ADMIN.");

        verify(accountRepository, never()).insert(any());
        verifyNoInteractions(idGenerator, passwordHasher);
    }

    static Stream<Arguments> passwordsOutsidePolicy() {
        return Stream.of(
            Arguments.of("senhacurta1", "A senha deve ter pelo menos 12 caracteres."),
            Arguments.of("s".repeat(65), "A senha deve ter no máximo 64 caracteres."),
            Arguments.of("ç".repeat(40), "A senha deve ter no máximo 72 bytes em UTF-8"));
    }

    // R002-21 CA-06: senha fora das regras → mensagem com a variável e a regra violada, nunca com o valor
    @ParameterizedTest
    @MethodSource("passwordsOutsidePolicy")
    void invalidPasswordFailsNamingRuleWithoutValue(String initialPassword, String expectedRule) {
        when(accountRepository.existsAdmin()).thenReturn(false);

        assertThatThrownBy(() -> service.createIfAbsent(initialPassword))
            .isInstanceOf(FirstAdminConfigurationException.class)
            .hasMessageContaining(VARIABLE)
            .hasMessageContaining(expectedRule)
            .satisfies(e -> assertThat(e.getMessage()).doesNotContain(initialPassword));

        verify(accountRepository, never()).insert(any());
        verifyNoInteractions(idGenerator, passwordHasher);
    }

    // R002-21 CA-01: funcional única entre todas as contas e também livre entre os funcionários sem conta (sandbox)
    @Test
    void skipsIdsUsedByAccountsOrEmployees() {
        when(accountRepository.existsAdmin()).thenReturn(false);
        when(idGenerator.next()).thenReturn(FIRST, SECOND, THIRD);
        when(accountRepository.existsById(FIRST)).thenReturn(true);
        when(accountRepository.existsById(SECOND)).thenReturn(false);
        when(employeeRepository.existsById(SECOND)).thenReturn(true);
        when(accountRepository.existsById(THIRD)).thenReturn(false);
        when(employeeRepository.existsById(THIRD)).thenReturn(false);
        when(passwordHasher.hash(PASSWORD)).thenReturn(HASH);

        assertThat(service.createIfAbsent(PASSWORD)).contains(THIRD);

        ArgumentCaptor<Account> account = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository).insert(account.capture());
        assertThat(account.getValue().id()).isEqualTo(THIRD);
        verify(passwordHasher, times(1)).hash(anyString());
    }

    /** Registra o lock na lista de eventos, para contar quantas transações o obtiveram. */
    private void recordLock() {
        doAnswer(invocation -> {
            transactionRunner.record("lock");
            return null;
        }).when(accountRepository).acquireAdminCreationLock();
    }

    // R002-21 CA-08: a 1ª gravação colide, a transação é desfeita e a 2ª, nova e a partir do lock, grava
    @Test
    void retriesInNewTransactionWhenAccountIdCollides() {
        recordLock();
        when(accountRepository.existsAdmin()).thenReturn(false);
        when(idGenerator.next()).thenReturn(FIRST, SECOND);
        when(passwordHasher.hash(PASSWORD)).thenReturn(HASH);
        doThrow(new AccountIdAlreadyExistsException()).doAnswer(invocation -> {
            transactionRunner.record("account.insert");
            return null;
        }).when(accountRepository).insert(any());

        assertThat(service.createIfAbsent(PASSWORD)).contains(SECOND);

        verify(accountRepository, times(2)).acquireAdminCreationLock();
        verify(accountRepository, times(2)).existsAdmin();
        ArgumentCaptor<Account> account = ArgumentCaptor.forClass(Account.class);
        verify(accountRepository, times(2)).insert(account.capture());
        assertThat(account.getAllValues()).extracting(Account::id).containsExactly(FIRST, SECOND);
        assertThat(transactionRunner.events()).containsExactly(
            "begin", "lock@tx", "rollback",
            "begin", "lock@tx", "account.insert@tx", "commit");
    }

    // R002-21 CA-03, CA-08: se outra instância criou o ADMIN entre as tentativas, a seguinte não cria outro
    @Test
    void retryReturnsEmptyWhenAnotherInstanceCreatedAdmin() {
        recordLock();
        when(accountRepository.existsAdmin()).thenReturn(false, true);
        when(idGenerator.next()).thenReturn(FIRST);
        when(passwordHasher.hash(PASSWORD)).thenReturn(HASH);
        doThrow(new AccountIdAlreadyExistsException()).when(accountRepository).insert(any());

        assertThat(service.createIfAbsent(PASSWORD)).isEmpty();

        verify(accountRepository, times(1)).insert(any());
        assertThat(transactionRunner.events()).containsExactly(
            "begin", "lock@tx", "rollback",
            "begin", "lock@tx", "commit");
    }

    // R002-21 CA-08: 3 transações seguidas colidem → falha com mensagem clara, sem a senha
    @Test
    void failsAfterThreeCollidingTransactions() {
        recordLock();
        when(accountRepository.existsAdmin()).thenReturn(false);
        when(idGenerator.next()).thenReturn(FIRST, SECOND, THIRD);
        when(passwordHasher.hash(PASSWORD)).thenReturn(HASH);
        doThrow(new AccountIdAlreadyExistsException()).when(accountRepository).insert(any());

        assertThatThrownBy(() -> service.createIfAbsent(PASSWORD))
            .isExactlyInstanceOf(FirstAdminConfigurationException.class)
            .hasMessage("Não foi possível criar o ADMIN: a funcional sorteada colidiu com outro cadastro em 3 "
                + "tentativas seguidas.")
            .satisfies(e -> assertThat(e.getMessage()).doesNotContain(PASSWORD).doesNotContain(HASH.value()));

        verify(accountRepository, times(3)).acquireAdminCreationLock();
        verify(accountRepository, times(3)).insert(any());
        assertThat(transactionRunner.events()).containsExactly(
            "begin", "lock@tx", "rollback",
            "begin", "lock@tx", "rollback",
            "begin", "lock@tx", "rollback");
    }

    // Só a colisão de chave é repetida: outras falhas na gravação saem na 1ª tentativa
    @Test
    void otherFailuresAreNotRetried() {
        when(accountRepository.existsAdmin()).thenReturn(false);
        when(idGenerator.next()).thenReturn(FIRST);
        when(passwordHasher.hash(PASSWORD)).thenReturn(HASH);
        doThrow(new IllegalStateException("falha simulada")).when(accountRepository).insert(any());

        assertThatThrownBy(() -> service.createIfAbsent(PASSWORD)).isInstanceOf(IllegalStateException.class);

        verify(accountRepository, times(1)).acquireAdminCreationLock();
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }

    // Limite de 10 tentativas para encontrar funcional livre; nada é gravado
    @Test
    void failsAfterTenCollisions() {
        when(accountRepository.existsAdmin()).thenReturn(false);
        when(idGenerator.next()).thenReturn(FIRST);
        when(accountRepository.existsById(FIRST)).thenReturn(false);
        when(employeeRepository.existsById(FIRST)).thenReturn(true);

        assertThatThrownBy(() -> service.createIfAbsent(PASSWORD))
            .isInstanceOf(FirstAdminConfigurationException.class)
            .hasMessage("Não foi possível gerar uma funcional livre para o ADMIN.");

        verify(idGenerator, times(10)).next();
        verify(accountRepository, never()).insert(any());
        verifyNoInteractions(passwordHasher);
        assertThat(transactionRunner.events()).containsExactly("begin", "rollback");
    }
}
