package vn.ktd.taskhub.client.feature.task;
import vn.ktd.taskhub.client.UserErrors;

import com.google.gson.JsonObject;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.*;
import vn.ktd.taskhub.client.feature.discussion.controller.DiscussionController;
import vn.ktd.taskhub.client.feature.discussion.view.ChatPanel;
import vn.ktd.taskhub.client.feature.task.controller.TaskController;
import vn.ktd.taskhub.client.feature.task.model.Tv3SessionClient;
import vn.ktd.taskhub.client.feature.task.view.TaskWorkspacePanel;

/**
 * Ứng dụng Desktop độc lập cho TV3 (Quản lý công việc 3.1, 3.3 và Trao đổi PH5).
 */
public final class Tv3DesktopApp {
    private record GroupItem(long groupId, String label) {
        @Override public String toString() { return label; }
    }

    private final Tv3SessionClient session = new Tv3SessionClient();
    private final TaskController taskCtrl = new TaskController(session);
    private final DiscussionController discussionCtrl = new DiscussionController(session);

    private final JFrame frame = new JFrame("KTD Task Hub – TV3: Công việc & Trao đổi");
    private final CardLayout cards = new CardLayout();
    private final JPanel root = new JPanel(cards);

    private final JTextField studentField = new JTextField(16);
    private final JPasswordField passwordField = new JPasswordField(16);
    private final JButton loginBtn = new JButton("Đăng nhập");

    private final JComboBox<GroupItem> groupSelect = new JComboBox<>();
    private final JLabel userLabel = new JLabel();
    private final JButton logoutBtn = new JButton("Đăng xuất");

    private final TaskWorkspacePanel taskPanel = new TaskWorkspacePanel(session, taskCtrl, discussionCtrl);
    private final ChatPanel chatPanel = new ChatPanel(session, discussionCtrl);

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Tv3DesktopApp().show());
    }

    private void show() {
        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) { session.shutdown(); }
        });

        JPanel loginPane = new JPanel(new GridBagLayout());
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 8));
        form.setBorder(BorderFactory.createTitledBorder("Đăng nhập KTD Task Hub"));
        form.add(new JLabel("MSSV:")); form.add(studentField);
        form.add(new JLabel("Mật khẩu:")); form.add(vn.ktd.taskhub.client.AccountView.passwordInput(passwordField,"Mật khẩu"));
        form.add(new JLabel()); form.add(loginBtn);
        loginPane.add(form);

        JPanel mainPane = new JPanel(new BorderLayout(8, 8));
        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 6));
        topBar.add(userLabel);
        topBar.add(new JLabel("Nhóm:"));
        topBar.add(groupSelect);
        topBar.add(logoutBtn);
        mainPane.add(topBar, BorderLayout.NORTH);

        JTabbedPane mainTabs = new JTabbedPane();
        mainTabs.addTab("Công việc & Minh chứng", taskPanel);
        mainTabs.addTab("Trao đổi (Chat)", chatPanel);
        mainPane.add(mainTabs, BorderLayout.CENTER);

        root.add(loginPane, "login");
        root.add(mainPane, "main");
        frame.setContentPane(root);

        loginBtn.addActionListener(e -> doLogin());
        logoutBtn.addActionListener(e -> session.logout(() -> cards.show(root, "login")));
        groupSelect.addActionListener(e -> loadSelectedGroup());
        mainTabs.addChangeListener(e -> {
            if (mainTabs.getSelectedComponent() == chatPanel && groupSelect.getSelectedItem() instanceof GroupItem gi) {
                chatPanel.loadGroup(gi.groupId, taskPanel.getMembers());
            }
        });

        frame.setSize(1180, 720);
        frame.setLocationByPlatform(true);
        frame.setVisible(true);
    }

    private void doLogin() {
        loginBtn.setEnabled(false);
        session.login(studentField.getText().trim(), new String(passwordField.getPassword()),
            res -> {
                loginBtn.setEnabled(true);
                userLabel.setText("Xin chào: " + session.getFullName());
                groupSelect.removeAllItems();
                for (var el : session.getGroups()) {
                    JsonObject g = el.getAsJsonObject();
                    groupSelect.addItem(new GroupItem(g.get("group_id").getAsLong(),
                        g.get("name").getAsString() + " (" + g.get("member_role").getAsString() + ")"));
                }
                cards.show(root, "main");
                loadSelectedGroup();
            },
            err -> {
                loginBtn.setEnabled(true);
                JOptionPane.showMessageDialog(frame, UserErrors.message(err), "Lỗi", JOptionPane.ERROR_MESSAGE);
            });
    }

    private void loadSelectedGroup() {
        if (groupSelect.getSelectedItem() instanceof GroupItem gi) {
            taskPanel.loadGroup(gi.groupId);
            chatPanel.loadGroup(gi.groupId, taskPanel.getMembers());
        }
    }
}
