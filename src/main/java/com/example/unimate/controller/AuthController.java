package com.example.unimate.controller;

import com.example.unimate.dto.Accounts.*;
import com.example.unimate.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

// Handle the two public account actions before a user has a token.
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;

    // Delegate credential checks and token creation to the authentication service.
    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    // Validate registration details and return the new student profile with HTTP 201.
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Profile register(@Valid @RequestBody Register request) {
        return auth.register(request);
    }

    // Exchange valid credentials for a time-limited bearer token.
    @PostMapping("/login")
    public Token login(@Valid @RequestBody Login request) {
        return auth.login(request);
    }
}
