package com.example.unimate.controller;

import java.security.Principal;
import java.util.List;

import com.example.unimate.dto.Groups.*;
import com.example.unimate.model.enums.GroupStatus;
import com.example.unimate.service.GroupService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.web.bind.annotation.*;

import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "bearer")
public class GroupController {
    private final GroupService groups;

    public GroupController(GroupService groups) {
        this.groups = groups;
    }

    @PostMapping("/groups")
    @ResponseStatus(CREATED)
    public GroupView create(Principal user, @Valid @RequestBody NewGroup input) {
        return groups.create(user.getName(), input);
    }

    @GetMapping("/groups")
    public List<GroupView> search(Principal user, @RequestParam(required = false) String courseId,
                                  @RequestParam(required = false) GroupStatus status, @ParameterObject Pageable page) {
        return groups.search(user.getName(), courseId, status, page);
    }

    @GetMapping("/me/groups")
    public List<GroupView> mine(Principal user, @ParameterObject Pageable page) {
        return groups.mine(user.getName(), page);
    }

    @GetMapping("/groups/{id}")
    public GroupView view(Principal user, @PathVariable String id) {
        return groups.view(id, user.getName());
    }

    @PatchMapping("/groups/{id}")
    public GroupView edit(Principal user, @PathVariable String id, @Valid @RequestBody GroupEdit input) {
        return groups.edit(id, user.getName(), input);
    }

    @DeleteMapping("/groups/{id}/members/{studentId}")
    public GroupView removeMember(Principal user, @PathVariable String id, @PathVariable String studentId) {
        return groups.removeMember(id, user.getName(), studentId);
    }

    @PostMapping("/groups/{id}/close")
    public GroupView close(Principal user, @PathVariable String id) {
        return groups.close(id, user.getName());
    }

    @DeleteMapping("/groups/{id}")
    @ResponseStatus(NO_CONTENT)
    public void archive(Principal user, @PathVariable String id) {
        groups.archive(id, user.getName());
    }

    @GetMapping("/admin/groups")
    public List<GroupView> all(@RequestParam(required = false) GroupStatus status, @ParameterObject Pageable page) {
        return groups.all(status, page);
    }

    @PostMapping("/admin/groups/{id}/close")
    public GroupView moderate(@PathVariable String id) {
        return groups.moderate(id);
    }
}
