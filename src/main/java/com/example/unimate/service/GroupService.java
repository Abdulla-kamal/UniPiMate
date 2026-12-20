package com.example.unimate.service;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import com.example.unimate.dto.Groups.*;
import com.example.unimate.model.enums.*;
import com.example.unimate.model.mongodb.*;
import com.example.unimate.repository.mongodb.ProjectGroupRepository;
import com.example.unimate.synchronization.SyncEvents;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static com.example.unimate.model.enums.AggregateType.PROJECT_GROUP;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static org.springframework.http.HttpStatus.*;

@Service
public class GroupService {
    private final ProjectGroupRepository groups;
    private final StudentService students;
    private final ReferenceChecks references;
    private final SyncEvents events;
    private final MongoTemplate mongo;

    public GroupService(ProjectGroupRepository groups, StudentService students,
                        ReferenceChecks references, SyncEvents events, MongoTemplate mongo) {
        this.groups = groups;
        this.students = students;
        this.references = references;
        this.events = events;
        this.mongo = mongo;
    }

    ProjectGroup group(String id) {
        return groups.findById(id).filter(g -> g.getStatus() != GroupStatus.ARCHIVED)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Group not found"));
    }

    ProjectGroup ownedGroup(String id, String actor) {
        ProjectGroup group = group(id);
        if (!group.getOwnerId().equals(actor)) {
            throw new ResponseStatusException(FORBIDDEN, "Only the owner can manage this group");
        }
        return group;
    }

    public GroupView view(String id, String actor) {
        ProjectGroup group = group(id);
        students.visibleCourses(actor, group.getCourseId());
        return GroupView.from(group);
    }

    public List<GroupView> search(String actor, String courseId, GroupStatus status, Pageable page) {
        var filter = where("courseId").in(students.visibleCourses(actor, courseId));
        if (status == GroupStatus.ARCHIVED) return List.of();
        if (status == null) filter.and("status").ne(GroupStatus.ARCHIVED);
        else filter.and("status").is(status);
        return findGroups(query(filter), page);
    }

    public List<GroupView> mine(String actor, Pageable page) {
        var filter = where("memberIds").is(actor).and("status").ne(GroupStatus.ARCHIVED);
        return findGroups(query(filter), page);
    }

    public List<GroupView> all(GroupStatus status, Pageable page) {
        var filter = new Query();
        if (status != null) filter.addCriteria(where("status").is(status));
        return findGroups(filter, page);
    }

    private List<GroupView> findGroups(Query filter, Pageable page) {
        return mongo.find(Lists.page(filter, page), ProjectGroup.class).stream()
                .map(GroupView::from).toList();
    }

    void requireAvailableStudent(String studentId, String courseId) {
        students.requireEligibleStudent(studentId, courseId);
        var membership = where("courseId").is(courseId).and("memberIds").is(studentId)
                .and("status").ne(GroupStatus.ARCHIVED);
        if (mongo.exists(query(membership), ProjectGroup.class)) {
            throw new ResponseStatusException(CONFLICT, "Student already belongs to a group for this course");
        }
    }

    GroupView save(ProjectGroup group) {
        events.changed(PROJECT_GROUP, groups.save(group));
        return GroupView.from(group);
    }

    @Transactional("mongoTransactionManager")
    public GroupView create(String actor, NewGroup input) {
        references.require(Course.class, Set.of(input.courseId()));
        references.require(Skill.class, input.requiredSkillIds());
        requireAvailableStudent(actor, input.courseId());
        return save(new ProjectGroup(input.name().strip(), input.description(), input.courseId(),
                actor, input.maxMembers(), input.requiredSkillIds()));
    }

    @Transactional("mongoTransactionManager")
    public GroupView edit(String id, String actor, GroupEdit input) {
        var group = ownedGroup(id, actor);
        if (input.maxMembers() != null && input.maxMembers() < group.getMemberIds().size()) {
            throw new ResponseStatusException(CONFLICT, "Capacity cannot be smaller than the current team");
        }
        if (input.requiredSkillIds() != null) references.require(Skill.class, input.requiredSkillIds());
        group.edit(input.name(), input.description(), input.maxMembers(), input.requiredSkillIds());
        return save(group);
    }

    @Transactional("mongoTransactionManager")
    public GroupView removeMember(String id, String actor, String studentId) {
        var group = ownedGroup(id, actor);
        if (actor.equals(studentId)) throw new ResponseStatusException(CONFLICT, "Cannot remove the owner");
        if (!group.removeMember(studentId)) throw new ResponseStatusException(NOT_FOUND, "Member not found");
        return save(group);
    }

    @Transactional("mongoTransactionManager")
    public GroupView close(String id, String actor) {
        return closeGroup(ownedGroup(id, actor));
    }

    @Transactional("mongoTransactionManager")
    public GroupView moderate(String id) {
        return closeGroup(group(id));
    }

    private GroupView closeGroup(ProjectGroup group) {
        group.close();
        cancelPending(group.getId());
        return save(group);
    }

    @Transactional("mongoTransactionManager")
    public void archive(String id, String actor) {
        var group = ownedGroup(id, actor);
        group.archive();
        cancelPending(id);
        groups.save(group);
        events.archived(group);
    }

    private void cancelPending(String groupId) {
        var pending = where("groupId").is(groupId).and("status").is(InvitationStatus.PENDING);
        Instant now = Instant.now();
        var cancel = new Update().set("status", InvitationStatus.CANCELLED)
                .set("respondedAt", now).set("updatedAt", now);
        mongo.updateMulti(query(pending), cancel, Invitation.class);
    }
}
