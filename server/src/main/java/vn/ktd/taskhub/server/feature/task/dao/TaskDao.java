package vn.ktd.taskhub.server.feature.task.dao;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.sql.*;
import java.util.*;

/**
 * DAO truy cập MySQL cho phân hệ Quản lý công việc (3.1, 3.3).
 */
public final class TaskDao {
    private TaskDao() {}

    public static JsonObject findActiveMembership(Connection db, long groupId, long userId, boolean forUpdate) throws SQLException {
        String sql = """
            SELECT m.member_role, g.group_status, u.account_status, u.full_name, u.student_id
            FROM memberships m
            JOIN student_groups g ON g.group_id = m.group_id
            JOIN users u ON u.user_id = m.user_id
            WHERE m.group_id = ? AND m.user_id = ? AND m.membership_status = 'active'
            """ + (forUpdate ? " FOR UPDATE" : "");
        return queryOne(db, sql, groupId, userId);
    }

    public static boolean isBlockedInGroup(Connection db, long groupId, long userId) throws SQLException {
        return queryLong(db, "SELECT COUNT(*) FROM group_blocks WHERE group_id = ? AND user_id = ?", groupId, userId) > 0;
    }

    public static JsonArray listGroupMembers(Connection db, long groupId) throws SQLException {
        return queryRows(db, """
            SELECT u.user_id, u.student_id, u.full_name, m.member_role
            FROM memberships m
            JOIN users u ON u.user_id = m.user_id
            WHERE m.group_id = ? AND m.membership_status = 'active' AND u.account_status = 'active'
            ORDER BY (m.member_role = 'leader') DESC, u.full_name ASC
            """, groupId);
    }

    public static JsonArray searchTasks(Connection db, long groupId, String keyword, String status,
                                        Long assigneeId, String priority, String fromDeadline,
                                        String toDeadline, String taskType, boolean includeDeleted) throws SQLException {
        StringBuilder sql = new StringBuilder("""
            SELECT t.task_id, t.group_id, t.parent_task_id, t.title, t.description, t.task_type,
                   t.priority, t.estimated_hours, t.deadline, t.task_status, t.round_no, t.deadline_version,
                   t.created_by, t.created_at, t.completed_at, t.cancelled_at, t.cancel_reason, t.deleted_at,
                   a.assignment_id, a.assignee_user_id, u.student_id AS assignee_student_id, u.full_name AS assignee_name,
                   (SELECT COUNT(*) FROM tasks c WHERE c.parent_task_id = t.task_id AND c.deleted_at IS NULL) AS child_count,
                   (SELECT COUNT(*) FROM tasks c WHERE c.parent_task_id = t.task_id AND c.deleted_at IS NULL AND c.task_status NOT IN ('completed','cancelled')) AS open_child_count,
                   (SELECT es.review_status FROM evidence_submissions es
                    WHERE es.assignment_id = a.assignment_id AND es.round_no = t.round_no
                    ORDER BY es.version_no DESC LIMIT 1) AS latest_review_status
            FROM tasks t
            LEFT JOIN task_assignments a ON a.task_id = t.task_id AND a.is_current = 1
            LEFT JOIN users u ON u.user_id = a.assignee_user_id
            WHERE t.group_id = ?
            """);
        List<Object> args = new ArrayList<>();
        args.add(groupId);
        if (!includeDeleted) {
            sql.append(" AND t.deleted_at IS NULL");
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (t.title LIKE ? OR t.description LIKE ? OR CAST(t.task_id AS CHAR) = ?)");
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(keyword.trim());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND t.task_status = ?");
            args.add(status);
        }
        if (assigneeId != null) {
            sql.append(" AND a.assignee_user_id = ?");
            args.add(assigneeId);
        }
        if (priority != null && !priority.isBlank()) {
            sql.append(" AND t.priority = ?");
            args.add(priority);
        }
        if (fromDeadline != null && !fromDeadline.isBlank()) {
            sql.append(" AND t.deadline >= ?");
            args.add(fromDeadline);
        }
        if (toDeadline != null && !toDeadline.isBlank()) {
            sql.append(" AND t.deadline <= ?");
            args.add(toDeadline);
        }
        if (taskType != null && !taskType.isBlank()) {
            sql.append(" AND t.task_type = ?");
            args.add(taskType);
        }
        sql.append(" ORDER BY FIELD(t.priority,'high','medium','low'), t.deadline ASC, t.task_id ASC");
        return queryRows(db, sql.toString(), args.toArray());
    }

