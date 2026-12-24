package com.example.unimate.dto;

import java.time.Instant;

import com.example.unimate.model.enums.InvitationStatus;
import com.example.unimate.model.enums.InvitationType;
import com.example.unimate.model.mongodb.Invitation;
import jakarta.validation.constraints.NotBlank;

// Define request and response data shared by invitations and join requests.
public class Invitations {
    // Interpret direction from the signed-in student's point of view.
    public enum Direction { SENT, RECEIVED }

    // The owner supplies the candidate ID. The URL identifies the team.
    public record InviteStudent(@NotBlank String studentId) {}

    // Include both participants and timestamps so the same view supports history.
    public record InvitationView(String id, String groupId, InvitationType type, InvitationStatus status,
                                 String senderId, String recipientId, Instant createdAt, Instant respondedAt) {
        // Return the recorded decision without exposing the internal uniqueness key.
        public static InvitationView from(Invitation item) {
            return new InvitationView(item.getId(), item.getGroupId(), item.getType(), item.getStatus(),
                    item.getSenderId(), item.getRecipientId(), item.getCreatedAt(), item.getRespondedAt());
        }
    }
}
