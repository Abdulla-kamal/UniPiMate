package com.example.unimate.controller;

import java.util.List;

import com.example.unimate.dto.Catalogue.*;
import com.example.unimate.service.CatalogueService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.*;

import static org.springframework.http.HttpStatus.*;

// Students and admins can browse the catalogue. Only admins can change it.
@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "bearer")
public class CatalogueController {
    private final CatalogueService catalogue;

    // Use one catalogue service for student searches and admin edits.
    public CatalogueController(CatalogueService catalogue) {
        this.catalogue = catalogue;
    }

    // Search course names or browse one page when the name is omitted.
    @GetMapping("/courses")
    public List<CourseView> courses(@RequestParam(required = false) String name, @ParameterObject Pageable page) {
        return catalogue.courses(name, page);
    }

    // Search skill descriptions and aliases in the requested language, defaulting to English.
    @GetMapping("/skills")
    public List<SkillView> skills(@RequestParam(required = false) String name,
                                  @RequestParam(defaultValue = "en") @Pattern(regexp = "[a-z]{2,3}") String language,
                                  @ParameterObject Pageable page) {
        return catalogue.skills(name, language, page);
    }

    // Look up a single course by its internal ID.
    @GetMapping("/courses/{id}")
    public CourseView course(@PathVariable String id) {
        return CourseView.from(catalogue.course(id));
    }

    // Return one skill with the requested translation when available.
    @GetMapping("/skills/{id}")
    public SkillView skill(@PathVariable String id,
                           @RequestParam(defaultValue = "en") @Pattern(regexp = "[a-z]{2,3}") String language) {
        return SkillView.from(catalogue.skill(id), language);
    }

    // Validate the course code and year before adding the course.
    @PostMapping("/admin/courses")
    @ResponseStatus(CREATED)
    public CourseView createCourse(@Valid @RequestBody NewCourse input) {
        return catalogue.createCourse(input);
    }

    // Add a skill identified by its external source ID.
    @PostMapping("/admin/skills")
    @ResponseStatus(CREATED)
    public SkillView createSkill(@Valid @RequestBody NewSkill input) {
        return catalogue.createSkill(input);
    }

    // Edit course details while keeping the course code and year.
    @PatchMapping("/admin/courses/{id}")
    public CourseView updateCourse(@PathVariable String id, @Valid @RequestBody CourseEdit input) {
        return catalogue.updateCourse(id, input);
    }

    // Change skill details while keeping the original source ID.
    @PatchMapping("/admin/skills/{id}")
    public SkillView updateSkill(@PathVariable String id, @Valid @RequestBody SkillEdit input) {
        return catalogue.updateSkill(id, input);
    }

    // Delete an unreferenced course and return HTTP 204 without a body.
    @DeleteMapping("/admin/courses/{id}")
    @ResponseStatus(NO_CONTENT)
    public void deleteCourse(@PathVariable String id) {
        catalogue.deleteCourse(id);
    }

    // Remove a skill only when no profile or team still refers to it.
    @DeleteMapping("/admin/skills/{id}")
    @ResponseStatus(NO_CONTENT)
    public void deleteSkill(@PathVariable String id) {
        catalogue.deleteSkill(id);
    }
}
