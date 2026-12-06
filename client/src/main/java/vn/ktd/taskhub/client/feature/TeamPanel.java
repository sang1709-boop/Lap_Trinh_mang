package vn.ktd.taskhub.client.feature;

import com.google.gson.*;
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
        setBackground(new Color(0xF4F6FA));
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
            table.setDefaultRenderer(Object.class,new DefaultTableCellRenderer(){
                public Component getTableCellRendererComponent(JTable t,Object v,boolean selected,boolean focus,int r,int c){
                    var cell=super.getTableCellRendererComponent(t,v,selected,focus,r,c);
                    ((JComponent)cell).setBorder(BorderFactory.createEmptyBorder(0,8,0,8));
                    if(!selected){
                        cell.setBackground(t.getBackground());
                        boolean status=switch(String.valueOf(v)){
                            case "Xanh","An toàn","Vàng","Sắp hạn","Đỏ","Quá hạn",
                                 "Hoàn thành","Đạt","Đang thực hiện","Chờ chấm" -> true;
                            default -> false;};
                        cell.setForeground(switch(String.valueOf(v)){
                            case "Xanh","An toàn","Hoàn thành","Đạt" -> new Color(0x13693A);
                            case "Vàng","Sắp hạn","Chờ chấm" -> new Color(0x7A4B00);
                            case "Đỏ","Quá hạn" -> new Color(0xA3231B);
                            case "Đang thực hiện" -> new Color(0x1B2F94);
                            default -> new Color(0x141B2D);});
                        cell.setFont(cell.getFont().deriveFont(status?Font.BOLD:Font.PLAIN));
                        if(status && !focus){
                            var fill=switch(String.valueOf(v)){
                                case "Xanh","An toàn","Hoàn thành","Đạt" -> new Color(0xE3F5EA);
                                case "Vàng","Sắp hạn","Chờ chấm" -> new Color(0xFFF1CC);
                                case "Đỏ","Quá hạn" -> new Color(0xFDE5E3);
                                default -> new Color(0xE8EDFD);
                            };
                            var badge=vn.ktd.taskhub.client.AccountView.rounded(fill,fill,16);
                            badge.setLayout(new BorderLayout());
                            badge.setBorder(BorderFactory.createEmptyBorder(2,8,2,8));
                            var caption=new JLabel(String.valueOf(v));
                            caption.setForeground(cell.getForeground());caption.setFont(cell.getFont());badge.add(caption);
                            var wrap=new JPanel(new GridBagLayout());wrap.setBackground(t.getBackground());
                            var place=new GridBagConstraints();place.weightx=1;place.anchor=GridBagConstraints.WEST;
                            place.insets=new Insets(0,6,0,0);wrap.add(badge,place);return wrap;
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
