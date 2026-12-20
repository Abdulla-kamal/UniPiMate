package com.example.unimate.controller;

import java.security.Principal;
import java.util.List;

import com.example.unimate.dto.Invitations.*;
import com.example.unimate.model.enums.InvitationStatus;
import com.example.unimate.model.enums.InvitationType;
import com.example.unimate.service.InvitationService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@SecurityRequirement(name = "bearer")
public class InvitationController {
    private final InvitationService invitations;

    public InvitationController(InvitationService invitations) {
        this.invitations = invitations;
    }

    @PostMapping("/groups/{id}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public InvitationView invite(Principal user, @PathVariable String id, @Valid @RequestBody InviteStudent input) {
        return invitations.invite(id, user.getName(), input.studentId());
    }

    @PostMapping("/groups/{id}/join-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public InvitationView request(Principal user, @PathVariable String id) {
        return invitations.request(id, user.getName());
    }

    @GetMapping({"/invitations", "/invitations/history"})
    public List<InvitationView> history(Principal user, @RequestParam(required = false) Direction direction,
                                        @RequestParam(required = false) InvitationType type,
                                        @RequestParam(required = false) InvitationStatus status,
                                        @RequestParam(required = false) String groupId, @ParameterObject Pageable page) {
        return invitations.history(user.getName(), direction, type, status, groupId, page);
    }

    @PostMapping("/invitations/{id}/accept")
    public InvitationView accept(Principal user, @PathVariable String id) {
        return invitations.decide(id, user.getName(), InvitationStatus.ACCEPTED);
    }

    @PostMapping("/invitations/{id}/reject")
    public InvitationView reject(Principal user, @PathVariable String id) {
        return invitations.decide(id, user.getName(), InvitationStatus.REJECTED);
    }

    @PostMapping("/invitations/{id}/cancel")
    public InvitationView cancel(Principal user, @PathVariable String id) {
        return invitations.decide(id, user.getName(), InvitationStatus.CANCELLED);
    }
}
