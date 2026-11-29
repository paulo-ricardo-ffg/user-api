package com.user.userapi.domain.employee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class EmployeeTest {

    private static final String DOMAIN = "itau-unibanco.com.br";
    private static final Instant CREATED = Instant.parse("2026-11-28T12:00:00Z");
    private static final Instant LATER = Instant.parse("2026-11-29T08:30:00Z");

    private static final EmployeeId ID = EmployeeId.of("123456789");
    private static final Email EMAIL = Email.of("ana.souza@itau-unibanco.com.br", DOMAIN);
    private static final Department DEPARTMENT = new Department("Tecnologia");

    private static Employee register(String name) {
        return Employee.register(ID, name, EMAIL, DEPARTMENT, Role.TEAM_MEMBER, CREATED);
    }

    // R001-01 CA-01: nasce ACTIVE, com o id informado e as duas datas iguais ao instante informado
    @Test
    void registerCreatesActiveEmployeeWithDates() {
        Employee employee = register("Ana Souza");

        assertThat(employee.id()).isEqualTo(ID);
        assertThat(employee.name()).isEqualTo("Ana Souza");
        assertThat(employee.email()).isEqualTo(EMAIL);
        assertThat(employee.department()).isEqualTo(DEPARTMENT);
        assertThat(employee.role()).isEqualTo(Role.TEAM_MEMBER);
        assertThat(employee.status()).isEqualTo(EmployeeStatus.ACTIVE);
        assertThat(employee.createdAt()).isEqualTo(CREATED);
        assertThat(employee.updatedAt()).isEqualTo(CREATED);
        assertThat(employee.version()).isNull();
    }

    // R001-03 CA-03
    @Test
    void registerStripsName() {
        assertThat(register("  Ana Souza  ").name()).isEqualTo("Ana Souza");
    }

    // R001-03 CA-01, CA-02: vazio/em branco, 1 ou mais de 100 caracteres após o strip
    @ParameterizedTest
    @MethodSource("namesOutsideTwoToHundred")
    void rejectsNameOutsideTwoToHundred(String name) {
        assertThatThrownBy(() -> register(name))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("name"));
    }

    static Stream<String> namesOutsideTwoToHundred() {
        return Stream.of("", "   ", "A", "  A  ", "a".repeat(101), "  " + "a".repeat(101) + "  ");
    }

    // R001-03 CA-02: os limites 2 e 100 são inclusivos e contados após o strip
    @ParameterizedTest
    @MethodSource("namesWithinTwoToHundred")
    void acceptsNameWithTwoToHundredCharacters(String name) {
        assertThat(register(name).name()).isEqualTo(name.strip());
    }

    static Stream<String> namesWithinTwoToHundred() {
        return Stream.of("Al", "a".repeat(100), "   " + "a".repeat(100) + "   ");
    }

    // R001-03 CA-04: caracteres de controle (\p{Cc}) no nome são rejeitados pelo próprio agregado
    @ParameterizedTest
    @MethodSource("namesWithControlCharacters")
    void rejectsNameWithControlCharacter(String name) {
        assertThatThrownBy(() -> register(name))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("name"));
    }

    // R001-03 CA-04: restore revalida a mesma regra
    @Test
    void restoreRejectsNameWithControlCharacter() {
        assertThatThrownBy(() -> Employee.restore(ID, "Ana\u0000Souza", EMAIL, DEPARTMENT, Role.MANAGER,
                EmployeeStatus.ACTIVE, CREATED, CREATED, 0L))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("name"));
    }

    static Stream<String> namesWithControlCharacters() {
        return Stream.of("Ana\u0000Souza", "Ana\nSouza", "Ana\r\nSouza", "Ana\tSouza", "Ana\u007FSouza",
            "Ana\u001BSouza");
    }

    // Design: todo argumento de register é obrigatório (decisão: só o tipo da exceção é verificado)
    @ParameterizedTest(name = "null {0}")
    @MethodSource("registerWithOneNullArgument")
    void registerRejectsNullArguments(String argument, Runnable call) {
        assertThatThrownBy(call::run).isInstanceOf(InvalidEmployeeDataException.class);
    }

    static Stream<Arguments> registerWithOneNullArgument() {
        return Stream.of(
            Arguments.of("id", (Runnable) () -> Employee.register(null, "Ana Souza", EMAIL, DEPARTMENT, Role.COORD, CREATED)),
            Arguments.of("name", (Runnable) () -> Employee.register(ID, null, EMAIL, DEPARTMENT, Role.COORD, CREATED)),
            Arguments.of("email", (Runnable) () -> Employee.register(ID, "Ana Souza", null, DEPARTMENT, Role.COORD, CREATED)),
            Arguments.of("department", (Runnable) () -> Employee.register(ID, "Ana Souza", EMAIL, null, Role.COORD, CREATED)),
            Arguments.of("role", (Runnable) () -> Employee.register(ID, "Ana Souza", EMAIL, DEPARTMENT, null, CREATED)),
            Arguments.of("now", (Runnable) () -> Employee.register(ID, "Ana Souza", EMAIL, DEPARTMENT, Role.COORD, null)));
    }

    // R001-01 CA-02
    @Test
    void deactivateSetsInactiveAndUpdatesTimestamp() {
        Employee employee = register("Ana Souza");

        employee.deactivate(LATER);

        assertThat(employee.status()).isEqualTo(EmployeeStatus.INACTIVE);
        assertThat(employee.updatedAt()).isEqualTo(LATER);
        assertThat(employee.createdAt()).isEqualTo(CREATED);
    }

    // R001-01 CA-03: um funcionário inativo não pode ser desativado de novo, e nada muda
    @Test
    void deactivateInactiveIsRejected() {
        Employee employee = register("Ana Souza");
        employee.deactivate(LATER);

        assertThatThrownBy(() -> employee.deactivate(LATER.plusSeconds(60)))
            .isInstanceOf(EmployeeAlreadyInactiveException.class)
            .isInstanceOf(DomainException.class);

        assertThat(employee.status()).isEqualTo(EmployeeStatus.INACTIVE);
        assertThat(employee.updatedAt()).isEqualTo(LATER);
    }

    // Design: restore reconstrói um registro persistido sem mudar nenhum atributo (datas incluídas)
    @Test
    void restoreKeepsState() {
        Employee employee = Employee.restore(ID, "Ana Souza", EMAIL, DEPARTMENT, Role.MANAGER,
            EmployeeStatus.INACTIVE, CREATED, LATER, 3L);

        assertThat(employee.id()).isEqualTo(ID);
        assertThat(employee.name()).isEqualTo("Ana Souza");
        assertThat(employee.email()).isEqualTo(EMAIL);
        assertThat(employee.department()).isEqualTo(DEPARTMENT);
        assertThat(employee.role()).isEqualTo(Role.MANAGER);
        assertThat(employee.status()).isEqualTo(EmployeeStatus.INACTIVE);
        assertThat(employee.createdAt()).isEqualTo(CREATED);
        assertThat(employee.updatedAt()).isEqualTo(LATER);
        assertThat(employee.version()).isEqualTo(3L);
    }

    // Design: restore revalida as mesmas invariantes de register
    @ParameterizedTest
    @ValueSource(strings = {"A", " "})
    void restoreRejectsInvalidName(String name) {
        assertThatThrownBy(() -> Employee.restore(ID, name, EMAIL, DEPARTMENT, Role.MANAGER,
                EmployeeStatus.ACTIVE, CREATED, CREATED, 0L))
            .isInstanceOf(InvalidEmployeeDataException.class)
            .satisfies(e -> assertThat(((InvalidEmployeeDataException) e).field()).isEqualTo("name"));
    }

    // Design: equals/hashCode só pelo id do funcionário
    @Test
    void equalityIsById() {
        Employee first = register("Ana Souza");
        Employee sameId = Employee.restore(ID, "Outro Nome", Email.of("outro@itau-unibanco.com.br", DOMAIN),
            new Department("Arquitetura"), Role.COORD, EmployeeStatus.INACTIVE, LATER, LATER, 7L);
        Employee otherId = Employee.register(EmployeeId.of("987654321"), "Ana Souza", EMAIL, DEPARTMENT,
            Role.TEAM_MEMBER, CREATED);

        assertThat(first).isEqualTo(sameId).hasSameHashCodeAs(sameId);
        assertThat(first).isNotEqualTo(otherId);
    }

    // R001-01: sem setters públicos genéricos
    @Test
    void hasNoPublicSetters() {
        List<String> setters = Arrays.stream(Employee.class.getMethods())
            .filter(method -> Modifier.isPublic(method.getModifiers()))
            .map(Method::getName)
            .filter(name -> name.startsWith("set"))
            .toList();

        assertThat(setters).isEmpty();
    }

    // Design: o estado é encapsulado (todos os campos de instância são privados)
    @Test
    void instanceFieldsArePrivate() {
        List<String> nonPrivate = Arrays.stream(Employee.class.getDeclaredFields())
            .filter(field -> !Modifier.isStatic(field.getModifiers()))
            .filter(field -> !field.isSynthetic())
            .filter(field -> !Modifier.isPrivate(field.getModifiers()))
            .map(Field::getName)
            .toList();

        assertThat(Employee.class.getDeclaredFields()).isNotEmpty();
        assertThat(nonPrivate).isEmpty();
    }
}
