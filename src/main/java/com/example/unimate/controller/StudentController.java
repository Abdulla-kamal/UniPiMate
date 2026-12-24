package com.example.unimate.controller;

import java.security.Principal;
import java.util.List;

import com.example.unimate.dto.Accounts.*;
import com.example.unimate.model.enums.AccountStatus;
import com.example.unimate.service.StudentService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.*;

// Separate personal profile access, classmate search and admin operations.
@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "bearer")
public class StudentController {
    private final StudentService students;

    // Use the student service for both profile updates and moderation.
    public StudentController(StudentService students) {
        this.students = students;
    }

    // Use the token's subject to load the caller's own profile.
    @GetMapping("/me")
    public Profile me(Principal user) {
        return Profile.from(students.student(user.getName()));
    }

    // Validate the supplied changes before updating the signed-in student.
    @PatchMapping("/me")
    public Profile update(Principal user, @Valid @RequestBody ProfileUpdate input) {
        return students.update(user.getName(), input);
    }

    // Search shared courses and return limited classmate details.
    @GetMapping("/students")
    public List<StudentSummary> search(Principal user, @RequestParam(required = false) String courseId,
                                       @RequestParam(required = false) String skillId, @ParameterObject Pageable page) {
        return students.search(user.getName(), courseId, skillId, page);
    }

    // Let administrators filter student accounts by name and status.
    @GetMapping("/admin/students")
    public List<AdminStudent> students(@RequestParam(required = false) String name,
                                       @RequestParam(required = false) AccountStatus status,
                                       @ParameterObject Pageable page) {
        return students.students(name, status, page);
    }

    // Return the administrative view of one student account.
    @GetMapping("/admin/students/{id}")
    public AdminStudent student(@PathVariable String id) {
        return AdminStudent.from(students.student(id));
    }

    // Suspend or reactivate a student without changing their role.
    @PatchMapping("/admin/students/{id}/status")
    public AdminStudent changeStatus(@PathVariable String id, @Valid @RequestBody StatusChange input) {
        return students.changeStatus(id, input.status());
    }
}
