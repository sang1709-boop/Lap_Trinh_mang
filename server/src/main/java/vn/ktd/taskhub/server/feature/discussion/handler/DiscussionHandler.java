package vn.ktd.taskhub.server.feature.discussion.handler;

import com.google.gson.JsonObject;
import java.sql.*;
import java.util.Set;
import vn.ktd.taskhub.server.feature.audit.AuditTrail;
import vn.ktd.taskhub.server.feature.discussion.service.DiscussionService;
import vn.ktd.taskhub.server.security.SocketSession;

/**
 * Handler điều phối các lệnh thuộc phân hệ Trao đổi (PH5).
 */
public final class DiscussionHandler {
    public static final Set<String> ACTIONS = Set.of(
        "COMMENT_LIST", "COMMENT_CREATE", "COMMENT_HIDE",
        "CHAT_GROUP_LIST", "CHAT_GROUP_SEND",
        "CHAT_PRIVATE_LIST", "CHAT_PRIVATE_SEND"
    );

    private DiscussionHandler() {}

    public static JsonObject handle(Connection db, SocketSession session, String action, JsonObject data) throws SQLException {
        if (!session.active()) {
            JsonObject err = new JsonObject();
            err.addProperty("error", "UNAUTHENTICATED");
            return err;
        }
        db.setAutoCommit(false);
        try {
            JsonObject result = switch (action) {
                case "COMMENT_LIST" -> DiscussionService.listComments(db, session, data);
                case "COMMENT_CREATE" -> DiscussionService.createComment(db, session, data);
                case "COMMENT_HIDE" -> DiscussionService.hideComment(db, session, data);
                case "CHAT_GROUP_LIST" -> DiscussionService.listGroupMessages(db, session, data);
                case "CHAT_GROUP_SEND" -> DiscussionService.sendGroupMessage(db, session, data);
                case "CHAT_PRIVATE_LIST" -> DiscussionService.listPrivateMessages(db, session, data);
                case "CHAT_PRIVATE_SEND" -> DiscussionService.sendPrivateMessage(db, session, data);
                default -> throw new IllegalArgumentException("UNKNOWN_ACTION");
            };
            db.commit();
            return result;
        } catch (IllegalArgumentException ex) {
            db.rollback();
            if ("COMMENT_CREATE".equals(action) || "CHAT_GROUP_SEND".equals(action) || "CHAT_PRIVATE_SEND".equals(action)) {
                String failAction = "COMMENT_CREATE".equals(action) ? "COMMENT_CREATE_FAIL" : "CHAT_SEND_FAIL";
                AuditTrail.append(db, session, session.authenticatedUser(), null, failAction, "discussion", null, null, null, ex.getMessage());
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
