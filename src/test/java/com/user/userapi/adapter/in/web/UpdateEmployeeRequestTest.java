package com.user.userapi.adapter.in.web;

import static com.user.userapi.adapter.in.web.WebTestSupport.DEPARTMENTS;
import static com.user.userapi.adapter.in.web.WebTestSupport.EMAIL_DOMAIN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidNullException;
import com.user.userapi.adapter.in.web.validation.CorporateEmailValidator;
import com.user.userapi.adapter.in.web.validation.KnownDepartmentValidator;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorFactory;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * T15 (spec 003): regras do corpo do {@code PATCH /employees/{id}} (R003-08 CA-02 a CA-05, R003-16 CA-03), com a
 * Bean Validation real (Hibernate Validator) e os validadores do projeto, sem Spring.
 */
class UpdateEmployeeRequestTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    /** Validadores com dependência: os mesmos objetos que o Spring cria, com o domínio e a lista dos testes web. */
    @BeforeAll
    static void createValidator() {
        var configuration = Validation.byDefaultProvider().configure();
        ConstraintValidatorFactory defaults = configuration.getDefaultConstraintValidatorFactory();
        configuration.constraintValidatorFactory(new ConstraintValidatorFactory() {
            @Override
            @SuppressWarnings("unchecked")
            public <T extends ConstraintValidator<?, ?>> T getInstance(Class<T> key) {
                if (key == CorporateEmailValidator.class) {
                    return (T) new CorporateEmailValidator(EMAIL_DOMAIN);
                }
                if (key == KnownDepartmentValidator.class) {
                    return (T) new KnownDepartmentValidator(DEPARTMENTS::contains);
                }
                return defaults.getInstance(key);
            }

            @Override
            public void releaseInstance(ConstraintValidator<?, ?> instance) {
                defaults.releaseInstance(instance);
            }
        });
        factory = configuration.buildValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeFactory() {
        factory.close();
    }

    private static Set<String> messagesOn(Object request, String field) {
        Set<? extends ConstraintViolation<?>> violations = validator.validate(request);
        return violations.stream()
            .filter(v -> v.getPropertyPath().toString().equals(field))
            .map(ConstraintViolation::getMessage)
            .collect(Collectors.toSet());
    }

    private static Set<String> fieldsWithViolations(Object request) {
        return validator.validate(request).stream()
            .map(v -> v.getPropertyPath().toString())
            .collect(Collectors.toSet());
    }

    private static CreateEmployeeRequest validCreate(String field, String value) {
        return new CreateEmployeeRequest(
            field.equals("name") ? value : "Ana Souza",
            field.equals("email") ? value : "ana.souza@itau-unibanco.com.br",
            field.equals("department") ? value : "Tecnologia",
            field.equals("role") ? value : "TEAM_MEMBER");
    }

    private static UpdateEmployeeRequest updateWithOnly(String field, String value) {
        return new UpdateEmployeeRequest(
            field.equals("name") ? value : null,
            field.equals("email") ? value : null,
            field.equals("department") ? value : null,
            field.equals("role") ? value : null);
    }

    /** Valores presentes e não brancos, inválidos pelas regras do cadastro (R001-03 a R001-07). */
    static Stream<Arguments> invalidPresentValues() {
        return Stream.of(
            Arguments.of("name", "A"),
            Arguments.of("name", "  A  "),
            Arguments.of("name", "a".repeat(101)),
            Arguments.of("name", "Ana\u0000Souza"),
            Arguments.of("name", "Ana\nSouza"),
            Arguments.of("email", "ana"),
            Arguments.of("email", "ana souza@itau-unibanco.com.br"),
            Arguments.of("email", "ana@rh.itau-unibanco.com.br"),
            Arguments.of("email", "ana@gmail.com"),
            Arguments.of("email", "a".repeat(64) + "." + "b".repeat(170) + "@itau-unibanco.com.br"),
            Arguments.of("department", "tecnologia"),
            Arguments.of("department", " Tecnologia"),
            Arguments.of("department", "Financeiro"),
            Arguments.of("department", "T".repeat(51)),
            Arguments.of("role", "ADMIN"),
            Arguments.of("role", "team_member"),
            Arguments.of("role", "CEO"));
    }

    // R003-08 CA-02: cada campo presente segue as mesmas regras (e mensagens) do cadastro
    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("invalidPresentValues")
    void sameRulesAsCreate(String field, String value) {
        Set<String> createMessages = messagesOn(validCreate(field, value), field);
        Set<String> updateMessages = messagesOn(updateWithOnly(field, value), field);

        assertThat(createMessages).as("o cadastro recusa %s", field).isNotEmpty();
        assertThat(updateMessages).isEqualTo(createMessages);
        assertThat(fieldsWithViolations(updateWithOnly(field, value))).containsOnly(field);
    }

    // R003-08 CA-02: valores válidos do cadastro também são válidos no PATCH
    @ParameterizedTest(name = "{0} = {1}")
    @MethodSource("validPresentValues")
    void validValuesOfCreateAreValid(String field, String value) {
        assertThat(validator.validate(validCreate(field, value))).isEmpty();
        assertThat(validator.validate(updateWithOnly(field, value))).isEmpty();
    }

    static Stream<Arguments> validPresentValues() {
        return Stream.of(
            Arguments.of("name", "Al"),
            Arguments.of("name", "a".repeat(100)),
            Arguments.of("email", "ana.lima@itau-unibanco.com.br"),
            Arguments.of("email", " Ana.Lima@ITAU-UNIBANCO.COM.BR "),
            Arguments.of("department", "Recursos Humanos"),
            Arguments.of("department", "E-commerce"),
            Arguments.of("role", "TEAM_MEMBER"),
            Arguments.of("role", "COORD"),
            Arguments.of("role", "MANAGER"));
    }

    // R003-08 CA-02: presente, mas em branco, é inválido, com a mesma mensagem de "obrigatório" do cadastro
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t"})
    void blankValuesAreRejected(String blank) {
        for (String field : new String[] {"name", "email", "department", "role"}) {
            Set<String> updateMessages = messagesOn(updateWithOnly(field, blank), field);
            Set<String> createMessages = messagesOn(validCreate(field, blank), field);
            String requiredMessage = switch (field) {
                case "name" -> "O nome é obrigatório.";
                case "email" -> "O e-mail é obrigatório.";
                case "department" -> "O departamento é obrigatório.";
                default -> "O cargo é obrigatório.";
            };

            assertThat(updateMessages).as("campo %s em branco", field).contains(requiredMessage);
            assertThat(createMessages).as("cadastro com %s em branco", field).contains(requiredMessage);
        }
    }

    // R003-08 CA-02 (como no cadastro): strip em nome e e-mail; departamento e cargo ficam como vieram
    @Test
    void stripsNameAndEmail() {
        UpdateEmployeeRequest request = new UpdateEmployeeRequest(
            "  Ana Souza  ", " Ana.Souza@ITAU-UNIBANCO.COM.BR ", " Tecnologia ", "COORD");

        assertThat(request.name()).isEqualTo("Ana Souza");
        assertThat(request.email()).isEqualTo("Ana.Souza@ITAU-UNIBANCO.COM.BR");
        assertThat(request.department()).isEqualTo(" Tecnologia ");
        assertThat(request.role()).isEqualTo("COORD");
        assertThat(messagesOn(new UpdateEmployeeRequest(" A ", null, null, null), "name"))
            .contains("O nome deve ter entre 2 e 100 caracteres.");
    }

    // R003-16 CA-03: ninguém vira ADMIN pelo PATCH (o cargo ADMIN não é aceito)
    @Test
    void roleAdminIsRejected() {
        assertThat(messagesOn(updateWithOnly("role", "ADMIN"), "role"))
            .containsExactly("O cargo deve ser TEAM_MEMBER, COORD ou MANAGER.");
    }

    // R003-08 CA-01: campo ausente é válido (não muda); o objeto todo ausente é o {} (recusado no controller)
    @Test
    void absentFieldsAreValid() {
        assertThat(validator.validate(new UpdateEmployeeRequest(null, null, null, null))).isEmpty();
        assertThat(validator.validate(new UpdateEmployeeRequest("Ana Souza", null, null, null))).isEmpty();
        assertThat(validator.validate(new UpdateEmployeeRequest(null, null, "Arquitetura", "MANAGER"))).isEmpty();
        assertThat(new UpdateEmployeeRequest(null, null, null, null).hasNoFields()).isTrue();
        assertThat(new UpdateEmployeeRequest(null, null, null, "COORD").hasNoFields()).isFalse();
        assertThat(new UpdateEmployeeRequest("", null, null, null).hasNoFields()).isFalse();
    }

    // R003-08 CA-03 (item "conferir" do design): no Jackson do BOM, @JsonSetter(nulls = Nulls.FAIL) em componente de
    // record recusa o null explícito com InvalidNullException e não recusa o campo ausente
    @Test
    void jacksonRejectsExplicitNullButAcceptsAbsentField() throws Exception {
        ObjectMapper mapper = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

        UpdateEmployeeRequest onlyName = mapper.readValue("{\"name\": \" Ana Souza \"}", UpdateEmployeeRequest.class);
        assertThat(onlyName.name()).isEqualTo("Ana Souza");
        assertThat(onlyName.email()).isNull();
        assertThat(onlyName.department()).isNull();
        assertThat(onlyName.role()).isNull();

        UpdateEmployeeRequest all = mapper.readValue("""
            {"name": "Ana", "email": " Ana@X.COM ", "department": " Tecnologia ", "role": "COORD"}
            """, UpdateEmployeeRequest.class);
        assertThat(all.email()).isEqualTo("Ana@X.COM");
        assertThat(all.department()).isEqualTo(" Tecnologia ");
        assertThat(all.role()).isEqualTo("COORD");
        assertThat(mapper.readValue("{}", UpdateEmployeeRequest.class).hasNoFields()).isTrue();

        for (String field : new String[] {"name", "email", "department", "role"}) {
            assertThatThrownBy(() -> mapper.readValue("{\"" + field + "\": null}", UpdateEmployeeRequest.class))
                .isInstanceOf(InvalidNullException.class)
                .extracting(e -> ((InvalidNullException) e).getPropertyName().getSimpleName())
                .isEqualTo(field);
        }
        // "empty" não é propriedade do corpo: o método hasNoFields não vira campo JSON
        assertThatThrownBy(() -> mapper.readValue("{\"empty\": true}", UpdateEmployeeRequest.class))
            .isInstanceOf(com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException.class);
    }
}
