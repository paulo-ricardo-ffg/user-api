package com.user.userapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.user.userapi.support.ProgrammaticStartup;
import com.user.userapi.support.TestJwtKeys;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * T06 (spec 006), R006-02 CA-02: com o banco fora, o {@code health} público responde 503 só com
 * {@code {"status":"DOWN"}}, sem mensagem de erro, nome de host nem exceção.
 *
 * <p>O contêiner PostgreSQL é <b>próprio deste teste</b> (criado e parado aqui), para não derrubar o contêiner dos
 * outros {@code *IT}. A aplicação sobe de forma programática ({@link ProgrammaticStartup}) com tempo de espera de
 * conexão curto só neste teste, para o indicador do banco responder rápido depois da parada.
 */
class ActuatorDatabaseDownIT {

    @Test
    void publicHealthIsDownWithOnlyStatus() throws Exception {
        PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");
        postgres.start();
        String host = postgres.getHost();
        String mappedPort = String.valueOf(postgres.getMappedPort(5432));
        ConfigurableApplicationContext context = null;
        try {
            List<String> args = new ArrayList<>(new ProgrammaticStartup(postgres).databaseArgs(postgres.getJdbcUrl()));
            args.add("--app.security.jwt.private-key=" + TestJwtKeys.privateKeyBase64());
            args.add("--app.security.admin.initial-password=Senha-Ficticia-Admin-" + UUID.randomUUID());
            args.add("--spring.datasource.hikari.connection-timeout=1000");
            context = ProgrammaticStartup.run(WebApplicationType.SERVLET, args);
            URI health = URI.create("http://localhost:" + ProgrammaticStartup.localPort(context) + "/actuator/health");
            HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

            // Pré-condição: com o banco no ar, o health público está UP
            HttpResponse<String> up = http.send(request(health), HttpResponse.BodyHandlers.ofString());
            assertThat(up.statusCode()).isEqualTo(200);
            assertThat(up.body()).isEqualTo("{\"status\":\"UP\"}");

            postgres.stop();

            HttpResponse<String> down = http.send(request(health), HttpResponse.BodyHandlers.ofString());

            assertThat(down.statusCode()).isEqualTo(503);
            JsonNode body = new ObjectMapper().readTree(down.body());
            List<String> fields = new ArrayList<>();
            body.fieldNames().forEachRemaining(fields::add);
            assertThat(fields).containsExactly("status");
            assertThat(body.path("status").asText()).isEqualTo("DOWN");
            assertThat(down.body()).isEqualTo("{\"status\":\"DOWN\"}")
                .doesNotContain(host).doesNotContain(mappedPort).doesNotContain("Exception")
                .doesNotContain("error").doesNotContain("jdbc");
        } finally {
            if (context != null) {
                context.close();
            }
            postgres.stop();
        }
    }

    private static HttpRequest request(URI uri) {
        return HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(60)).GET().build();
    }
}
