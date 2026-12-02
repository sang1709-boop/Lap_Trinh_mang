package vn.ktd.taskhub.client.feature.task.view;

import com.google.gson.*;
import java.awt.*;
import java.io.File;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import vn.ktd.taskhub.client.feature.discussion.controller.DiscussionController;
import vn.ktd.taskhub.client.feature.task.controller.TaskController;
import vn.ktd.taskhub.client.feature.task.model.Tv3SessionClient;
import vn.ktd.taskhub.shared.dto.discussion.DiscussionRules;
import vn.ktd.taskhub.shared.dto.task.TaskRules;

/**
 * Giao diện Quản lý công việc (3.1, 3.3) và Bình luận trong task (5.1.1).
 */
public final class TaskWorkspacePanel extends JPanel {
    private record MemberItem(long userId, String label) {
        @Override public String toString() { return label; }
    }

    private final Tv3SessionClient session;
    private final TaskController taskCtrl;
    private final DiscussionController discussionCtrl;

    private long groupId;
    private String memberRole = "member";
    private String groupStatus = "active";
    private Long selectedTaskId;
    private JsonObject selectedTask;
    private JsonArray members = new JsonArray();
    private JsonArray currentTasks = new JsonArray();
    private JsonArray currentSubmissions = new JsonArray();

    private final JTextField searchField = new JTextField(10);
    private final JComboBox<String> statusFilter = new JComboBox<>(new String[]{"", "not_started", "in_progress", "completed", "cancelled"});
    private final JComboBox<String> priorityFilter = new JComboBox<>(new String[]{"", "high", "medium", "low"});
    private final JComboBox<String> typeFilter = new JComboBox<>(new String[]{"", "simple", "multi_stage"});
    private final JComboBox<MemberItem> assigneeFilter = new JComboBox<>();
    private final JTextField fromDeadlineField = new JTextField(12);
    private final JTextField toDeadlineField = new JTextField(12);
    private final JButton searchBtn = new JButton("Tìm / Lọc");
    private final JButton createBtn = new JButton("+ Tạo task");

