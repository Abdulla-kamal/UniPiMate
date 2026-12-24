package com.example.unimate.model.mongodb;

import java.util.Set;

import com.example.unimate.model.enums.Role;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.annotation.TypeAlias;
import org.springframework.data.mongodb.core.mapping.Document;

// Keep enrollment, skills and matching preferences in the student account.
@Document("users")
@TypeAlias("student")
public class Student extends User {
    // Start with empty sets so a new student can complete the profile later.
    @NotNull
    private Set<@NotBlank String> courseIds = Set.of();
    @NotNull
    private Set<@NotBlank String> skillIds = Set.of();
    @NotNull
    private Set<@NotBlank String> languages = Set.of();
    @NotNull
    private Set<@NotBlank String> availability = Set.of();

    // Assign the student role during registration.
    public Student(String name, String email, String passwordHash) {
        super(name, email, passwordHash, Role.STUDENT);
    }

    // Copy the replacement sets so later changes to the input cannot alter the profile.
    public void updateProfile(Set<String> courseIds, Set<String> skillIds,
                              Set<String> languages, Set<String> availability) {
        this.courseIds = Set.copyOf(courseIds);
        this.skillIds = Set.copyOf(skillIds);
        this.languages = Set.copyOf(languages);
        this.availability = Set.copyOf(availability);
    }

    // A complete profile needs a course, a skill and a language. Availability is optional.
    public boolean isProfileComplete() {
        return !courseIds.isEmpty() && !skillIds.isEmpty() && !languages.isEmpty();
    }

    // Return unmodifiable copies so profile changes go through the update method.
    public Set<String> getCourseIds() { return Set.copyOf(courseIds); }
    public Set<String> getSkillIds() { return Set.copyOf(skillIds); }
    public Set<String> getLanguages() { return Set.copyOf(languages); }
    public Set<String> getAvailability() { return Set.copyOf(availability); }
}
