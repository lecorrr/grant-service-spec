package lab.letters;

import java.time.InstantSource;
import lab.broker.BrokerConfiguration;
import org.flywaydb.core.Flyway;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
@Import(BrokerConfiguration.class)
public class LettersApplication {
    public static void main(String[] args) {
        SpringApplication.run(LettersApplication.class, args);
    }

    @Bean
    InstantSource clock() {
        return InstantSource.system();
    }

    /** The service may not change tables. It only makes sure that {@link Migration} has run. */
    @Bean
    FlywayMigrationStrategy validateOnly() {
        return Flyway::validate;
    }
}
