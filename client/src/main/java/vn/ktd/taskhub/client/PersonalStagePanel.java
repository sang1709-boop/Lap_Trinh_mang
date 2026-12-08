package vn.ktd.taskhub.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.*;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import javax.swing.*;
import vn.ktd.taskhub.client.feature.TeamPanel;

final class PersonalStagePanel extends JPanel {
    private final TeamPanel.Grid grid = new TeamPanel.Grid(
            new String[]{"title","task_status","estimated_hours","deadline","full_name"},
            "Công đoạn","Trạng thái","Giờ dự kiến","Hạn chót","Phụ trách");
    private final JLabel hint = new JLabel("Đang tải công đoạn…");
    private final TeamPanel.Caller api;
    private final JsonObject task;
    private final String parentDeadline;
    private final boolean editable;
    private final boolean multiStage;
    private JsonArray assignedStages = new JsonArray();

    PersonalStagePanel(TeamPanel.Caller api, JsonObject task, String parentDeadline, boolean multiStage, boolean editable) {
        super(new BorderLayout(4,4));
        this.api = api;
        this.task = task;
        this.parentDeadline = parentDeadline;
        this.editable = editable;
        this.multiStage = multiStage;
        add(grid);
        var footer = new JPanel(new BorderLayout());
        footer.add(hint, BorderLayout.NORTH);
        if (editable) {
            var buttons = new JPanel(new FlowLayout(FlowLayout.LEADING));
            var create = new JButton("Thêm công đoạn");
            var start = new JButton("Bắt đầu công đoạn");
            var finish = new JButton("Hoàn thành công đoạn");
            create.addActionListener(e -> create());
            start.addActionListener(e -> changeStatus("not_started","in_progress"));
            finish.addActionListener(e -> changeStatus("in_progress","completed"));
            buttons.add(create);
            buttons.add(start);
            buttons.add(finish);
            footer.add(buttons);
        }
        add(footer, BorderLayout.SOUTH);
    }

    void load(JsonArray assigned, JsonArray personal) {
        assignedStages = assigned;
        showStages(personal);
    }

    JsonObject selected() {
        return grid.selected();
    }

    void onOpenStage(java.util.function.Consumer<JsonObject> handler) {
        grid.onOpen(() -> {
            var row = grid.selected();
            if (row != null && row.has("task_id") && !row.has("subtask_id")) {
                handler.accept(row);
            }
        });
    }

    private void showStages(JsonArray personal) {
        var rows = mergeStages(personal);
        grid.showRows(rows);
        hint.setText(multiStage && assignedStages.isEmpty()
                ? "Việc nhiều giai đoạn cần có việc con trước khi bắt đầu. Dùng + Chia nhỏ để tạo việc con."
                : rows.isEmpty() && editable
                ? "Bạn có thể chia nhỏ công việc hoặc thực hiện trực tiếp."
                : rows.isEmpty() ? "Chưa có công đoạn." : " ");
    }

    private void create() {
        var title = new JTextField(26);
        var hours = new JSpinner(new SpinnerNumberModel(1.0, 0.01, 99999.99, 0.25));
        var deadline = new JTextField(parentDeadline);
        var form = new JPanel(new GridLayout(0,1,4,4));
        form.add(new JLabel("Tên công đoạn")); form.add(title);
        form.add(new JLabel("Số giờ dự kiến")); form.add(hours);
        form.add(new JLabel("Hạn chót (năm-tháng-ngày giờ:phút)")); form.add(deadline);
        form.add(new JLabel("Hạn công việc cha: " + parentDeadline));
        while (JOptionPane.showConfirmDialog(this, form, "Thêm công đoạn cá nhân",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            String name = title.getText().trim();
            if (name.isEmpty() || name.length() > 100) {
                JOptionPane.showMessageDialog(this, "Nhập tên công đoạn từ 1 đến 100 ký tự.");
                continue;
            }
            Timestamp due;
            try {
                hours.commitEdit();
                due = Timestamp.valueOf(LocalDateTime.parse(deadline.getText().trim().replace(' ', 'T')));
            } catch (java.text.ParseException | java.time.DateTimeException ex) {
                JOptionPane.showMessageDialog(this, "Kiểm tra số giờ và hạn chót, ví dụ 2026-12-08 15:30.");
                continue;
            }
            var data = task.deepCopy();
            data.addProperty("title", name);
            data.addProperty("hours", (Number)hours.getValue());
            data.addProperty("deadline", due.toString());
            send("PERSONAL_STAGE_CREATE", data);
            return;
        }
    }

    private void changeStatus(String previous, String next) {
        var row = grid.selected();
        if (row == null || (!row.has("subtask_id") && !row.has("task_id"))) {
            JOptionPane.showMessageDialog(this, "Chọn một công đoạn trong bảng.");
            return;
        }
        if (!previous.equals(row.get("task_status").getAsString())) {
            JOptionPane.showMessageDialog(this, previous.equals("not_started")
                    ? "Chỉ có thể bắt đầu công đoạn chưa thực hiện." : "Hãy bắt đầu công đoạn trước khi hoàn thành.");
            return;
        }
        if (row.has("subtask_id")) {
            var data = task.deepCopy();
            data.add("stageId", row.get("subtask_id"));
            data.addProperty("status", next);
            send("PERSONAL_STAGE_STATUS", data);
        } else {
            var data = new JsonObject();
            data.add("taskId", row.get("task_id"));
            data.addProperty("newStatus", next);
            api.send("TASK_STATUS_CHANGE", data, reply -> {
                row.addProperty("task_status", next);
                grid.showRows(mergeStages(null));
            });
        }
    }

    private JsonArray lastPersonal = new JsonArray();

    private JsonArray mergeStages(JsonArray personal) {
        if (personal != null) lastPersonal = personal;
        var rows = new JsonArray();
        rows.addAll(assignedStages);
        rows.addAll(lastPersonal);
        return rows;
    }

    private void send(String action, JsonObject data) {
        api.send(action, data, reply -> showStages(reply.getAsJsonArray("personalStages")));
    }
}
