package vn.ktd.taskhub.client.feature.discussion.controller;

import com.google.gson.JsonObject;
import java.util.function.Consumer;
import vn.ktd.taskhub.client.feature.task.model.Tv3SessionClient;

/**
 * Controller phía client cho phân hệ Trao đổi (PH5: Bình luận task, Chat nhóm, Chat riêng 1-1).
 */
public final class DiscussionController {
    private final Tv3SessionClient client;

    public DiscussionController(Tv3SessionClient client) {
        this.client = client;
    }

    public void listComments(long taskId, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        client.sendAsync("COMMENT_LIST", d, ok, err);
    }

    public void createComment(long taskId, String body, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("taskId", taskId);
        d.addProperty("body", body);
        client.sendAsync("COMMENT_CREATE", d, ok, err);
    }

    public void hideComment(long commentId, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("commentId", commentId);
        client.sendAsync("COMMENT_HIDE", d, ok, err);
    }

    public void listGroupMessages(long groupId, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("groupId", groupId);
        client.sendAsync("CHAT_GROUP_LIST", d, ok, err);
    }

    public void sendGroupMessage(long groupId, String body, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("groupId", groupId);
        d.addProperty("body", body);
        client.sendAsync("CHAT_GROUP_SEND", d, ok, err);
    }

    public void listPrivateMessages(long groupId, long peerUserId, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("groupId", groupId);
        d.addProperty("peerUserId", peerUserId);
        client.sendAsync("CHAT_PRIVATE_LIST", d, ok, err);
    }

    public void sendPrivateMessage(long groupId, long recipientId, String body, Consumer<JsonObject> ok, Consumer<String> err) {
        JsonObject d = new JsonObject();
        d.addProperty("groupId", groupId);
        d.addProperty("recipientId", recipientId);
        d.addProperty("body", body);
        client.sendAsync("CHAT_PRIVATE_SEND", d, ok, err);
    }
}
