package com.example.backendstack.controller;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

/**
 * Placeholder user route matching the Express server contract.
 */
@RestController
@RequestMapping("/api/users")
public class UserController {

    @RequestMapping(method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.DELETE})
    public String placeholder() {
        return "User route";
    }
}
