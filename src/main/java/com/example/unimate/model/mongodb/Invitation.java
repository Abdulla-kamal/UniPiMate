package com.example.unimate.model.mongodb;

import java.time.Instant;
import java.util.Objects;

import com.example.unimate.model.enums.InvitationStatus;
import com.example.unimate.model.enums.InvitationType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.mongodb.core.mapping.Document;

// Keep one history document for each invitation or join request.
@Document("invitations")
public class Invitation extends BaseDocument {
    @NotNull
    private InvitationType type;
    @NotNull
    private InvitationStatus status = InvitationStatus.PENDING;
    @NotBlank
    private String senderId;
    @NotBlank
    private String recipientId;
    @NotBlank
    private String groupId;
    // The candidate is always the prospective member, whichever side sent the message.
    @NotBlank
    private String candidateId;
    private Instant respondedAt;

    // Record both participants and derive a shared key for duplicate checks.
    public Invitation(InvitationType type, String senderId, String recipientId, String groupId) {
        this.type = type;
        this.senderId = senderId;
        this.recipientId = recipientId;
        this.groupId = groupId;
        this.candidateId = type == InvitationType.INVITATION ? recipientId : senderId;
    }

    // Prevent a student from sending an invitation or request to themselves.
    @AssertTrue(message = "The sender and recipient must be different students")
    public boolean isDirectionValid() {
        return !Objects.equals(senderId, recipientId);
    }

    // Resolve a pending interaction only once and record when it happened.
    public void resolve(InvitationStatus decision, Instant when) {
        if (status != InvitationStatus.PENDING || decision == null || decision == InvitationStatus.PENDING) {
            throw new IllegalStateException("Invalid invitation transition");
        }
        respondedAt = Objects.requireNonNull(when);
        status = decision;
    }

    // Expose the participants, status and response time for decisions and history.
    public InvitationType getType() { return type; }
    public InvitationStatus getStatus() { return status; }
    public String getSenderId() { return senderId; }
    public String getRecipientId() { return recipientId; }
    public String getGroupId() { return groupId; }
    public String getCandidateId() { return candidateId; }
    public Instant getRespondedAt() { return respondedAt; }
}
