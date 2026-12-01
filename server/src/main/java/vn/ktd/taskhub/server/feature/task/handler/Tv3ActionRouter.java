package vn.ktd.taskhub.server.feature.task.handler;

import com.google.gson.JsonObject;
import java.sql.Connection;
import java.sql.SQLException;
import vn.ktd.taskhub.server.feature.discussion.handler.DiscussionHandler;
import vn.ktd.taskhub.server.security.SocketSession;

/**
 * Facade hợp nhất toàn bộ các action của TV3 (3.1, 3.3, PH5) để dễ dàng tích hợp vào RequestRouter.
 */
public final class Tv3ActionRouter {
    private Tv3ActionRouter() {}

    public static boolean supports(String action) {
        return TaskHandler.ACTIONS.contains(action) || DiscussionHandler.ACTIONS.contains(action);
    }

    public static JsonObject dispatch(Connection db, SocketSession session, String action, JsonObject data) throws SQLException {
        if (TaskHandler.ACTIONS.contains(action)) {
            return TaskHandler.handle(db, session, action, data);
        }
        if (DiscussionHandler.ACTIONS.contains(action)) {
            return DiscussionHandler.handle(db, session, action, data);
        }
        JsonObject err = new JsonObject();
        err.addProperty("error", "UNKNOWN_ACTION");
        return err;
    }
}
