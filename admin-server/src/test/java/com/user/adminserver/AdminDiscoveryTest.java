package com.user.adminserver;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sun.net.httpserver.HttpServer;
import de.codecentric.boot.admin.server.domain.entities.Instance;
import de.codecentric.boot.admin.server.domain.entities.InstanceRepository;
import de.codecentric.boot.admin.server.domain.values.Registration;
import de.codecentric.boot.admin.server.web.client.BasicAuthHttpHeaderProvider;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Registro estático da API e credencial técnica (spec 006, T13; R006-08 CA-01 a CA-03, R006-11 CA-03).
 *
 * <p>A "API" é um servidor HTTP local falso que responde {@code GET /actuator/health} com {@code UP} e guarda o
 * cabeçalho {@code Authorization} de cada consulta, para provar o que o Admin realmente envia.
 */
@SpringBootTest(properties = {
    TestCredentials.PANEL_USERNAME_PROPERTY,
    TestCredentials.PANEL_PASSWORD_PROPERTY,
    TestCredentials.TECHNICAL_USERNAME_PROPERTY,
    TestCredentials.TECHNICAL_PASSWORD_PROPERTY
})
@AutoConfigureMockMvc
class AdminDiscoveryTest {

    private static final String SERVICE_ID = "user-api";
    private static final String EXPECTED_BASIC = "Basic " + Base64.getEncoder().encodeToString(
        (TestCredentials.TECHNICAL_USERNAME + ":" + TestCredentials.TECHNICAL_PASSWORD).getBytes(StandardCharsets.UTF_8));

    private static final List<String> RECEIVED_AUTHORIZATION = new CopyOnWriteArrayList<>();
    private static HttpServer fakeApi;

    @Autowired
    private InstanceRepository instances;

    @Autowired
    private BasicAuthHttpHeaderProvider basicAuthProvider;

    @Autowired
    private MockMvc mvc;

    @BeforeAll
    static void startFakeApi() throws IOException {
        fakeApi = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fakeApi.createContext("/actuator/health", exchange -> {
            String authorization = exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION);
            RECEIVED_AUTHORIZATION.add(authorization == null ? "<ausente>" : authorization);
            byte[] body = "{\"status\":\"UP\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        fakeApi.start();
    }

    @AfterAll
    static void stopFakeApi() {
        fakeApi.stop(0);
    }

    @DynamicPropertySource
    static void apiUrl(DynamicPropertyRegistry registry) {
        registry.add("USER_API_URL", AdminDiscoveryTest::fakeApiUrl);
    }

    private static String fakeApiUrl() {
        return "http://127.0.0.1:" + fakeApi.getAddress().getPort();
    }

    @Test
    void registersApiFromStaticConfiguration() {
        Registration registration = registeredApi().getRegistration();

        assertThat(registration.getName()).isEqualTo(SERVICE_ID);
        assertThat(registration.getSource()).isEqualTo("discovery");
        assertThat(registration.getServiceUrl()).isIn(fakeApiUrl(), fakeApiUrl() + "/");
        assertThat(registration.getManagementUrl()).isEqualTo(fakeApiUrl() + "/actuator");
        assertThat(registration.getHealthUrl()).isEqualTo(fakeApiUrl() + "/actuator/health");
        assertThat(instances.findAll().collectList().block(Duration.ofSeconds(5)))
            .extracting(i -> i.getRegistration().getName())
            .containsExactly(SERVICE_ID);
    }

    /** A credencial fica no {@code instance-auth}: nem nos metadados registrados nem na resposta que o painel lê. */
    @Test
    void technicalCredentialIsNotInMetadata() throws Exception {
        Map<String, String> metadata = registeredApi().getRegistration().getMetadata();

        assertThat(metadata.keySet()).noneMatch(key -> key.startsWith("user.") || key.startsWith("user-")
            || key.toLowerCase().contains("password"));
        assertThat(metadata.values()).noneMatch(value -> value.contains(TestCredentials.TECHNICAL_PASSWORD)
            || value.contains(TestCredentials.TECHNICAL_USERNAME));

        MvcResult started = mvc.perform(get("/instances").with(user(TestCredentials.PANEL_USERNAME))
                .accept(MediaType.APPLICATION_JSON))
            .andReturn();
        MvcResult result = started.getRequest().isAsyncStarted()
            ? mvc.perform(asyncDispatch(started)).andExpect(status().isOk()).andReturn()
            : started;
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        String body = result.getResponse().getContentAsString();
        assertThat(body)
            .contains(SERVICE_ID)
            .doesNotContain(TestCredentials.TECHNICAL_PASSWORD)
            .doesNotContain(TestCredentials.TECHNICAL_USERNAME)
            .doesNotContain(EXPECTED_BASIC.substring("Basic ".length()));
    }

    @Test
    void sendsBasicHeaderToApi() {
        HttpHeaders headers = basicAuthProvider.getHeaders(registeredApi());
        assertThat(headers.get(HttpHeaders.AUTHORIZATION)).containsExactly(EXPECTED_BASIC);

        // A consulta real ao health da "API" levou o mesmo cabeçalho.
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
            assertThat(RECEIVED_AUTHORIZATION).isNotEmpty().allMatch(EXPECTED_BASIC::equals));
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
            assertThat(registeredApi().getStatusInfo().getStatus()).isEqualTo("UP"));
    }

    /** Espera o registro feito na subida ({@code ApplicationReadyEvent}) e devolve a instância da API. */
    private Instance registeredApi() {
        return await().atMost(Duration.ofSeconds(30)).until(
            () -> instances.findByName(SERVICE_ID).collectList().block(Duration.ofSeconds(5)),
            found -> found != null && found.size() == 1).get(0);
    }
}
