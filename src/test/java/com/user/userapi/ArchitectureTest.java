package com.user.userapi;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Hexagonal architecture rules (constitution, section 3; design 001, "Estratégia de testes").
 * R001-01 CA-04: domain does not depend on Spring, JPA, HTTP nor Jackson.
 */
@AnalyzeClasses(packages = "com.user.userapi", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String DOMAIN = "com.user.userapi.domain..";
    private static final String APPLICATION = "com.user.userapi.application..";
    private static final String ADAPTER = "com.user.userapi.adapter..";
    private static final String ADAPTER_IN = "com.user.userapi.adapter.in..";
    private static final String ADAPTER_OUT = "com.user.userapi.adapter.out..";
    private static final String INFRASTRUCTURE = "com.user.userapi.infrastructure..";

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

    // TEMPORÁRIO: remover ao concluir a T15
    // (adapter packages only exist after T12/T15; until then the rule has no classes to check)
    @ArchTest
    static final ArchRule adaptersDoNotDependOnInfrastructure = noClasses()
        .that().resideInAPackage(ADAPTER)
        .should().dependOnClassesThat().resideInAPackage(INFRASTRUCTURE)
        .allowEmptyShould(true);

    // TEMPORÁRIO: remover ao concluir a T15
    // (adapter.in.web only exists after T15; until then the rule has no classes to check)
    @ArchTest
    static final ArchRule inboundAdaptersDoNotDependOnOutboundAdapters = noClasses()
        .that().resideInAPackage(ADAPTER_IN)
        .should().dependOnClassesThat().resideInAPackage(ADAPTER_OUT)
        .because("adapters must not depend on each other")
        .allowEmptyShould(true);

    // TEMPORÁRIO: remover ao concluir a T15
    // (adapter.out.persistence only exists after T12; until then the rule has no classes to check)
    @ArchTest
    static final ArchRule outboundAdaptersDoNotDependOnInboundAdapters = noClasses()
        .that().resideInAPackage(ADAPTER_OUT)
        .should().dependOnClassesThat().resideInAPackage(ADAPTER_IN)
        .because("adapters must not depend on each other")
        .allowEmptyShould(true);
}
