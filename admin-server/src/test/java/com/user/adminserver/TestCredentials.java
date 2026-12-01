package com.user.adminserver;

/**
 * Credenciais fictícias usadas só nos testes do Admin (nenhuma é real nem vai para arquivo de configuração).
 *
 * <p>As propriedades usam os mesmos nomes das variáveis de ambiente lidas pelo {@code application.yaml}, para que os
 * testes passem pelos marcadores reais ({@code ${ADMIN_SERVER_USERNAME:}} etc.).
 */
final class TestCredentials {

    static final String PANEL_USERNAME = "painel-ficticio";
    static final String PANEL_PASSWORD = "Painel-Ficticio-2026!";
    static final String TECHNICAL_USERNAME = "tecnico-ficticio";
    static final String TECHNICAL_PASSWORD = "Tecnico-Ficticio-2026!";

    /**
     * URL de API que recusa a conexão na hora (porta 9, "discard", sem processo escutando), para que o Admin não
     * tente resolver o host {@code app} do Compose durante os testes.
     */
    static final String UNREACHABLE_API_URL = "http://127.0.0.1:9";

    static final String PANEL_USERNAME_PROPERTY = "ADMIN_SERVER_USERNAME=" + PANEL_USERNAME;
    static final String PANEL_PASSWORD_PROPERTY = "ADMIN_SERVER_PASSWORD=" + PANEL_PASSWORD;
    static final String TECHNICAL_USERNAME_PROPERTY = "APP_SECURITY_ACTUATOR_USERNAME=" + TECHNICAL_USERNAME;
    static final String TECHNICAL_PASSWORD_PROPERTY = "APP_SECURITY_ACTUATOR_PASSWORD=" + TECHNICAL_PASSWORD;
    static final String UNREACHABLE_API_PROPERTY = "USER_API_URL=" + UNREACHABLE_API_URL;

    private TestCredentials() {
    }
}
