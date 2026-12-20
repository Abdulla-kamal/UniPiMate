package com.example.unimate.model.mongodb;

import com.example.unimate.model.enums.Role;
import org.springframework.data.annotation.TypeAlias;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("users")
@TypeAlias("administrator")
public class Administrator extends User {
    public Administrator(String name, String email, String passwordHash) {
        super(name, email, passwordHash, Role.ADMIN);
    }
}
