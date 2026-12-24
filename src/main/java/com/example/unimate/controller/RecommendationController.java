package com.example.unimate.controller;

import java.security.Principal;
import java.util.List;

import com.example.unimate.dto.Recommendations.Recommendation;
import com.example.unimate.dto.Recommendations.SkillGap;
import com.example.unimate.service.RecommendationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.*;

// Expose the three graph queries through authenticated student routes.
@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "bearer")
public class RecommendationController {
    private final RecommendationService recommendations;

    // Delegate graph ranking and MongoDB verification to one service.
    public RecommendationController(RecommendationService recommendations) {
        this.recommendations = recommendations;
    }

    // Q1. Give the owner a ranked page of candidates for this team.
    @GetMapping("/groups/{id}/recommendations/students")
    @Operation(summary = "Rank eligible students for a group you own")
    public List<Recommendation> students(@PathVariable String id, Principal user, @ParameterObject Pageable page) {
        return recommendations.students(id, user.getName(), page);
    }

    // Q2. Find teams where the current student can contribute.
    @GetMapping("/recommendations/groups")
    @Operation(summary = "Rank open groups in your courses by the missing skills you cover")
    public List<Recommendation> groups(Principal user, @ParameterObject Pageable page) {
        return recommendations.groups(user.getName(), page);
    }

    // Q3. Show the owner which requirements current members already cover.
    @GetMapping("/groups/{id}/skill-gaps")
    @Operation(summary = "See which required skills your group covers")
    public SkillGap skillGaps(@PathVariable String id, Principal user) {
        return recommendations.skillGaps(id, user.getName());
    }
}
