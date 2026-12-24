package com.example.unimate.dto;

import java.util.Set;

import com.example.unimate.model.enums.AccountStatus;
import com.example.unimate.model.enums.Role;
import com.example.unimate.model.mongodb.Student;
import jakarta.validation.constraints.*;

// Define what each caller may submit or see for an account.
public class Accounts {
    // Public registration accepts no role. The service always creates a student.
    public record Register(@NotBlank @Size(max = 100) String name,
                           @NotBlank @Email @Size(max = 254) String email,
                           @NotBlank @Size(min = 8, max = 72) String password) {}

    // Login requires both credentials. Only the response carries a token.
    public record Login(@NotBlank @Email String email, @NotBlank @Size(max = 72) String password) {}
    public record Token(String accessToken, long expiresIn, Role role) {}

    // Administrators can change account status independently of role.
    public record StatusChange(@NotNull AccountStatus status) {}

    // Leave a field out to keep its value or send an empty set to clear a list.
    public record ProfileUpdate(@Size(min = 1, max = 100) String name,
                                Set<@NotBlank String> courseIds, Set<@NotBlank String> skillIds,
                                Set<@NotBlank String> languages, Set<@NotBlank String> availability) {}

    // The profile owner can see their email and enrollment details.
    public record Profile(String id, String name, String email, AccountStatus status, boolean profileComplete,
                          Set<String> courseIds, Set<String> skillIds, Set<String> languages, Set<String> availability) {
        // Compute completeness from the profile and omit the password hash.
        public static Profile from(Student student) {
            return new Profile(student.getId(), student.getName(), student.getEmail(), student.getStatus(),
                    student.isProfileComplete(), student.getCourseIds(), student.getSkillIds(),
                    student.getLanguages(), student.getAvailability());
        }
    }

    // Classmates see matching details without email or account status.
    public record StudentSummary(String id, String name, Set<String> skillIds,
                                 Set<String> languages, Set<String> availability) {
        // Select only the fields needed to identify and compare classmates.
        public static StudentSummary from(Student student) {
            return new StudentSummary(student.getId(), student.getName(), student.getSkillIds(),
                    student.getLanguages(), student.getAvailability());
        }
    }

    // Give administrators the account details needed for moderation.
    public record AdminStudent(String id, String name, String email, AccountStatus status, boolean profileComplete) {
        // Include account status without exposing the stored password hash.
        public static AdminStudent from(Student student) {
            return new AdminStudent(student.getId(), student.getName(), student.getEmail(),
                    student.getStatus(), student.isProfileComplete());
        }
    }
}
