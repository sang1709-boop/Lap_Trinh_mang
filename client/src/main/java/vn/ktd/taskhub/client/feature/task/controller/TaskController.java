package vn.ktd.taskhub.client.feature.task.controller;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Base64;
import java.util.List;
import java.util.function.Consumer;
import vn.ktd.taskhub.client.feature.task.model.Tv3SessionClient;
import vn.ktd.taskhub.shared.dto.task.TaskRules;

/**
 * Controller phía client cho phân hệ Quản lý công việc (3.1, 3.3).
 */
public final class TaskController {
    private final Tv3SessionClient client;

    public TaskController(Tv3SessionClient client) {
        this.client = client;
    }

    public void searchTasks(long groupId, String keyword, String status, String priority, String taskType,
                            Long assigneeId, String fromDeadline, String toDeadline,
                            Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("groupId", groupId);
        if (keyword != null && !keyword.isBlank()) d.addProperty("keyword", keyword.trim());
        if (status != null && !status.isBlank()) d.addProperty("status", status);
        if (priority != null && !priority.isBlank()) d.addProperty("priority", priority);
        if (taskType != null && !taskType.isBlank()) d.addProperty("taskType", taskType);
        if (assigneeId != null && assigneeId > 0) d.addProperty("assigneeId", assigneeId);
        if (fromDeadline != null && !fromDeadline.isBlank()) d.addProperty("fromDeadline", fromDeadline.trim());
        if (toDeadline != null && !toDeadline.isBlank()) d.addProperty("toDeadline", toDeadline.trim());
        client.sendAsync("TASK_SEARCH", d, ok, err);
    }

    public void getDetail(long taskId, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        client.sendAsync("TASK_DETAIL", d, ok, err);
    }

    public void createTask(long groupId, String title, String desc, String type, String priority,
                           double hours, String deadline, long assigneeId, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("groupId", groupId);
        d.addProperty("title", title);
        d.addProperty("description", desc);
        d.addProperty("taskType", type);
        d.addProperty("priority", priority);
        d.addProperty("estimatedHours", hours);
        d.addProperty("deadline", deadline);
        d.addProperty("assigneeId", assigneeId);
        client.sendAsync("TASK_CREATE", d, ok, err);
    }

    public void assignTask(long taskId, long assigneeId, String reason, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        d.addProperty("assigneeId", assigneeId);
        if (reason != null && !reason.isBlank()) d.addProperty("reason", reason.trim());
        client.sendAsync("TASK_ASSIGN", d, ok, err);
    }

    public void createSubtask(long parentTaskId, String title, String desc, String priority,
                              double hours, String deadline, Long assigneeId, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("parentTaskId", parentTaskId);
        d.addProperty("title", title);
        d.addProperty("description", desc);
        d.addProperty("priority", priority);
        d.addProperty("estimatedHours", hours);
        d.addProperty("deadline", deadline);
        if (assigneeId != null && assigneeId > 0) d.addProperty("assigneeId", assigneeId);
        client.sendAsync("SUBTASK_CREATE", d, ok, err);
    }

    public void updateTask(long taskId, String title, String desc, String priority,
                           double hours, String deadline, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        d.addProperty("title", title);
        d.addProperty("description", desc);
        d.addProperty("priority", priority);
        d.addProperty("estimatedHours", hours);
        d.addProperty("deadline", deadline);
        client.sendAsync("TASK_UPDATE", d, ok, err);
    }

    public void extendTask(long taskId, String newDeadline, String reason, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        d.addProperty("newDeadline", newDeadline);
        d.addProperty("reason", reason);
        client.sendAsync("TASK_EXTEND", d, ok, err);
    }

    public void increaseBudget(long taskId, double newHours, String reason, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        d.addProperty("newHours", newHours);
        d.addProperty("reason", reason);
        client.sendAsync("TASK_BUDGET_INCREASE", d, ok, err);
    }

    public void cancelTask(long taskId, String reason, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        d.addProperty("reason", reason);
        client.sendAsync("TASK_CANCEL", d, ok, err);
    }

    public void deleteTask(long taskId, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        client.sendAsync("TASK_DELETE", d, ok, err);
    }

    public void changeStatus(long taskId, String newStatus, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        d.addProperty("newStatus", newStatus);
        client.sendAsync("TASK_STATUS_CHANGE", d, ok, err);
    }

    public void reopenTask(long taskId, String newDeadline, String reason, Long replacementAssigneeId,
                           Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        d.addProperty("newDeadline", newDeadline);
        d.addProperty("reason", reason);
        if (replacementAssigneeId != null && replacementAssigneeId > 0) {
            d.addProperty("replacementAssigneeId", replacementAssigneeId);
        }
        client.sendAsync("TASK_REOPEN", d, ok, err);
    }

    public void submitEvidence(long taskId, List<File> files, Consumer<JsonObject> ok, Consumer<String> err) {
        if (files == null || files.isEmpty() || files.size() > TaskRules.MAX_EVIDENCE_FILES) {
            err.accept("Chọn từ 1 đến " + TaskRules.MAX_EVIDENCE_FILES + " tệp minh chứng.");
            return;
        }
        JsonArray arr = new JsonArray();
        long approxPayloadBytes = 0;
        for (File f : files) {
            if (!TaskRules.validEvidenceExtension(f.getName())) {
                err.accept("Định dạng không hỗ trợ: " + f.getName());
                return;
            }
            if (f.length() <= 0 || f.length() > TaskRules.MAX_EVIDENCE_FILE_BYTES) {
                err.accept("Kích thước tệp không hợp lệ (tối đa 20MB): " + f.getName());
                return;
            }
            try {
                byte[] bytes = Files.readAllBytes(f.toPath());
                String encoded = Base64.getEncoder().encodeToString(bytes);
                approxPayloadBytes += encoded.length() + 128;
                if (approxPayloadBytes > vn.ktd.taskhub.shared.protocol.MessageCodec.MAX_BYTES - 4096) {
                    err.accept("Tổng dung lượng truyền qua một khung TCP vượt giới hạn 1 MiB của giao thức hiện tại.");
                    return;
                }
                JsonObject obj = new JsonObject();
                obj.addProperty("fileName", f.getName());
                obj.addProperty("contentType", Files.probeContentType(f.toPath()));
                obj.addProperty("base64Content", encoded);
                arr.add(obj);
            } catch (IOException ex) {
                err.accept("Không đọc được tệp: " + f.getName());
                return;
            }
        }
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        d.add("files", arr);
        client.sendAsync("EVIDENCE_SUBMIT", d, ok, err);
    }

    public void reviewEvidence(long taskId, long submissionId, String decision, String reason,
                               boolean selfReviewConfirmed, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        d.addProperty("submissionId", submissionId);
        d.addProperty("decision", decision);
        if (reason != null && !reason.isBlank()) d.addProperty("reason", reason.trim());
        d.addProperty("selfReviewConfirmed", selfReviewConfirmed);
        client.sendAsync("EVIDENCE_REVIEW", d, ok, err);
    }
}
