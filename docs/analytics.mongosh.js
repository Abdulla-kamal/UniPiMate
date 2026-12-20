// Read-only examples for mongosh in the application database.
// Optional COURSE_ID narrows the reports to one stored offering.
const course = process.env.COURSE_ID;
const scope = course ? {courseId: course} : {};
const enrolled = course ? {courseIds: course} : {"courseIds.0": {$exists: true}};
const seats = {$cond: [{$eq: ["$status", "OPEN"]}, {$subtract: ["$maxMembers", {$size: "$memberIds"}]}, 0]};
const countStatus = status => ({$sum: {$cond: [{$eq: ["$status", status]}, 1, 0]}});

printjson(db.projectGroups.aggregate([
    {$match: {...scope, status: {$in: ["OPEN", "CLOSED"]}}},
    {$group: {_id: null, open: countStatus("OPEN"), closed: countStatus("CLOSED"), seats: {$sum: seats}}}
]).toArray());

printjson(db.users.aggregate([
    {$match: {...enrolled, role: "STUDENT", status: "ACTIVE", "languages.0": {$exists: true}}},
    {$unwind: "$skillIds"}, {$sortByCount: "$skillIds"}, {$sort: {count: -1, _id: 1}}, {$limit: 10},
    {$lookup: {from: "skills", localField: "_id", foreignField: "_id", as: "skill"}},
    {$unwind: "$skill"}, {$project: {name: "$skill.name", count: 1}}
]).toArray());

printjson(db.projectGroups.aggregate([
    {$match: {...scope, status: {$ne: "ARCHIVED"}}}, {$set: {free: seats}},
    {$unwind: "$requiredSkillIds"},
    {$group: {_id: "$requiredSkillIds", groups: {$sum: 1}, seats: {$sum: "$free"}}},
    {$sort: {groups: -1, _id: 1}}, {$limit: 10},
    {$lookup: {from: "skills", localField: "_id", foreignField: "_id", as: "skill"}},
    {$unwind: "$skill"}, {$project: {name: "$skill.name", groups: 1, seats: 1}}
]).toArray());

// Administrator overview. Invitation history is independent of the current group lifecycle.
printjson(db.invitations.aggregate([
    {$group: {_id: {type: "$type"}, total: {$sum: 1}, accepted: countStatus("ACCEPTED"),
        rejected: countStatus("REJECTED"), pending: countStatus("PENDING"), cancelled: countStatus("CANCELLED")}},
    {$sort: {"_id.type": 1}}
]).toArray());
