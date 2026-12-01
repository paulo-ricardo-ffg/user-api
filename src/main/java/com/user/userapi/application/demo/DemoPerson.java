package com.user.userapi.application.demo;

import com.user.userapi.domain.employee.Role;

/**
 * Pessoa fictícia da carga do perfil {@code demo} (R004-08), como vem da configuração. O e-mail é montado pelo serviço
 * com o domínio configurado ({@code emailLocalPart + "@" + domínio}); a funcional é sempre gerada pelo sistema
 * (Dúvida 6). Os valores são validados pelo serviço, não aqui.
 *
 * @param name           nome fictício
 * @param emailLocalPart parte do e-mail antes do {@code @}
 * @param department     nome de um departamento permitido
 * @param role           cargo
 */
public record DemoPerson(String name, String emailLocalPart, String department, Role role) {
}
