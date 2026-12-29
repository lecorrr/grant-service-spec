package lab.grants;

import org.flywaydb.core.Flyway;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@ConfigurationPropertiesScan
public class GrantServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(GrantServiceApplication.class, args);
    }

    /** The service may not change tables. It only makes sure that {@link Migration} has run. */
    @Bean
    FlywayMigrationStrategy validateOnly() {
        return Flyway::validate;
    }
}
