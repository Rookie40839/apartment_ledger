package com.apartmentledger.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base for full-context *IT tests: a real PostgreSQL and Redis in Docker, shared by every IT in the run.
 *
 * <p>Like production, two database roles are used: Flyway migrates as the owner (the container's
 * superuser), and the application connects as {@value #APP_ROLE}, a role that is not a superuser and
 * has no BYPASSRLS, so the row-level-security policies really apply. {@code app.rls.require-restricted-role}
 * is on, so the context refuses to start if that is ever not the case.
 */
public abstract class PostgresRedisIT {

    public static final String APP_ROLE = "al_app_it";
    private static final String APP_PASSWORD = "al_app_it_pw";
    private static final String REDIS_PASSWORD = "al_redis_it";

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"));
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withCommand("redis-server", "--requirepass", REDIS_PASSWORD)
            .withExposedPorts(6379);

    static {
        POSTGRES.start();
        REDIS.start();
        createAppRole();
    }

    /** The restricted role, with rights on every table and sequence the owner creates from now on. */
    private static void createAppRole() {
        String owner = POSTGRES.getUsername();
        try (Connection c = DriverManager.getConnection(POSTGRES.getJdbcUrl(), owner, POSTGRES.getPassword());
             Statement s = c.createStatement()) {
            s.execute("CREATE ROLE " + APP_ROLE + " LOGIN PASSWORD '" + APP_PASSWORD
                    + "' NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE");
            s.execute("GRANT USAGE ON SCHEMA public TO " + APP_ROLE);
            s.execute("ALTER DEFAULT PRIVILEGES FOR ROLE " + owner
                    + " IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO " + APP_ROLE);
            s.execute("ALTER DEFAULT PRIVILEGES FOR ROLE " + owner
                    + " IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO " + APP_ROLE);
        } catch (Exception e) {
            throw new IllegalStateException("Could not create the restricted application role", e);
        }
    }

    @DynamicPropertySource
    static void databaseAndRedis(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> APP_ROLE);
        registry.add("spring.datasource.password", () -> APP_PASSWORD);
        // Its own url too: Boot cannot derive a second DataSource from the tenant-aware wrapper.
        registry.add("spring.flyway.url", POSTGRES::getJdbcUrl);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> REDIS_PASSWORD);
        registry.add("app.rls.require-restricted-role", () -> "true");
    }

    /** JDBC URL of another database on the same server, for tests that run Flyway themselves. */
    protected static String jdbcUrlFor(String database) {
        String url = POSTGRES.getJdbcUrl();
        int slash = url.lastIndexOf('/');
        int query = url.indexOf('?', slash);
        return url.substring(0, slash + 1) + database + (query >= 0 ? url.substring(query) : "");
    }

    protected static String ownerUser() {
        return POSTGRES.getUsername();
    }

    protected static String ownerPassword() {
        return POSTGRES.getPassword();
    }

    /** A connection as the table owner, for assertions that must see every society regardless of RLS. */
    protected static Connection ownerConnection() throws java.sql.SQLException {
        return DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