    public static JsonObject findTaskForUpdate(Connection db, long taskId) throws SQLException {
        return queryOne(db, """
            SELECT t.*, a.assignment_id, a.assignee_user_id
            FROM tasks t
            LEFT JOIN task_assignments a ON a.task_id = t.task_id AND a.is_current = 1
            WHERE t.task_id = ? FOR UPDATE
            """, taskId);
    }

    public static JsonObject findTaskDetail(Connection db, long taskId) throws SQLException {
        return queryOne(db, """
            SELECT t.*, a.assignment_id, a.assignee_user_id, u.student_id AS assignee_student_id, u.full_name AS assignee_name,
                   (SELECT COUNT(*) FROM tasks c WHERE c.parent_task_id = t.task_id AND c.deleted_at IS NULL) AS child_count
            FROM tasks t
            LEFT JOIN task_assignments a ON a.task_id = t.task_id AND a.is_current = 1
            LEFT JOIN users u ON u.user_id = a.assignee_user_id
            WHERE t.task_id = ? AND t.deleted_at IS NULL
            """, taskId);
    }

    public static JsonArray listDirectChildren(Connection db, long parentTaskId, boolean forUpdate) throws SQLException {
        String sql = """
            SELECT t.*, a.assignment_id, a.assignee_user_id, u.full_name AS assignee_name
            FROM tasks t
            LEFT JOIN task_assignments a ON a.task_id = t.task_id AND a.is_current = 1
            LEFT JOIN users u ON u.user_id = a.assignee_user_id
            WHERE t.parent_task_id = ? AND t.deleted_at IS NULL
            ORDER BY t.sort_order ASC, t.task_id ASC
            """ + (forUpdate ? " FOR UPDATE" : "");
        return queryRows(db, sql, parentTaskId);
    }

    public static List<JsonObject> collectSubtreeForUpdate(Connection db, long rootTaskId) throws SQLException {
        List<JsonObject> all = new ArrayList<>();
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(rootTaskId);
        while (!queue.isEmpty()) {
            long currentId = queue.poll();
            JsonObject row = findTaskForUpdate(db, currentId);
            if (row == null) continue;
            all.add(row);
            JsonArray children = queryRows(db, "SELECT task_id FROM tasks WHERE parent_task_id = ? AND deleted_at IS NULL FOR UPDATE", currentId);
            for (var el : children) {
                queue.add(el.getAsJsonObject().get("task_id").getAsLong());
            }
        }
        return all;
    }

