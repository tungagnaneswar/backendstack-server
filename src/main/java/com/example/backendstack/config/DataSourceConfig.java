package com.example.backendstack.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * Configures Spring Data JPA on {@code runtimeDataSource} ({@code backendstack_app})
 * with {@link RlsJpaTransactionManager}, while isolating {@code authDataSource}
 * ({@code backendstack_auth}) exclusively for {@code AuthCredentialsRepository}.
 */
@Configuration
@EnableTransactionManagement
@EnableJpaRepositories(
        basePackages = "com.example.backendstack.repository",
        entityManagerFactoryRef = "entityManagerFactory",
        transactionManagerRef = "transactionManager"
)
@ConditionalOnProperty(name = "app.db.enabled", havingValue = "true", matchIfMissing = true)
public class DataSourceConfig {

    private static final Pattern UNSAFE_HOST_RX = Pattern.compile("[\\s/@?#\\\\]");

    @Bean(name = "runtimeDataSource")
    @Primary
    public DataSource runtimeDataSource(AppProperties props) {
        return createPool("backendstack-runtime", props.db(), props.db().runtimeUser(), props.db().runtimePassword(), 8);
    }

    @Bean(name = "authDataSource")
    public DataSource authDataSource(AppProperties props) {
        return createPool("backendstack-auth", props.db(), props.db().authUser(), props.db().authPassword(), 3);
    }

    @Bean(name = "entityManagerFactory")
    @Primary
    public LocalContainerEntityManagerFactoryBean entityManagerFactory(
            @Qualifier("runtimeDataSource") DataSource runtimeDataSource
    ) {
        LocalContainerEntityManagerFactoryBean emf = new LocalContainerEntityManagerFactoryBean();
        emf.setDataSource(runtimeDataSource);
        emf.setPackagesToScan("com.example.backendstack.entity");
        emf.setPersistenceUnitName("backendstack");

        HibernateJpaVendorAdapter vendorAdapter = new HibernateJpaVendorAdapter();
        vendorAdapter.setGenerateDdl(false);
        vendorAdapter.setShowSql(false);
        emf.setJpaVendorAdapter(vendorAdapter);

        Properties jpaProps = new Properties();
        jpaProps.setProperty("hibernate.hbm2ddl.auto", "none");
        jpaProps.setProperty("hibernate.jdbc.time_zone", "UTC");
        emf.setJpaProperties(jpaProps);
        return emf;
    }

    @Bean(name = "transactionManager")
    @Primary
    public PlatformTransactionManager transactionManager(
            @Qualifier("entityManagerFactory") EntityManagerFactory entityManagerFactory,
            @Qualifier("runtimeDataSource") DataSource runtimeDataSource
    ) {
        RlsJpaTransactionManager txManager = new RlsJpaTransactionManager(entityManagerFactory);
        txManager.setDataSource(runtimeDataSource);
        return txManager;
    }

    @Bean(name = "runtimeJdbcTemplate")
    @Primary
    public JdbcTemplate runtimeJdbcTemplate(@Qualifier("runtimeDataSource") DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    @Bean
    public PlatformTransactionManager authTransactionManager(@Qualifier("authDataSource") DataSource source) {
        return new JdbcTransactionManager(source);
    }

    @Bean(name = "authJdbcTemplate")
    public JdbcTemplate authJdbcTemplate(@Qualifier("authDataSource") DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    private HikariDataSource createPool(String poolName, AppProperties.Db db, String user, String password, int maxPool) {
        String host = requireNonBlank(db.host(), "DB_HOST").trim();
        if (UNSAFE_HOST_RX.matcher(host).find()) {
            throw new IllegalStateException("Invalid DB_HOST");
        }
        if (db.port() < 1 || db.port() > 65535) {
            throw new IllegalStateException("Invalid DB_PORT");
        }
        String dbName = requireNonBlank(db.name(), "DB_NAME").trim();
        String username = requireNonBlank(user, poolName.endsWith("auth") ? "AUTH_DB_USER" : "DB_USER").trim();
        String pass = requireNonBlank(password, poolName.endsWith("auth") ? "AUTH_DB_PASSWORD" : "DB_PASSWORD");

        HikariConfig config = new HikariConfig();
        config.setPoolName(poolName);
        config.setDriverClassName("org.postgresql.Driver");
        config.setJdbcUrl(String.format("jdbc:postgresql://%s:%d/%s", host, db.port(), dbName));
        config.setUsername(username);
        config.setPassword(pass);
        config.setMinimumIdle(1);
        config.setMaximumPoolSize(maxPool);
        config.setIdleTimeout(300_000L);
        config.setConnectionTimeout(10_000L);

        Properties dsProps = new Properties();
        String caPath = resolveCaFilePath(db);
        String sslMode = (db.sslMode() == null || db.sslMode().isBlank()) ? "verify-full" : db.sslMode().trim();
        if (caPath != null) {
            dsProps.setProperty("ssl", "true");
            dsProps.setProperty("sslmode", sslMode);
            dsProps.setProperty("sslrootcert", caPath);
        } else if (!"disable".equalsIgnoreCase(sslMode)) {
            dsProps.setProperty("ssl", "true");
            dsProps.setProperty("sslmode", sslMode);
        }
        config.setDataSourceProperties(dsProps);
        return new HikariDataSource(config);
    }

    private String resolveCaFilePath(AppProperties.Db db) {
        if (db.caPem() != null && !db.caPem().isBlank()) {
            try {
                Path temp = Files.createTempFile("backendstack-ca-", ".pem");
                temp.toFile().deleteOnExit();
                Files.writeString(temp, db.caPem().replace("\\n", "\n"), StandardCharsets.UTF_8);
                return temp.toAbsolutePath().toString();
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to materialize DATABASE_CA_PEM", ex);
            }
        }
        if (db.caFile() != null && !db.caFile().isBlank()) {
            String trimmed = db.caFile().trim();
            for (Path candidate : java.util.List.of(
                    Path.of(trimmed),
                    Path.of("backendstack-server", trimmed),
                    Path.of("backendstack-server-java", trimmed)
            )) {
                if (Files.isRegularFile(candidate)) {
                    return candidate.toAbsolutePath().toString();
                }
            }
            throw new IllegalStateException("DATABASE_CA_FILE not found: " + db.caFile());
        }
        return null;
    }

    private static String requireNonBlank(String value, String key) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required database configuration: " + key);
        }
        return value;
    }
}
