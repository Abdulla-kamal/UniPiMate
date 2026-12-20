package com.example.unimate.model.mongodb;

import java.util.Set;

import com.example.unimate.model.enums.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.annotation.TypeAlias;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("users")
@TypeAlias("student")
public class Student extends User {
    @NotNull
    private Set<@NotBlank String> courseIds = Set.of();
    @NotNull
    private Set<@NotBlank String> skillIds = Set.of();
    @NotNull
    private Set<@NotBlank String> languages = Set.of();
    @NotNull
    private Set<@NotBlank String> availability = Set.of();

    public Student(String name, String email, String passwordHash) {
        super(name, email, passwordHash, Role.STUDENT);
    }

    public void updateProfile(Set<String> courseIds, Set<String> skillIds,
                              Set<String> languages, Set<String> availability) {
        this.courseIds = Set.copyOf(courseIds);
        this.skillIds = Set.copyOf(skillIds);
        this.languages = Set.copyOf(languages);
        this.availability = Set.copyOf(availability);
    }

    public boolean isProfileComplete() {
        return !courseIds.isEmpty() && !skillIds.isEmpty() && !languages.isEmpty();
    }

    public Set<String> getCourseIds() { return Set.copyOf(courseIds); }
    public Set<String> getSkillIds() { return Set.copyOf(skillIds); }
    public Set<String> getLanguages() { return Set.copyOf(languages); }
    public Set<String> getAvailability() { return Set.copyOf(availability); }
}
