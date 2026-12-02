package vn.ktd.taskhub.server.feature.task.service;

import com.google.gson.JsonObject;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import vn.ktd.taskhub.server.feature.task.dao.TaskDao;

/**
 * Dịch vụ bàn giao công việc (2.3.5) do TV3 cung cấp để tích hợp với TaskHandoverPort của TV2.
 */
public final class TaskHandoverService {
    private TaskHandoverService() {}

    public static void handover(Connection db, long taskId, long oldAssignmentId, long oldUserId,
                                long newUserId, long actorId, String reason) throws SQLException {
        JsonObject task = TaskDao.findTaskForUpdate(db, taskId);
        TaskService.require(task != null && task.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");
        String status = task.get("task_status").getAsString();
        TaskService.require("not_started".equals(status) || "in_progress".equals(status), "TASK_CLOSED");

        long groupId = task.get("group_id").getAsLong();
        JsonObject newMember = TaskDao.findActiveMembership(db, groupId, newUserId, false);
        TaskService.require(newMember != null && "active".equals(newMember.get("account_status").getAsString()), "ASSIGNEE_NOT_IN_GROUP");
        TaskService.require(!TaskDao.isBlockedInGroup(db, groupId, newUserId), "ASSIGNEE_BLOCKED");

        TaskDao.closeCurrentAssignment(db, oldAssignmentId);
        TaskDao.executeUpdate(db, """
            UPDATE evidence_submissions SET review_status='superseded', superseded_at=NOW(3)
            WHERE assignment_id=? AND review_status='pending'
            """, oldAssignmentId);

        int roundNo = task.get("round_no").getAsInt();
        long newAssignId = TaskDao.insertAssignment(db, taskId, newUserId, actorId, roundNo, "handover", reason);
        Long parentId = task.has("parent_task_id") && !task.get("parent_task_id").isJsonNull()
            ? task.get("parent_task_id").getAsLong() : null;
        TaskDao.insertRevision(db, taskId, "HANDOVER: " + (reason == null ? "" : reason), actorId, parentId,
            newAssignId, roundNo, task.get("task_type").getAsString(), status, false,
            task.get("estimated_hours").getAsDouble(), Timestamp.valueOf(task.get("deadline").getAsString()),
            task.get("deadline_version").getAsInt(), null, null, false, null, null, null);

        JsonObject payload = new JsonObject();
        payload.addProperty("eventType", "TASK_ASSIGNED");
        payload.addProperty("userId", newUserId);
        payload.addProperty("groupId", groupId);
        payload.addProperty("taskId", taskId);
        payload.addProperty("handoverFrom", oldUserId);
        TaskDao.enqueueEvent(db, "handover:" + taskId + ":" + newUserId + ":" + System.nanoTime(), "notify", payload);
    }
}
