package com.example.unimate.model.mongodb;

import java.time.Instant;
import java.util.Objects;

import com.example.unimate.model.enums.InvitationStatus;
import com.example.unimate.model.enums.InvitationType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.mongodb.core.mapping.Document;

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
    @NotBlank
    private String candidateId;
    private Instant respondedAt;

    public Invitation(InvitationType type, String senderId, String recipientId, String groupId) {
        this.type = type;
        this.senderId = senderId;
        this.recipientId = recipientId;
        this.groupId = groupId;
        this.candidateId = type == InvitationType.INVITATION ? recipientId : senderId;
    }

    @AssertTrue(message = "The sender and recipient must be different students")
    public boolean isDirectionValid() {
        return !Objects.equals(senderId, recipientId);
    }

    public void resolve(InvitationStatus decision, Instant when) {
        if (status != InvitationStatus.PENDING || decision == null || decision == InvitationStatus.PENDING) {
            throw new IllegalStateException("Invalid invitation transition");
        }
        respondedAt = Objects.requireNonNull(when);
        status = decision;
    }

    public InvitationType getType() { return type; }
    public InvitationStatus getStatus() { return status; }
    public String getSenderId() { return senderId; }
    public String getRecipientId() { return recipientId; }
    public String getGroupId() { return groupId; }
    public String getCandidateId() { return candidateId; }
    public Instant getRespondedAt() { return respondedAt; }
}
