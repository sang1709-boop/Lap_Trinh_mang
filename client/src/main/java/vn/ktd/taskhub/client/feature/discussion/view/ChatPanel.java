package vn.ktd.taskhub.client.feature.discussion.view;

import com.google.gson.*;
import java.awt.*;
import java.util.*;
import javax.swing.*;
import vn.ktd.taskhub.client.AccountView;
import vn.ktd.taskhub.client.feature.discussion.controller.DiscussionController;
import vn.ktd.taskhub.client.feature.task.model.Tv3SessionClient;
import vn.ktd.taskhub.shared.dto.discussion.DiscussionRules;

/**
 * Giao diện Chat nhóm (5.2.1) và Chat riêng tư 1-1 (5.2.2).
 * Kiểu dáng theo giao_dien_demo/Chat.dc.html: nền #F4F6FA, tab gạch chân
 * 3px màu #2748D8, khung tin nhắn trắng viền #E3E8F0, nút Gửi chính
 * #2748D8, ô nhập cao 44px. Chỉ đổi giao diện, không đổi luật chat
 * (tin nhắn 1–1000 ký tự theo DiscussionRules).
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
    private final JButton groupSendBtn = new JButton("Gửi");
    private final JLabel groupHeader = new JLabel();
    private final JLabel groupCount = new JLabel("0 / 1000");

    private final JComboBox<PeerItem> peerBox = new JComboBox<>();
    private final JTextArea privateChatArea = new JTextArea(16, 40);
    private final JTextField privateInput = new JTextField(30);
    private final JButton privateRefreshBtn = new JButton("Tải lại");
    private final JButton privateSendBtn = new JButton("Gửi");
    private final JLabel privateCount = new JLabel("0 / 1000");

    public ChatPanel(Tv3SessionClient session, DiscussionController controller) {
        this.session = session;
        this.controller = controller;
        setLayout(new BorderLayout(8, 8));
        setBackground(AccountView.CANVAS);
        setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        buildUi();
        wireEvents();
    }

    public void loadGroup(long groupId, JsonArray members) {
        this.groupId = groupId;
        peerBox.removeAllItems();
        int others = 0;
        if (members != null) {
            for (var el : members) {
                JsonObject m = el.getAsJsonObject();
                long uid = m.get("user_id").getAsLong();
                if (uid != session.getCurrentUserId()) {
                    others++;
                    peerBox.addItem(new PeerItem(uid, m.get("full_name").getAsString() + " (" + m.get("student_id").getAsString() + ")"));
                }
            }
        }
        groupHeader.setText("Chat nhóm · " + (others + 1) + " thành viên");
        refreshGroupMessages();
        refreshPrivateMessages();
    }

    private static JTextArea messageArea(JTextArea area) {
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(AccountView.font(15, Font.PLAIN));
        area.setForeground(AccountView.INK);
        area.setBackground(Color.WHITE);
        area.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        return area;
    }

    private static JScrollPane areaScroll(JTextArea area) {
        var scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(AccountView.LINE, 1, true));
        scroll.getViewport().setBackground(Color.WHITE);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        return scroll;
    }

    private static JPanel composer(JTextField input, JLabel count, JButton send, JButton refresh) {
        var row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        AccountView.input(input);
        row.add(input, BorderLayout.CENTER);
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        count.setFont(AccountView.font(12, Font.PLAIN));
        count.setForeground(AccountView.MUTED);
        actions.add(count);
        AccountView.buttonSecondary(refresh);
        actions.add(refresh);
        AccountView.buttonPrimary(send);
        actions.add(send);
        row.add(actions, BorderLayout.EAST);
        var wrap = new JPanel(new BorderLayout(0, 4));
        wrap.setOpaque(false);
        wrap.add(AccountView.label("Tin nhắn", 13, Font.BOLD, AccountView.INK), BorderLayout.NORTH);
        wrap.add(row, BorderLayout.CENTER);
        return wrap;
    }

    private void buildUi() {
        JTabbedPane tabs = AccountView.tabs();

        JPanel groupTab = new JPanel(new BorderLayout(0, 12));
        groupTab.setBackground(Color.WHITE);
        groupTab.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        var groupHead = new JPanel(new BorderLayout());
        groupHead.setOpaque(false);
        groupHeader.setFont(AccountView.font(17, Font.BOLD));
        groupHeader.setForeground(AccountView.INK);
        groupHead.add(groupHeader, BorderLayout.WEST);
        var groupHint = AccountView.label("Kênh tách khỏi bình luận task", 13, Font.PLAIN, AccountView.MUTED);
        groupHead.add(groupHint, BorderLayout.EAST);
        groupTab.add(groupHead, BorderLayout.NORTH);
        groupTab.add(areaScroll(messageArea(groupChatArea)), BorderLayout.CENTER);
        groupTab.add(composer(groupInput, groupCount, groupSendBtn, groupRefreshBtn), BorderLayout.SOUTH);
        tabs.addTab("Chat nhóm", groupTab);

        JPanel privateTab = new JPanel(new BorderLayout(0, 12));
        privateTab.setBackground(Color.WHITE);
        privateTab.setBorder(BorderFactory.createEmptyBorder(16, 18, 16, 18));
        JPanel pTop = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        pTop.setOpaque(false);
        var peerLabel = AccountView.label("Người nhận:", 14, Font.BOLD, AccountView.INK);
        pTop.add(peerLabel);
        AccountView.styleComboBox(peerBox);
        pTop.add(peerBox);
        var privateHint = AccountView.label("Chỉ hai người thấy cuộc trò chuyện này", 13, Font.PLAIN, AccountView.MUTED);
        pTop.add(privateHint);
        privateTab.add(pTop, BorderLayout.NORTH);
        privateTab.add(areaScroll(messageArea(privateChatArea)), BorderLayout.CENTER);
        privateTab.add(composer(privateInput, privateCount, privateSendBtn, privateRefreshBtn), BorderLayout.SOUTH);
        tabs.addTab("Chat riêng 1-1", privateTab);

        add(tabs, BorderLayout.CENTER);
    }

    private void wireEvents() {
        groupRefreshBtn.addActionListener(e -> refreshGroupMessages());
        groupSendBtn.addActionListener(e -> sendGroup());
        privateRefreshBtn.addActionListener(e -> refreshPrivateMessages());
        peerBox.addActionListener(e -> refreshPrivateMessages());
        privateSendBtn.addActionListener(e -> sendPrivate());
        groupSendBtn.setEnabled(false);
        privateSendBtn.setEnabled(false);
        AccountView.onChange(groupInput, () -> {
            String body = groupInput.getText().trim();
            groupCount.setText(body.length() + " / 1000");
            groupCount.setForeground(body.length() > 1000 ? AccountView.BAD : AccountView.MUTED);
            groupSendBtn.setEnabled(!body.isEmpty() && body.length() <= 1000);
        });
        AccountView.onChange(privateInput, () -> {
            String body = privateInput.getText().trim();
            privateCount.setText(body.length() + " / 1000");
            privateCount.setForeground(body.length() > 1000 ? AccountView.BAD : AccountView.MUTED);
            privateSendBtn.setEnabled(!body.isEmpty() && body.length() <= 1000);
        });
        groupInput.addActionListener(e -> groupSendBtn.doClick());
        privateInput.addActionListener(e -> privateSendBtn.doClick());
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
