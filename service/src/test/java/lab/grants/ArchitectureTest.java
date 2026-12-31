package lab.grants;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;

import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/** The table "Modules" of ARCHITECTURE.md. */
@AnalyzeClasses(packages = "lab.grants", importOptions = DoNotIncludeTests.class)
class ArchitectureTest {
    @ArchTest
    static final ArchRule MODULES = layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .layer("contract")
            .definedBy("lab.grants.api..")
            .layer("rules")
            .definedBy("lab.grants.rules..")
            .layer("cases")
            .definedBy("lab.grants.cases..")
            .layer("registry")
            .definedBy("lab.grants.registry..")
            .layer("process")
            .definedBy("lab.grants.process..")
            .layer("letters")
            .definedBy("lab.grants.letters..")
            .layer("access")
            .definedBy("lab.grants.access..")
            .layer("web")
            .definedBy("lab.grants.web..")
            .layer("stand")
            .definedBy("lab.grants.stand..")
            .whereLayer("contract")
            .mayNotAccessAnyLayer()
            .whereLayer("rules")
            .mayNotAccessAnyLayer()
            .whereLayer("cases")
            .mayOnlyAccessLayers("rules")
            .whereLayer("registry")
            .mayOnlyAccessLayers("cases", "rules")
            .whereLayer("process")
            .mayOnlyAccessLayers("cases", "rules")
            .whereLayer("letters")
            .mayOnlyAccessLayers("cases", "rules")
            .whereLayer("access")
            .mayOnlyAccessLayers("cases", "contract")
            .whereLayer("web")
            .mayOnlyAccessLayers("cases", "rules", "access", "contract")
            .whereLayer("stand")
            .mayOnlyAccessLayers("access");

    @ArchTest
    static final ArchRule RULES_ARE_PLAIN_JAVA = classes()
            .that()
            .resideInAPackage("lab.grants.rules..")
            .should()
            .onlyDependOnClassesThat()
            .resideInAnyPackage("lab.grants.rules..", "java..", "org.jspecify..");

    /** To change the engine means to change these. */
    @ArchTest
    static final ArchRule ENGINE_STAYS_IN_ITS_PLACE = noClasses()
            .that()
            .resideOutsideOfPackages("lab.grants.process..", "lab.grants.stand..")
            .and()
            .doNotBelongToAnyOf(Migration.class)
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.operaton..");

    @ArchTest
    static final ArchRule BROKER_STAYS_IN_ITS_PLACE = noClasses()
            .that()
            .resideOutsideOfPackage("lab.grants.letters..")
            .and()
            .doNotBelongToAnyOf(GrantServiceApplication.class)
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("lab.broker..", "org.springframework.amqp..", "com.rabbitmq..");

    @ArchTest
    static final ArchRule CASES_KNOW_NOTHING_OF_HTTP = noClasses()
            .that()
            .resideInAPackage("lab.grants.cases..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage(
                    "org.springframework.web..",
                    "org.springframework.http..",
                    "org.springframework.security..",
                    "jakarta.servlet..",
                    "java.net..");

    /** Whoever asks the machine for the time gets a day that the stand and the tests cannot move. */
    @ArchTest
    static final ArchRule TIME_COMES_FROM_THE_CLOCK = noClasses()
            .that()
            .resideOutsideOfPackage("lab.grants.stand..")
            .and()
            .doNotBelongToAnyOf(GrantServiceApplication.class)
            .should()
            .callMethod(Instant.class, "now")
            .orShould()
            .callMethod(LocalDate.class, "now")
            .orShould()
            .callMethod(OffsetDateTime.class, "now")
            .orShould()
            .callMethod(System.class, "currentTimeMillis")
            .orShould()
            .callMethod(InstantSource.class, "system");

    @ArchTest
    static final ArchRule NO_STREAMS = NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

    @ArchTest
    static final ArchRule NO_FIELD_INJECTION = NO_CLASSES_SHOULD_USE_FIELD_INJECTION;
}
