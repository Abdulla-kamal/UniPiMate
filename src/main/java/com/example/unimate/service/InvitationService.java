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

@Service
public class InvitationService {
    private final InvitationRepository invitations;
    private final GroupService groups;
    private final StudentService students;
    private final ReferenceChecks references;
    private final MongoTemplate mongo;

    public InvitationService(InvitationRepository invitations, GroupService groups, StudentService students,
                             ReferenceChecks references, MongoTemplate mongo) {
        this.invitations = invitations;
        this.groups = groups;
        this.students = students;
        this.references = references;
        this.mongo = mongo;
    }

    @Transactional("mongoTransactionManager")
    public InvitationView invite(String groupId, String ownerId, String studentId) {
        var group = groups.ownedGroup(groupId, ownerId);
        return send(group, new Invitation(InvitationType.INVITATION, ownerId, studentId, groupId));
    }

    @Transactional("mongoTransactionManager")
    public InvitationView request(String groupId, String studentId) {
        var group = groups.group(groupId);
        return send(group, new Invitation(InvitationType.JOIN_REQUEST, studentId, group.getOwnerId(), groupId));
    }

    private InvitationView send(ProjectGroup group, Invitation item) {
        checkEligibility(group, item.getCandidateId());
        // A concurrent close or archive must not leave a new pending request behind.
        references.require(ProjectGroup.class, Set.of(group.getId()));
        return InvitationView.from(invitations.insert(item));
    }

    private void checkEligibility(ProjectGroup group, String candidateId) {
        if (group.getStatus() != GroupStatus.OPEN || group.isFull()) {
            throw new ResponseStatusException(CONFLICT, "Group is closed or full");
        }
        if (group.getOwnerId().equals(candidateId)) {
            throw new ResponseStatusException(CONFLICT, "Owner is already a member");
        }
        students.requireEligibleStudent(group.getOwnerId(), group.getCourseId());
        groups.requireAvailableStudent(candidateId, group.getCourseId());
    }

    @Transactional("mongoTransactionManager")
    public InvitationView decide(String id, String actor, InvitationStatus decision) {
        var item = invitations.findById(id)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Invitation not found"));
        String allowed = decision == InvitationStatus.CANCELLED ? item.getSenderId() : item.getRecipientId();
        if (!allowed.equals(actor)) {
            throw new ResponseStatusException(FORBIDDEN, "Not your decision");
        }
        // A client may retry after losing the response to a successful acceptance.
        if (decision == InvitationStatus.ACCEPTED && item.getStatus() == decision) {
            return InvitationView.from(item);
        }
        if (item.getStatus() != InvitationStatus.PENDING) {
            throw new ResponseStatusException(CONFLICT, "Already resolved");
        }
        if (decision == InvitationStatus.ACCEPTED) addMember(item);
        item.resolve(decision, Instant.now());
        return InvitationView.from(invitations.save(item));
    }

    private void addMember(Invitation item) {
        var group = groups.group(item.getGroupId());
        String owner = item.getType() == InvitationType.INVITATION ? item.getSenderId() : item.getRecipientId();
        if (!group.getOwnerId().equals(owner)) {
            throw new ResponseStatusException(CONFLICT, "Owner changed");
        }
        checkEligibility(group, item.getCandidateId());
        group.addMember(item.getCandidateId());
        groups.save(group);
    }

    public List<InvitationView> history(String actor, Direction direction, InvitationType type,
                                        InvitationStatus status, String groupId, Pageable page) {
        Criteria sent = where("senderId").is(actor);
        Criteria received = where("recipientId").is(actor);
        Criteria filter;
        if (direction == Direction.SENT) filter = sent;
        else if (direction == Direction.RECEIVED) filter = received;
        else filter = new Criteria().orOperator(sent, received);

        if (type != null) filter.and("type").is(type);
        if (status != null) filter.and("status").is(status);
        if (groupId != null) filter.and("groupId").is(groupId);
        var recent = query(filter).with(Sort.by(Sort.Direction.DESC, "createdAt"));
        return mongo.find(Lists.page(recent, page), Invitation.class).stream().map(InvitationView::from).toList();
    }
}
