package com.user.userapi.domain.employee;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * E-mail corporativo, sempre guardado normalizado (sem espaços nas pontas e em minúsculas).
 *
 * <p>O construtor canônico só verifica o formato de um valor já normalizado (usado para reconstruir registros
 * persistidos). E-mails novos devem ser criados com {@link #of(String, String)}, que normaliza a entrada e
 * também exige que a parte do domínio seja exatamente o domínio permitido.
 */
public record Email(String value) {

    public static final int MAX_LENGTH = 254;
    private static final int MAX_LOCAL_PART_LENGTH = 64;
    private static final Pattern LOCAL_PART = Pattern.compile("[a-z0-9._%+-]+");
    private static final Pattern DOMAIN_PART = Pattern.compile("[a-z0-9-]+(\\.[a-z0-9-]+)*");

    public Email {
        if (!hasValidFormat(value)) {
            throw invalid();
        }
    }

    public static Email of(String raw, String allowedDomain) {
        if (!isAcceptable(raw, allowedDomain)) {
            throw invalid();
        }
        return new Email(normalize(raw));
    }

    public static boolean isAcceptable(String raw, String allowedDomain) {
        if (raw == null || allowedDomain == null) {
            return false;
        }
        String normalized = normalize(raw);
        if (!hasValidFormat(normalized)) {
            return false;
        }
        String domainPart = normalized.substring(normalized.indexOf('@') + 1);
        return domainPart.equals(normalize(allowedDomain));
    }

    private static String normalize(String text) {
        return text.strip().toLowerCase(Locale.ROOT);
    }

    private static boolean hasValidFormat(String value) {
        if (value == null || value.isEmpty() || value.length() > MAX_LENGTH) {
            return false;
        }
        int at = value.indexOf('@');
        if (at < 0 || at != value.lastIndexOf('@')) {
            return false;
        }
        String localPart = value.substring(0, at);
        String domainPart = value.substring(at + 1);
        return isValidLocalPart(localPart) && DOMAIN_PART.matcher(domainPart).matches();
    }

    private static boolean isValidLocalPart(String localPart) {
        return !localPart.isEmpty()
            && localPart.length() <= MAX_LOCAL_PART_LENGTH
            && LOCAL_PART.matcher(localPart).matches()
            && !localPart.startsWith(".")
            && !localPart.endsWith(".")
            && !localPart.contains("..");
    }

    private static InvalidEmployeeDataException invalid() {
        return new InvalidEmployeeDataException("email", "O e-mail é inválido ou não pertence ao domínio corporativo.");
    }
}
