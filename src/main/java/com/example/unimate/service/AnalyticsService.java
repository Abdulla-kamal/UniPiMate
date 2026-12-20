package com.example.unimate.service;

import java.util.List;

import com.example.unimate.dto.Analytics.*;
import com.example.unimate.model.enums.GroupStatus;
import com.example.unimate.repository.mongodb.AnalyticsQueries;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

@Service
public class AnalyticsService {
    private static final InvitationFilter ALL = new InvitationFilter(null, null, null, null);
    private final AnalyticsQueries queries;
    private final StudentService students;
    private final GroupService groups;
    private final CatalogueService catalogue;

    public AnalyticsService(AnalyticsQueries queries, StudentService students,
                            GroupService groups, CatalogueService catalogue) {
        this.queries = queries;
        this.students = students;
        this.groups = groups;
        this.catalogue = catalogue;
    }

    public Personal personal(String actor) {
        var courses = queries.opportunities(students.student(actor));
        long memberships = courses.stream().filter(course -> course.groupId() != null).count();
        return new Personal(courses, memberships, queries.outcomes(actor, null, ALL));
    }

    public CourseStats course(String actor, String id, int top) {
        students.visibleCourses(actor, id);
        return new CourseStats(id, catalogue.course(id).getName(), overview(id, top));
    }

    public GroupStats group(String actor, String id) {
        var group = groups.ownedGroup(id, actor);
        int members = group.getMemberIds().size();
        int seats = group.getStatus() == GroupStatus.OPEN ? group.getMaxMembers() - members : 0;
        return new GroupStats(id, members, group.getMaxMembers(), seats, queries.outcomes(null, id, ALL));
    }

    public Platform platform(int top) {
        return new Platform(overview(null, top), queries.outcomes(null, null, ALL));
    }

    private Overview overview(String courseId, int top) {
        if (top < 1 || top > 100) throw new ResponseStatusException(BAD_REQUEST, "top must be 1 to 100");
        return new Overview(queries.students(courseId), queries.groups(courseId),
                queries.supply(courseId, top), queries.demand(courseId, top));
    }

    public List<Outcomes> invitations(String actor, InvitationFilter filter) {
        if (filter.from() != null && filter.to() != null && !filter.from().isBefore(filter.to())) {
            throw new ResponseStatusException(BAD_REQUEST, "from must precede to");
        }
        return queries.outcomes(actor, null, filter);
    }
}
