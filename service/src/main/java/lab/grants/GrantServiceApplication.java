package lab.grants;

import java.time.InstantSource;
import lab.broker.BrokerConfiguration;
import org.flywaydb.core.Flyway;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.resilience.annotation.EnableResilientMethods;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
@EnableResilientMethods
@Import(BrokerConfiguration.class)
public class GrantServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(GrantServiceApplication.class, args);
    }

    @Bean
    @Profile("!stand")
    InstantSource clock() {
        return InstantSource.system();
    }

    /** The service may not change tables. It only makes sure that {@link Migration} has run. */
    @Bean
    FlywayMigrationStrategy validateOnly() {
        return Flyway::validate;
    }
}
