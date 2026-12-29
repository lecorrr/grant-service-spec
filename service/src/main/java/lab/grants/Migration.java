package lab.grants;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Prepares the database and ends: the tables of the service, the tables of the engine, and the rights of the service to
 * them. It signs in as the owner of the tables; the service never does.
 */
@Configuration(proxyBeanMethods = false)
@EnableAutoConfiguration
@Profile(Migration.PROFILE)
public class Migration {
    static final String PROFILE = "migration";

    public static void main(String[] args) {
        new SpringApplicationBuilder(Migration.class)
                .web(WebApplicationType.NONE)
                .profiles(PROFILE)
                .run(args)
                .close();
    }

    @Bean
    ApplicationRunner engineRights(JdbcClient db) {
        return args -> db.sql("grant select, insert, update, delete on all tables in schema public to grants_app")
                .update();
    }
}
