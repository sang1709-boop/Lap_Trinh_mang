package vn.ktd.taskhub.client.feature.task.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.*;
import java.net.*;
import vn.ktd.taskhub.shared.protocol.SecureSockets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import vn.ktd.taskhub.shared.protocol.MessageCodec;

/**
 * Kết nối TCP và phiên làm việc độc lập cho giao diện TV3 (không chỉnh sửa ClientMain).
 */
public final class Tv3SessionClient {
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
    private final Properties props = new Properties();
    private Socket socket;
    private boolean authenticated;
    private long currentUserId;
    private String fullName = "";
    private JsonArray groups = new JsonArray();

    public Tv3SessionClient() {
        try (var in = Tv3SessionClient.class.getResourceAsStream("/client.properties")) {
            if (in != null) props.load(in);
        } catch (IOException ignored) {}
        executor.scheduleWithFixedDelay(() -> {
            if (!authenticated) return;
            try {
                JsonObject res = exchangeSync("HEARTBEAT", new JsonObject());
                if (!res.get("ok").getAsBoolean()) disconnect();
            } catch (IOException ex) {
                disconnect();
            }
        }, 30, 30, TimeUnit.SECONDS);
    }

    public boolean isAuthenticated() { return authenticated; }
    public long getCurrentUserId() { return currentUserId; }
    public String getFullName() { return fullName; }
    public JsonArray getGroups() { return groups; }

    public void login(String studentId, String password, Consumer<JsonObject> onSuccess, Consumer<String> onError) {
        JsonObject data = new JsonObject();
        data.addProperty("studentId", studentId);
        data.addProperty("password", password);
        sendAsync("LOGIN", data, payload -> {
            authenticated = true;
            currentUserId = payload.get("userId").getAsLong();
            fullName = payload.get("fullName").getAsString();
            groups = payload.has("groups") && payload.get("groups").isJsonArray()
                ? payload.getAsJsonArray("groups") : new JsonArray();
            onSuccess.accept(payload);
        }, onError);
    }

    public void logout(Runnable onDone) {
        executor.execute(() -> {
            try {
                if (authenticated && socket != null && !socket.isClosed()) {
                    exchangeSync("LOGOUT", new JsonObject());
                }
            } catch (IOException ignored) {
            } finally {
                disconnect();
                SwingUtilities.invokeLater(onDone);
            }
        });
    }

    public void sendAsync(String action, JsonObject data, Consumer<JsonObject> onSuccess, Consumer<String> onError) {
        executor.execute(() -> {
            try {
                JsonObject reply = exchangeSync(action, data == null ? new JsonObject() : data);
                boolean ok = reply.get("ok").getAsBoolean();
                if (ok) {
                    JsonObject payload = reply.has("data") && reply.get("data").isJsonObject()
                        ? reply.getAsJsonObject("data") : new JsonObject();
                    SwingUtilities.invokeLater(() -> onSuccess.accept(payload));
                } else {
                    String err = reply.has("error") ? reply.get("error").getAsString() : "UNKNOWN_ERROR";
                    if ("SESSION_EXPIRED".equals(err) || "UNAUTHENTICATED".equals(err)) disconnect();
                    SwingUtilities.invokeLater(() -> onError.accept(err));
                }
            } catch (Exception ex) {
                disconnect();
                SwingUtilities.invokeLater(() -> onError.accept("NETWORK_ERROR: " + ex.getMessage()));
            }
        });
    }

    private synchronized JsonObject exchangeSync(String action, JsonObject data) throws IOException {
        if (socket == null || socket.isClosed()) {
            String host = props.getProperty("server.host", "localhost");
            int port = Integer.parseInt(props.getProperty("server.port", "5050"));
            socket = SecureSockets.connect(host, port);
            socket.setSoTimeout(20000);
        }
        String reqId = UUID.randomUUID().toString();
        JsonObject req = new JsonObject();
        req.addProperty("type", "request");
        req.addProperty("requestId", reqId);
        req.addProperty("action", action);
        req.add("data", data);
        MessageCodec.write(new DataOutputStream(socket.getOutputStream()), req);
        JsonObject res = MessageCodec.read(new DataInputStream(socket.getInputStream()));
        if (!"response".equals(res.get("type").getAsString()) || !reqId.equals(res.get("requestId").getAsString())) {
            throw new IOException("Phản hồi không khớp requestId");
        }
        return res;
    }

    public synchronized void disconnect() {
        authenticated = false;
        if (socket != null) {
            try { socket.close(); } catch (IOException ignored) {}
            socket = null;
        }
    }

    public void shutdown() {
        disconnect();
        executor.shutdownNow();
    }
}
