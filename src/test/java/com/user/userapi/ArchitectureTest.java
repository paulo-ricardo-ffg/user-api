package com.user.userapi;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Regras da arquitetura hexagonal (constituição, seção 3; design 001, "Estratégia de testes").
 * R001-01 CA-04: o domínio não depende de Spring, JPA, HTTP nem Jackson.
 */
@AnalyzeClasses(packages = "com.user.userapi", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String DOMAIN = "com.user.userapi.domain..";
    private static final String APPLICATION = "com.user.userapi.application..";
    private static final String ADAPTER = "com.user.userapi.adapter..";
    private static final String ADAPTER_IN = "com.user.userapi.adapter.in..";
    private static final String ADAPTER_OUT = "com.user.userapi.adapter.out..";
    private static final String INFRASTRUCTURE = "com.user.userapi.infrastructure..";
    private static final String ADAPTER_IN_WEB_SECURITY = "com.user.userapi.adapter.in.web.security..";
    private static final String[] SECURITY_LIBRARIES = {"org.springframework.security..", "com.nimbusds.."};

    // R001-01 CA-04
    @ArchTest
    static final ArchRule domainDoesNotDependOnFrameworks = noClasses()
        .that().resideInAPackage(DOMAIN)
        .should().dependOnClassesThat().resideInAnyPackage(
            "org.springframework..",
            "jakarta.persistence..",
            "org.hibernate..",
            "jakarta.servlet..",
            "jakarta.validation..",
            "com.fasterxml.jackson..")
        .because("domain is plain Java (constitution, section 3)");

    @ArchTest
    static final ArchRule domainDoesNotDependOnOuterLayers = noClasses()
        .that().resideInAPackage(DOMAIN)
        .should().dependOnClassesThat().resideInAnyPackage(APPLICATION, ADAPTER, INFRASTRUCTURE)
        .because("domain is the innermost layer");

    @ArchTest
    static final ArchRule applicationDependsOnlyOnDomainAndJdk = classes()
        .that().resideInAPackage(APPLICATION)
        .should().onlyDependOnClassesThat().resideInAnyPackage(APPLICATION, DOMAIN, "java..")
        .because("application depends only on domain (constitution, section 3)");

    @ArchTest
    static final ArchRule applicationDoesNotUseSpring = noClasses()
        .that().resideInAPackage(APPLICATION)
        .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "jakarta..")
        .because("use cases are plain classes wired in infrastructure.UseCaseConfiguration");

    @ArchTest
    static final ArchRule domainDoesNotDependOnInfrastructure = noClasses()
        .that().resideInAPackage(DOMAIN)
        .should().dependOnClassesThat().resideInAPackage(INFRASTRUCTURE);

    @ArchTest
    static final ArchRule applicationDoesNotDependOnInfrastructure = noClasses()
        .that().resideInAPackage(APPLICATION)
        .should().dependOnClassesThat().resideInAPackage(INFRASTRUCTURE);

    @ArchTest
    static final ArchRule adaptersDoNotDependOnInfrastructure = noClasses()
        .that().resideInAPackage(ADAPTER)
        .should().dependOnClassesThat().resideInAPackage(INFRASTRUCTURE);

    @ArchTest
    static final ArchRule inboundAdaptersDoNotDependOnOutboundAdapters = noClasses()
        .that().resideInAPackage(ADAPTER_IN)
        .should().dependOnClassesThat().resideInAPackage(ADAPTER_OUT)
        .because("adapters must not depend on each other");

    @ArchTest
    static final ArchRule outboundAdaptersDoNotDependOnInboundAdapters = noClasses()
        .that().resideInAPackage(ADAPTER_OUT)
        .should().dependOnClassesThat().resideInAPackage(ADAPTER_IN)
        .because("adapters must not depend on each other");

    // R002-01 CA-03: o domínio não depende do Spring Security (inclui o BCrypt do spring-security-crypto) nem do Nimbus
    @ArchTest
    static final ArchRule domainDoesNotDependOnSecurityOrJwtLibraries = noClasses()
        .that().resideInAPackage(DOMAIN)
        .should().dependOnClassesThat().resideInAnyPackage(SECURITY_LIBRARIES)
        .because("password hashing and JWT are output ports implemented by adapters (spec 002, R002-01 CA-03)");

    // R002-01 CA-03 e design 002: a application também não conhece as bibliotecas de segurança e de JWT
    @ArchTest
    static final ArchRule applicationDoesNotDependOnSecurityOrJwtLibraries = noClasses()
        .that().resideInAPackage(APPLICATION)
        .should().dependOnClassesThat().resideInAnyPackage(SECURITY_LIBRARIES)
        .because("use cases reach security libraries only through output ports (spec 002)");

    // Design 002: os componentes de segurança da web não dependem de adaptadores de saída.
    // allowEmptyShould(true) é TEMPORÁRIO: o pacote adapter.in.web.security só passa a existir na T16 da spec 002;
    // ao concluir a T16, remover o allowEmptyShould para a regra voltar a ser estrita.
    @ArchTest
    static final ArchRule webSecurityDoesNotDependOnOutboundAdapters = noClasses()
        .that().resideInAPackage(ADAPTER_IN_WEB_SECURITY)
        .should().dependOnClassesThat().resideInAPackage(ADAPTER_OUT)
        .because("the security filter reaches the database only through application ports (spec 002)")
        .allowEmptyShould(true);
}
