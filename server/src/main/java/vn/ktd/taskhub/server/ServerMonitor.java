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
    private record Event(long id, String time, String peer, String direction, String action, String result, String detail) {}
    private final Deque<Event> traffic = new ArrayDeque<>();
    private final Deque<String> notices = new ArrayDeque<>();
    private long sequence;
    private volatile boolean listening = true;

    void stopped() { listening = false; }

    synchronized void notice(String recipient, String body) {
        if (notices.size() == 100) notices.removeFirst();
        notices.addLast(LocalTime.now().withNano(0) + "  " + recipient + "\n" + body);
    }

    void packet(Socket socket, String direction, JsonObject json) {
        packet(socket,direction,json,null);
    }

    synchronized void packet(Socket socket, String direction, JsonObject json, JsonElement requestAction) {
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
        JsonElement actionValue = summary.has("action") ? summary.get("action") : requestAction;
        String action = actionValue!=null && actionValue.isJsonPrimitive() && actionValue.getAsString().length()<=100
                ? actionValue.getAsString() : "—";
        String result = summary.has("ok") ? (summary.get("ok").getAsBoolean() ? "Thành công" : "Có lỗi") : "—";
        traffic.addLast(new Event(++sequence, LocalTime.now().withNano(0).toString(),
                socket.getInetAddress().getHostAddress() + ":" + socket.getPort(),
                direction, action, result, summary.toString()));
    }

    private static JLabel label(String text, int size, Color color) {
        var label = new JLabel(text);
        label.setFont(new Font("Segoe UI", Font.BOLD, size));
        label.setForeground(color);
        return label;
    }

    void show(String address, Runnable stop) {
        var ink = new Color(0x182236);
        var canvas = new Color(0xF4F6FA);
        JFrame frame = new JFrame("KTD · Giám sát máy chủ");
        var root = new JPanel(new BorderLayout(0, 16));
        root.setBorder(BorderFactory.createEmptyBorder(16, 18, 18, 18));
        root.setBackground(canvas);
        frame.setContentPane(root);
        var header = new JPanel(new BorderLayout(20, 0));
        header.setBackground(ink);
        header.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        var identity = new JPanel(new GridLayout(2, 1, 0, 4));
        identity.setOpaque(false);
        identity.add(label("Giám sát máy chủ", 22, Color.WHITE));
        JLabel status = label("", 14, new Color(0xC5D4EA));
        identity.add(status);
        header.add(identity);
        JButton stopButton = new JButton("Dừng Server");
        stopButton.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        stopButton.setBackground(Color.WHITE);
        stopButton.setForeground(new Color(0x982B30));
        stopButton.setFont(new Font("Segoe UI",Font.BOLD,14));
        stopButton.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(new Color(0xD5DBE6)),
                BorderFactory.createEmptyBorder(8,14,8,14)));
        stopButton.addActionListener(e -> stop.run());
        var controls = new JPanel(new GridBagLayout());
        controls.setOpaque(false);
        controls.add(stopButton);
        header.add(controls, BorderLayout.EAST);
        root.add(header, BorderLayout.NORTH);

        var peers = area();
        var count = label("0", 36, new Color(0x2748D8));
        count.setName("clientCount");
        var sidebar = new JPanel(new BorderLayout(0, 16));
        sidebar.setBackground(Color.WHITE);
        sidebar.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        var metric = new JPanel(new BorderLayout());
        metric.setOpaque(false);
        metric.add(label("Client đang kết nối", 16, ink), BorderLayout.NORTH);
        metric.add(count);
        sidebar.add(metric, BorderLayout.NORTH);
        sidebar.add(new JScrollPane(peers));
        var model = new javax.swing.table.DefaultTableModel(
                new String[]{"Thời điểm","Client","Chiều","Lệnh","Kết quả"},0) {
            @Override public boolean isCellEditable(int row,int column){return false;}
        };
        var table = new JTable(model);
        table.setRowHeight(32);
        table.setShowVerticalLines(false);
        table.setGridColor(new Color(0xE3E8F0));
        table.setSelectionBackground(new Color(0xE8EDFD));
        table.setSelectionForeground(ink);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        int[] widths={85,145,56,190,100};
        for(int i=0;i<widths.length;i++)table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        var detail = area();
        detail.setLineWrap(true);
        detail.setRows(4);
        var events = new ArrayList<Event>();
        table.getSelectionModel().addListSelectionListener(e -> {
            int row = table.getSelectedRow();
            detail.setText(row>=0 && row<events.size()?events.get(row).detail():"Chọn một sự kiện để xem chi tiết JSON.");
            detail.setCaretPosition(0);
        });
        detail.setText("Chọn một sự kiện để xem chi tiết JSON.");
        var activity = new JPanel(new BorderLayout(0, 10));
        activity.setBorder(BorderFactory.createEmptyBorder(10,10,10,10));
        activity.setBackground(Color.WHITE);
        activity.add(new JScrollPane(table));
        activity.add(new JScrollPane(detail), BorderLayout.SOUTH);
        var inbox = area();
        inbox.setLineWrap(true);
        var tabs = new JTabbedPane();
        tabs.addTab("Nhật ký kết nối", activity);
        tabs.addTab("Thông báo quản trị", new JScrollPane(inbox));
        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, sidebar, tabs);
        split.setDividerLocation(224);
        split.setBorder(null);
        root.add(split);

        Runnable refresh = () -> {
            status.setText((listening ? "Đang lắng nghe" : "Đã dừng") + "   TCP " + address);
            stopButton.setEnabled(listening);
            var addresses=clients.stream().map(s -> s.getInetAddress().getHostAddress()+":"+s.getPort()).sorted().toList();
            count.setText(Integer.toString(addresses.size()));
            update(peers, addresses.isEmpty()?"Chưa có kết nối":String.join("\n", addresses));
            synchronized(this){
                update(inbox, notices.isEmpty()?"Chưa có thông báo":String.join("\n\n", notices));
                long last=events.isEmpty()?0:events.get(events.size()-1).id();
                if(last==sequence)return;
                while(!events.isEmpty() && events.get(0).id()<traffic.getFirst().id()){
                    events.remove(0);
                    model.removeRow(0);
                }
                for(Event event:traffic)if(event.id()>last){
                    events.add(event);
                    model.addRow(new Object[]{event.time(),event.peer(),event.direction(),event.action(),event.result()});
                }
            }
            if(table.getSelectedRow()<0)table.scrollRectToVisible(table.getCellRect(events.size()-1,0,true));
        };
        var timer = new javax.swing.Timer(350, e -> refresh.run());
        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            public void windowClosed(WindowEvent e) { timer.stop(); stop.run(); }
        });
        frame.setSize(1080, 640);
        frame.setLocationByPlatform(true);
        refresh.run(); frame.setVisible(true); timer.start();
    }

    private static JTextArea area() {
        var text = new JTextArea(8, 20);
        text.setEditable(false);
        text.setFont(new Font("Segoe UI",Font.PLAIN,14));
        text.setMargin(new Insets(8,10,8,10));
        return text;
    }

    private static void update(JTextArea area, String content) {
        if (!area.getText().equals(content)) {
            area.setText(content);
            area.setCaretPosition(area.getDocument().getLength());
        }
    }
}
