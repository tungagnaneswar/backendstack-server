package com.example.backendstack;

import com.example.backendstack.config.AppProperties;
import com.example.backendstack.util.DotEnvLoader;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Entry point for the BackendStack Spring Boot API.
 */
@SpringBootApplication(exclude = {
        DataSourceAutoConfiguration.class,
        HibernateJpaAutoConfiguration.class,
        UserDetailsServiceAutoConfiguration.class
})
@EnableConfigurationProperties(AppProperties.class)
public class BackendStackApplication {

    public static void main(String[] args) {
        DotEnvLoader.loadIfPresent();
        SpringApplication.run(BackendStackApplication.class, args);
    }
}
