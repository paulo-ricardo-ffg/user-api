package com.user.userapi.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.user.userapi.application.demo.DemoPerson;
import com.user.userapi.application.demo.DemoSeedCommand;
import com.user.userapi.domain.account.PasswordPolicy;
import com.user.userapi.domain.employee.Role;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/**
 * T12: propriedades do perfil {@code demo}. O {@code toString()} mascara as senhas (R004-11 CA-02) e o arquivo
 * {@code application-demo.yaml} real se vincula ao record com a lista de records de pessoas (item "conferir" do
 * design: vínculo por construtor de lista de records), com o cenário da tabela do design (R004-08 CA-01).
 */
class DemoPropertiesTest {

    private static final String EMPLOYEE_PASSWORD = "Demo-Senha-Ficticia-Pessoas";
    private static final String ADMIN_PASSWORD = "Demo-Senha-Ficticia-Admin";

    // R004-11 CA-02: nenhuma das duas senhas aparece no toString; as pessoas aparecem
    @Test
    void toStringMasksPasswords() {
        DemoProperties properties = new DemoProperties(EMPLOYEE_PASSWORD, ADMIN_PASSWORD,
            List.of(new DemoProperties.Person("Tiago Moreira", "tiago.moreira", "Tecnologia", Role.TEAM_MEMBER)));

        assertThat(properties.toString())
            .doesNotContain(EMPLOYEE_PASSWORD)
            .doesNotContain(ADMIN_PASSWORD)
            .contains("employeePassword=***", "adminPassword=***", "Tiago Moreira");
    }

    // Conferir (design 004): o YAML do perfil se vincula ao record, inclusive a lista de records e o enum do cargo
    @Test
    void demoYamlBindsSixPeopleOfTheScenario() throws IOException {
        DemoProperties properties = bindDemoYaml();

        assertThat(properties.people()).containsExactly(
            new DemoProperties.Person("Tiago Moreira", "tiago.moreira", "Tecnologia", Role.TEAM_MEMBER),
            new DemoProperties.Person("Carla Teixeira", "carla.teixeira", "Tecnologia", Role.COORD),
            new DemoProperties.Person("Marcos Tavares", "marcos.tavares", "Tecnologia", Role.MANAGER),
            new DemoProperties.Person("Tânia Azevedo", "tania.azevedo", "Arquitetura", Role.TEAM_MEMBER),
            new DemoProperties.Person("Caio Almeida", "caio.almeida", "Arquitetura", Role.COORD),
            new DemoProperties.Person("Mariana Assis", "mariana.assis", "Arquitetura", Role.MANAGER));
        // R004-08 CA-03 e design (T12): senhas fictícias, com prefixo "Demo-", dentro das regras do R002-18
        assertThat(List.of(properties.employeePassword(), properties.adminPassword())).allSatisfy(password -> {
            assertThat(password).startsWith("Demo-");
            assertThat(PasswordPolicy.isValid(password)).isTrue();
        });
        assertThat(properties.employeePassword()).isNotEqualTo(properties.adminPassword());
    }

    // A conversão para o comando preserva as pessoas e as senhas, sem validar (o serviço valida)
    @Test
    void toCommandCopiesPeopleAndPasswords() {
        DemoProperties properties = new DemoProperties(EMPLOYEE_PASSWORD, ADMIN_PASSWORD, Arrays.asList(
            new DemoProperties.Person("Tiago Moreira", "tiago.moreira", "Tecnologia", Role.TEAM_MEMBER), null));

        DemoSeedCommand command = properties.toCommand();

        assertThat(command.people()).containsExactly(
            new DemoPerson("Tiago Moreira", "tiago.moreira", "Tecnologia", Role.TEAM_MEMBER), null);
        assertThat(command.employeePassword()).isEqualTo(EMPLOYEE_PASSWORD);
        assertThat(command.adminPassword()).isEqualTo(ADMIN_PASSWORD);
        assertThat(new DemoProperties(EMPLOYEE_PASSWORD, ADMIN_PASSWORD, null).toCommand().people()).isNull();
    }

    private static DemoProperties bindDemoYaml() throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
            .load("application-demo", new ClassPathResource("application-demo.yaml"));
        StandardEnvironment environment = new StandardEnvironment();
        sources.forEach(source -> environment.getPropertySources().addFirst(source));
        return new Binder(ConfigurationPropertySources.get(environment))
            .bind("app.demo", DemoProperties.class)
            .orElseThrow(() -> new AssertionError("app.demo não vinculado"));
    }
}
