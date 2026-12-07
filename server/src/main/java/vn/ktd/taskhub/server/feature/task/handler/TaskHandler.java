package vn.ktd.taskhub.server.feature.task.handler;

import com.google.gson.JsonObject;
import java.sql.*;
import java.util.Set;
import vn.ktd.taskhub.server.feature.audit.AuditTrail;
import vn.ktd.taskhub.server.feature.task.service.TaskService;
import vn.ktd.taskhub.server.security.SocketSession;

/**
 * Handler điều phối các lệnh thuộc phân hệ Quản lý công việc (3.1, 3.3).
 */
public final class TaskHandler {
    public static final Set<String> ACTIONS = Set.of(
        "TASK_SEARCH", "TASK_DETAIL", "TASK_CREATE", "TASK_ASSIGN",
        "SUBTASK_CREATE", "TASK_UPDATE", "TASK_EXTEND", "TASK_BUDGET_INCREASE",
        "TASK_CANCEL", "TASK_DELETE", "TASK_STATUS_CHANGE", "TASK_REOPEN",
        "EVIDENCE_SUBMIT", "EVIDENCE_REVIEW", "EVIDENCE_DOWNLOAD"
    );

    private TaskHandler() {}

    public static JsonObject handle(Connection db, SocketSession session, String action, JsonObject data) throws SQLException {
        if (!session.active()) {
            JsonObject err = new JsonObject();
            err.addProperty("error", "UNAUTHENTICATED");
            return err;
        }
        db.setAutoCommit(false);
        try {
            JsonObject result = switch (action) {
                case "TASK_SEARCH" -> TaskService.searchTasks(db, session, data);
                case "TASK_DETAIL" -> TaskService.getTaskDetail(db, session, data);
                case "TASK_CREATE" -> TaskService.createTask(db, session, data);
                case "TASK_ASSIGN" -> TaskService.assignTask(db, session, data);
                case "SUBTASK_CREATE" -> TaskService.createSubtask(db, session, data);
                case "TASK_UPDATE" -> TaskService.updateTask(db, session, data);
                case "TASK_EXTEND" -> TaskService.extendTask(db, session, data);
                case "TASK_BUDGET_INCREASE" -> TaskService.increaseBudget(db, session, data);
                case "TASK_CANCEL" -> TaskService.cancelTask(db, session, data);
                case "TASK_DELETE" -> TaskService.deleteTask(db, session, data);
                case "TASK_STATUS_CHANGE" -> TaskService.changeStatus(db, session, data);
                case "TASK_REOPEN" -> TaskService.reopenTask(db, session, data);
                case "EVIDENCE_SUBMIT" -> TaskService.submitEvidence(db, session, data);
                case "EVIDENCE_REVIEW" -> TaskService.reviewEvidence(db, session, data);
                case "EVIDENCE_DOWNLOAD" -> TaskService.downloadEvidence(db, session, data);
                default -> throw new IllegalArgumentException("UNKNOWN_ACTION");
            };
            db.commit();
            return result;
        } catch (IllegalArgumentException ex) {
            db.rollback();
            if (!"TASK_SEARCH".equals(action) && !"TASK_DETAIL".equals(action) && !"EVIDENCE_DOWNLOAD".equals(action)) {
                String failAction = switch (action) {
                    case "TASK_UPDATE", "TASK_EXTEND", "TASK_BUDGET_INCREASE", "TASK_CANCEL" -> "TASK_UPDATE_DENIED";
                    case "TASK_DELETE" -> "TASK_DELETE_DENIED";
                    case "TASK_STATUS_CHANGE", "TASK_REOPEN" -> "TASK_STATUS_DENIED";
                    default -> action + "_FAIL";
                };
                AuditTrail.append(db, session, session.authenticatedUser(), null, failAction, "task", null, null, null, ex.getMessage());
                db.commit();
            }
            JsonObject err = new JsonObject();
            err.addProperty("error", ex.getMessage());
            return err;
        } catch (SQLException | RuntimeException ex) {
            db.rollback();
            throw ex;
        }
    }
}
