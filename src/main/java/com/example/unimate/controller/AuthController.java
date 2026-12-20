package com.example.unimate.controller;

import com.example.unimate.dto.Accounts.*;
import com.example.unimate.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Profile register(@Valid @RequestBody Register request) {
        return auth.register(request);
    }

    @PostMapping("/login")
    public Token login(@Valid @RequestBody Login request) {
        return auth.login(request);
    }
}
