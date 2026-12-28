package com.example.backendstack.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Shared HTTP client configuration for external APIs (Gemini, Razorpay).
 */
@Configuration
public class WebMvcConfig {

    @Bean
    public RestClient.Builder restClientBuilder(AppProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(properties.gemini().timeoutMs());
        return RestClient.builder().requestFactory(factory);
    }
}
