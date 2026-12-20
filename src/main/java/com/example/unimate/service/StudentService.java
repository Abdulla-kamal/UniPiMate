package com.example.unimate.service;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import com.example.unimate.dto.Accounts.*;
import com.example.unimate.model.enums.*;
import com.example.unimate.model.mongodb.*;
import com.example.unimate.repository.mongodb.UserRepository;
import com.example.unimate.synchronization.SyncEvents;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static org.springframework.http.HttpStatus.*;

@Service
public class StudentService {
    private final UserRepository users;
    private final MongoTemplate mongo;
    private final ReferenceChecks references;
    private final SyncEvents events;

    public StudentService(UserRepository users, MongoTemplate mongo, ReferenceChecks references, SyncEvents events) {
        this.users = users;
        this.mongo = mongo;
        this.references = references;
        this.events = events;
    }

    public Student student(String id) {
        var user = users.findById(id).orElse(null);
        if (user instanceof Student student) return student;
        throw new ResponseStatusException(NOT_FOUND, "Student not found");
    }

    Set<String> visibleCourses(String id, String courseId) {
        Set<String> enrolled = student(id).getCourseIds();
        if (courseId == null) return enrolled;
        if (!enrolled.contains(courseId)) {
            throw new ResponseStatusException(FORBIDDEN, "Select a course you are enrolled in");
        }
        return Set.of(courseId);
    }

    void requireEligibleStudent(String id, String courseId) {
        Student student = student(id);
        if (student.getStatus() != AccountStatus.ACTIVE || !student.isProfileComplete()
                || !student.getCourseIds().contains(courseId)) {
            throw new ResponseStatusException(CONFLICT, "An active, complete profile and course enrollment are required");
        }
        references.require(User.class, Set.of(id));
    }

    @Transactional("mongoTransactionManager")
    public Profile update(String id, ProfileUpdate input) {
        Student student = student(id);
        if (input.name() != null) student.rename(input.name());
        if (input.courseIds() != null) {
            references.require(Course.class, input.courseIds());
            var invalid = where("memberIds").is(id).and("status").ne(GroupStatus.ARCHIVED)
                    .and("courseId").nin(input.courseIds());
            if (mongo.exists(query(invalid), ProjectGroup.class)) {
                throw new ResponseStatusException(CONFLICT, "Cannot remove a course while in a group for it");
            }
        }
        if (input.skillIds() != null) references.require(Skill.class, input.skillIds());
        student.updateProfile(
                input.courseIds() == null ? student.getCourseIds() : input.courseIds(),
                input.skillIds() == null ? student.getSkillIds() : input.skillIds(),
                input.languages() == null ? student.getLanguages() : input.languages(),
                input.availability() == null ? student.getAvailability() : input.availability());
        events.changed(AggregateType.STUDENT, users.save(student));
        return Profile.from(student);
    }

    public List<StudentSummary> search(String id, String courseId, String skillId, Pageable page) {
        Set<String> courses = visibleCourses(id, courseId);
        var filter = where("role").is(Role.STUDENT).and("status").is(AccountStatus.ACTIVE)
                .and("_id").ne(id).and("courseIds").in(courses)
                .and("languages.0").exists(true).and("skillIds.0").exists(true);
        if (skillId != null) filter.and("skillIds").is(skillId);
        return mongo.find(Lists.page(query(filter), page), Student.class).stream()
                .map(StudentSummary::from).toList();
    }

    public List<AdminStudent> students(String name, AccountStatus status, Pageable page) {
        var filter = where("role").is(Role.STUDENT);
        if (name != null) filter.and("name").regex(Pattern.quote(name.strip()), "i");
        if (status != null) filter.and("status").is(status);
        return mongo.find(Lists.page(query(filter), page), Student.class).stream()
                .map(AdminStudent::from).toList();
    }

    @Transactional("mongoTransactionManager")
    public AdminStudent changeStatus(String id, AccountStatus status) {
        Student student = student(id);
        student.setStatus(status);
        events.changed(AggregateType.STUDENT, users.save(student));
        return AdminStudent.from(student);
    }
}
