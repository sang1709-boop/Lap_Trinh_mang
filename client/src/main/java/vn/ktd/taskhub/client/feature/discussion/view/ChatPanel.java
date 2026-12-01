package vn.ktd.taskhub.client.feature.discussion.view;

import com.google.gson.*;
import java.awt.*;
import java.util.*;
import javax.swing.*;
import vn.ktd.taskhub.client.feature.discussion.controller.DiscussionController;
import vn.ktd.taskhub.client.feature.task.model.Tv3SessionClient;
import vn.ktd.taskhub.shared.dto.discussion.DiscussionRules;

/**
 * Giao diện Chat nhóm (5.2.1) và Chat riêng tư 1-1 (5.2.2).
 */
public final class ChatPanel extends JPanel {
    private record PeerItem(long userId, String label) {
        @Override public String toString() { return label; }
    }

    private final Tv3SessionClient session;
    private final DiscussionController controller;
    private long groupId;

    private final JTextArea groupChatArea = new JTextArea(16, 40);
    private final JTextField groupInput = new JTextField(30);
    private final JButton groupRefreshBtn = new JButton("Tải lại");
    private final JButton groupSendBtn = new JButton("Gửi nhóm");

    private final JComboBox<PeerItem> peerBox = new JComboBox<>();
    private final JTextArea privateChatArea = new JTextArea(16, 40);
    private final JTextField privateInput = new JTextField(30);
    private final JButton privateRefreshBtn = new JButton("Tải lại");
    private final JButton privateSendBtn = new JButton("Gửi riêng");

    public ChatPanel(Tv3SessionClient session, DiscussionController controller) {
        this.session = session;
        this.controller = controller;
        setLayout(new BorderLayout(8, 8));
        buildUi();
        wireEvents();
    }

    public void loadGroup(long groupId, JsonArray members) {
        this.groupId = groupId;
        peerBox.removeAllItems();
        if (members != null) {
            for (var el : members) {
                JsonObject m = el.getAsJsonObject();
                long uid = m.get("user_id").getAsLong();
                if (uid != session.getCurrentUserId()) {
                    peerBox.addItem(new PeerItem(uid, m.get("full_name").getAsString() + " (" + m.get("student_id").getAsString() + ")"));
                }
            }
        }
        refreshGroupMessages();
        refreshPrivateMessages();
    }

    private void buildUi() {
        JTabbedPane tabs = new JTabbedPane();

        JPanel groupTab = new JPanel(new BorderLayout(6, 6));
        groupChatArea.setEditable(false);
        groupChatArea.setLineWrap(true);
        groupTab.add(new JScrollPane(groupChatArea), BorderLayout.CENTER);
        JPanel gBottom = new JPanel(new FlowLayout(FlowLayout.LEFT));
        gBottom.add(groupInput);
        gBottom.add(groupSendBtn);
        gBottom.add(groupRefreshBtn);
        groupTab.add(gBottom, BorderLayout.SOUTH);
        tabs.addTab("Chat nhóm", groupTab);

        JPanel privateTab = new JPanel(new BorderLayout(6, 6));
        JPanel pTop = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pTop.add(new JLabel("Người nhận:"));
        pTop.add(peerBox);
        pTop.add(privateRefreshBtn);
        privateTab.add(pTop, BorderLayout.NORTH);
        privateChatArea.setEditable(false);
        privateChatArea.setLineWrap(true);
        privateTab.add(new JScrollPane(privateChatArea), BorderLayout.CENTER);
        JPanel pBottom = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pBottom.add(privateInput);
        pBottom.add(privateSendBtn);
        privateTab.add(pBottom, BorderLayout.SOUTH);
        tabs.addTab("Chat riêng 1-1", privateTab);

        add(tabs, BorderLayout.CENTER);
    }

    private void wireEvents() {
        groupRefreshBtn.addActionListener(e -> refreshGroupMessages());
        groupSendBtn.addActionListener(e -> sendGroup());
        privateRefreshBtn.addActionListener(e -> refreshPrivateMessages());
        peerBox.addActionListener(e -> refreshPrivateMessages());
        privateSendBtn.addActionListener(e -> sendPrivate());
    }

    private void refreshGroupMessages() {
        if (groupId <= 0) return;
        controller.listGroupMessages(groupId, res -> renderMessages(groupChatArea, res.getAsJsonArray("messages")), this::showError);
    }

    private void sendGroup() {
        if (groupId <= 0) return;
        String text = groupInput.getText().trim();
        if (!DiscussionRules.validChatBody(text)) { showError("Tin nhắn 1–1000 ký tự."); return; }
        controller.sendGroupMessage(groupId, text, res -> {
            groupInput.setText("");
            renderMessages(groupChatArea, res.getAsJsonArray("messages"));
        }, this::showError);
    }

    private void refreshPrivateMessages() {
        if (groupId <= 0) return;
        PeerItem peer = (PeerItem) peerBox.getSelectedItem();
        if (peer == null) { privateChatArea.setText("Chưa có thành viên khác trong nhóm."); return; }
        controller.listPrivateMessages(groupId, peer.userId, res -> renderMessages(privateChatArea, res.getAsJsonArray("messages")), this::showError);
    }

    private void sendPrivate() {
        if (groupId <= 0) return;
        PeerItem peer = (PeerItem) peerBox.getSelectedItem();
        if (peer == null) return;
        String text = privateInput.getText().trim();
        if (!DiscussionRules.validChatBody(text)) { showError("Tin nhắn 1–1000 ký tự."); return; }
        controller.sendPrivateMessage(groupId, peer.userId, text, res -> {
            privateInput.setText("");
            renderMessages(privateChatArea, res.getAsJsonArray("messages"));
        }, this::showError);
    }

    private static void renderMessages(JTextArea area, JsonArray arr) {
        if (arr == null || arr.isEmpty()) { area.setText("Chưa có tin nhắn nào."); return; }
        java.util.List<String> lines = new ArrayList<>();
        for (int i = arr.size() - 1; i >= 0; i--) {
            JsonObject m = arr.get(i).getAsJsonObject();
            lines.add(String.format("[%s] %s (%s): %s",
                m.get("created_at").getAsString(), m.get("full_name").getAsString(),
                m.get("student_id").getAsString(), m.get("body").getAsString()));
        }
        area.setText(String.join("\n", lines));
    }

    private void showError(String msg) { JOptionPane.showMessageDialog(this, msg, "Lỗi", JOptionPane.ERROR_MESSAGE); }
}
