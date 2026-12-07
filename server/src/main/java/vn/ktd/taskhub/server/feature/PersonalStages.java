package vn.ktd.taskhub.server.feature;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.sql.SQLException;
import java.sql.Timestamp;
import vn.ktd.taskhub.server.feature.account.Sql;

final class PersonalStages {
    private PersonalStages() {}

    static JsonArray list(TeamRequest q, long task, boolean leader) throws SQLException {
        return Sql.rows(q.db(), """
            SELECT s.subtask_id, s.title, s.deadline, s.estimated_hours,
                   s.subtask_status AS task_status, u.full_name
            FROM subtasks s JOIN users u ON u.user_id=s.assignee_user_id
            WHERE s.task_id=? AND (? OR s.assignee_user_id=?)
              AND NOT EXISTS (SELECT 1 FROM tasks t WHERE t.legacy_subtask_id=s.subtask_id)
            ORDER BY s.deadline, s.subtask_id
            """, task, leader, q.user());
    }

    static JsonObject change(TeamRequest q, String action) throws SQLException {
        long group = q.id("groupId");
        boolean leader = q.role(group, false).equals("leader");
        long task = q.id("taskId");
        var parents = Sql.rows(q.db(), """
            SELECT t.deadline, t.task_status, NOW(3) AS server_time FROM tasks t
            JOIN task_assignments a ON a.current_task_key=t.task_id
            WHERE t.task_id=? AND t.group_id=? AND t.deleted_at IS NULL AND a.assignee_user_id=? FOR UPDATE
            """, task, group, q.user());
        if (parents.isEmpty()) throw new IllegalArgumentException("FORBIDDEN");
        var parent = parents.get(0).getAsJsonObject();
        String status = parent.get("task_status").getAsString();
        if (!status.equals("not_started") && !status.equals("in_progress"))
            throw new IllegalArgumentException("STAGE_PARENT_CLOSED");

        if (action.equals("PERSONAL_STAGE_CREATE")) {
            String title = q.field("title");
            if (title.isBlank() || title.length() > 100) throw new IllegalArgumentException("STAGE_TITLE_INVALID");
            Timestamp deadline;
            try { deadline = Timestamp.valueOf(q.field("deadline")); }
            catch (IllegalArgumentException ex) { throw new IllegalArgumentException("STAGE_DEADLINE_INVALID"); }
            if (deadline.before(Timestamp.valueOf(parent.get("server_time").getAsString()))
                    || deadline.after(Timestamp.valueOf(parent.get("deadline").getAsString())))
                throw new IllegalArgumentException("STAGE_DEADLINE_INVALID");
            Sql.update(q.db(), """
                INSERT INTO subtasks(task_id,title,deadline,estimated_hours,assignee_user_id,created_by)
                VALUES(?,?,?,?,?,?)
                """, task, title, deadline, q.hours("hours"), q.user(), q.user());
        } else {
            String next = q.field("status");
            String previous = switch (next) {
                case "in_progress" -> "not_started";
                case "completed" -> "in_progress";
                default -> throw TeamRequest.invalid();
            };
            int changed = Sql.update(q.db(), """
                UPDATE subtasks s SET subtask_status=?, completed_at=IF(?='completed',NOW(3),NULL)
                WHERE subtask_id=? AND task_id=? AND assignee_user_id=? AND subtask_status=?
                  AND NOT EXISTS (SELECT 1 FROM tasks t WHERE t.legacy_subtask_id=s.subtask_id)
                """, next, next, q.id("stageId"), task, q.user(), previous);
            if (changed == 0) throw new IllegalArgumentException("STAGE_CHANGED");
        }
        return TeamRequest.result("personalStages", list(q, task, leader));
    }
}
