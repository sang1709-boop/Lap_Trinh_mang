package vn.ktd.taskhub.server.feature.task.service;

import com.google.gson.*;
import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import vn.ktd.taskhub.server.feature.audit.AuditTrail;
import vn.ktd.taskhub.server.feature.task.dao.TaskDao;
import vn.ktd.taskhub.server.security.SocketSession;
import vn.ktd.taskhub.shared.dto.task.TaskRules;

/**
 * Xử lý toàn bộ nghiệp vụ phân hệ Quản lý công việc (3.1 và 3.3 theo đặc tả V13).
 */
public final class TaskService {
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Path EVIDENCE_ROOT = Path.of("storage", "evidence");

    private TaskService() {}

    public static void require(boolean cond, String errorCode) {
        if (!cond) throw new IllegalArgumentException(errorCode);
    }

    private static String str(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        return el != null && el.isJsonPrimitive() ? el.getAsString() : "";
    }

    private static Long optLong(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) return null;
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) return el.getAsLong();
        String s = el.getAsString().trim();
        if (s.isEmpty()) return null;
        try { return Long.parseLong(s); } catch (NumberFormatException ex) { throw new IllegalArgumentException("BAD_REQUEST"); }
    }

    private static long reqLong(JsonObject obj, String key) {
        Long v = optLong(obj, key);
        require(v != null && v > 0, "BAD_REQUEST");
        return v;
    }

    private static Timestamp parseTimestamp(String value, String errorCode) {
        require(value != null && !value.isBlank(), errorCode);
        String normalized = value.trim().replace('T', ' ');
        if (normalized.length() == 16) normalized += ":00";
        try {
            LocalDateTime ldt = LocalDateTime.parse(normalized, TS_FMT);
            return Timestamp.valueOf(ldt);
        } catch (Exception ex) {
            throw new IllegalArgumentException(errorCode);
        }
    }

    private static Timestamp nowServer(Connection db) throws SQLException {
        try (var ps = db.prepareStatement("SELECT NOW(3)"); var rs = ps.executeQuery()) {
            rs.next();
            return rs.getTimestamp(1);
        }
    }

    private static JsonObject requireActiveMember(Connection db, long groupId, long userId, boolean requireActiveGroup) throws SQLException {
        JsonObject m = TaskDao.findActiveMembership(db, groupId, userId, true);
        require(m != null, "PERMISSION_DENIED");
        if (requireActiveGroup) {
            require("active".equals(str(m, "group_status")), "GROUP_DISBANDED");
        }
        return m;
    }

    private static boolean isLeader(JsonObject membership) {
        return "leader".equals(str(membership, "member_role"));
    }

    private static void requireValidAssignee(Connection db, long groupId, long assigneeId) throws SQLException {
        JsonObject m = TaskDao.findActiveMembership(db, groupId, assigneeId, false);
        require(m != null && "active".equals(str(m, "account_status")), "ASSIGNEE_NOT_IN_GROUP");
        require(!TaskDao.isBlockedInGroup(db, groupId, assigneeId), "ASSIGNEE_BLOCKED");
    }

    private static void enqueueNotify(Connection db, String keyPrefix, long targetUserId, long groupId,
                                      long taskId, String eventType, JsonObject extra) throws SQLException {
        JsonObject payload = extra == null ? new JsonObject() : extra.deepCopy();
        payload.addProperty("eventType", eventType);
        payload.addProperty("userId", targetUserId);
        payload.addProperty("groupId", groupId);
        payload.addProperty("taskId", taskId);
        TaskDao.enqueueEvent(db, keyPrefix + ":" + targetUserId + ":" + System.nanoTime(), "notify", payload);
    }

    // --- 3.1.0 Tìm kiếm và lọc task ---
    public static JsonObject searchTasks(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long groupId = reqLong(in, "groupId");
        JsonObject membership = TaskDao.findActiveMembership(db, groupId, actor, false);
        if (membership == null) {
            AuditTrail.append(db, session, actor, groupId, "TASK_SEARCH_DENIED", "group", String.valueOf(groupId), null, null, "PERMISSION_DENIED");
            throw new IllegalArgumentException("PERMISSION_DENIED");
        }
        String from = str(in, "fromDeadline").trim();
        String to = str(in, "toDeadline").trim();
        if (!from.isEmpty() && !to.isEmpty()) {
            Timestamp tsFrom = parseTimestamp(from, "INVALID_DEADLINE_RANGE");
            Timestamp tsTo = parseTimestamp(to, "INVALID_DEADLINE_RANGE");
            require(!tsFrom.after(tsTo), "INVALID_DEADLINE_RANGE");
        }
        JsonArray tasks = TaskDao.searchTasks(
            db, groupId, str(in, "keyword"), str(in, "status"),
            optLong(in, "assigneeId"), str(in, "priority"), from, to, str(in, "taskType"), false);
        JsonObject out = new JsonObject();
        out.add("tasks", tasks);
        out.add("members", TaskDao.listGroupMembers(db, groupId));
        out.addProperty("memberRole", str(membership, "member_role"));
        out.addProperty("groupStatus", str(membership, "group_status"));
        return out;
    }

    // --- Xem chi tiết task + task con + minh chứng ---
    public static JsonObject getTaskDetail(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        JsonObject task = TaskDao.findTaskDetail(db, taskId);
        require(task != null, "TASK_NOT_FOUND");
        long groupId = task.get("group_id").getAsLong();
        JsonObject membership = requireActiveMember(db, groupId, actor, false);
        JsonObject out = new JsonObject();
        out.add("task", task);
        out.add("children", TaskDao.listDirectChildren(db, taskId, false));
        out.add("submissions", TaskDao.listSubmissions(db, taskId));
        out.add("members", TaskDao.listGroupMembers(db, groupId));
        out.addProperty("memberRole", str(membership, "member_role"));
        out.addProperty("groupStatus", str(membership, "group_status"));
        return out;
    }

    // --- 3.1.1 Tạo task cấp đầu + phân công ban đầu ---
    public static JsonObject createTask(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long groupId = reqLong(in, "groupId");
        JsonObject membership = requireActiveMember(db, groupId, actor, true);
        require(isLeader(membership), "PERMISSION_DENIED");

        String title = str(in, "title").trim();
        String description = str(in, "description").trim();
        String taskType = str(in, "taskType").isBlank() ? "simple" : str(in, "taskType").trim();
        String priority = str(in, "priority").isBlank() ? "medium" : str(in, "priority").trim();
        require(TaskRules.validTitle(title, false), "INVALID_TITLE");
        require(TaskRules.validType(taskType), "INVALID_TASK_TYPE");
        require(TaskRules.validPriority(priority), "INVALID_PRIORITY");

        double hours;
        try { hours = in.get("estimatedHours").getAsDouble(); }
        catch (Exception ex) { throw new IllegalArgumentException("INVALID_ESTIMATED_HOURS"); }
        require(TaskRules.validEstimatedHours(hours), "INVALID_ESTIMATED_HOURS");

        Timestamp deadline = parseTimestamp(str(in, "deadline"), "INVALID_DEADLINE");
        require(!deadline.before(nowServer(db)), "DEADLINE_IN_PAST");

        long assigneeId = reqLong(in, "assigneeId");
        requireValidAssignee(db, groupId, assigneeId);

        long taskId = TaskDao.insertTask(db, groupId, null, title, description, taskType, priority, hours, deadline, actor, 0);
        long assignmentId = TaskDao.insertAssignment(db, taskId, assigneeId, actor, 1, "initial", null);
        TaskDao.insertStatusHistory(db, taskId, actor, null, "not_started");
        TaskDao.insertRevision(db, taskId, "TASK_CREATE", actor, null, assignmentId, 1, taskType, "not_started",
            false, hours, deadline, 1, null, null, false, null, null, null);

        JsonObject snapshot = new JsonObject();
        snapshot.addProperty("title", title);
        snapshot.addProperty("taskType", taskType);
        snapshot.addProperty("priority", priority);
        snapshot.addProperty("estimatedHours", hours);
        snapshot.addProperty("deadline", deadline.toString());
        snapshot.addProperty("assigneeId", assigneeId);
        AuditTrail.append(db, session, actor, groupId, "TASK_CREATE", "task", String.valueOf(taskId), null, snapshot, null);
        AuditTrail.append(db, session, actor, groupId, "TASK_ASSIGN", "task", String.valueOf(taskId), null, snapshot, null);
        enqueueNotify(db, "task_assign:" + taskId, assigneeId, groupId, taskId, "TASK_ASSIGNED", snapshot);

        JsonObject out = new JsonObject();
        out.add("task", TaskDao.findTaskDetail(db, taskId));
        return out;
    }

    // --- 3.1.2 Phân công / đổi người cho task chưa bắt đầu ---
    public static JsonObject assignTask(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        long newAssigneeId = reqLong(in, "assigneeId");
        JsonObject task = TaskDao.findTaskForUpdate(db, taskId);
        require(task != null && task.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");
        long groupId = task.get("group_id").getAsLong();

        JsonObject membership = requireActiveMember(db, groupId, actor, true);
        require(isLeader(membership), "PERMISSION_DENIED");
        require("not_started".equals(str(task, "task_status")), "TASK_ALREADY_STARTED");
        requireValidAssignee(db, groupId, newAssigneeId);

        Long oldAssignee = optLong(task, "assignee_user_id");
        Long oldAssignmentId = optLong(task, "assignment_id");
        require(oldAssignee == null || oldAssignee != newAssigneeId, "SAME_ASSIGNEE");

        if (oldAssignmentId != null) {
            TaskDao.closeCurrentAssignment(db, oldAssignmentId);
        }
        int roundNo = task.get("round_no").getAsInt();
        String reason = str(in, "reason").trim();
        long newAssignmentId = TaskDao.insertAssignment(db, taskId, newAssigneeId, actor, roundNo, "reassign", reason.isEmpty() ? null : reason);
        TaskDao.insertRevision(db, taskId, "TASK_ASSIGN", actor, optLong(task, "parent_task_id"), newAssignmentId,
            roundNo, str(task, "task_type"), str(task, "task_status"), false,
            task.get("estimated_hours").getAsDouble(), Timestamp.valueOf(str(task, "deadline")),
            task.get("deadline_version").getAsInt(), null, null, false, null, null, null);

        JsonObject oldSnap = new JsonObject();
        if (oldAssignee != null) oldSnap.addProperty("assigneeId", oldAssignee);
        JsonObject newSnap = new JsonObject();
        newSnap.addProperty("assigneeId", newAssigneeId);
        AuditTrail.append(db, session, actor, groupId, "TASK_ASSIGN", "task", String.valueOf(taskId), oldSnap, newSnap, null);

        enqueueNotify(db, "task_assign:" + taskId, newAssigneeId, groupId, taskId, "TASK_ASSIGNED", newSnap);
        if (oldAssignee != null) {
            enqueueNotify(db, "task_unassign:" + taskId, oldAssignee, groupId, taskId, "TASK_UNASSIGNED", oldSnap);
        }
        JsonObject out = new JsonObject();
        out.add("task", TaskDao.findTaskDetail(db, taskId));
        return out;
    }

    // --- 3.1.3 Chia nhỏ task con ---
    public static JsonObject createSubtask(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long parentId = reqLong(in, "parentTaskId");
        JsonObject parent = TaskDao.findTaskForUpdate(db, parentId);
        require(parent != null && parent.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");

        long groupId = parent.get("group_id").getAsLong();
        JsonObject membership = requireActiveMember(db, groupId, actor, true);
        boolean leader = isLeader(membership);
        Long parentAssignee = optLong(parent, "assignee_user_id");
        require(leader || (parentAssignee != null && parentAssignee == actor), "PERMISSION_DENIED");

        String parentStatus = str(parent, "task_status");
        require("not_started".equals(parentStatus) || "in_progress".equals(parentStatus), "PARENT_TASK_CLOSED");

        String title = str(in, "title").trim();
        String description = str(in, "description").trim();
        String priority = str(in, "priority").isBlank() ? str(parent, "priority") : str(in, "priority").trim();
        require(TaskRules.validTitle(title, true), "INVALID_TITLE");
        require(TaskRules.validPriority(priority), "INVALID_PRIORITY");

        double hours;
        try { hours = in.get("estimatedHours").getAsDouble(); }
        catch (Exception ex) { throw new IllegalArgumentException("INVALID_ESTIMATED_HOURS"); }
        require(TaskRules.validEstimatedHours(hours), "INVALID_ESTIMATED_HOURS");

        Timestamp deadline = parseTimestamp(str(in, "deadline"), "INVALID_DEADLINE");
        Timestamp parentDeadline = Timestamp.valueOf(str(parent, "deadline"));
        require(!deadline.before(nowServer(db)), "DEADLINE_IN_PAST");
        require(!deadline.after(parentDeadline), "SUBTASK_DEADLINE_EXCEEDS_PARENT");

        double usedHours = TaskDao.queryDouble(db,
            "SELECT COALESCE(SUM(estimated_hours), 0) FROM tasks WHERE parent_task_id = ? AND deleted_at IS NULL AND task_status <> 'cancelled'",
            parentId);
        double parentHours = parent.get("estimated_hours").getAsDouble();
        require(usedHours + hours <= parentHours + 1e-6, "BUDGET_EXCEEDED");

        long assigneeId = leader && optLong(in, "assigneeId") != null ? reqLong(in, "assigneeId") : (parentAssignee != null ? parentAssignee : actor);
        if (!leader) {
            require(assigneeId == actor, "PERMISSION_DENIED");
        }
        requireValidAssignee(db, groupId, assigneeId);

        // Nếu việc cha đang là lá in_progress và có minh chứng pending, chuyển thành superseded
        if ("in_progress".equals(parentStatus)) {
            TaskDao.executeUpdate(db, """
                UPDATE evidence_submissions SET review_status = 'superseded', superseded_at = NOW(3)
                WHERE task_id = ? AND review_status = 'pending'
                """, parentId);
        }

        int nextOrder = (int) TaskDao.queryLong(db, "SELECT COALESCE(MAX(sort_order), 0) + 1 FROM tasks WHERE parent_task_id = ?", parentId);
        long subId = TaskDao.insertTask(db, groupId, parentId, title, description, "simple", priority, hours, deadline, actor, nextOrder);
        long assignmentId = TaskDao.insertAssignment(db, subId, assigneeId, actor, 1, "initial", null);
        TaskDao.insertStatusHistory(db, subId, actor, null, "not_started");
        TaskDao.insertRevision(db, subId, "SUBTASK_CREATE", actor, parentId, assignmentId, 1, "simple", "not_started",
            false, hours, deadline, 1, null, null, false, null, null, null);

        JsonObject snap = new JsonObject();
        snap.addProperty("parentTaskId", parentId);
        snap.addProperty("title", title);
        snap.addProperty("estimatedHours", hours);
        snap.addProperty("deadline", deadline.toString());
        snap.addProperty("assigneeId", assigneeId);
        AuditTrail.append(db, session, actor, groupId, "SUBTASK_CREATE", "task", String.valueOf(subId), null, snap, null);
        enqueueNotify(db, "subtask_assign:" + subId, assigneeId, groupId, subId, "TASK_ASSIGNED", snap);

        JsonObject out = new JsonObject();
        out.add("task", TaskDao.findTaskDetail(db, subId));
        return out;
    }

    // --- 3.3.1 Chỉnh sửa thông tin việc chưa bắt đầu ---
    public static JsonObject updateTask(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        JsonObject task = TaskDao.findTaskForUpdate(db, taskId);
        require(task != null && task.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");
        long groupId = task.get("group_id").getAsLong();

        JsonObject membership = requireActiveMember(db, groupId, actor, true);
        require(isLeader(membership), "PERMISSION_DENIED");
        require("not_started".equals(str(task, "task_status")), "TASK_LOCKED");

        Long parentId = optLong(task, "parent_task_id");
        String title = str(in, "title").isBlank() ? str(task, "title") : str(in, "title").trim();
        String description = in.has("description") ? str(in, "description").trim() : str(task, "description");
        String priority = str(in, "priority").isBlank() ? str(task, "priority") : str(in, "priority").trim();
        require(TaskRules.validTitle(title, parentId != null), "INVALID_TITLE");
        require(TaskRules.validPriority(priority), "INVALID_PRIORITY");

        double newHours = in.has("estimatedHours") ? in.get("estimatedHours").getAsDouble() : task.get("estimated_hours").getAsDouble();
        require(TaskRules.validEstimatedHours(newHours), "INVALID_ESTIMATED_HOURS");
        Timestamp newDeadline = in.has("deadline") && !str(in, "deadline").isBlank()
            ? parseTimestamp(str(in, "deadline"), "INVALID_DEADLINE")
            : Timestamp.valueOf(str(task, "deadline"));
        require(!newDeadline.before(nowServer(db)), "DEADLINE_IN_PAST");

        // Ràng buộc phía cha
        if (parentId != null) {
            JsonObject parent = TaskDao.findTaskForUpdate(db, parentId);
            require(!newDeadline.after(Timestamp.valueOf(str(parent, "deadline"))), "DEADLINE_EXCEEDS_PARENT");
            double siblingHours = TaskDao.queryDouble(db,
                "SELECT COALESCE(SUM(estimated_hours),0) FROM tasks WHERE parent_task_id=? AND task_id<>? AND deleted_at IS NULL AND task_status<>'cancelled'",
                parentId, taskId);
            require(siblingHours + newHours <= parent.get("estimated_hours").getAsDouble() + 1e-6, "BUDGET_EXCEEDED");
        }
        // Ràng buộc phía con
        JsonArray children = TaskDao.listDirectChildren(db, taskId, true);
        double childSum = 0;
        for (var c : children) {
            var co = c.getAsJsonObject();
            if ("cancelled".equals(str(co, "task_status"))) continue;
            require(!Timestamp.valueOf(str(co, "deadline")).after(newDeadline), "DEADLINE_BEFORE_CHILD");
            childSum += co.get("estimated_hours").getAsDouble();
        }
        require(childSum <= newHours + 1e-6, "HOURS_BELOW_CHILDREN");

        int deadlineVer = task.get("deadline_version").getAsInt();
        if (!newDeadline.equals(Timestamp.valueOf(str(task, "deadline")))) deadlineVer++;

        TaskDao.executeUpdate(db, """
            UPDATE tasks SET title=?, description=?, priority=?, estimated_hours=?, deadline=?, deadline_version=?
            WHERE task_id=?
            """, title, description, priority, newHours, newDeadline, deadlineVer, taskId);
        TaskDao.insertRevision(db, taskId, "TASK_UPDATE", actor, parentId,
            task.get("assignment_id").getAsLong(), task.get("round_no").getAsInt(),
            str(task, "task_type"), str(task, "task_status"), false, newHours, newDeadline, deadlineVer,
            null, null, false, null, null, null);

        JsonObject oldVal = new JsonObject();
        oldVal.addProperty("title", str(task, "title"));
        oldVal.addProperty("priority", str(task, "priority"));
        oldVal.addProperty("estimatedHours", task.get("estimated_hours").getAsDouble());
        oldVal.addProperty("deadline", str(task, "deadline"));

        JsonObject newVal = new JsonObject();
        newVal.addProperty("title", title);
        newVal.addProperty("priority", priority);
        newVal.addProperty("estimatedHours", newHours);
        newVal.addProperty("deadline", newDeadline.toString());

        AuditTrail.append(db, session, actor, groupId, "TASK_UPDATE", "task", String.valueOf(taskId), oldVal, newVal, null);
        JsonObject out = new JsonObject();
        out.add("task", TaskDao.findTaskDetail(db, taskId));
        return out;
    }

    // --- 3.3.1 Gia hạn công việc (hỗ trợ gia hạn kèm tổ tiên từ gốc xuống) ---
    public static JsonObject extendTask(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        String reason = str(in, "reason").trim();
        require(!reason.isEmpty() && reason.length() <= TaskRules.REASON_MAX, "REASON_REQUIRED");

        Timestamp newDeadline = parseTimestamp(str(in, "newDeadline"), "INVALID_DEADLINE");
        Timestamp now = nowServer(db);
        require(newDeadline.after(now), "DEADLINE_IN_PAST");

        JsonObject target = TaskDao.findTaskForUpdate(db, taskId);
        require(target != null && target.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");
        long groupId = target.get("group_id").getAsLong();
        JsonObject membership = requireActiveMember(db, groupId, actor, true);
        require(isLeader(membership), "PERMISSION_DENIED");
        String st = str(target, "task_status");
        require("not_started".equals(st) || "in_progress".equals(st), "TASK_CLOSED");
        Timestamp oldDeadline = Timestamp.valueOf(str(target, "deadline"));
        require(newDeadline.after(oldDeadline), "NEW_DEADLINE_MUST_BE_AFTER_OLD");

        // Duyệt chuỗi tổ tiên từ gốc xuống để gia hạn đồng thời nếu cần
        List<JsonObject> ancestors = collectAncestorsFromRoot(db, target);
        for (JsonObject anc : ancestors) {
            String ast = str(anc, "task_status");
            require("not_started".equals(ast) || "in_progress".equals(ast), "ANCESTOR_CLOSED");
            Timestamp ancDeadline = Timestamp.valueOf(str(anc, "deadline"));
            if (ancDeadline.before(newDeadline)) {
                int ver = anc.get("deadline_version").getAsInt() + 1;
                long ancId = anc.get("task_id").getAsLong();
                TaskDao.executeUpdate(db, "UPDATE tasks SET deadline=?, deadline_version=? WHERE task_id=?", newDeadline, ver, ancId);
                long assignId = anc.get("assignment_id").getAsLong();
                TaskDao.insertRevision(db, ancId, "EXTEND_CASCADE: " + reason, actor, optLong(anc, "parent_task_id"),
                    assignId, anc.get("round_no").getAsInt(), str(anc, "task_type"), ast, false,
                    anc.get("estimated_hours").getAsDouble(), newDeadline, ver, null, null, false, null, null, null);
                Long owner = optLong(anc, "assignee_user_id");
                if (owner != null) enqueueNotify(db, "task_extend:" + ancId, owner, groupId, ancId, "TASK_EXTENDED", null);
            }
        }

        int newVer = target.get("deadline_version").getAsInt() + 1;
        TaskDao.executeUpdate(db, "UPDATE tasks SET deadline=?, deadline_version=? WHERE task_id=?", newDeadline, newVer, taskId);
        TaskDao.insertRevision(db, taskId, reason, actor, optLong(target, "parent_task_id"),
            target.get("assignment_id").getAsLong(), target.get("round_no").getAsInt(), str(target, "task_type"), st,
            false, target.get("estimated_hours").getAsDouble(), newDeadline, newVer, null, null, false, null, null, null);

        JsonObject oldVal = new JsonObject(); oldVal.addProperty("deadline", oldDeadline.toString());
        JsonObject newVal = new JsonObject(); newVal.addProperty("deadline", newDeadline.toString()); newVal.addProperty("reason", reason);
        AuditTrail.append(db, session, actor, groupId, "TASK_UPDATE", "task", String.valueOf(taskId), oldVal, newVal, null);

        Long assignee = optLong(target, "assignee_user_id");
        if (assignee != null) enqueueNotify(db, "task_extend:" + taskId, assignee, groupId, taskId, "TASK_EXTENDED", newVal);

        JsonObject out = new JsonObject();
        out.add("task", TaskDao.findTaskDetail(db, taskId));
        return out;
    }

    // --- QT-04 Tăng ngân sách giờ của task cha ---
    public static JsonObject increaseBudget(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        String reason = str(in, "reason").trim();
        require(!reason.isEmpty() && reason.length() <= TaskRules.REASON_MAX, "REASON_REQUIRED");

        double newHours;
        try { newHours = in.get("newHours").getAsDouble(); }
        catch (Exception ex) { throw new IllegalArgumentException("INVALID_ESTIMATED_HOURS"); }

        JsonObject target = TaskDao.findTaskForUpdate(db, taskId);
        require(target != null && target.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");
        long groupId = target.get("group_id").getAsLong();
        JsonObject membership = requireActiveMember(db, groupId, actor, true);
        require(isLeader(membership), "PERMISSION_DENIED");
        String st = str(target, "task_status");
        require("not_started".equals(st) || "in_progress".equals(st), "TASK_CLOSED");

        double oldHours = target.get("estimated_hours").getAsDouble();
        require(newHours > oldHours, "NEW_HOURS_MUST_EXCEED_OLD");

        // Nếu vượt giờ tổ tiên, kiểm tra và nâng ngân sách từ gốc xuống
        List<JsonObject> ancestors = collectAncestorsFromRoot(db, target);
        double delta = newHours - oldHours;
        for (int i = ancestors.size() - 1; i >= 0; i--) {
            JsonObject anc = ancestors.get(i);
            long ancId = anc.get("task_id").getAsLong();
            double usedBySiblings = TaskDao.queryDouble(db,
                "SELECT COALESCE(SUM(estimated_hours),0) FROM tasks WHERE parent_task_id=? AND deleted_at IS NULL AND task_status<>'cancelled'",
                ancId);
            double ancHours = anc.get("estimated_hours").getAsDouble();
            if (usedBySiblings + delta > ancHours + 1e-6) {
                double requiredAncHours = usedBySiblings + delta;
                TaskDao.executeUpdate(db, "UPDATE tasks SET estimated_hours=? WHERE task_id=?", requiredAncHours, ancId);
                TaskDao.insertRevision(db, ancId, "BUDGET_CASCADE: " + reason, actor, optLong(anc, "parent_task_id"),
                    anc.get("assignment_id").getAsLong(), anc.get("round_no").getAsInt(), str(anc, "task_type"),
                    str(anc, "task_status"), false, requiredAncHours, Timestamp.valueOf(str(anc, "deadline")),
                    anc.get("deadline_version").getAsInt(), null, null, false, null, null, null);
                JsonObject o = new JsonObject(); o.addProperty("estimatedHours", ancHours);
                JsonObject n = new JsonObject(); n.addProperty("estimatedHours", requiredAncHours); n.addProperty("reason", reason);
                AuditTrail.append(db, session, actor, groupId, "TASK_BUDGET_INCREASE", "task", String.valueOf(ancId), o, n, null);
            }
        }

        TaskDao.executeUpdate(db, "UPDATE tasks SET estimated_hours=? WHERE task_id=?", newHours, taskId);
        TaskDao.insertRevision(db, taskId, reason, actor, optLong(target, "parent_task_id"),
            target.get("assignment_id").getAsLong(), target.get("round_no").getAsInt(), str(target, "task_type"),
            st, false, newHours, Timestamp.valueOf(str(target, "deadline")),
            target.get("deadline_version").getAsInt(), null, null, false, null, null, null);
        JsonObject oldVal = new JsonObject(); oldVal.addProperty("estimatedHours", oldHours);
        JsonObject newVal = new JsonObject(); newVal.addProperty("estimatedHours", newHours); newVal.addProperty("reason", reason);
        AuditTrail.append(db, session, actor, groupId, "TASK_BUDGET_INCREASE", "task", String.valueOf(taskId), oldVal, newVal, null);

        JsonObject out = new JsonObject();
        out.add("task", TaskDao.findTaskDetail(db, taskId));
        return out;
    }

    // --- 3.3.1 Hủy công việc (hủy cả các con còn mở) ---
    public static JsonObject cancelTask(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        String reason = str(in, "reason").trim();
        require(!reason.isEmpty() && reason.length() <= TaskRules.REASON_MAX, "CANCEL_REASON_REQUIRED");

        JsonObject root = TaskDao.findTaskForUpdate(db, taskId);
        require(root != null && root.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");
        long groupId = root.get("group_id").getAsLong();
        JsonObject membership = requireActiveMember(db, groupId, actor, true);
        require(isLeader(membership), "PERMISSION_DENIED");

        String rootStatus = str(root, "task_status");
        require("not_started".equals(rootStatus) || "in_progress".equals(rootStatus), "TASK_ALREADY_CLOSED");

        List<JsonObject> subtree = TaskDao.collectSubtreeForUpdate(db, taskId);
        for (JsonObject node : subtree) {
            String st = str(node, "task_status");
            if ("not_started".equals(st) || "in_progress".equals(st)) {
                long nid = node.get("task_id").getAsLong();
                TaskDao.executeUpdate(db, "UPDATE tasks SET task_status='cancelled', cancelled_at=NOW(3), cancel_reason=? WHERE task_id=?", reason, nid);
                TaskDao.insertStatusHistory(db, nid, actor, st, "cancelled");
                TaskDao.executeUpdate(db, "UPDATE evidence_submissions SET review_status='superseded', superseded_at=NOW(3) WHERE task_id=? AND review_status='pending'", nid);
                TaskDao.insertRevision(db, nid, reason, actor, optLong(node, "parent_task_id"),
                    node.get("assignment_id").getAsLong(), node.get("round_no").getAsInt(), str(node, "task_type"),
                    "cancelled", false, node.get("estimated_hours").getAsDouble(),
                    Timestamp.valueOf(str(node, "deadline")), node.get("deadline_version").getAsInt(),
                    null, null, false, null, null, null);
                Long owner = optLong(node, "assignee_user_id");
                if (owner != null) enqueueNotify(db, "task_cancel:" + nid, owner, groupId, nid, "TASK_CANCELLED", null);
            }
        }
        JsonObject oldVal = new JsonObject(); oldVal.addProperty("status", rootStatus);
        JsonObject newVal = new JsonObject(); newVal.addProperty("status", "cancelled"); newVal.addProperty("reason", reason);
        AuditTrail.append(db, session, actor, groupId, "TASK_CANCEL", "task", String.valueOf(taskId), oldVal, newVal, null);

        JsonObject out = new JsonObject();
        out.addProperty("cancelledCount", subtree.size());
        return out;
    }

    // --- 3.3.2 Xóa mềm task (chỉ khi cả cây là not_started hoặc cancelled) ---
    public static JsonObject deleteTask(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        JsonObject root = TaskDao.findTaskForUpdate(db, taskId);
        require(root != null && root.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");
        long groupId = root.get("group_id").getAsLong();
        JsonObject membership = requireActiveMember(db, groupId, actor, true);
        require(isLeader(membership), "PERMISSION_DENIED");

        List<JsonObject> subtree = TaskDao.collectSubtreeForUpdate(db, taskId);
        for (JsonObject node : subtree) {
            String st = str(node, "task_status");
            require("not_started".equals(st) || "cancelled".equals(st), "SUBTREE_HAS_ACTIVE_OR_COMPLETED");
        }
        for (JsonObject node : subtree) {
            long nid = node.get("task_id").getAsLong();
            TaskDao.executeUpdate(db, "UPDATE tasks SET deleted_at=NOW(3) WHERE task_id=?", nid);
            TaskDao.insertRevision(db, nid, "TASK_DELETE", actor, optLong(node, "parent_task_id"),
                node.get("assignment_id").getAsLong(), node.get("round_no").getAsInt(), str(node, "task_type"),
                str(node, "task_status"), true, node.get("estimated_hours").getAsDouble(),
                Timestamp.valueOf(str(node, "deadline")), node.get("deadline_version").getAsInt(),
                null, null, false, null, null, null);
            Long owner = optLong(node, "assignee_user_id");
            if (owner != null) enqueueNotify(db, "task_delete:" + nid, owner, groupId, nid, "TASK_DELETED", null);
        }
        AuditTrail.append(db, session, actor, groupId, "TASK_DELETE", "task", String.valueOf(taskId), null, null, null);
        JsonObject out = new JsonObject();
        out.addProperty("deletedCount", subtree.size());
        return out;
    }

    // --- 3.3.3 Cập nhật trạng thái task (QT-02, QT-09) ---
    public static JsonObject changeStatus(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        String targetStatus = str(in, "newStatus").trim();
        require("in_progress".equals(targetStatus) || "completed".equals(targetStatus), "INVALID_STATUS_TRANSITION");

        JsonObject task = TaskDao.findTaskForUpdate(db, taskId);
        require(task != null && task.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");
        long groupId = task.get("group_id").getAsLong();
        requireActiveMember(db, groupId, actor, true);

        Long assignee = optLong(task, "assignee_user_id");
        require(assignee != null && assignee == actor, "PERMISSION_DENIED");

        String currentStatus = str(task, "task_status");
        if ("in_progress".equals(targetStatus)) {
            require("not_started".equals(currentStatus), "INVALID_STATUS_TRANSITION");
            if ("multi_stage".equals(str(task, "task_type"))) {
                long openChildren = TaskDao.queryLong(db, "SELECT COUNT(*) FROM tasks WHERE parent_task_id=? AND deleted_at IS NULL", taskId);
                require(openChildren > 0, "MULTI_STAGE_NEEDS_SUBTASKS");
            }
            // QT-02: Kiểm tra đường lên gốc và chuyển tổ tiên not_started -> in_progress
            List<JsonObject> ancestors = collectAncestorsFromRoot(db, task);
            for (JsonObject anc : ancestors) {
                require(anc.get("deleted_at").isJsonNull(), "ANCESTOR_DELETED");
                String ast = str(anc, "task_status");
                require("not_started".equals(ast) || "in_progress".equals(ast), "ANCESTOR_CLOSED");
            }
            for (JsonObject anc : ancestors) {
                if ("not_started".equals(str(anc, "task_status"))) {
                    long ancId = anc.get("task_id").getAsLong();
                    TaskDao.executeUpdate(db, "UPDATE tasks SET task_status='in_progress' WHERE task_id=?", ancId);
                    TaskDao.insertStatusHistory(db, ancId, actor, "not_started", "in_progress");
                    Long ancOwner = optLong(anc, "assignee_user_id");
                    if (ancOwner != null) enqueueNotify(db, "task_start:" + ancId, ancOwner, groupId, ancId, "TASK_STATUS_CHANGED", null);
                }
            }
            TaskDao.executeUpdate(db, "UPDATE tasks SET task_status='in_progress' WHERE task_id=?", taskId);
            TaskDao.insertStatusHistory(db, taskId, actor, "not_started", "in_progress");
        } else {
            // Hoàn thành (completed)
            require("in_progress".equals(currentStatus), "INVALID_STATUS_TRANSITION");
            JsonArray children = TaskDao.listDirectChildren(db, taskId, true);
            long assignmentId = task.get("assignment_id").getAsLong();
            int roundNo = task.get("round_no").getAsInt();
            Timestamp deadline = Timestamp.valueOf(str(task, "deadline"));
            Timestamp now = nowServer(db);

            if (!children.isEmpty() || "multi_stage".equals(str(task, "task_type"))) {
                int validChildren = 0;
                for (var c : children) {
                    String cst = str(c.getAsJsonObject(), "task_status");
                    if ("cancelled".equals(cst)) continue;
                    validChildren++;
                    require("completed".equals(cst), "CHILDREN_NOT_COMPLETED");
                }
                require(validChildren > 0, "NO_ACTIVE_CHILDREN_TO_COMPLETE");
                TaskDao.executeUpdate(db, "UPDATE tasks SET task_status='completed', completed_at=NOW(3) WHERE task_id=?", taskId);
                TaskDao.insertStatusHistory(db, taskId, actor, "in_progress", "completed");
                TaskDao.insertRevision(db, taskId, "TASK_COMPLETE", actor, optLong(task, "parent_task_id"),
                    assignmentId, roundNo, str(task, "task_type"), "completed", false,
                    task.get("estimated_hours").getAsDouble(), deadline, task.get("deadline_version").getAsInt(),
                    null, null, false, null, now, now.after(deadline));
            } else {
                JsonObject latestSub = TaskDao.findLatestSubmission(db, assignmentId, roundNo, true);
                require(latestSub != null && "approved".equals(str(latestSub, "review_status")), "EVIDENCE_NOT_APPROVED");
                Timestamp submittedAt = Timestamp.valueOf(str(latestSub, "submitted_at"));
                boolean late = submittedAt.after(deadline);
                TaskDao.executeUpdate(db, "UPDATE tasks SET task_status='completed', completed_at=NOW(3) WHERE task_id=?", taskId);
                TaskDao.insertStatusHistory(db, taskId, actor, "in_progress", "completed");
                TaskDao.insertRevision(db, taskId, "TASK_COMPLETE", actor, optLong(task, "parent_task_id"),
                    assignmentId, roundNo, str(task, "task_type"), "completed", false,
                    task.get("estimated_hours").getAsDouble(), deadline, task.get("deadline_version").getAsInt(),
                    latestSub.get("submission_id").getAsLong(), "approved",
                    latestSub.get("self_review").getAsBoolean(), submittedAt, now, late);
            }
            // QT-09: Kiểm tra nếu cha đủ điều kiện đóng
            Long parentId = optLong(task, "parent_task_id");
            if (parentId != null) {
                checkParentReadyToClose(db, groupId, parentId);
            }
        }

        JsonObject oldVal = new JsonObject(); oldVal.addProperty("status", currentStatus);
        JsonObject newVal = new JsonObject(); newVal.addProperty("status", targetStatus);
        AuditTrail.append(db, session, actor, groupId, "TASK_STATUS_CHANGE", "task", String.valueOf(taskId), oldVal, newVal, null);

        JsonObject out = new JsonObject();
        out.add("task", TaskDao.findTaskDetail(db, taskId));
        return out;
    }

    // --- QT-03 Mở lại task đã hoàn thành ---
    public static JsonObject reopenTask(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        String reason = str(in, "reason").trim();
        require(!reason.isEmpty() && reason.length() <= TaskRules.REASON_MAX, "REASON_REQUIRED");

        Timestamp newDeadline = parseTimestamp(str(in, "newDeadline"), "INVALID_DEADLINE");
        Timestamp now = nowServer(db);
        require(newDeadline.after(now), "DEADLINE_IN_PAST");

        JsonObject target = TaskDao.findTaskForUpdate(db, taskId);
        require(target != null && target.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");
        long groupId = target.get("group_id").getAsLong();
        JsonObject membership = requireActiveMember(db, groupId, actor, true);
        require(isLeader(membership), "PERMISSION_DENIED");
        require("completed".equals(str(target, "task_status")), "TASK_NOT_COMPLETED");

        List<JsonObject> ancestors = collectAncestorsFromRoot(db, target);
        for (JsonObject anc : ancestors) {
            require(anc.get("deleted_at").isJsonNull(), "ANCESTOR_DELETED");
            require(!"cancelled".equals(str(anc, "task_status")), "ANCESTOR_CANCELLED");
        }

        Long replacementId = optLong(in, "replacementAssigneeId");
        List<JsonObject> toReopen = new ArrayList<>(ancestors);
        toReopen.add(target);

        for (JsonObject node : toReopen) {
            if (!"completed".equals(str(node, "task_status")) && node != target) continue;
            long nid = node.get("task_id").getAsLong();
            Long currentOwner = optLong(node, "assignee_user_id");
            long finalOwner;
            if (currentOwner != null && TaskDao.findActiveMembership(db, groupId, currentOwner, false) != null) {
                finalOwner = currentOwner;
            } else {
                require(replacementId != null, "REPLACEMENT_ASSIGNEE_REQUIRED");
                requireValidAssignee(db, groupId, replacementId);
                finalOwner = replacementId;
            }

            int nextRound = node.get("round_no").getAsInt() + 1;
            int nextVer = node.get("deadline_version").getAsInt() + 1;
            Timestamp nodeDeadline = Timestamp.valueOf(str(node, "deadline"));
            Timestamp effectiveDeadline = (nid == taskId || nodeDeadline.before(newDeadline)) ? newDeadline : nodeDeadline;

            Long assignId = optLong(node, "assignment_id");
            if (currentOwner == null || finalOwner != currentOwner) {
                if (assignId != null) TaskDao.closeCurrentAssignment(db, assignId);
                assignId = TaskDao.insertAssignment(db, nid, finalOwner, actor, nextRound, "reopen", reason);
            }
            TaskDao.executeUpdate(db, """
                UPDATE tasks SET task_status='in_progress', completed_at=NULL, round_no=?, deadline=?, deadline_version=?
                WHERE task_id=?
                """, nextRound, effectiveDeadline, nextVer, nid);
            TaskDao.insertStatusHistory(db, nid, actor, "completed", "in_progress");
            TaskDao.insertRevision(db, nid, reason, actor, optLong(node, "parent_task_id"),
                assignId, nextRound, str(node, "task_type"), "in_progress", false,
                node.get("estimated_hours").getAsDouble(), effectiveDeadline, nextVer,
                null, null, false, null, null, null);
            enqueueNotify(db, "task_reopen:" + nid, finalOwner, groupId, nid, "TASK_REOPENED", null);
        }

        JsonObject newVal = new JsonObject();
        newVal.addProperty("reason", reason);
        newVal.addProperty("newDeadline", newDeadline.toString());
        AuditTrail.append(db, session, actor, groupId, "TASK_REOPEN", "task", String.valueOf(taskId), null, newVal, null);

        JsonObject out = new JsonObject();
        out.add("task", TaskDao.findTaskDetail(db, taskId));
        return out;
    }

    // --- 3.3.4 Nộp minh chứng (tối đa 5 tệp, <= 20MB/tệp) ---
    public static JsonObject submitEvidence(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        JsonObject task = TaskDao.findTaskForUpdate(db, taskId);
        require(task != null && task.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");
        long groupId = task.get("group_id").getAsLong();
        requireActiveMember(db, groupId, actor, true);

        Long assignee = optLong(task, "assignee_user_id");
        require(assignee != null && assignee == actor, "PERMISSION_DENIED");
        require("in_progress".equals(str(task, "task_status")), "TASK_NOT_IN_PROGRESS");

        long childCount = TaskDao.queryLong(db, "SELECT COUNT(*) FROM tasks WHERE parent_task_id=? AND deleted_at IS NULL", taskId);
        require(childCount == 0 && !"multi_stage".equals(str(task, "task_type")), "ONLY_LEAF_TASK_ACCEPTS_EVIDENCE");

        JsonArray filesArr = in.getAsJsonArray("files");
        require(filesArr != null && filesArr.size() >= 1 && filesArr.size() <= TaskRules.MAX_EVIDENCE_FILES, "INVALID_EVIDENCE_FILES");

        List<TaskRules.EvidenceFilePayload> payloads = new ArrayList<>();
        for (var el : filesArr) {
            JsonObject f = el.getAsJsonObject();
            String fname = str(f, "fileName").trim();
            String ctype = str(f, "contentType").isBlank() ? "application/octet-stream" : str(f, "contentType");
            String b64 = str(f, "base64Content");
            byte[] decoded;
            try { decoded = Base64.getDecoder().decode(b64); }
            catch (IllegalArgumentException ex) { throw new IllegalArgumentException("INVALID_FILE_ENCODING"); }
            payloads.add(new TaskRules.EvidenceFilePayload(fname, ctype, decoded.length, b64));
        }
        require(TaskRules.validEvidenceFiles(payloads), "INVALID_EVIDENCE_FILES");

        long assignmentId = task.get("assignment_id").getAsLong();
        int roundNo = task.get("round_no").getAsInt();
        int nextVer = (int) TaskDao.queryLong(db,
            "SELECT COALESCE(MAX(version_no), 0) + 1 FROM evidence_submissions WHERE assignment_id=? AND round_no=?",
            assignmentId, roundNo);

        long submissionId = TaskDao.insertSubmission(db, taskId, assignmentId, roundNo, nextVer, actor);
        Path dir = EVIDENCE_ROOT.resolve("task_" + taskId).resolve("sub_" + submissionId);
        try {
            Files.createDirectories(dir);
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (int i = 0; i < payloads.size(); i++) {
                TaskRules.EvidenceFilePayload p = payloads.get(i);
                byte[] bytes = Base64.getDecoder().decode(p.base64Content());
                String safeName = Path.of(p.fileName()).getFileName().toString().replaceAll("[^A-Za-z0-9._-]", "_");
                Path filePath = dir.resolve((i + 1) + "_" + safeName);
                Files.write(filePath, bytes);
                byte[] sha = md.digest(bytes);
                TaskDao.insertEvidenceFile(db, submissionId, i + 1, p.fileName(), p.contentType(), bytes.length, filePath.toString(), sha);
            }
        } catch (IOException | NoSuchAlgorithmException ex) {
            throw new SQLException("EVIDENCE_STORAGE_ERROR", ex);
        }

        JsonObject snap = new JsonObject();
        snap.addProperty("submissionId", submissionId);
        snap.addProperty("versionNo", nextVer);
        snap.addProperty("fileCount", payloads.size());
        AuditTrail.append(db, session, actor, groupId, "EVIDENCE_SUBMIT", "task", String.valueOf(taskId), null, snap, null);

        // Thông báo cho trưởng nhóm
        JsonObject leader = TaskDao.queryOne(db, "SELECT user_id FROM memberships WHERE group_id=? AND member_role='leader' AND membership_status='active'", groupId);
        if (leader != null) {
            long leaderId = leader.get("user_id").getAsLong();
            if (leaderId != actor) enqueueNotify(db, "evidence_sub:" + submissionId, leaderId, groupId, taskId, "EVIDENCE_SUBMITTED", snap);
        }

        JsonObject out = new JsonObject();
        out.addProperty("submissionId", submissionId);
        out.addProperty("versionNo", nextVer);
        return out;
    }

    // --- 3.3.4 Duyệt minh chứng (kèm xác nhận tự duyệt) ---
    public static JsonObject reviewEvidence(Connection db, SocketSession session, JsonObject in) throws SQLException {
        long actor = session.authenticatedUser();
        long taskId = reqLong(in, "taskId");
        long submissionId = reqLong(in, "submissionId");
        String decision = str(in, "decision").trim(); // approved | returned
        require("approved".equals(decision) || "returned".equals(decision), "INVALID_DECISION");
        String reason = str(in, "reason").trim();
        if ("returned".equals(decision)) {
            require(!reason.isEmpty() && reason.length() <= TaskRules.REASON_MAX, "REVIEW_REASON_REQUIRED");
        }

        JsonObject task = TaskDao.findTaskForUpdate(db, taskId);
        require(task != null && task.get("deleted_at").isJsonNull(), "TASK_NOT_FOUND");
        long groupId = task.get("group_id").getAsLong();
        JsonObject membership = requireActiveMember(db, groupId, actor, true);
        require(isLeader(membership), "PERMISSION_DENIED");
        require("in_progress".equals(str(task, "task_status")), "TASK_NOT_IN_PROGRESS");

        long assignmentId = task.get("assignment_id").getAsLong();
        int roundNo = task.get("round_no").getAsInt();
        JsonObject latest = TaskDao.findLatestSubmission(db, assignmentId, roundNo, true);
        require(latest != null && latest.get("submission_id").getAsLong() == submissionId, "NOT_LATEST_SUBMISSION");
        require("pending".equals(str(latest, "review_status")), "SUBMISSION_ALREADY_REVIEWED");

        long submittedBy = latest.get("submitted_by").getAsLong();
        boolean selfReview = (submittedBy == actor);
        if (selfReview) {
            boolean confirmed = in.has("selfReviewConfirmed") && in.get("selfReviewConfirmed").getAsBoolean();
            require(confirmed, "SELF_REVIEW_CONFIRMATION_REQUIRED");
        }

        TaskDao.executeUpdate(db, """
            UPDATE evidence_submissions
            SET review_status=?, reviewed_by=?, reviewed_at=NOW(3), review_reason=?, self_review=?
            WHERE submission_id=?
            """, decision, actor, reason.isEmpty() ? null : reason, selfReview, submissionId);

        JsonObject snap = new JsonObject();
        snap.addProperty("submissionId", submissionId);
        snap.addProperty("versionNo", latest.get("version_no").getAsInt());
        snap.addProperty("assignmentId", assignmentId);
        snap.addProperty("decision", decision);
        snap.addProperty("selfReview", selfReview);
        if (!reason.isEmpty()) snap.addProperty("reason", reason);

        String auditAction = selfReview ? "EVIDENCE_SELF_REVIEW" : "EVIDENCE_REVIEW";
        AuditTrail.append(db, session, actor, groupId, auditAction, "task", String.valueOf(taskId), null, snap, null);

        if (selfReview) {
            JsonArray members = TaskDao.listGroupMembers(db, groupId);
            for (var m : members) {
                long uid = m.getAsJsonObject().get("user_id").getAsLong();
                if (uid != actor) enqueueNotify(db, "self_review:" + submissionId, uid, groupId, taskId, "EVIDENCE_SELF_REVIEWED", snap);
            }
        } else {
            enqueueNotify(db, "evidence_rev:" + submissionId, submittedBy, groupId, taskId, "EVIDENCE_REVIEWED", snap);
        }

        JsonObject out = new JsonObject();
        out.add("submissions", TaskDao.listSubmissions(db, taskId));
        return out;
    }

    private static List<JsonObject> collectAncestorsFromRoot(Connection db, JsonObject node) throws SQLException {
        List<JsonObject> chain = new ArrayList<>();
        Long parentId = optLong(node, "parent_task_id");
        while (parentId != null) {
            JsonObject anc = TaskDao.findTaskForUpdate(db, parentId);
            if (anc == null) break;
            chain.add(anc);
            parentId = optLong(anc, "parent_task_id");
        }
        Collections.reverse(chain);
        return chain;
    }

    private static void checkParentReadyToClose(Connection db, long groupId, long parentId) throws SQLException {
        JsonObject parent = TaskDao.findTaskForUpdate(db, parentId);
        if (parent == null || !"in_progress".equals(str(parent, "task_status"))) return;
        JsonArray children = TaskDao.listDirectChildren(db, parentId, false);
        int activeCount = 0;
        for (var c : children) {
            String cst = str(c.getAsJsonObject(), "task_status");
            if ("cancelled".equals(cst)) continue;
            activeCount++;
            if (!"completed".equals(cst)) return;
        }
        if (activeCount > 0) {
            Long owner = optLong(parent, "assignee_user_id");
            if (owner != null) enqueueNotify(db, "parent_ready:" + parentId, owner, groupId, parentId, "PARENT_READY_TO_CLOSE", null);
        }
    }
}
