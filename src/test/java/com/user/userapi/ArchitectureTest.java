package com.user.userapi;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaAccess;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.user.userapi.adapter.out.persistence.AuditRecordJpaRepository;
import com.user.userapi.adapter.out.persistence.AuditTrailPersistenceAdapter;
import com.user.userapi.application.account.AuthenticatedUser;
import com.user.userapi.application.audit.port.out.AuditTrail;
import com.user.userapi.domain.account.Account;
import com.user.userapi.domain.account.AccountType;
import com.user.userapi.domain.account.PasswordHash;
import com.user.userapi.domain.audit.AuditRecord;
import com.user.userapi.domain.authorization.Actor;
import com.user.userapi.domain.authorization.EmployeeAccessPolicy;
import com.user.userapi.domain.employee.EmployeeId;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Regras da arquitetura hexagonal (constituição, seção 3; design 001, "Estratégia de testes").
 * R001-01 CA-04: o domínio não depende de Spring, JPA, HTTP nem Jackson.
 * R003-01 CA-01, CA-03: política de autorização pura e usada só pela application.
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
    private static final String DOMAIN_AUTHORIZATION = "com.user.userapi.domain.authorization..";
    private static final String APPLICATION_DEMO = "com.user.userapi.application.demo..";
    private static final Set<String> ACTOR_ROLE_OWNERS = Set.of(AuthenticatedUser.class.getName(),
        Actor.class.getName());
    private static final Set<String> ACTOR_ROLE_ACCESSORS = Set.of("role", "department");
    /** Chamada ou referência de método ({@code ::}) a {@code role()}/{@code department()} do ator. */
    private static final DescribedPredicate<JavaAccess<?>> READS_ACTOR_ROLE_OR_DEPARTMENT = DescribedPredicate.describe(
        "role() or department() of AuthenticatedUser or Actor",
        access -> ACTOR_ROLE_OWNERS.contains(access.getTargetOwner().getName())
            && ACTOR_ROLE_ACCESSORS.contains(access.getName()));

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

    // R003-01 CA-01: a política de autorização é Java puro, só com domínio e JDK
    @ArchTest
    static final ArchRule authorizationPolicyDependsOnlyOnDomainAndJdk = classes()
        .that().resideInAPackage(DOMAIN_AUTHORIZATION)
        .should().onlyDependOnClassesThat().resideInAnyPackage(DOMAIN, "java..")
        .because("the authorization policy is a pure domain component (constitution, section 3; spec 003)");

    // R003-01 CA-03: nenhuma verificação de cargo ou departamento do ator fora da application
    @ArchTest
    static final ArchRule adaptersAndInfrastructureDoNotReadActorRoleOrDepartment = noClasses()
        .that().resideInAnyPackage(ADAPTER, INFRASTRUCTURE)
        .should().accessTargetWhere(READS_ACTOR_ROLE_OR_DEPARTMENT)
        .because("authorization by role and department lives only in the domain policy (spec 003, R003-01 CA-03)");

    // R003-01 CA-01, CA-03: só a application (e o próprio pacote da política) usa a EmployeeAccessPolicy
    @ArchTest
    static final ArchRule onlyApplicationUsesAuthorizationPolicy = noClasses()
        .that().resideOutsideOfPackages(APPLICATION, DOMAIN_AUTHORIZATION)
        .should().dependOnClassesThat().belongToAnyOf(EmployeeAccessPolicy.class)
        .because("adapters and infrastructure only pass the actor to use cases (spec 003, design)");

    // R004-05 CA-02: a porta da auditoria só grava; nenhum método de leitura, alteração ou exclusão
    @ArchTest
    static final ArchRule auditTrailOnlyAppends = classes()
        .that().belongToAnyOf(AuditTrail.class)
        .should(new ArchCondition<JavaClass>("declare only the method append(AuditRecord)") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                Set<String> methods = item.getMethods().stream()
                    .map(method -> method.getName() + method.getRawParameterTypes().stream()
                        .map(JavaClass::getName).toList())
                    .collect(Collectors.toSet());
                Set<String> expected = Set.of("append" + List.of(AuditRecord.class.getName()));
                boolean onlyAppend = methods.equals(expected) && item.isInterface();
                events.add(new SimpleConditionEvent(item, onlyAppend,
                    item.getName() + " declara " + methods + "; esperado só " + expected));
            }
        })
        .because("the application only inserts audit records (spec 004, R004-05 CA-02)");

    // R004-05 CA-02: só o adaptador de persistência da auditoria usa o repositório JPA da auditoria
    @ArchTest
    static final ArchRule auditJpaRepositoryUsedOnlyByAuditAdapter = noClasses()
        .that().doNotBelongToAnyOf(AuditTrailPersistenceAdapter.class, AuditRecordJpaRepository.class)
        .should().dependOnClassesThat().belongToAnyOf(AuditRecordJpaRepository.class)
        .because("audit records are only appended through the AuditTrail port (spec 004)");

    // Spec 004 (achado E3, decisão do usuário em 01/12/2026): a conta sem troca obrigatória de senha só nasce na
    // carga do perfil demo; nenhuma outra classe principal chama a fábrica Account.newDemoAccount
    @ArchTest
    static final ArchRule demoAccountFactoryOnlyUsedByDemoSeed = noClasses()
        .that().resideOutsideOfPackage(APPLICATION_DEMO)
        .should().callMethod(Account.class, "newDemoAccount", EmployeeId.class, AccountType.class,
            PasswordHash.class, Instant.class)
        .because("demo accounts skip the mandatory password change and exist only in the demo seed (spec 004)");

    // Design 002: os componentes de segurança da web não dependem de adaptadores de saída.
    @ArchTest
    static final ArchRule webSecurityDoesNotDependOnOutboundAdapters = noClasses()
        .that().resideInAPackage(ADAPTER_IN_WEB_SECURITY)
        .should().dependOnClassesThat().resideInAPackage(ADAPTER_OUT)
        .because("the security filter reaches the database only through application ports (spec 002)");
}
