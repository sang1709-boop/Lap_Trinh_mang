package vn.ktd.taskhub.server;

import com.google.gson.*;
import java.awt.*;
import java.awt.event.*;
import java.net.Socket;
import java.time.LocalTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.swing.*;

final class ServerMonitor {
    private static final Set<String> VISIBLE_FIELDS = Set.of("message", "taskId", "groupId",
            "status", "priority", "userId", "unreadCount", "format", "period", "hours");
    final Set<Socket> clients = ConcurrentHashMap.newKeySet();
    private final Deque<String> traffic = new ArrayDeque<>(), notices = new ArrayDeque<>();
    private volatile boolean listening = true;

    void stopped() { listening = false; }

    synchronized void notice(String recipient, String body) {
        if (notices.size() == 100) notices.removeFirst();
        notices.addLast(LocalTime.now().withNano(0) + "  " + recipient + "\n" + body);
    }

    synchronized void packet(Socket socket, String direction, JsonObject json) {
        // Only display known non-secret scalar values. Files and credentials stay out of the log.
        var summary = new JsonObject();
        for (var key : new String[]{"type","action","requestId","ok","error"}) {
            var value = json.get(key);
            if (value == null || !value.isJsonPrimitive()) continue;
            if (value.getAsString().length() <= 100) summary.add(key, value);
        }
        var data = json.get("data");
        if (data != null && data.isJsonObject()) {
            var fields = new JsonObject();
            for (String key : data.getAsJsonObject().keySet()) {
                if (fields.size() >= 32) break;
                if (key.length() > 64) continue;
                JsonElement field = data.getAsJsonObject().get(key);
                if (VISIBLE_FIELDS.contains(key) && field.isJsonPrimitive() && field.getAsString().length() <= 160)
                    fields.add(key, field);
                else fields.addProperty(key, "…");
            }
            summary.add("data", fields);
        }
        if (traffic.size() == 250) traffic.removeFirst();
        traffic.addLast(LocalTime.now().withNano(0) + " " + socket.getRemoteSocketAddress()
                + " " + direction + " " + summary);
    }

    void show(String address, Runnable stop) {
        JFrame frame = new JFrame("KTD · Máy chủ TCP");
        JLabel status = new JLabel();
        JButton stopButton = new JButton("Dừng Server");
        stopButton.addActionListener(e -> stop.run());
        JPanel header = new JPanel(new BorderLayout());
        header.add(status); header.add(stopButton, BorderLayout.EAST);
        JTextArea peers = area(), log = area(), inbox = area();
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Nhật ký JSON", new JScrollPane(log));
        tabs.addTab("Thông báo cho quản trị viên", new JScrollPane(inbox));
        JScrollPane connected = new JScrollPane(peers);
        connected.setBorder(BorderFactory.createTitledBorder("Client đang kết nối"));
        frame.add(header, BorderLayout.NORTH);
        frame.add(new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, connected, tabs));
        Runnable refresh = () -> {
            status.setText((listening ? "Listening" : "Stopped") + "   TCP " + address);
            stopButton.setEnabled(listening);
            peers.setText(String.join("\n", clients.stream().map(s -> s.getRemoteSocketAddress().toString()).sorted().toList()));
            synchronized (this) {
                update(log, String.join("\n", traffic));
                update(inbox, String.join("\n\n", notices));
            }
        };
        var timer = new javax.swing.Timer(500, e -> refresh.run());
        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            public void windowClosed(WindowEvent e) { timer.stop(); stop.run(); }
        });
        frame.setSize(920, 540);
        refresh.run(); frame.setVisible(true); timer.start();
    }

    private static JTextArea area() {
        var text = new JTextArea(8, 20);
        text.setEditable(false);
        return text;
    }

    private static void update(JTextArea area, String content) {
        if (!area.getText().equals(content)) {
            area.setText(content);
            area.setCaretPosition(area.getDocument().getLength());
        }
    }
}
