package vn.ktd.taskhub.client.feature;

import com.google.gson.*;
import vn.ktd.taskhub.client.Theme;
import javax.swing.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.*;
import java.util.function.Consumer;

public abstract class TeamPanel extends JPanel {
    @FunctionalInterface public interface Caller {
        void send(String action,JsonObject data,Consumer<JsonObject> success);
    }
    protected final Caller caller;
    protected final long group;
    protected final boolean leader;
    protected TeamPanel(Caller caller,long group,boolean leader) {
        super(new BorderLayout(8,8)); this.caller=caller;this.group=group;this.leader=leader;
        setBackground(Theme.CANVAS);
        setBorder(BorderFactory.createEmptyBorder(14,16,14,16));
    }
    protected JsonObject input() {var d=new JsonObject();d.addProperty("groupId",group);return d;}
    protected static JButton button(String title,Runnable run) {
        var b=new JButton(title);
        vn.ktd.taskhub.client.AccountView.buttonSecondary(b);
        b.setFont(vn.ktd.taskhub.client.AccountView.font(14,Font.BOLD));
        b.setBorder(BorderFactory.createEmptyBorder(7,10,7,10));
        b.addActionListener(e->run.run());return b;
    }
    protected static JPanel line(Object... parts) {
        var p=new JPanel(new FlowLayout(FlowLayout.LEADING,8,4));
        p.setOpaque(false);
        for(Object part:parts) p.add(part instanceof Component c?c:new JLabel(part.toString()));
        return p;
    }
    protected static JPanel stack(JComponent... parts) {
        var p=new JPanel();p.setOpaque(false);p.setLayout(new BoxLayout(p,BoxLayout.Y_AXIS));
        for(var part:parts)p.add(part);return p;
    }
    protected static String val(JsonObject row,String key) {
        var v=row.get(key);
        if(v==null || v.isJsonNull())return "—";
        if(v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber() && v.getAsString().contains("."))
            return new java.text.DecimalFormat("0.##").format(v.getAsDouble());
        return switch(v.getAsString()) {
            case "not_started" -> "Chưa thực hiện"; case "in_progress" -> "Đang thực hiện";
            case "completed" -> "Hoàn thành"; case "cancelled" -> "Đã hủy";
            case "green","safe" -> "Xanh"; case "red","soon","overdue" -> "Đỏ";
            case "yellow","warning" -> "Vàng"; case "pending" -> "Chờ chấm"; case "approved" -> "Đạt";
            default -> v.getAsString();
        };
    }

    public static final class Grid extends JScrollPane {
        private int hoverRow = -1;
        private final JTable table=new JTable();
        private final String[] keys;
        private final DefaultTableModel model;
        private JsonArray rows=new JsonArray();
        public Grid(String[] keys,String... labels) {
            this.keys=keys;
            model=new DefaultTableModel(labels,0) {public boolean isCellEditable(int r,int c){return false;}};
            table.setModel(model);table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            vn.ktd.taskhub.client.AccountView.styleTable(table);
            setViewportView(table);
            var hover = new MouseAdapter() {
                private void update(int row) {
                    if (row != hoverRow) { hoverRow = row; table.repaint(); }
                }
                public void mouseMoved(MouseEvent e) { update(table.rowAtPoint(e.getPoint())); }
                public void mouseExited(MouseEvent e) { update(-1); }
            };
            table.addMouseMotionListener(hover);
            table.addMouseListener(hover);
            table.setDefaultRenderer(Object.class,new DefaultTableCellRenderer(){
                public Component getTableCellRendererComponent(JTable t,Object v,boolean selected,boolean focus,int r,int c){
                    var cell=super.getTableCellRendererComponent(t,v,selected,focus,r,c);
                    ((JComponent)cell).setBorder(BorderFactory.createEmptyBorder(0,8,0,8));
                    if(!selected){
                        cell.setBackground(r == hoverRow ? Theme.SOFT : Theme.SURFACE);
                        cell.setForeground(Theme.INK);
                        String key = keys[t.convertColumnIndexToModel(c)];
                        if (!focus && (key.equals("priorityLabel") || key.equals("priority") ||
                                key.equals("task_status") || key.equals("limitLabel") || key.equals("color"))) {
                            var wrap = new JPanel(new FlowLayout(FlowLayout.LEADING, Theme.SPACE_8, 6));
                            wrap.setBackground(cell.getBackground());
                            wrap.add(Theme.statusPill(String.valueOf(v)));
                            return wrap;
                        }
                    }
                    return cell;
                }
            });
        }
        public void showRows(JsonArray data) {
            rows=data;model.setRowCount(0);
            for(var e:data){var row=e.getAsJsonObject();var values=new String[keys.length];
                for(int i=0;i<keys.length;i++)values[i]=val(row,keys[i]);model.addRow(values);}
        }
        public JsonObject selected() {int r=table.getSelectedRow(); return r<0?null:rows.get(r).getAsJsonObject();}
        public void onOpen(Runnable run){
            table.addMouseListener(new MouseAdapter(){public void mouseClicked(MouseEvent e){
                if(SwingUtilities.isLeftMouseButton(e)&&e.getClickCount()==2&&table.rowAtPoint(e.getPoint())>=0)run.run();
            }});
            table.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER,0),"openRow");
            table.getActionMap().put("openRow",new AbstractAction(){
                public void actionPerformed(ActionEvent e){if(table.getSelectedRow()>=0)run.run();}
            });
        }
    }
}
