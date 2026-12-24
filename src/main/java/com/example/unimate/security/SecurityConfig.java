package com.example.unimate.security;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.example.unimate.model.enums.AccountStatus;
import com.example.unimate.repository.mongodb.UserRepository;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

// Configure password hashing, bearer tokens and access to each API route.
@Configuration
@SecurityScheme(name = "bearer", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
public class SecurityConfig {
    // Use BCrypt to hash passwords and check login attempts.
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // Use a configured signing key or create one that lasts only until restart.
    @Bean
    SecretKey signingKey(@Value("${UNIPIMATE_JWT_KEY:}") String configuredKey) {
        byte[] key = new byte[32];
        if (configuredKey.isBlank()) {
            new SecureRandom().nextBytes(key);
        } else {
            key = Base64.getDecoder().decode(configuredKey);
            if (key.length < 32) throw new IllegalArgumentException("JWT key must contain at least 32 bytes");
        }
        return new SecretKeySpec(key, "HmacSHA256");
    }

    // Sign the tokens issued by the login service.
    @Bean
    JwtEncoder encoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    // Verify the signature, token lifetime and UniPiMate issuer.
    @Bean
    JwtDecoder decoder(SecretKey key) {
        var decoder = NimbusJwtDecoder.withSecretKey(key).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("unipimate"));
        return decoder;
    }

    // Match requests in order, from public routes to the student-only fallback.
    @Bean
    SecurityFilterChain api(HttpSecurity http, UserRepository users) throws Exception {
        // Only Authorization headers are accepted. There is no session cookie.
        http.csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers("/api/auth/login", "/api/auth/register", "/api/health",
                        "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .requestMatchers("/api/courses/**", "/api/skills/**").hasAnyRole("STUDENT", "ADMIN")
                .requestMatchers("/api/**").hasRole("STUDENT")
                .anyRequest().denyAll())
            // Verify each bearer token before looking up the current account.
            .oauth2ResourceServer(oauth -> oauth
                .jwt(jwt -> jwt.jwtAuthenticationConverter(token -> authenticate(token, users)))
                .authenticationEntryPoint((req, res, ex) -> unauthorized(res)))
            // Return 401 for missing credentials and 403 for insufficient permissions.
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((req, res, ex) -> unauthorized(res))
                .accessDeniedHandler((req, res, ex) -> {
                    res.setStatus(403);
                    res.setContentType("application/problem+json");
                    res.getWriter().write("{\"status\":403,\"title\":\"Forbidden\"}");
                }));
        return http.build();
    }

    private JwtAuthenticationToken authenticate(Jwt token, UserRepository users) {
        // Reload the role on every call so suspension also blocks previously issued tokens.
        var user = users.findById(token.getSubject());
        if (user.isEmpty() || user.get().getStatus() != AccountStatus.ACTIVE) {
            return new JwtAuthenticationToken(token, List.of());
        }
        var role = new SimpleGrantedAuthority("ROLE_" + user.get().getRole());
        return new JwtAuthenticationToken(token, List.of(role));
    }

    // Ask the client to provide a valid bearer token.
    private void unauthorized(HttpServletResponse response) throws IOException {
        response.setStatus(401);
        response.setHeader("WWW-Authenticate", "Bearer");
        response.setContentType("application/problem+json");
        response.getWriter().write("{\"status\":401,\"title\":\"Unauthorized\"}");
    }
}
