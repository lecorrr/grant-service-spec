package lab.grants;

import java.util.UUID;
import org.operaton.bpm.engine.AuthorizationService;
import org.operaton.bpm.engine.IdentityService;
import org.operaton.bpm.engine.authorization.Authorization;
import org.operaton.bpm.engine.authorization.Groups;
import org.operaton.bpm.engine.authorization.Permission;
import org.operaton.bpm.engine.authorization.Permissions;
import org.operaton.bpm.engine.authorization.ProcessDefinitionPermissions;
import org.operaton.bpm.engine.authorization.Resource;
import org.operaton.bpm.engine.authorization.Resources;
import org.operaton.bpm.engine.identity.Group;
import org.operaton.bpm.engine.identity.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Prepares the database and ends: the tables of the service, the tables of the engine, the rights of the service to them
 * and the one person who may look into Cockpit. It signs in as the owner of the tables; the service never does.
 */
@Configuration(proxyBeanMethods = false)
@EnableAutoConfiguration
@Profile(Migration.PROFILE)
public class Migration {
    static final String PROFILE = "migration";
    private static final String OBSERVER = "observer";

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

    @Bean
    ApplicationRunner cockpitUsers(
            IdentityService identities,
            AuthorizationService authorizations,
            @Value("${grants.cockpit.password}") String password) {
        return args -> {
            shutSetupPage(identities);
            User observer = identities.createUserQuery().userId(OBSERVER).singleResult();
            if (observer == null) {
                observer = identities.newUser(OBSERVER);
                observer.setFirstName("Read-only");
                observer.setLastName("observer");
                allowToLook(authorizations);
            }
            observer.setPassword(password);
            identities.saveUser(observer);
        };
    }

    /** While there is no administrator, the engine offers everybody to become one. Nobody knows this one's password. */
    private static void shutSetupPage(IdentityService identities) {
        if (identities.createUserQuery().memberOfGroup(Groups.OPERATON_ADMIN).count() > 0) {
            return;
        }
        User nobody = identities.newUser("nobody");
        nobody.setPassword(UUID.randomUUID().toString() + UUID.randomUUID());
        identities.saveUser(nobody);
        Group administrators = identities.newGroup(Groups.OPERATON_ADMIN);
        administrators.setName("administrators");
        administrators.setType(Groups.GROUP_TYPE_SYSTEM);
        identities.saveGroup(administrators);
        identities.createMembership(nobody.getId(), administrators.getId());
    }

    /** At everything that Cockpit shows. None of it lets anybody change anything. */
    private static void allowToLook(AuthorizationService authorizations) {
        allow(authorizations, Resources.APPLICATION, "cockpit", Permissions.ACCESS);
        allow(authorizations, Resources.USER, OBSERVER, Permissions.READ);
        allow(authorizations, Resources.DEPLOYMENT, Authorization.ANY, Permissions.READ);
        allow(authorizations, Resources.TASK, Authorization.ANY, Permissions.READ);
        allow(
                authorizations,
                Resources.PROCESS_DEFINITION,
                Authorization.ANY,
                ProcessDefinitionPermissions.READ,
                ProcessDefinitionPermissions.READ_INSTANCE,
                ProcessDefinitionPermissions.READ_HISTORY);
        allow(
                authorizations,
                Resources.DECISION_DEFINITION,
                Authorization.ANY,
                Permissions.READ,
                Permissions.READ_HISTORY);
        allow(authorizations, Resources.DECISION_REQUIREMENTS_DEFINITION, Authorization.ANY, Permissions.READ);
    }

    private static void allow(
            AuthorizationService authorizations, Resource resource, String id, Permission... permissions) {
        Authorization grant = authorizations.createNewAuthorization(Authorization.AUTH_TYPE_GRANT);
        grant.setUserId(OBSERVER);
        grant.setResource(resource);
        grant.setResourceId(id);
        for (Permission permission : permissions) {
            grant.addPermission(permission);
        }
        authorizations.saveAuthorization(grant);
    }
}
