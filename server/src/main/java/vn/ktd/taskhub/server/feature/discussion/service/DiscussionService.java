package vn.ktd.taskhub.server.feature.discussion.service;

import com.google.gson.*;
import java.sql.*;
import java.util.*;
import vn.ktd.taskhub.server.feature.audit.AuditTrail;
import vn.ktd.taskhub.server.feature.discussion.dao.DiscussionDao;
import vn.ktd.taskhub.server.feature.task.dao.TaskDao;
import vn.ktd.taskhub.server.feature.task.service.TaskService;
import vn.ktd.taskhub.server.security.SocketSession;
import vn.ktd.taskhub.shared.dto.discussion.DiscussionRules;

/**
 * Xử lý nghiệp vụ phân hệ Trao đổi (PH5: Bình luận task, Chat nhóm, Chat riêng 1-1).
 */
public final class DiscussionService {
    private DiscussionService() {}

    private static String str(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        return el != null && el.isJsonPrimitive() ? el.getAsString() : "";
    }

    private static long reqLong(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        TaskService.require(el != null && el.isJsonPrimitive(), "BAD_REQUEST");
        try {
            long v = el.getAsLong();
            TaskService.require(v > 0, "BAD_REQUEST");
            return v;
        } catch (Exception ex) {
            throw new IllegalArgumentException("BAD_REQUEST");
        }
    }

    private static JsonObject requireMember(Connection db, long groupId, long userId, boolean requireActiveGroup) throws SQLException {
        JsonObject m = TaskDao.findActiveMembership(db, groupId, userId, true);
        TaskService.require(m != null, "PERMISSION_DENIED");
        if (requireActiveGroup) {
            TaskService.require("active".equals(str(m, "group_status")), "GROUP_DISBANDED");
        }
        return m;
    }

    // --- 5.1.1 Danh sách bình luận của task ---
    public static JsonObject listComments(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        JsonObject task = TaskDao.findTaskDetail(db, taskId);
        TaskService.require(task != null, "TASK_NOT_FOUND");
        long groupId = task.get("group_id").getAsLong();
        JsonObject m = requireMember(db, groupId, actor, false);

        JsonObject out = new JsonObject();
        out.add("comments", DiscussionDao.listComments(db, taskId));
        out.addProperty("memberRole", str(m, "member_role"));
        out.addProperty("groupStatus", str(m, "group_status"));
        return out;
    }

