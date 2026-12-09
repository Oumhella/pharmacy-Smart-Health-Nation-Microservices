package ma.smarthealth.g5.discharge.config;

import java.util.Arrays;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/** Reject unsafe profile combinations before Hibernate or a datasource is initialized. */
public class MySqlProfileGuard implements EnvironmentPostProcessor, Ordered {
    @Override public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        var profiles = Arrays.asList(environment.getActiveProfiles());
        if (profiles.contains("local") && (profiles.contains("prod") || profiles.contains("production")))
            throw new IllegalStateException("The local profile cannot be combined with production profiles.");
        if (!profiles.contains("mysql")) return;
        if (profiles.contains("local")) throw new IllegalStateException("The mysql and local profiles cannot be combined.");
        if (!"validate".equalsIgnoreCase(environment.getProperty("spring.jpa.hibernate.ddl-auto", "")))
            throw new IllegalStateException("The mysql profile requires spring.jpa.hibernate.ddl-auto=validate.");
    }
    @Override public int getOrder() { return Ordered.LOWEST_PRECEDENCE; }
}
