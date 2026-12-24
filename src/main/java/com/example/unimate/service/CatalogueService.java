package com.example.unimate.service;

import java.util.List;
import java.util.regex.Pattern;

import com.example.unimate.dto.Catalogue.*;
import com.example.unimate.model.mongodb.*;
import com.example.unimate.repository.mongodb.CourseRepository;
import com.example.unimate.repository.mongodb.SkillRepository;
import com.example.unimate.synchronization.SyncEvents;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static com.example.unimate.model.enums.AggregateType.*;
import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static org.springframework.http.HttpStatus.*;

// Search the catalogue and keep graph updates paired with catalogue edits.
@Service
public class CatalogueService {
    private final CourseRepository courses;
    private final SkillRepository skills;
    private final MongoTemplate mongo;
    private final SyncEvents events;

    // Use repositories for individual records and MongoTemplate for filtered searches.
    public CatalogueService(CourseRepository courses, SkillRepository skills, MongoTemplate mongo, SyncEvents events) {
        this.courses = courses;
        this.skills = skills;
        this.mongo = mongo;
        this.events = events;
    }

    // Treat search text literally and sort matching courses by name.
    private Query search(String name, Pageable page) {
        Query filter = new Query();
        if (name != null && !name.isBlank()) {
            filter.addCriteria(where("name").regex(Pattern.quote(name.strip()), "i"));
        }
        return Lists.page(filter.with(Sort.by("name")), page);
    }

    // Return one page of courses in the API format.
    public List<CourseView> courses(String name, Pageable page) {
        return mongo.find(search(name, page), Course.class).stream().map(CourseView::from).toList();
    }

    // Search the original skill and the requested translation, including aliases.
    public List<SkillView> skills(String name, String language, Pageable page) {
        String prefix = "translations." + language + ".";
        Query filter = new Query();
        if (name != null && !name.isBlank()) {
            String term = Pattern.quote(name.strip());
            filter.addCriteria(new Criteria().orOperator(
                    where("name").regex(term, "i"), where("description").regex(term, "i"),
                    where(prefix + "name").regex(term, "i"), where(prefix + "aliases").regex(term, "i"),
                    where(prefix + "description").regex(term, "i")));
        }
        // Fetch just the requested language to keep multilingual responses small.
        filter.fields().include("name", "sourceId", "description", "classification", "translations." + language);
        filter.with(Sort.by("name"));
        return mongo.find(Lists.page(filter, page), Skill.class).stream()
                .map(skill -> SkillView.from(skill, language)).toList();
    }

    // Resolve a course ID or report a missing course.
    public Course course(String id) {
        return courses.findById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Course not found"));
    }

    // Resolve a skill ID or report a missing skill.
    public Skill skill(String id) {
        return skills.findById(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Skill not found"));
    }

    // Insert the course and queue its Neo4j node in one transaction.
    @Transactional("mongoTransactionManager")
    public CourseView createCourse(NewCourse input) {
        var course = courses.insert(new Course(input.code().strip(), input.academicYear().strip(),
                input.name().strip(), input.description()));
        events.changed(COURSE, course);
        return CourseView.from(course);
    }

    // Insert the skill and queue its Neo4j node in one transaction.
    @Transactional("mongoTransactionManager")
    public SkillView createSkill(NewSkill input) {
        var skill = skills.insert(new Skill(input.sourceId().strip(), input.name().strip(),
                input.description(), input.classification()));
        events.changed(SKILL, skill);
        return SkillView.from(skill);
    }

    // Change only the supplied course fields and queue the saved version.
    @Transactional("mongoTransactionManager")
    public CourseView updateCourse(String id, CourseEdit input) {
        Course course = course(id);
        if (input.name() != null) course.rename(input.name());
        if (input.description() != null) course.setDescription(input.description());
        events.changed(COURSE, courses.save(course));
        return CourseView.from(course);
    }

    // Apply the skill edits and queue the saved version for matching.
    @Transactional("mongoTransactionManager")
    public SkillView updateSkill(String id, SkillEdit input) {
        Skill skill = skill(id);
        skill.edit(input.name(), input.description(), input.classification());
        events.changed(SKILL, skills.save(skill));
        return SkillView.from(skill);
    }

    // Delete an unused course and queue removal of its graph node.
    @Transactional("mongoTransactionManager")
    public void deleteCourse(String id) {
        Course course = course(id);
        checkUnused(id, "courseIds", "courseId");
        courses.delete(course);
        events.deleted(COURSE, course);
    }

    // Delete an unused skill and queue removal of its graph node.
    @Transactional("mongoTransactionManager")
    public void deleteSkill(String id) {
        Skill skill = skill(id);
        checkUnused(id, "skillIds", "requiredSkillIds");
        skills.delete(skill);
        events.deleted(SKILL, skill);
    }

    // Protect references in student profiles and all teams, including archived ones.
    private void checkUnused(String id, String profileField, String groupField) {
        if (mongo.exists(query(where(profileField).is(id)), User.class)
                || mongo.exists(query(where(groupField).is(id)), ProjectGroup.class)) {
            throw new ResponseStatusException(CONFLICT, "Catalogue entry is still referenced");
        }
    }
}
