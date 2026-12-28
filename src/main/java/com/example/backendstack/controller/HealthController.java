package com.example.backendstack.controller;

import com.example.backendstack.dto.CommonDtos.HealthResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Root health check endpoint.
 */
@RestController
public class HealthController {

    @GetMapping("/")
    public HealthResponse health() {
        return new HealthResponse("Welcome to the BackendStack API", "ok");
    }
}
