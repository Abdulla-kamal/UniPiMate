// Run each statement separately. Bind id to a group ID for Q1 and Q3, a student ID for Q2.
// Q1 and Q2 also require integer offset and limit, for example 0 and 20.

// Q1 STUDENTS
// Follow the team's course to students enrolled in it.
MATCH (g:ProjectGroup {groupId: $id})-[:FOR_COURSE]->(c:Course)<-[:ENROLLED_IN]-(s:Student)
WHERE g.status = 'OPEN' AND s.status = 'ACTIVE' AND s.profileComplete
  AND NOT EXISTS { MATCH (s)-[:MEMBER_OF]->(:ProjectGroup)-[:FOR_COURSE]->(c) }
// Count distinct members before checking whether a seat remains.
MATCH (m:Student)-[:MEMBER_OF]->(g)
WITH s, g, collect(DISTINCT m) AS members
WHERE size(members) < g.maxMembers
MATCH (g)-[:NEEDS_SKILL]->(k:Skill)
WITH s, g, members, collect(DISTINCT k) AS required
// Keep only requirements that no current team member covers.
WITH s, g, members, [k IN required WHERE NOT EXISTS {
    MATCH (g)<-[:MEMBER_OF]-(:Student)-[:HAS_SKILL]->(k)
}] AS missing
// Find the part of that gap the candidate can fill.
WITH s, g, members, missing, [k IN missing WHERE EXISTS {
    MATCH (s)-[:HAS_SKILL]->(k)
}] AS matched
// With a real gap, require at least one match. With no gap, allow other reasons to rank.
WHERE size(missing) = 0 OR size(matched) > 0
RETURN s.studentId AS studentId, s.sourceVersion AS studentVersion,
       g.groupId AS groupId, g.sourceVersion AS groupVersion,
       [m IN members | [m.studentId, m.sourceVersion]] AS members,
       [k IN missing | k.skillId] AS missing, [k IN matched | k.skillId] AS matched,
       // Divide matched skills by missing skills. Leave the score null when none are missing.
       CASE WHEN size(missing) > 0 THEN 100.0 * size(matched) / size(missing) END AS score,
       size([l IN s.languages WHERE any(m IN members WHERE l IN m.languages)]) AS languages,
       size([t IN s.availability WHERE any(m IN members WHERE t IN m.availability)]) AS slots
// Break score ties by shared languages, shared time and finally stable IDs.
ORDER BY coalesce(score, -1) DESC, languages DESC, slots DESC, studentId, groupId
SKIP $offset LIMIT $limit;

// Q2 GROUPS
// Start at the student and follow enrollment to teams in the same course.
MATCH (s:Student {studentId: $id})-[:ENROLLED_IN]->(c:Course)<-[:FOR_COURSE]-(g:ProjectGroup)
WHERE g.status = 'OPEN' AND s.status = 'ACTIVE' AND s.profileComplete
  AND NOT EXISTS { MATCH (s)-[:MEMBER_OF]->(:ProjectGroup)-[:FOR_COURSE]->(c) }
// Exclude teams at capacity after counting their distinct members.
MATCH (m:Student)-[:MEMBER_OF]->(g)
WITH s, g, collect(DISTINCT m) AS members
WHERE size(members) < g.maxMembers
MATCH (g)-[:NEEDS_SKILL]->(k:Skill)
WITH s, g, members, collect(DISTINCT k) AS required
// Remove skills the team already has before assessing the candidate.
WITH s, g, members, [k IN required WHERE NOT EXISTS {
    MATCH (g)<-[:MEMBER_OF]-(:Student)-[:HAS_SKILL]->(k)
}] AS missing
// Count only skills that this student would add to the team.
WITH s, g, members, missing, [k IN missing WHERE EXISTS {
    MATCH (s)-[:HAS_SKILL]->(k)
}] AS matched
// Keep a team with no gap or a positive contribution from this student.
WHERE size(missing) = 0 OR size(matched) > 0
RETURN s.studentId AS studentId, s.sourceVersion AS studentVersion,
       g.groupId AS groupId, g.sourceVersion AS groupVersion,
       [m IN members | [m.studentId, m.sourceVersion]] AS members,
       [k IN missing | k.skillId] AS missing, [k IN matched | k.skillId] AS matched,
       // Score the fraction of this team's missing skills the student covers.
       CASE WHEN size(missing) > 0 THEN 100.0 * size(matched) / size(missing) END AS score,
       size([l IN s.languages WHERE any(m IN members WHERE l IN m.languages)]) AS languages,
       size([t IN s.availability WHERE any(m IN members WHERE t IN m.availability)]) AS slots
// Rank scored teams first and use shared preferences and IDs to break ties.
ORDER BY coalesce(score, -1) DESC, languages DESC, slots DESC, studentId, groupId
SKIP $offset LIMIT $limit;

// Q3 SKILL_GAPS
// Load the roster and its versions so the service can check for stale results.
MATCH (m:Student)-[:MEMBER_OF]->(g:ProjectGroup {groupId: $id})
WITH g, collect(DISTINCT m) AS members
// Collect every required skill once, even if several members have it.
MATCH (g)-[:NEEDS_SKILL]->(k:Skill)
WITH DISTINCT g, members, k
ORDER BY k.skillId
RETURN g.sourceVersion AS groupVersion,
       [m IN members | [m.studentId, m.sourceVersion]] AS members,
       // Mark a skill covered when at least one member has a HAS_SKILL link to it.
       collect({id: k.skillId, covered: EXISTS {
           MATCH (g)<-[:MEMBER_OF]-(:Student)-[:HAS_SKILL]->(k)
       }}) AS skills;
