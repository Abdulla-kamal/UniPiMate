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

@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "bearer")
public class StudentController {
    private final StudentService students;

    public StudentController(StudentService students) {
        this.students = students;
    }

    @GetMapping("/me")
    public Profile me(Principal user) {
        return Profile.from(students.student(user.getName()));
    }

    @PatchMapping("/me")
    public Profile update(Principal user, @Valid @RequestBody ProfileUpdate input) {
        return students.update(user.getName(), input);
    }

    @GetMapping("/students")
    public List<StudentSummary> search(Principal user, @RequestParam(required = false) String courseId,
                                       @RequestParam(required = false) String skillId, @ParameterObject Pageable page) {
        return students.search(user.getName(), courseId, skillId, page);
    }

    @GetMapping("/admin/students")
    public List<AdminStudent> students(@RequestParam(required = false) String name,
                                       @RequestParam(required = false) AccountStatus status,
                                       @ParameterObject Pageable page) {
        return students.students(name, status, page);
    }

    @GetMapping("/admin/students/{id}")
    public AdminStudent student(@PathVariable String id) {
        return AdminStudent.from(students.student(id));
    }

    @PatchMapping("/admin/students/{id}/status")
    public AdminStudent changeStatus(@PathVariable String id, @Valid @RequestBody StatusChange input) {
        return students.changeStatus(id, input.status());
    }
}
