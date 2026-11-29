package vn.ktd.taskhub.server.feature.discussion.dao;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.sql.*;
import vn.ktd.taskhub.server.feature.task.dao.TaskDao;

/**
 * DAO truy cập MySQL cho phân hệ Trao đổi (PH5: Bình luận task, Chat nhóm, Chat riêng 1-1).
 */
public final class DiscussionDao {
    private DiscussionDao() {}

    public static JsonArray listComments(Connection db, long taskId) throws SQLException {
        return TaskDao.queryRows(db, """
            SELECT c.comment_id, c.task_id, c.user_id, u.student_id, u.full_name,
                   c.body, c.created_at, c.hidden_at, c.hidden_by
            FROM task_comments c
            JOIN users u ON u.user_id = c.user_id
            WHERE c.task_id = ?
            ORDER BY c.created_at ASC, c.comment_id ASC
            """, taskId);
    }

    public static long countRecentComments(Connection db, long userId, int seconds) throws SQLException {
        return TaskDao.queryLong(db, """
            SELECT COUNT(*) FROM task_comments
            WHERE user_id = ? AND created_at > NOW(3) - INTERVAL ? SECOND
            """, userId, seconds);
    }

    public static long insertComment(Connection db, long taskId, long userId, String body) throws SQLException {
        try (var ps = db.prepareStatement("""
            INSERT INTO task_comments(task_id, user_id, body) VALUES (?, ?, ?)
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, taskId);
            ps.setLong(2, userId);
            ps.setString(3, body);
            ps.executeUpdate();
            try (var rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    public static void insertMention(Connection db, long commentId, long userId) throws SQLException {
        TaskDao.executeUpdate(db, "INSERT IGNORE INTO comment_mentions(comment_id, user_id) VALUES (?, ?)", commentId, userId);
    }

    public static JsonObject findActiveMemberByStudentId(Connection db, long groupId, String studentId) throws SQLException {
        return TaskDao.queryOne(db, """
            SELECT u.user_id, u.student_id, u.full_name
            FROM memberships m
            JOIN users u ON u.user_id = m.user_id
            WHERE m.group_id = ? AND u.student_id = ? AND m.membership_status = 'active' AND u.account_status = 'active'
            """, groupId, studentId);
    }

    public static long countRecentChatMessages(Connection db, long userId, int seconds) throws SQLException {
        return TaskDao.queryLong(db, """
            SELECT COUNT(*) FROM chat_messages
            WHERE sender_user_id = ? AND created_at > NOW(3) - INTERVAL ? SECOND
            """, userId, seconds);
    }

    public static long insertChatMessage(Connection db, long groupId, long senderId, Long recipientId,
                                         String type, String body) throws SQLException {
        try (var ps = db.prepareStatement("""
            INSERT INTO chat_messages(group_id, sender_user_id, recipient_user_id, conversation_type, body)
            VALUES (?, ?, ?, ?, ?)
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, groupId);
            ps.setLong(2, senderId);
            if (recipientId == null) ps.setNull(3, Types.BIGINT); else ps.setLong(3, recipientId);
            ps.setString(4, type);
            ps.setString(5, body);
            ps.executeUpdate();
            try (var rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    public static JsonArray listGroupMessages(Connection db, long groupId, int limit) throws SQLException {
        return TaskDao.queryRows(db, """
            SELECT m.message_id, m.group_id, m.sender_user_id, u.student_id, u.full_name, m.body, m.created_at
            FROM chat_messages m
            JOIN users u ON u.user_id = m.sender_user_id
            WHERE m.group_id = ? AND m.conversation_type = 'group'
            ORDER BY m.message_id DESC LIMIT ?
            """, groupId, limit);
    }

    public static JsonArray listPrivateMessages(Connection db, long groupId, long userA, long userB, int limit) throws SQLException {
        return TaskDao.queryRows(db, """
            SELECT m.message_id, m.group_id, m.sender_user_id, m.recipient_user_id, u.student_id, u.full_name, m.body, m.created_at
            FROM chat_messages m
            JOIN users u ON u.user_id = m.sender_user_id
            WHERE m.group_id = ? AND m.conversation_type = 'private'
              AND ((m.sender_user_id = ? AND m.recipient_user_id = ?) OR (m.sender_user_id = ? AND m.recipient_user_id = ?))
            ORDER BY m.message_id DESC LIMIT ?
            """, groupId, userA, userB, userB, userA, limit);
    }

    public static void upsertReadCursor(Connection db, long userId, long groupId, long lastSeenMessageId) throws SQLException {
        TaskDao.executeUpdate(db, """
            INSERT INTO chat_read_cursors(user_id, group_id, last_seen_message_id)
            VALUES (?, ?, ?)
            ON DUPLICATE KEY UPDATE last_seen_message_id = GREATEST(last_seen_message_id, VALUES(last_seen_message_id))
            """, userId, groupId, lastSeenMessageId);
    }
}
