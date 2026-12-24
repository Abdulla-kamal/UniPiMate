package com.example.unimate.service;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import com.example.unimate.dto.Invitations.*;
import com.example.unimate.model.enums.*;
import com.example.unimate.model.mongodb.Invitation;
import com.example.unimate.model.mongodb.ProjectGroup;
import com.example.unimate.repository.mongodb.InvitationRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static org.springframework.http.HttpStatus.*;

// Handle invitations and join requests using one decision workflow.
@Service
public class InvitationService {
    private final InvitationRepository invitations;
    private final GroupService groups;
    private final StudentService students;
    private final ReferenceChecks references;
    private final MongoTemplate mongo;

    // Use the team and student services to check both parties before changing membership.
    public InvitationService(InvitationRepository invitations, GroupService groups, StudentService students,
                             ReferenceChecks references, MongoTemplate mongo) {
        this.invitations = invitations;
        this.groups = groups;
        this.students = students;
        this.references = references;
        this.mongo = mongo;
    }

    // The owner invites a student. The student decides.
    @Transactional("mongoTransactionManager")
    public InvitationView invite(String groupId, String ownerId, String studentId) {
        var group = groups.ownedGroup(groupId, ownerId);
        return send(group, new Invitation(InvitationType.INVITATION, ownerId, studentId, groupId));
    }

    // A student asks to join. The team owner decides.
    @Transactional("mongoTransactionManager")
    public InvitationView request(String groupId, String studentId) {
        var group = groups.group(groupId);
        return send(group, new Invitation(InvitationType.JOIN_REQUEST, studentId, group.getOwnerId(), groupId));
    }

    // Check eligibility before recording a pending interaction. No seat is reserved.
    private InvitationView send(ProjectGroup group, Invitation item) {
        checkEligibility(group, item.getCandidateId());
        // A concurrent close or archive must not leave a new pending request behind.
        references.require(ProjectGroup.class, Set.of(group.getId()));
        return InvitationView.from(invitations.insert(item));
    }

    // The team needs space and both people must still qualify for this course.
    private void checkEligibility(ProjectGroup group, String candidateId) {
        if (group.getStatus() != GroupStatus.OPEN || group.isFull()) {
            throw new ResponseStatusException(CONFLICT, "Group is closed or full");
        }
        if (group.getOwnerId().equals(candidateId)) {
            throw new ResponseStatusException(CONFLICT, "Owner is already a member");
        }
        // The owner already belongs to this team. Only the candidate needs a free membership.
        students.requireEligibleStudent(group.getOwnerId(), group.getCourseId());
        groups.requireAvailableStudent(candidateId, group.getCourseId());
    }

    // Commit the decision, any new membership and its graph event together.
    @Transactional("mongoTransactionManager")
    public InvitationView decide(String id, String actor, InvitationStatus decision) {
        var item = invitations.findById(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Invitation not found"));
        // Only the sender can withdraw. Only the recipient can accept or reject.
        String allowed = decision == InvitationStatus.CANCELLED ? item.getSenderId() : item.getRecipientId();
        if (!allowed.equals(actor)) {
            throw new ResponseStatusException(FORBIDDEN, "Not your decision");
        }
        // A client may retry after losing the response to a successful acceptance.
        if (decision == InvitationStatus.ACCEPTED && item.getStatus() == decision) {
            return InvitationView.from(item);
        }
        // Once resolved, every other change conflicts with the recorded decision.
        if (item.getStatus() != InvitationStatus.PENDING) {
            throw new ResponseStatusException(CONFLICT, "Already resolved");
        }
        // Only acceptance changes the team. All decisions record a response time.
        if (decision == InvitationStatus.ACCEPTED) addMember(item);
        item.resolve(decision, Instant.now());
        return InvitationView.from(invitations.save(item));
    }

    // Recheck ownership and eligibility because the team may have changed since sending.
    private void addMember(Invitation item) {
        var group = groups.group(item.getGroupId());
        // The owner is the sender of an invitation or the recipient of a join request.
        String owner = item.getType() == InvitationType.INVITATION ? item.getSenderId() : item.getRecipientId();
        if (!group.getOwnerId().equals(owner)) {
            throw new ResponseStatusException(CONFLICT, "Owner changed");
        }
        checkEligibility(group, item.getCandidateId());
        group.addMember(item.getCandidateId());
        // Saving the team also queues the graph update for its new membership.
        groups.save(group);
    }

    // Read history from MongoDB, including resolved and cancelled interactions.
    public List<InvitationView> history(String actor, Direction direction, InvitationType type,
                                        InvitationStatus status, String groupId, Pageable page) {
        Criteria sent = where("senderId").is(actor);
        Criteria received = where("recipientId").is(actor);
        Criteria filter;
        // Without a direction, include both the student's inbox and sent items.
        if (direction == Direction.SENT) filter = sent;
        else if (direction == Direction.RECEIVED) filter = received;
        else filter = new Criteria().orOperator(sent, received);

        // Narrow the caller's own history before returning the most recent page.
        if (type != null) filter.and("type").is(type);
        if (status != null) filter.and("status").is(status);
        if (groupId != null) filter.and("groupId").is(groupId);
        var recent = query(filter).with(Sort.by(Sort.Direction.DESC, "createdAt"));
        return mongo.find(Lists.page(recent, page), Invitation.class).stream().map(InvitationView::from).toList();
    }
}
