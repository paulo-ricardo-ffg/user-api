package com.user.userapi.infrastructure;

import com.user.userapi.application.demo.DemoPerson;
import com.user.userapi.application.demo.DemoSeedCommand;
import com.user.userapi.domain.employee.Role;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configurações em {@code app.demo}, vinculadas só com o perfil {@code demo} (R004-07, R004-08; valores em
 * {@code application-demo.yaml}).
 *
 * <p>Sem Bean Validation de propósito: o relatório de falha de vínculo do Spring Boot mostra o valor rejeitado, e as
 * senhas não podem aparecer em log (R004-11 CA-02). Quem valida é o caso de uso, com mensagens que citam a propriedade e
 * nunca o valor. O {@code toString()} mascara as senhas.
 *
 * @param employeePassword senha pública de demonstração das pessoas
 * @param adminPassword    senha pública de demonstração do {@code ADMIN}
 * @param people           pessoas fictícias, na ordem em que são criadas
 */
@ConfigurationProperties(prefix = "app.demo")
public record DemoProperties(String employeePassword, String adminPassword, List<Person> people) {

    /** Pessoa fictícia, como no YAML ({@code name}, {@code email-local-part}, {@code department}, {@code role}). */
    public record Person(String name, String emailLocalPart, String department, Role role) {
    }

    /** Converte para o comando do caso de uso; lista ausente vira nula, para o serviço recusar com mensagem clara. */
    public DemoSeedCommand toCommand() {
        List<DemoPerson> demoPeople = people == null ? null : people.stream()
            .map(person -> person == null ? null
                : new DemoPerson(person.name(), person.emailLocalPart(), person.department(), person.role()))
            .toList();
        return new DemoSeedCommand(demoPeople, employeePassword, adminPassword);
    }

    @Override
    public String toString() {
        return "DemoProperties[employeePassword=***, adminPassword=***, people=" + people + "]";
    }
}
