package com.example.unimate.repository.neo4j;

import java.util.Set;

import com.example.unimate.model.neo4j.ProjectGroupNode;
import org.springframework.data.neo4j.repository.Neo4jRepository;
import org.springframework.data.neo4j.repository.query.Query;

// Synchronize the team's MEMBER_OF links with its MongoDB roster.
public interface ProjectGroupNodeRepository extends Neo4jRepository<ProjectGroupNode, String> {
    /** Leave the graph unchanged if the group or any dependency has not arrived yet. */
    @Query("""
            MATCH (g:ProjectGroup {groupId: $groupId})
            UNWIND $memberIds AS memberId
            MATCH (s:Student {studentId: memberId})
            WITH g, collect(s) AS members
            WHERE size(members) = size($memberIds)
            OPTIONAL MATCH (old:Student)-[r:MEMBER_OF]->(g)
            WHERE NOT old IN members
            DELETE r
            WITH DISTINCT g, members
            FOREACH (s IN members | MERGE (s)-[:MEMBER_OF]->(g))
            RETURN count(g) > 0
            """)
    boolean replaceMembers(String groupId, Set<String> memberIds);
}
