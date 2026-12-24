package com.example.unimate.model.mongodb;

import java.util.Locale;

import com.example.unimate.model.enums.AccountStatus;
import com.example.unimate.model.enums.Role;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.mongodb.core.mapping.Document;

// Share login details and account status across student and administrator documents.
@Document("users")
public abstract class User extends BaseDocument {
    @NotBlank
    private String name;
    @Email @NotBlank
    private String email;
    // Store only the hash and keep it out of JSON responses.
    @JsonIgnore @NotBlank
    private String passwordHash;
    @NotNull
    private Role role;
    @NotNull
    private AccountStatus status = AccountStatus.ACTIVE;

    // Normalize email before storage so case and surrounding spaces cannot create duplicates.
    protected User(String name, String email, String passwordHash, Role role) {
        this.name = name;
        this.email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
        this.passwordHash = passwordHash;
        this.role = role;
    }

    // Allow a display name change without changing the login email.
    public String getName() { return name; }
    public void rename(String name) { this.name = name.strip(); }
    public String getEmail() { return email; }
    // The login service needs the hash internally. JSON clients must never receive it.
    @JsonIgnore
    public String getPasswordHash() { return passwordHash; }
    // Suspension changes access while preserving the original role.
    public Role getRole() { return role; }
    public AccountStatus getStatus() { return status; }
    public void setStatus(AccountStatus status) { this.status = status; }
}