    public static long insertTask(Connection db, long groupId, Long parentTaskId, String title, String description,
                                  String taskType, String priority, double estimatedHours, Timestamp deadline,
                                  long createdBy, int sortOrder) throws SQLException {
        try (var ps = db.prepareStatement("""
            INSERT INTO tasks(group_id, parent_task_id, title, description, task_type, priority, estimated_hours, deadline, task_status, created_by, sort_order)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'not_started', ?, ?)
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, groupId);
            if (parentTaskId == null) ps.setNull(2, Types.BIGINT);
            else ps.setLong(2, parentTaskId);
            ps.setString(3, title);
            ps.setString(4, description);
            ps.setString(5, taskType);
            ps.setString(6, priority);
            ps.setDouble(7, estimatedHours);
            ps.setTimestamp(8, deadline);
            ps.setLong(9, createdBy);
            ps.setInt(10, sortOrder);
            ps.executeUpdate();
            try (var keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public static long insertAssignment(Connection db, long taskId, long assigneeId, long actorId,
                                        int roundNo, String changeKind, String reason) throws SQLException {
        try (var ps = db.prepareStatement("""
            INSERT INTO task_assignments(task_id, assignee_user_id, assigned_by, is_current, round_no, change_kind, change_reason)
            VALUES (?, ?, ?, 1, ?, ?, ?)
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, taskId);
            ps.setLong(2, assigneeId);
            ps.setLong(3, actorId);
            ps.setInt(4, roundNo);
            ps.setString(5, changeKind);
            ps.setString(6, reason);
            ps.executeUpdate();
            try (var keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public static void closeCurrentAssignment(Connection db, long assignmentId) throws SQLException {
        executeUpdate(db, "UPDATE task_assignments SET is_current = 0, unassigned_at = NOW(3) WHERE assignment_id = ?", assignmentId);
    }

    public static void insertStatusHistory(Connection db, long taskId, long actorId, String oldStatus, String newStatus) throws SQLException {
        executeUpdate(db, "INSERT INTO task_status_history(task_id, changed_by, old_status, new_status) VALUES (?, ?, ?, ?)",
            taskId, actorId, oldStatus, newStatus);
    }

    public static void insertRevision(Connection db, long taskId, String reason, long actorId, Long parentTaskId,
                                      long assignmentId, int roundNo, String taskType, String taskStatus,
                                      boolean hidden, double estimatedHours, Timestamp deadline, int deadlineVersion,
                                      Long submissionId, String reviewState, boolean selfReview,
                                      Timestamp submittedAt, Timestamp closedAt, Boolean lateAtClose) throws SQLException {
        try (var ps = db.prepareStatement("""
            INSERT INTO task_revisions(task_id, effective_at, reason, actor_id, parent_task_id, assignment_id, round_no,
                task_type, task_status, hidden, estimated_hours, deadline, deadline_version, submission_id,
                review_state, self_review, submitted_at, closed_at, late_at_close)
            VALUES (?, NOW(3), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """)) {
            ps.setLong(1, taskId);
            ps.setString(2, reason);
            ps.setLong(3, actorId);
            if (parentTaskId == null) ps.setNull(4, Types.BIGINT); else ps.setLong(4, parentTaskId);
            ps.setLong(5, assignmentId);
            ps.setInt(6, roundNo);
            ps.setString(7, taskType);
            ps.setString(8, taskStatus);
            ps.setBoolean(9, hidden);
            ps.setDouble(10, estimatedHours);
            ps.setTimestamp(11, deadline);
            ps.setInt(12, deadlineVersion);
            if (submissionId == null) ps.setNull(13, Types.BIGINT); else ps.setLong(13, submissionId);
            if (reviewState == null) ps.setNull(14, Types.VARCHAR); else ps.setString(14, reviewState);
            ps.setBoolean(15, selfReview);
            if (submittedAt == null) ps.setNull(16, Types.TIMESTAMP); else ps.setTimestamp(16, submittedAt);
            if (closedAt == null) ps.setNull(17, Types.TIMESTAMP); else ps.setTimestamp(17, closedAt);
            if (lateAtClose == null) ps.setNull(18, Types.BOOLEAN); else ps.setBoolean(18, lateAtClose);
            ps.executeUpdate();
        }
    }

    public static JsonObject findLatestSubmission(Connection db, long assignmentId, int roundNo, boolean forUpdate) throws SQLException {
        String sql = """
            SELECT * FROM evidence_submissions
            WHERE assignment_id = ? AND round_no = ?
            ORDER BY version_no DESC LIMIT 1
            """ + (forUpdate ? " FOR UPDATE" : "");
        return queryOne(db, sql, assignmentId, roundNo);
    }

    public static JsonArray listSubmissions(Connection db, long taskId) throws SQLException {
        JsonArray subs = queryRows(db, """
            SELECT es.*, u1.full_name AS submitted_by_name, u2.full_name AS reviewed_by_name
            FROM evidence_submissions es
            JOIN users u1 ON u1.user_id = es.submitted_by
            LEFT JOIN users u2 ON u2.user_id = es.reviewed_by
            WHERE es.task_id = ?
            ORDER BY es.round_no DESC, es.version_no DESC
            """, taskId);
        for (var el : subs) {
            var obj = el.getAsJsonObject();
            long subId = obj.get("submission_id").getAsLong();
            obj.add("files", queryRows(db, "SELECT slot_no, file_name, content_type, file_size_bytes, storage_path FROM evidence_files WHERE submission_id = ? ORDER BY slot_no", subId));
        }
        return subs;
    }

    public static long insertSubmission(Connection db, long taskId, long assignmentId, int roundNo, int versionNo, long submittedBy) throws SQLException {
        try (var ps = db.prepareStatement("""
            INSERT INTO evidence_submissions(task_id, assignment_id, round_no, version_no, submitted_by, submitted_at, review_status)
            VALUES (?, ?, ?, ?, ?, NOW(3), 'pending')
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, taskId);
            ps.setLong(2, assignmentId);
            ps.setInt(3, roundNo);
            ps.setInt(4, versionNo);
            ps.setLong(5, submittedBy);
            ps.executeUpdate();
            try (var keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public static void insertEvidenceFile(Connection db, long submissionId, int slotNo, String fileName,
                                          String contentType, long sizeBytes, String storagePath, byte[] sha256) throws SQLException {
        executeUpdate(db, """
            INSERT INTO evidence_files(submission_id, slot_no, file_name, content_type, file_size_bytes, storage_path, sha256)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """, submissionId, slotNo, fileName, contentType, sizeBytes, storagePath, sha256);
    }

    public static void enqueueEvent(Connection db, String eventKey, String channel, JsonObject payload) throws SQLException {
        executeUpdate(db, """
            INSERT INTO event_outbox(event_key, channel, payload, created_at)
            VALUES (?, ?, ?, NOW(3))
            ON DUPLICATE KEY UPDATE payload = VALUES(payload)
            """, eventKey, channel, payload.toString());
    }

    public static int executeUpdate(Connection db, String sql, Object... args) throws SQLException {
        try (var ps = prepare(db, sql, args)) {
            return ps.executeUpdate();
        }
    }

    public static JsonObject queryOne(Connection db, String sql, Object... args) throws SQLException {
        JsonArray arr = queryRows(db, sql, args);
        return arr.isEmpty() ? null : arr.get(0).getAsJsonObject();
    }

    public static JsonArray queryRows(Connection db, String sql, Object... args) throws SQLException {
        JsonArray result = new JsonArray();
        try (var ps = prepare(db, sql, args); var rs = ps.executeQuery()) {
            ResultSetMetaData meta = rs.getMetaData();
            while (rs.next()) {
                JsonObject row = new JsonObject();
                for (int i = 1; i <= meta.getColumnCount(); i++) {
                    String key = meta.getColumnLabel(i);
                    Object val = rs.getObject(i);
                    if (val == null) row.add(key, com.google.gson.JsonNull.INSTANCE);
                    else if (val instanceof Boolean b) row.addProperty(key, b);
                    else if (val instanceof Number n) row.addProperty(key, n);
                    else row.addProperty(key, rs.getString(i));
                }
                result.add(row);
            }
        }
        return result;
    }

    public static long queryLong(Connection db, String sql, Object... args) throws SQLException {
        try (var ps = prepare(db, sql, args); var rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0L;
        }
    }

    public static double queryDouble(Connection db, String sql, Object... args) throws SQLException {
        try (var ps = prepare(db, sql, args); var rs = ps.executeQuery()) {
            return rs.next() ? rs.getDouble(1) : 0.0;
        }
    }

    private static PreparedStatement prepare(Connection db, String sql, Object... args) throws SQLException {
        PreparedStatement ps = db.prepareStatement(sql);
        for (int i = 0; i < args.length; i++) {
            ps.setObject(i + 1, args[i]);
        }
        return ps;
    }
}
