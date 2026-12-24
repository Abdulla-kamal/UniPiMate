package com.example.unimate.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;

import com.example.unimate.dto.Accounts.*;
import com.example.unimate.model.enums.AccountStatus;
import com.example.unimate.model.enums.AggregateType;
import com.example.unimate.model.mongodb.Student;
import com.example.unimate.repository.mongodb.UserRepository;
import com.example.unimate.synchronization.SyncEvents;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.*;

// Register students in MongoDB and issue tokens for active accounts.
@Service
public class AuthService {
    private static final long TOKEN_SECONDS = 3600;
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final JwtEncoder encoder;
    private final SyncEvents events;

    // Spring supplies account storage, password hashing, token signing and graph events.
    public AuthService(UserRepository users, PasswordEncoder passwords, JwtEncoder encoder, SyncEvents events) {
        this.users = users;
        this.passwords = passwords;
        this.encoder = encoder;
        this.events = events;
    }

    // Save the student and the graph update together so neither can be lost separately.
    @Transactional("mongoTransactionManager")
    public Profile register(Register request) {
        checkLength(request.password());
        var student = new Student(request.name().strip(), request.email(), passwords.encode(request.password()));
        users.insert(student);
        events.changed(AggregateType.STUDENT, student);
        return Profile.from(student);
    }

    // Use the same error for an unknown email and a wrong password.
    public Token login(Login request) {
        checkLength(request.password());
        var user = users.findByEmail(request.email().strip().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED, "Invalid email or password"));
        if (!passwords.matches(request.password(), user.getPasswordHash())) {
            throw new ResponseStatusException(UNAUTHORIZED, "Invalid email or password");
        }
        // Check account status only after verifying the password.
        if (user.getStatus() != AccountStatus.ACTIVE) {
            throw new ResponseStatusException(FORBIDDEN, "Account suspended");
        }
        // Sign a one-hour token with the user ID as its subject.
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer("unipimate").subject(user.getId())
                .issuedAt(now).expiresAt(now.plusSeconds(TOKEN_SECONDS)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String jwt = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new Token(jwt, TOKEN_SECONDS, user.getRole());
    }

    // BCrypt's limit is measured in bytes. One character can use several bytes.
    private void checkLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(BAD_REQUEST, "Password exceeds 72 UTF-8 bytes");
        }
    }
}
