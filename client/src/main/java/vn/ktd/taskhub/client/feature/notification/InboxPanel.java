package vn.ktd.taskhub.client.feature.notification;
import vn.ktd.taskhub.client.Theme;

import com.google.gson.*;
import java.awt.*;
import java.util.function.IntConsumer;
import javax.swing.*;
import vn.ktd.taskhub.client.feature.TeamPanel;

public final class InboxPanel extends TeamPanel {
    private final JComboBox<String> status=new JComboBox<>(new String[]{"Tất cả","Chưa đọc","Đã đọc"});
    private final JTextField kind=new JTextField(12);
    private final Grid grid=new Grid(new String[]{"title","createdAt"},"Tiêu đề","Thời gian");
    private final JButton next=button("Trang sau",()->load(true));
    private final JButton openButton=button("Mở thông báo",this::open);
    private final CardLayout cards=new CardLayout();
    private final JPanel results=new JPanel(cards);
    private final JLabel empty=new JLabel("",SwingConstants.CENTER);
    private final IntConsumer badge;
    private final java.util.function.Consumer<JsonObject> navigate;
    private final JLabel count=new JLabel();
    private Long before;
    public InboxPanel(Caller caller,IntConsumer badge) {
        this(caller,badge,null);
    }
    public InboxPanel(Caller caller,IntConsumer badge,java.util.function.Consumer<JsonObject> navigate) {
        super(caller,0,false);this.badge=badge;this.navigate=navigate;
        count.setFont(vn.ktd.taskhub.client.AccountView.font(14,Font.BOLD));
        count.setForeground(Theme.PRIMARY_DARK);
        vn.ktd.taskhub.client.AccountView.styleComboBox(status);
        vn.ktd.taskhub.client.AccountView.input(kind);
        add(line(count,"Trạng thái",status,"Loại",kind,button("Lọc",this::refresh)),BorderLayout.NORTH);
        empty.setOpaque(true);empty.setBackground(Color.WHITE);empty.setForeground(Theme.MUTED);
        results.add(grid,"list");results.add(empty,"empty");
        add(results);grid.onOpen(this::open);
        add(line(openButton,button("Trang đầu",this::refresh),next),BorderLayout.SOUTH);
        openButton.setEnabled(false);
        next.setEnabled(false);
    }
    public void refresh(){load(false);}
    private void load(boolean more) {
        var d=new JsonObject();d.addProperty("kind",kind.getText());
        d.addProperty("status",new String[]{"all","unread","read"}[status.getSelectedIndex()]);
        if(more && before!=null)d.addProperty("beforeId",before);
        caller.send("NOTIFICATION_LIST",d,r->{
            int unread=r.get("unreadCount").getAsInt();badge.accept(unread);count.setText("Chưa đọc: "+unread);
            var rows=r.getAsJsonArray("notifications");
            grid.showRows(rows);before=r.has("nextBeforeId")?r.get("nextBeforeId").getAsLong():null;next.setEnabled(before!=null);
            if(rows.isEmpty()){
                boolean filtered=!d.get("status").getAsString().equals("all")||!d.get("kind").getAsString().isBlank();
                empty.setText(more?"Đã đến cuối danh sách thông báo.":filtered?"Không có thông báo khớp với bộ lọc.":"Bạn chưa có thông báo nào.");
            }
            cards.show(results,rows.isEmpty()?"empty":"list");
            openButton.setEnabled(!rows.isEmpty());
        });
    }
    private void open(){
        var row=grid.selected();if(row==null)return;
        var d=new JsonObject();d.add("notificationId",row.get("id"));
        if(!row.get("lastMessageId").isJsonNull())d.add("seenMessageId",row.get("lastMessageId"));
        caller.send("NOTIFICATION_OPEN",d,r->{
            var n=r.getAsJsonObject("notification");refresh();
            if(navigate!=null && isShowing()){navigate.accept(n);return;}
            if(navigate!=null)return;
            String body=n.get("body").getAsString()+"\n\n"+val(n,"targetType")+" #"+val(n,"targetId");
            if(r.has("task")){
                var t=r.getAsJsonObject("task");
                body+="\n"+val(t,"title")+"\nPhụ trách: "+val(t,"assignee")+" · "+val(t,"status")
                        +"\nHạn: "+val(t,"deadline")+" · "+val(t,"hours")+" giờ\n"+val(t,"description");
            }
            var text=new JTextArea(body,7,38);
            text.setFont(vn.ktd.taskhub.client.AccountView.font(14,Font.PLAIN));
            text.setForeground(Theme.INK);text.setBackground(Color.WHITE);
            text.setWrapStyleWord(true);text.setLineWrap(true);text.setEditable(false);
            JOptionPane.showMessageDialog(this,new JScrollPane(text),n.get("title").getAsString(),JOptionPane.INFORMATION_MESSAGE);
        });
    }
}
