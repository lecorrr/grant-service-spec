package lab.letters;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;

import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.time.Instant;
import java.time.InstantSource;
import java.time.OffsetDateTime;

@AnalyzeClasses(packages = "lab.letters", importOptions = DoNotIncludeTests.class)
class ArchitectureTest {
    @ArchTest
    static final ArchRule BROKER_STAYS_IN_ITS_PLACE = noClasses()
            .that()
            .doNotBelongToAnyOf(RequestListener.class, OutcomePublisher.class, LettersApplication.class)
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("lab.broker..", "org.springframework.amqp..", "com.rabbitmq..");

    @ArchTest
    static final ArchRule MAIL_STAYS_IN_ITS_PLACE = noClasses()
            .that()
            .doNotBelongToAnyOf(MailServer.class)
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.springframework.mail..", "jakarta.mail..", "org.eclipse.angus..");

    @ArchTest
    static final ArchRule SQL_STAYS_IN_ITS_PLACE = noClasses()
            .that()
            .doNotBelongToAnyOf(LetterStore.class)
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("org.springframework.jdbc..", "java.sql..");

    /** Whoever asks the machine for the time gets a day that the tests cannot move. */
    @ArchTest
    static final ArchRule TIME_COMES_FROM_THE_CLOCK = noClasses()
            .that()
            .doNotBelongToAnyOf(LettersApplication.class)
            .should()
            .callMethod(Instant.class, "now")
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
