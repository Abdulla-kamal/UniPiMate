package com.example.unimate.dto;

import java.time.Instant;

import com.example.unimate.model.enums.InvitationStatus;
import com.example.unimate.model.enums.InvitationType;
import com.example.unimate.model.mongodb.Invitation;
import jakarta.validation.constraints.NotBlank;

public class Invitations {
    public enum Direction { SENT, RECEIVED }

    public record InviteStudent(@NotBlank String studentId) {}

    public record InvitationView(String id, String groupId, InvitationType type, InvitationStatus status,
                                 String senderId, String recipientId, Instant createdAt, Instant respondedAt) {
        public static InvitationView from(Invitation item) {
            return new InvitationView(item.getId(), item.getGroupId(), item.getType(), item.getStatus(),
                    item.getSenderId(), item.getRecipientId(), item.getCreatedAt(), item.getRespondedAt());
        }
    }
}
