package com.example.unimate.model.mongodb;

import com.example.unimate.model.enums.Role;
import org.springframework.data.annotation.TypeAlias;
import org.springframework.data.mongodb.core.mapping.Document;

// Store administrators alongside students with a distinct MongoDB type.
@Document("users")
@TypeAlias("administrator")
public class Administrator extends User {
    // Set the admin role in code when provisioning the account.
    public Administrator(String name, String email, String passwordHash) {
        super(name, email, passwordHash, Role.ADMIN);
    }
}
