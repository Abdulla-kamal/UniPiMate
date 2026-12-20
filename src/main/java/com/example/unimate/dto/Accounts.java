package com.example.unimate.dto;

import java.util.Set;

import com.example.unimate.model.enums.AccountStatus;
import com.example.unimate.model.enums.Role;
import com.example.unimate.model.mongodb.Student;
import jakarta.validation.constraints.*;

public class Accounts {
    public record Register(@NotBlank @Size(max = 100) String name,
                           @NotBlank @Email @Size(max = 254) String email,
                           @NotBlank @Size(min = 8, max = 72) String password) {}

    public record Login(@NotBlank @Email String email, @NotBlank @Size(max = 72) String password) {}
    public record Token(String accessToken, long expiresIn, Role role) {}
    public record StatusChange(@NotNull AccountStatus status) {}

    public record ProfileUpdate(@Size(min = 1, max = 100) String name,
                                Set<@NotBlank String> courseIds, Set<@NotBlank String> skillIds,
                                Set<@NotBlank String> languages, Set<@NotBlank String> availability) {}

    public record Profile(String id, String name, String email, AccountStatus status, boolean profileComplete,
                          Set<String> courseIds, Set<String> skillIds, Set<String> languages, Set<String> availability) {
        public static Profile from(Student student) {
            return new Profile(student.getId(), student.getName(), student.getEmail(), student.getStatus(),
                    student.isProfileComplete(), student.getCourseIds(), student.getSkillIds(),
                    student.getLanguages(), student.getAvailability());
        }
    }

    public record StudentSummary(String id, String name, Set<String> skillIds,
                                 Set<String> languages, Set<String> availability) {
        public static StudentSummary from(Student student) {
            return new StudentSummary(student.getId(), student.getName(), student.getSkillIds(),
                    student.getLanguages(), student.getAvailability());
        }
    }

    public record AdminStudent(String id, String name, String email, AccountStatus status, boolean profileComplete) {
        public static AdminStudent from(Student student) {
            return new AdminStudent(student.getId(), student.getName(), student.getEmail(),
                    student.getStatus(), student.isProfileComplete());
        }
    }
}
