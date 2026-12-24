package com.example.unimate.security;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import com.example.unimate.model.mongodb.Administrator;
import com.example.unimate.repository.mongodb.UserRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

// Create the optional administrator when Spring finishes starting.
@Component
public class AdminBootstrap {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final Environment environment;

    // Spring supplies the account store, password encoder and startup settings.
    public AdminBootstrap(UserRepository users, PasswordEncoder passwords, Environment environment) {
        this.users = users;
        this.passwords = passwords;
        this.environment = environment;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void provision() {
        String email = environment.getProperty("UNIPIMATE_ADMIN_EMAIL", "").strip().toLowerCase(Locale.ROOT);
        String password = environment.getProperty("UNIPIMATE_ADMIN_PASSWORD", "");
        // Skip setup if neither setting is present. Reject incomplete credentials.
        if (email.isEmpty() && password.isEmpty()) return;
        if (email.isEmpty() || password.isBlank() || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("Set both admin settings and use 12 characters to 72 UTF-8 bytes");
        }
        // Leave an existing admin unchanged and never promote a student by email.
        var existing = users.findByEmail(email);
        if (existing.isEmpty()) {
            users.insert(new Administrator("Administrator", email, passwords.encode(password)));
        } else if (!(existing.get() instanceof Administrator)) {
            throw new IllegalStateException("Cannot provision an administrator over an existing student");
        }
    }
}