    // --- 5.1.1 Thêm bình luận mới + @MSSV mentions ---
    public static JsonObject createComment(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        String body = str(in, "body").trim();
        TaskService.require(DiscussionRules.validCommentBody(body), "INVALID_COMMENT_BODY");

        JsonObject task = TaskDao.findTaskForUpdate(db, taskId);
        TaskService.require(task != null && task.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");
        long groupId = task.get("group_id").getAsLong();
        requireMember(db, groupId, actor, true);

        long recent = DiscussionDao.countRecentComments(db, actor, DiscussionRules.COMMENT_COOLDOWN_SECONDS);
        TaskService.require(recent == 0, "COMMENT_RATE_LIMITED");

        long commentId = DiscussionDao.insertComment(db, taskId, actor, body);
        Set<Long> notifyUsers = new LinkedHashSet<>();

        // Parse @MSSV hợp lệ trong nhóm
        Set<String> mentionedStudents = DiscussionRules.extractMentionStudentIds(body);
        for (String sid : mentionedStudents) {
            JsonObject member = DiscussionDao.findActiveMemberByStudentId(db, groupId, sid);
            if (member != null) {
                long uid = member.get("user_id").getAsLong();
                DiscussionDao.insertMention(db, commentId, uid);
                notifyUsers.add(uid);
            }
        }

        // Thêm leader & người phụ trách task vào danh sách nhận thông báo (loại trùng, loại người gửi)
        JsonObject leader = TaskDao.queryOne(db, "SELECT user_id FROM memberships WHERE group_id=? AND member_role='leader' AND membership_status='active'", groupId);
        if (leader != null) notifyUsers.add(leader.get("user_id").getAsLong());
        if (task.has("assignee_user_id") && !task.get("assignee_user_id").isJsonNull()) {
            notifyUsers.add(task.get("assignee_user_id").getAsLong());
        }
        notifyUsers.remove(actor);

        JsonObject snap = new JsonObject();
        snap.addProperty("commentId", commentId);
        snap.addProperty("taskId", taskId);
        snap.addProperty("body", body);
        AuditTrail.append(db, session, actor, groupId, "COMMENT_CREATE", "task", String.valueOf(taskId), null, snap, null);

        for (long uid : notifyUsers) {
            JsonObject payload = snap.deepCopy();
            payload.addProperty("eventType", "TASK_COMMENTED");
            payload.addProperty("userId", uid);
            payload.addProperty("groupId", groupId);
            TaskDao.enqueueEvent(db, "comment:" + commentId + ":" + uid, "notify", payload);
        }

        JsonObject out = new JsonObject();
        out.addProperty("commentId", commentId);
        out.add("comments", DiscussionDao.listComments(db, taskId));
        return out;
    }

    // --- 5.1.1 Trưởng nhóm ẩn bình luận vi phạm ---
    public static JsonObject hideComment(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long commentId = reqLong(in, "commentId");
        JsonObject comment = TaskDao.queryOne(db, """
            SELECT c.*, t.group_id FROM task_comments c
            JOIN tasks t ON t.task_id = c.task_id
            WHERE c.comment_id = ? AND t.deleted_at IS NULL FOR UPDATE
            """, commentId);
        TaskService.require(comment != null, "COMMENT_NOT_FOUND");
        long groupId = comment.get("group_id").getAsLong();
        JsonObject m = requireMember(db, groupId, actor, true);
        TaskService.require("leader".equals(str(m, "member_role")), "PERMISSION_DENIED");
        TaskService.require(comment.get("hidden_at").isJsonNull(), "COMMENT_ALREADY_HIDDEN");

        TaskDao.executeUpdate(db, "UPDATE task_comments SET hidden_at=NOW(3), hidden_by=? WHERE comment_id=?", actor, commentId);
        AuditTrail.append(db, session, actor, groupId, "COMMENT_HIDE", "comment", String.valueOf(commentId), null, null, null);

        JsonObject out = new JsonObject();
        out.add("comments", DiscussionDao.listComments(db, comment.get("task_id").getAsLong()));
        return out;
    }

    // --- 5.2.1 Đọc tin nhắn chat nhóm ---
    public static JsonObject listGroupMessages(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long groupId = reqLong(in, "groupId");
        JsonObject m = requireMember(db, groupId, actor, false);
        JsonArray messages = DiscussionDao.listGroupMessages(db, groupId, 100);
        if (!messages.isEmpty()) {
            long latestId = messages.get(0).getAsJsonObject().get("message_id").getAsLong();
            DiscussionDao.upsertReadCursor(db, actor, groupId, latestId);
        }
        JsonObject out = new JsonObject();
        out.add("messages", messages);
        out.addProperty("groupStatus", str(m, "group_status"));
        return out;
    }

    // --- 5.2.1 Gửi tin nhắn chat nhóm (rate limit 5 tin / 10 giây cộng cả nhóm & riêng) ---
    public static JsonObject sendGroupMessage(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long groupId = reqLong(in, "groupId");
        String body = str(in, "body").trim();
        TaskService.require(DiscussionRules.validChatBody(body), "INVALID_CHAT_BODY");
        requireMember(db, groupId, actor, true);

        long recent = DiscussionDao.countRecentChatMessages(db, actor, DiscussionRules.CHAT_RATE_LIMIT_WINDOW_SECONDS);
        TaskService.require(recent < DiscussionRules.CHAT_RATE_LIMIT_COUNT, "CHAT_RATE_LIMITED");

        long msgId = DiscussionDao.insertChatMessage(db, groupId, actor, null, "group", body);
        DiscussionDao.upsertReadCursor(db, actor, groupId, msgId);

        JsonObject meta = new JsonObject();
        meta.addProperty("messageId", msgId);
        AuditTrail.append(db, session, actor, groupId, "CHAT_GROUP_SEND", "group", String.valueOf(groupId), null, meta, null);

        JsonObject payload = new JsonObject();
        payload.addProperty("eventType", "CHAT_GROUP_MESSAGE");
        payload.addProperty("groupId", groupId);
        payload.addProperty("messageId", msgId);
        payload.addProperty("senderId", actor);
        TaskDao.enqueueEvent(db, "chat_group:" + msgId, "notify", payload);

        JsonObject out = new JsonObject();
        out.addProperty("messageId", msgId);
        out.add("messages", DiscussionDao.listGroupMessages(db, groupId, 100));
        return out;
    }

    // --- 5.2.2 Đọc tin nhắn riêng 1-1 ---
    public static JsonObject listPrivateMessages(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long groupId = reqLong(in, "groupId");
        long peerId = reqLong(in, "peerUserId");
        TaskService.require(actor != peerId, "INVALID_RECIPIENT");
        JsonObject m = requireMember(db, groupId, actor, false);
        requireMember(db, groupId, peerId, false);

        JsonObject out = new JsonObject();
        out.add("messages", DiscussionDao.listPrivateMessages(db, groupId, actor, peerId, 100));
        out.addProperty("groupStatus", str(m, "group_status"));
        return out;
    }

    // --- 5.2.2 Gửi tin nhắn riêng 1-1 ---
    public static JsonObject sendPrivateMessage(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long groupId = reqLong(in, "groupId");
        long recipientId = reqLong(in, "recipientId");
        TaskService.require(actor != recipientId, "INVALID_RECIPIENT");
        String body = str(in, "body").trim();
        TaskService.require(DiscussionRules.validChatBody(body), "INVALID_CHAT_BODY");

        requireMember(db, groupId, actor, true);
        requireMember(db, groupId, recipientId, true);

        long recent = DiscussionDao.countRecentChatMessages(db, actor, DiscussionRules.CHAT_RATE_LIMIT_WINDOW_SECONDS);
        TaskService.require(recent < DiscussionRules.CHAT_RATE_LIMIT_COUNT, "CHAT_RATE_LIMITED");

        long msgId = DiscussionDao.insertChatMessage(db, groupId, actor, recipientId, "private", body);

        // Chỉ ghi metadata vào nhật ký, không đưa nội dung tin nhắn riêng vào audit_logs
        JsonObject meta = new JsonObject();
        meta.addProperty("messageId", msgId);
        AuditTrail.append(db, session, actor, groupId, "CHAT_PRIVATE_SEND", "user", String.valueOf(recipientId), null, meta, null);

        JsonObject payload = new JsonObject();
        payload.addProperty("eventType", "CHAT_PRIVATE_MESSAGE");
        payload.addProperty("groupId", groupId);
        payload.addProperty("messageId", msgId);
        payload.addProperty("senderId", actor);
        payload.addProperty("recipientId", recipientId);
        TaskDao.enqueueEvent(db, "chat_priv:" + msgId, "notify", payload);

        JsonObject out = new JsonObject();
        out.addProperty("messageId", msgId);
        out.add("messages", DiscussionDao.listPrivateMessages(db, groupId, actor, recipientId, 100));
        return out;
    }
}
