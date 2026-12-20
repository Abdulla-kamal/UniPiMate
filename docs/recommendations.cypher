// Run each statement separately. Bind id to a group ID for Q1 and Q3, a student ID for Q2.
// Q1 and Q2 also require integer offset and limit, for example 0 and 20.

// Q1 STUDENTS
MATCH (g:ProjectGroup {groupId: $id})-[:FOR_COURSE]->(c:Course)<-[:ENROLLED_IN]-(s:Student)
WHERE g.status = 'OPEN' AND s.status = 'ACTIVE' AND s.profileComplete
  AND NOT EXISTS { MATCH (s)-[:MEMBER_OF]->(:ProjectGroup)-[:FOR_COURSE]->(c) }
MATCH (m:Student)-[:MEMBER_OF]->(g)
WITH s, g, collect(DISTINCT m) AS members
WHERE size(members) < g.maxMembers
MATCH (g)-[:NEEDS_SKILL]->(k:Skill)
WITH s, g, members, collect(DISTINCT k) AS required
WITH s, g, members, [k IN required WHERE NOT EXISTS {
    MATCH (g)<-[:MEMBER_OF]-(:Student)-[:HAS_SKILL]->(k)
}] AS missing
WITH s, g, members, missing, [k IN missing WHERE EXISTS {
    MATCH (s)-[:HAS_SKILL]->(k)
}] AS matched
WHERE size(missing) = 0 OR size(matched) > 0
RETURN s.studentId AS studentId, s.sourceVersion AS studentVersion,
       g.groupId AS groupId, g.sourceVersion AS groupVersion,
       [m IN members | [m.studentId, m.sourceVersion]] AS members,
       [k IN missing | k.skillId] AS missing, [k IN matched | k.skillId] AS matched,
       CASE WHEN size(missing) > 0 THEN 100.0 * size(matched) / size(missing) END AS score,
       size([l IN s.languages WHERE any(m IN members WHERE l IN m.languages)]) AS languages,
       size([t IN s.availability WHERE any(m IN members WHERE t IN m.availability)]) AS slots
ORDER BY coalesce(score, -1) DESC, languages DESC, slots DESC, studentId, groupId
SKIP $offset LIMIT $limit;

// Q2 GROUPS
MATCH (s:Student {studentId: $id})-[:ENROLLED_IN]->(c:Course)<-[:FOR_COURSE]-(g:ProjectGroup)
WHERE g.status = 'OPEN' AND s.status = 'ACTIVE' AND s.profileComplete
  AND NOT EXISTS { MATCH (s)-[:MEMBER_OF]->(:ProjectGroup)-[:FOR_COURSE]->(c) }
MATCH (m:Student)-[:MEMBER_OF]->(g)
WITH s, g, collect(DISTINCT m) AS members
WHERE size(members) < g.maxMembers
MATCH (g)-[:NEEDS_SKILL]->(k:Skill)
WITH s, g, members, collect(DISTINCT k) AS required
WITH s, g, members, [k IN required WHERE NOT EXISTS {
    MATCH (g)<-[:MEMBER_OF]-(:Student)-[:HAS_SKILL]->(k)
}] AS missing
WITH s, g, members, missing, [k IN missing WHERE EXISTS {
    MATCH (s)-[:HAS_SKILL]->(k)
}] AS matched
WHERE size(missing) = 0 OR size(matched) > 0
RETURN s.studentId AS studentId, s.sourceVersion AS studentVersion,
       g.groupId AS groupId, g.sourceVersion AS groupVersion,
       [m IN members | [m.studentId, m.sourceVersion]] AS members,
       [k IN missing | k.skillId] AS missing, [k IN matched | k.skillId] AS matched,
       CASE WHEN size(missing) > 0 THEN 100.0 * size(matched) / size(missing) END AS score,
       size([l IN s.languages WHERE any(m IN members WHERE l IN m.languages)]) AS languages,
       size([t IN s.availability WHERE any(m IN members WHERE t IN m.availability)]) AS slots
ORDER BY coalesce(score, -1) DESC, languages DESC, slots DESC, studentId, groupId
SKIP $offset LIMIT $limit;

// Q3 SKILL_GAPS
MATCH (m:Student)-[:MEMBER_OF]->(g:ProjectGroup {groupId: $id})
WITH g, collect(DISTINCT m) AS members
MATCH (g)-[:NEEDS_SKILL]->(k:Skill)
WITH DISTINCT g, members, k
ORDER BY k.skillId
RETURN g.sourceVersion AS groupVersion,
       [m IN members | [m.studentId, m.sourceVersion]] AS members,
       collect({id: k.skillId, covered: EXISTS {
           MATCH (g)<-[:MEMBER_OF]-(:Student)-[:HAS_SKILL]->(k)
       }}) AS skills;
