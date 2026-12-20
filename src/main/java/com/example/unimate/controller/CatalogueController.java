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

@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "bearer")
public class CatalogueController {
    private final CatalogueService catalogue;

    public CatalogueController(CatalogueService catalogue) {
        this.catalogue = catalogue;
    }

    @GetMapping("/courses")
    public List<CourseView> courses(@RequestParam(required = false) String name, @ParameterObject Pageable page) {
        return catalogue.courses(name, page);
    }

    @GetMapping("/skills")
    public List<SkillView> skills(@RequestParam(required = false) String name,
                                  @RequestParam(defaultValue = "en") @Pattern(regexp = "[a-z]{2,3}") String language,
                                  @ParameterObject Pageable page) {
        return catalogue.skills(name, language, page);
    }

    @GetMapping("/courses/{id}")
    public CourseView course(@PathVariable String id) {
        return CourseView.from(catalogue.course(id));
    }

    @GetMapping("/skills/{id}")
    public SkillView skill(@PathVariable String id,
                           @RequestParam(defaultValue = "en") @Pattern(regexp = "[a-z]{2,3}") String language) {
        return SkillView.from(catalogue.skill(id), language);
    }

    @PostMapping("/admin/courses")
    @ResponseStatus(CREATED)
    public CourseView createCourse(@Valid @RequestBody NewCourse input) {
        return catalogue.createCourse(input);
    }

    @PostMapping("/admin/skills")
    @ResponseStatus(CREATED)
    public SkillView createSkill(@Valid @RequestBody NewSkill input) {
        return catalogue.createSkill(input);
    }

    @PatchMapping("/admin/courses/{id}")
    public CourseView updateCourse(@PathVariable String id, @Valid @RequestBody CourseEdit input) {
        return catalogue.updateCourse(id, input);
    }

    @PatchMapping("/admin/skills/{id}")
    public SkillView updateSkill(@PathVariable String id, @Valid @RequestBody SkillEdit input) {
        return catalogue.updateSkill(id, input);
    }

    @DeleteMapping("/admin/courses/{id}")
    @ResponseStatus(NO_CONTENT)
    public void deleteCourse(@PathVariable String id) {
        catalogue.deleteCourse(id);
    }

    @DeleteMapping("/admin/skills/{id}")
    @ResponseStatus(NO_CONTENT)
    public void deleteSkill(@PathVariable String id) {
        catalogue.deleteSkill(id);
    }
}