    private final DefaultTableModel tableModel = new DefaultTableModel(
        new String[]{"Mã", "Tên việc", "Loại", "Ưu tiên", "Hạn", "Trạng thái", "Người nhận", "Ghi chú"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable taskTable = new JTable(tableModel);

    private final JLabel detailTitle = new JLabel("Chọn một công việc để xem chi tiết");
    private final JTextArea detailInfo = new JTextArea(4, 30);
    private final JButton assignBtn = new JButton("Phân công");
    private final JButton editBtn = new JButton("Sửa");
    private final JButton subtaskBtn = new JButton("+ Chia nhỏ");
    private final JButton extendBtn = new JButton("Gia hạn");
    private final JButton budgetBtn = new JButton("Tăng giờ");
    private final JButton startBtn = new JButton("Bắt đầu");
    private final JButton completeBtn = new JButton("Hoàn thành");
    private final JButton cancelBtn = new JButton("Hủy việc");
    private final JButton deleteBtn = new JButton("Xóa");
    private final JButton reopenBtn = new JButton("Mở lại");

    private final DefaultTableModel subModel = new DefaultTableModel(new String[]{"Mã", "Tên việc con", "Hạn", "Giờ", "Trạng thái", "Người nhận"}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable subTable = new JTable(subModel);

    private final JTextArea evidenceArea = new JTextArea(7, 30);
    private final JButton submitEvidenceBtn = new JButton("Nộp tệp minh chứng (tối đa 5 tệp)");
    private final JButton approveEvidenceBtn = new JButton("Duyệt Đạt");
    private final JButton returnEvidenceBtn = new JButton("Trả lại");

    private final JTextArea commentList = new JTextArea(7, 30);
    private final JTextField commentInput = new JTextField(24);
    private final JLabel commentCounter = new JLabel("0/500");
    private final JButton sendCommentBtn = new JButton("Gửi");
    private final JButton hideCommentBtn = new JButton("Ẩn bình luận (ID)");

    public TaskWorkspacePanel(Tv3SessionClient session, TaskController taskCtrl, DiscussionController discussionCtrl) {
        this.session = session;
        this.taskCtrl = taskCtrl;
        this.discussionCtrl = discussionCtrl;
        setLayout(new BorderLayout(8, 8));
        buildUi();
        wireEvents();
    }

    public void loadGroup(long groupId) {
        this.groupId = groupId;
        this.selectedTaskId = null;
        this.selectedTask = null;
        refreshTasks();
    }

    public JsonArray getMembers() { return members; }

    private void buildUi() {
        JPanel filterWrap = new JPanel();
        filterWrap.setLayout(new BoxLayout(filterWrap, BoxLayout.Y_AXIS));
        JPanel filterRow1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        filterRow1.add(new JLabel("Từ khóa:")); filterRow1.add(searchField);
        filterRow1.add(new JLabel("Trạng thái:")); filterRow1.add(statusFilter);
        filterRow1.add(new JLabel("Ưu tiên:")); filterRow1.add(priorityFilter);
        filterRow1.add(new JLabel("Loại:")); filterRow1.add(typeFilter);
        filterRow1.add(searchBtn);
        filterRow1.add(createBtn);
        JPanel filterRow2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        filterRow2.add(new JLabel("Người nhận:")); filterRow2.add(assigneeFilter);
        filterRow2.add(new JLabel("Hạn từ (yyyy-MM-dd HH:mm:ss):")); filterRow2.add(fromDeadlineField);
        filterRow2.add(new JLabel("đến:")); filterRow2.add(toDeadlineField);
        filterWrap.add(filterRow1);
        filterWrap.add(filterRow2);
        add(filterWrap, BorderLayout.NORTH);

        taskTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane leftPane = new JScrollPane(taskTable);

        JPanel rightPane = new JPanel(new BorderLayout(6, 6));
        JPanel headerBox = new JPanel(new BorderLayout(4, 4));
        detailTitle.setFont(detailTitle.getFont().deriveFont(Font.BOLD, 14f));
        detailInfo.setEditable(false);
        detailInfo.setLineWrap(true);
        headerBox.add(detailTitle, BorderLayout.NORTH);
        headerBox.add(new JScrollPane(detailInfo), BorderLayout.CENTER);

        JPanel actionBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        for (JButton b : List.of(assignBtn, editBtn, subtaskBtn, extendBtn, budgetBtn, startBtn, completeBtn, cancelBtn, deleteBtn, reopenBtn)) {
            actionBar.add(b);
        }
        headerBox.add(actionBar, BorderLayout.SOUTH);
        rightPane.add(headerBox, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Task con", new JScrollPane(subTable));

        JPanel evPanel = new JPanel(new BorderLayout(4, 4));
        evidenceArea.setEditable(false);
        evPanel.add(new JScrollPane(evidenceArea), BorderLayout.CENTER);
        JPanel evBtns = new JPanel(new FlowLayout(FlowLayout.LEFT));
        evBtns.add(submitEvidenceBtn);
        evBtns.add(approveEvidenceBtn);
        evBtns.add(returnEvidenceBtn);
        evPanel.add(evBtns, BorderLayout.SOUTH);
        tabs.addTab("Minh chứng", evPanel);

        JPanel cmtPanel = new JPanel(new BorderLayout(4, 4));
        commentList.setEditable(false);
        commentList.setLineWrap(true);
        cmtPanel.add(new JScrollPane(commentList), BorderLayout.CENTER);
        JPanel cmtBottom = new JPanel(new FlowLayout(FlowLayout.LEFT));
        cmtBottom.add(commentInput);
        cmtBottom.add(commentCounter);
        cmtBottom.add(sendCommentBtn);
        cmtBottom.add(hideCommentBtn);
        cmtPanel.add(cmtBottom, BorderLayout.SOUTH);
        tabs.addTab("Bình luận", cmtPanel);

        rightPane.add(tabs, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPane, rightPane);
        split.setDividerLocation(540);
        add(split, BorderLayout.CENTER);
    }

    private void wireEvents() {
        searchBtn.addActionListener(e -> refreshTasks());
        taskTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && taskTable.getSelectedRow() >= 0) {
                int row = taskTable.getSelectedRow();
                if (row < currentTasks.size()) {
                    selectedTaskId = currentTasks.get(row).getAsJsonObject().get("task_id").getAsLong();
                    refreshDetail();
                }
            }
        });
        createBtn.addActionListener(e -> openCreateTaskDialog());
        assignBtn.addActionListener(e -> openAssignDialog());
        editBtn.addActionListener(e -> openEditTaskDialog());
        subtaskBtn.addActionListener(e -> openCreateSubtaskDialog());
        extendBtn.addActionListener(e -> openExtendDialog());
        budgetBtn.addActionListener(e -> openBudgetDialog());
        startBtn.addActionListener(e -> changeStatus("in_progress"));
        completeBtn.addActionListener(e -> changeStatus("completed"));
        cancelBtn.addActionListener(e -> openCancelDialog());
        deleteBtn.addActionListener(e -> confirmDelete());
        reopenBtn.addActionListener(e -> openReopenDialog());
        submitEvidenceBtn.addActionListener(e -> chooseAndSubmitEvidence());
        approveEvidenceBtn.addActionListener(e -> reviewLatestEvidence("approved", false));
        returnEvidenceBtn.addActionListener(e -> reviewLatestEvidence("returned", false));
        sendCommentBtn.addActionListener(e -> submitComment());
        hideCommentBtn.addActionListener(e -> promptHideComment());

        commentInput.getDocument().addDocumentListener(new DocumentListener() {
            private void update() {
                commentCounter.setText(commentInput.getText().length() + "/" + DiscussionRules.COMMENT_MAX_LENGTH);
            }
            public void insertUpdate(DocumentEvent e) { update(); }
            public void removeUpdate(DocumentEvent e) { update(); }
            public void changedUpdate(DocumentEvent e) { update(); }
        });
    }

    public void refreshTasks() {
        if (groupId <= 0) return;
        MemberItem selectedAssignee = (MemberItem) assigneeFilter.getSelectedItem();
        Long filterAssigneeId = selectedAssignee != null && selectedAssignee.userId > 0 ? selectedAssignee.userId : null;
        taskCtrl.searchTasks(groupId, searchField.getText(),
            (String) statusFilter.getSelectedItem(), (String) priorityFilter.getSelectedItem(),
            (String) typeFilter.getSelectedItem(), filterAssigneeId,
            fromDeadlineField.getText(), toDeadlineField.getText(),
            res -> {
                memberRole = str(res, "memberRole");
                groupStatus = str(res, "groupStatus");
                members = res.has("members") ? res.getAsJsonArray("members") : new JsonArray();
                long prevFilterId = filterAssigneeId != null ? filterAssigneeId : 0L;
                assigneeFilter.removeAllItems();
                assigneeFilter.addItem(new MemberItem(0L, "Tất cả"));
                for (MemberItem mi : memberChoices()) {
                    assigneeFilter.addItem(mi);
                    if (mi.userId == prevFilterId) assigneeFilter.setSelectedItem(mi);
                }
                currentTasks = res.has("tasks") ? res.getAsJsonArray("tasks") : new JsonArray();
                tableModel.setRowCount(0);
                for (var el : currentTasks) {
                    JsonObject t = el.getAsJsonObject();
                    String badge = "multi_stage".equals(str(t, "task_type")) && t.get("child_count").getAsInt() == 0
                        ? "Cần chia nhỏ" : str(t, "latest_review_status");
                    tableModel.addRow(new Object[]{
                        t.get("task_id").getAsLong(), str(t, "title"), str(t, "task_type"),
                        str(t, "priority"), str(t, "deadline"), str(t, "task_status"),
                        str(t, "assignee_name"), badge
                    });
                }
                createBtn.setEnabled("leader".equals(memberRole) && "active".equals(groupStatus));
                if (selectedTaskId != null) refreshDetail();
            }, this::showError);
    }

    private void refreshDetail() {
        if (selectedTaskId == null) return;
        taskCtrl.getDetail(selectedTaskId, res -> {
            selectedTask = res.getAsJsonObject("task");
            detailTitle.setText("#" + selectedTask.get("task_id").getAsLong() + " · " + str(selectedTask, "title"));
            detailInfo.setText(String.format(
                "Trạng thái: %s | Loại: %s | Ưu tiên: %s | Ước tính: %s giờ | Hạn: %s\nNgười phụ trách: %s (%s)\nMô tả: %s",
                str(selectedTask, "task_status"), str(selectedTask, "task_type"), str(selectedTask, "priority"),
                str(selectedTask, "estimated_hours"), str(selectedTask, "deadline"),
                str(selectedTask, "assignee_name"), str(selectedTask, "assignee_student_id"),
                str(selectedTask, "description")
            ));
            subModel.setRowCount(0);
            for (var el : res.getAsJsonArray("children")) {
                JsonObject c = el.getAsJsonObject();
                subModel.addRow(new Object[]{
                    c.get("task_id").getAsLong(), str(c, "title"), str(c, "deadline"),
                    str(c, "estimated_hours"), str(c, "task_status"), str(c, "assignee_name")
                });
            }
            currentSubmissions = res.getAsJsonArray("submissions");
            StringBuilder evText = new StringBuilder();
            for (var el : currentSubmissions) {
                JsonObject s = el.getAsJsonObject();
                evText.append(String.format("Vòng %d - Phiên bản %d | Trạng thái: %s %s| Nộp bởi: %s lúc %s\n",
                    s.get("round_no").getAsInt(), s.get("version_no").getAsInt(), str(s, "review_status"),
                    s.get("self_review").getAsBoolean() ? "[Tự duyệt] " : "",
                    str(s, "submitted_by_name"), str(s, "submitted_at")));
                if (!str(s, "review_reason").isEmpty()) evText.append("  Lý do: ").append(str(s, "review_reason")).append("\n");
                for (var f : s.getAsJsonArray("files")) {
                    JsonObject fo = f.getAsJsonObject();
                    evText.append("  - ").append(str(fo, "file_name")).append(" (").append(fo.get("file_size_bytes").getAsLong()).append(" B)\n");
                }
            }
            evidenceArea.setText(evText.isEmpty() ? "Chưa có bản nộp minh chứng nào." : evText.toString());
            updateButtonsState();
            loadComments();
        }, this::showError);
    }

    private void loadComments() {
        if (selectedTaskId == null) return;
        discussionCtrl.listComments(selectedTaskId, res -> {
            StringBuilder sb = new StringBuilder();
            for (var el : res.getAsJsonArray("comments")) {
                JsonObject c = el.getAsJsonObject();
                boolean hidden = c.has("hidden_at") && !c.get("hidden_at").isJsonNull();
                sb.append(String.format("[#%d] %s (%s) %s: %s\n",
                    c.get("comment_id").getAsLong(), str(c, "full_name"), str(c, "student_id"),
                    str(c, "created_at"), hidden ? "<Bình luận đã bị ẩn>" : str(c, "body")));
            }
            commentList.setText(sb.isEmpty() ? "Chưa có bình luận." : sb.toString());
        }, this::showError);
    }

    private void updateButtonsState() {
        boolean activeGrp = "active".equals(groupStatus);
        boolean leader = "leader".equals(memberRole);
        String st = selectedTask == null ? "" : str(selectedTask, "task_status");
        long assigneeId = selectedTask != null && selectedTask.has("assignee_user_id") && !selectedTask.get("assignee_user_id").isJsonNull()
            ? selectedTask.get("assignee_user_id").getAsLong() : -1;
        boolean isOwner = assigneeId == session.getCurrentUserId();

        assignBtn.setEnabled(activeGrp && leader && "not_started".equals(st));
        editBtn.setEnabled(activeGrp && leader && "not_started".equals(st));
        subtaskBtn.setEnabled(activeGrp && (leader || isOwner) && ("not_started".equals(st) || "in_progress".equals(st)));
        extendBtn.setEnabled(activeGrp && leader && ("not_started".equals(st) || "in_progress".equals(st)));
        budgetBtn.setEnabled(activeGrp && leader && ("not_started".equals(st) || "in_progress".equals(st)));
        cancelBtn.setEnabled(activeGrp && leader && ("not_started".equals(st) || "in_progress".equals(st)));
        deleteBtn.setEnabled(activeGrp && leader && ("not_started".equals(st) || "cancelled".equals(st)));
        reopenBtn.setEnabled(activeGrp && leader && "completed".equals(st));
        startBtn.setEnabled(activeGrp && isOwner && "not_started".equals(st));
        completeBtn.setEnabled(activeGrp && isOwner && "in_progress".equals(st));
        submitEvidenceBtn.setEnabled(activeGrp && isOwner && "in_progress".equals(st));
        approveEvidenceBtn.setEnabled(activeGrp && leader && "in_progress".equals(st));
        returnEvidenceBtn.setEnabled(activeGrp && leader && "in_progress".equals(st));
        sendCommentBtn.setEnabled(activeGrp && selectedTask != null);
        hideCommentBtn.setEnabled(activeGrp && leader && selectedTask != null);
    }

    private MemberItem[] memberChoices() {
        List<MemberItem> list = new ArrayList<>();
        for (var el : members) {
            JsonObject m = el.getAsJsonObject();
            list.add(new MemberItem(m.get("user_id").getAsLong(),
                str(m, "full_name") + " (" + str(m, "student_id") + ") - " + str(m, "member_role")));
        }
        return list.toArray(new MemberItem[0]);
    }

    private void openCreateTaskDialog() {
        JTextField titleF = new JTextField(20);
        JTextField descF = new JTextField(20);
        JComboBox<String> typeF = new JComboBox<>(new String[]{"simple", "multi_stage"});
        JComboBox<String> prioF = new JComboBox<>(new String[]{"medium", "high", "low"});
        JTextField hoursF = new JTextField("4", 8);
        JTextField deadlineF = new JTextField("2026-12-31 23:59:00", 18);
        JComboBox<MemberItem> assigneeF = new JComboBox<>(memberChoices());

        JPanel p = new JPanel(new GridLayout(0, 2, 6, 6));
        p.add(new JLabel("Tên task (3-100 ký tự):")); p.add(titleF);
        p.add(new JLabel("Mô tả:")); p.add(descF);
        p.add(new JLabel("Loại task:")); p.add(typeF);
        p.add(new JLabel("Độ ưu tiên:")); p.add(prioF);
        p.add(new JLabel("Ước tính (giờ > 0):")); p.add(hoursF);
        p.add(new JLabel("Deadline (yyyy-MM-dd HH:mm:ss):")); p.add(deadlineF);
        p.add(new JLabel("Người phụ trách:")); p.add(assigneeF);

        if (JOptionPane.showConfirmDialog(this, p, "Tạo công việc mới", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        MemberItem chosen = (MemberItem) assigneeF.getSelectedItem();
        if (chosen == null) return;
        double h;
        try { h = Double.parseDouble(hoursF.getText().trim()); } catch (NumberFormatException ex) { showError("Giờ ước tính không hợp lệ"); return; }
        taskCtrl.createTask(groupId, titleF.getText(), descF.getText(), (String) typeF.getSelectedItem(),
            (String) prioF.getSelectedItem(), h, deadlineF.getText(), chosen.userId,
            res -> { showInfo("Đã tạo công việc mới."); refreshTasks(); }, this::showError);
    }

    private void openEditTaskDialog() {
        if (selectedTaskId == null || selectedTask == null) return;
        JTextField titleF = new JTextField(str(selectedTask, "title"), 20);
        JTextField descF = new JTextField(str(selectedTask, "description"), 20);
        JComboBox<String> prioF = new JComboBox<>(new String[]{"medium", "high", "low"});
        prioF.setSelectedItem(str(selectedTask, "priority"));
        JTextField hoursF = new JTextField(str(selectedTask, "estimated_hours"), 8);
        JTextField deadlineF = new JTextField(str(selectedTask, "deadline"), 18);

        JPanel p = new JPanel(new GridLayout(0, 2, 6, 6));
        p.add(new JLabel("Tên task:")); p.add(titleF);
        p.add(new JLabel("Mô tả:")); p.add(descF);
        p.add(new JLabel("Độ ưu tiên:")); p.add(prioF);
        p.add(new JLabel("Ước tính (giờ):")); p.add(hoursF);
        p.add(new JLabel("Deadline (yyyy-MM-dd HH:mm:ss):")); p.add(deadlineF);
        if (JOptionPane.showConfirmDialog(this, p, "Chỉnh sửa công việc (3.3.1)", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        double h;
        try { h = Double.parseDouble(hoursF.getText().trim()); } catch (NumberFormatException ex) { showError("Giờ ước tính không hợp lệ"); return; }
        taskCtrl.updateTask(selectedTaskId, titleF.getText(), descF.getText(), (String) prioF.getSelectedItem(),
            h, deadlineF.getText(), res -> { showInfo("Đã cập nhật công việc."); refreshTasks(); }, this::showError);
    }

    private void openAssignDialog() {
        if (selectedTaskId == null) return;
        JComboBox<MemberItem> assigneeF = new JComboBox<>(memberChoices());
        if (JOptionPane.showConfirmDialog(this, assigneeF, "Chọn người phụ trách mới", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        MemberItem chosen = (MemberItem) assigneeF.getSelectedItem();
        if (chosen == null) return;
        taskCtrl.assignTask(selectedTaskId, chosen.userId, "", res -> { showInfo("Đã phân công lại."); refreshTasks(); }, this::showError);
    }

    private void openCreateSubtaskDialog() {
        if (selectedTaskId == null) return;
        JTextField titleF = new JTextField(20);
        JTextField hoursF = new JTextField("2", 8);
        JTextField deadlineF = new JTextField(str(selectedTask, "deadline"), 18);
        JComboBox<MemberItem> assigneeF = new JComboBox<>(memberChoices());
        JPanel p = new JPanel(new GridLayout(0, 2, 6, 6));
        p.add(new JLabel("Tên việc con:")); p.add(titleF);
        p.add(new JLabel("Ước tính (giờ):")); p.add(hoursF);
        p.add(new JLabel("Hạn mốc:")); p.add(deadlineF);
        if ("leader".equals(memberRole)) { p.add(new JLabel("Người phụ trách:")); p.add(assigneeF); }
        if (JOptionPane.showConfirmDialog(this, p, "Chia nhỏ task con", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        double h;
        try { h = Double.parseDouble(hoursF.getText().trim()); } catch (NumberFormatException ex) { showError("Giờ không hợp lệ"); return; }
        Long assignee = "leader".equals(memberRole) && assigneeF.getSelectedItem() != null
            ? ((MemberItem) assigneeF.getSelectedItem()).userId : null;
        taskCtrl.createSubtask(selectedTaskId, titleF.getText(), "", "medium", h, deadlineF.getText(), assignee,
            res -> { showInfo("Đã thêm việc con."); refreshTasks(); }, this::showError);
    }

    private void openExtendDialog() {
        if (selectedTaskId == null) return;
        JTextField dl = new JTextField(str(selectedTask, "deadline"), 18);
        JTextField reason = new JTextField(20);
        JPanel p = new JPanel(new GridLayout(0, 2, 6, 6));
        p.add(new JLabel("Hạn mới (yyyy-MM-dd HH:mm:ss):")); p.add(dl);
        p.add(new JLabel("Lý do gia hạn:")); p.add(reason);
        if (JOptionPane.showConfirmDialog(this, p, "Gia hạn công việc", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        taskCtrl.extendTask(selectedTaskId, dl.getText(), reason.getText(), res -> { showInfo("Đã gia hạn."); refreshTasks(); }, this::showError);
    }

    private void openBudgetDialog() {
        if (selectedTaskId == null) return;
        JTextField hrs = new JTextField(str(selectedTask, "estimated_hours"), 10);
        JTextField reason = new JTextField(20);
        JPanel p = new JPanel(new GridLayout(0, 2, 6, 6));
        p.add(new JLabel("Ngân sách giờ mới:")); p.add(hrs);
        p.add(new JLabel("Lý do tăng:")); p.add(reason);
        if (JOptionPane.showConfirmDialog(this, p, "Tăng ngân sách giờ (QT-04)", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        double h;
        try { h = Double.parseDouble(hrs.getText().trim()); } catch (NumberFormatException ex) { showError("Giờ không hợp lệ"); return; }
        taskCtrl.increaseBudget(selectedTaskId, h, reason.getText(), res -> { showInfo("Đã tăng ngân sách giờ."); refreshTasks(); }, this::showError);
    }

    private void openCancelDialog() {
        if (selectedTaskId == null) return;
        String reason = JOptionPane.showInputDialog(this, "Nhập lý do hủy (sẽ hủy cả các việc con còn mở):");
        if (reason == null || reason.isBlank()) return;
        taskCtrl.cancelTask(selectedTaskId, reason, res -> { showInfo("Đã hủy công việc."); refreshTasks(); }, this::showError);
    }

    private void confirmDelete() {
        if (selectedTaskId == null) return;
        if (JOptionPane.showConfirmDialog(this, "Xác nhận ẩn vĩnh viễn cây công việc này?", "Xóa task", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        taskCtrl.deleteTask(selectedTaskId, res -> { selectedTaskId = null; showInfo("Đã ẩn công việc."); refreshTasks(); }, this::showError);
    }

    private void openReopenDialog() {
        if (selectedTaskId == null) return;
        JTextField dl = new JTextField("2026-12-31 23:59:00", 18);
        JTextField reason = new JTextField(20);
        JComboBox<MemberItem> replacementF = new JComboBox<>();
        replacementF.addItem(new MemberItem(0L, "(Giữ người phụ trách cũ nếu còn trong nhóm)"));
        for (MemberItem mi : memberChoices()) replacementF.addItem(mi);
        JPanel p = new JPanel(new GridLayout(0, 2, 6, 6));
        p.add(new JLabel("Hạn vòng mới:")); p.add(dl);
        p.add(new JLabel("Lý do mở lại:")); p.add(reason);
        p.add(new JLabel("Người thay thế (nếu cần):")); p.add(replacementF);
        if (JOptionPane.showConfirmDialog(this, p, "Mở lại công việc (QT-03)", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        MemberItem chosen = (MemberItem) replacementF.getSelectedItem();
        Long replId = chosen != null && chosen.userId > 0 ? chosen.userId : null;
        taskCtrl.reopenTask(selectedTaskId, dl.getText(), reason.getText(), replId, res -> { showInfo("Đã mở lại công việc."); refreshTasks(); }, this::showError);
    }

    private void changeStatus(String targetStatus) {
        if (selectedTaskId == null) return;
        taskCtrl.changeStatus(selectedTaskId, targetStatus, res -> { showInfo("Đã cập nhật trạng thái."); refreshTasks(); }, this::showError);
    }

    private void chooseAndSubmitEvidence() {
        if (selectedTaskId == null) return;
        JFileChooser fc = new JFileChooser();
        fc.setMultiSelectionEnabled(true);
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        List<File> files = Arrays.asList(fc.getSelectedFiles());
        taskCtrl.submitEvidence(selectedTaskId, files, res -> { showInfo("Đã nộp minh chứng."); refreshTasks(); }, this::showError);
    }

    private void reviewLatestEvidence(String decision, boolean confirmedSelfReview) {
        if (selectedTaskId == null || currentSubmissions.isEmpty()) { showError("Chưa có bản nộp để duyệt."); return; }
        JsonObject latest = currentSubmissions.get(0).getAsJsonObject();
        long subId = latest.get("submission_id").getAsLong();
        String reason = "";
        if ("returned".equals(decision)) {
            reason = JOptionPane.showInputDialog(this, "Nhập lý do trả lại:");
            if (reason == null || reason.isBlank()) return;
        }
        final String finalReason = reason;
        taskCtrl.reviewEvidence(selectedTaskId, subId, decision, finalReason, confirmedSelfReview,
            res -> { showInfo("Đã ghi nhận kết quả duyệt."); refreshTasks(); },
            err -> {
                if ("SELF_REVIEW_CONFIRMATION_REQUIRED".equals(err)) {
                    int ok = JOptionPane.showConfirmDialog(this,
                        "Cảnh báo Tự duyệt: Bạn đang duyệt minh chứng do chính mình nộp. Tiếp tục xác nhận?",
                        "Xác nhận tự duyệt", JOptionPane.YES_NO_OPTION);
                    if (ok == JOptionPane.YES_OPTION) reviewLatestEvidence(decision, true);
                } else showError(err);
            });
    }

    private void submitComment() {
        if (selectedTaskId == null) return;
        String text = commentInput.getText().trim();
        if (!DiscussionRules.validCommentBody(text)) { showError("Bình luận 1–500 ký tự."); return; }
        discussionCtrl.createComment(selectedTaskId, text, res -> { commentInput.setText(""); loadComments(); }, this::showError);
    }

    private void promptHideComment() {
        String idStr = JOptionPane.showInputDialog(this, "Nhập ID bình luận cần ẩn:");
        if (idStr == null || idStr.isBlank()) return;
        try {
            long cid = Long.parseLong(idStr.trim());
            discussionCtrl.hideComment(cid, res -> loadComments(), this::showError);
        } catch (NumberFormatException ex) { showError("ID không hợp lệ."); }
    }

    private static String str(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return "";
        return obj.get(key).getAsString();
    }

    private void showInfo(String msg) { JOptionPane.showMessageDialog(this, msg, "Thông báo", JOptionPane.INFORMATION_MESSAGE); }
    private void showError(String msg) { JOptionPane.showMessageDialog(this, msg, "Lỗi", JOptionPane.ERROR_MESSAGE); }
}
