package vn.ktd.taskhub.client.feature.progress;

import com.google.gson.*;
import java.awt.*;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.Base64;
import javax.swing.*;
import vn.ktd.taskhub.client.feature.TeamPanel;

public final class ProgressPanel extends TeamPanel {
    private final JLabel alerts=new JLabel(), summary=new JLabel(), cutoff=new JLabel();
    private final JProgressBar byCount=new JProgressBar(0,100),byHours=new JProgressBar(0,100);
    private final Grid people=new Grid(new String[]{"name","membership","total","notStarted","inProgress","completed","cancelled","lateOpen","lateCompleted","countPct","hoursPct"},
            "Thành viên","Tư cách","Tổng","Chưa làm","Đang làm","Xong","Hủy","Đang trễ","Xong muộn","% việc","% giờ");
    private final Grid details=new Grid(new String[]{"task_id","title","full_name","task_status","estimated_hours","deadline","review_state","reviewLabel"},
            "Mã việc","Tên việc","Phụ trách","Trạng thái","Giờ","Hạn","Minh chứng","Tự duyệt");
    private final Grid parents=new Grid(new String[]{"task_id","title","full_name","deadline","label"},
            "Mã việc cha","Tên việc","Chủ việc","Hạn","Trạng thái");
    private final JTextField from=new JTextField(LocalDate.now().withDayOfMonth(1).toString(),10),
            to=new JTextField(LocalDate.now().toString(),10), member=new JTextField(5);
    private final JTabbedPane tabs=vn.ktd.taskhub.client.AccountView.tabs();
    private final Charts chart=new Charts();
    private JsonArray tasks=new JsonArray();
    private final JLabel[] statusValues=new JLabel[4], reportValues=new JLabel[4];
    private final JPanel memberFilters=line("Thành viên");
    private final Grid exports=new Grid(new String[]{"occurred_at","target_id","result"},"Thời điểm","Định dạng","Kết quả");
    private boolean memberFiltersReady;
    private static final Color[] TINT={Color.WHITE,new Color(0xE8EDFD),new Color(0xE3F5EA),new Color(0xFDE5E3)};
    private static JPanel section(String title){
        JPanel p=vn.ktd.taskhub.client.AccountView.rounded(Color.WHITE,new Color(0xE3E8F0),18);
        p.setLayout(new BorderLayout(12,12));p.setBorder(BorderFactory.createEmptyBorder(16,18,16,18));
        var label=new JLabel(title);label.setFont(label.getFont().deriveFont(Font.BOLD,20f));p.add(label,BorderLayout.NORTH);return p;
    }
    private static JPanel stats(String[] captions,JLabel[] numbers){
        var row=new JPanel(new GridLayout(1,captions.length,8,0));row.setOpaque(false);
        for(int i=0;i<captions.length;i++){
            var tile=new JPanel(new BorderLayout(4,4));tile.setBackground(TINT[i]);
            tile.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(new Color(0xDDE3EF)),BorderFactory.createEmptyBorder(8,11,8,11)));
            tile.add(new JLabel(captions[i]),BorderLayout.NORTH);numbers[i]=new JLabel("—");
            numbers[i].setFont(numbers[i].getFont().deriveFont(Font.BOLD,22f));tile.add(numbers[i]);row.add(tile);
        }
        return row;
    }
    public ProgressPanel(Caller caller,long group,boolean leader) {
        super(caller,group,leader);setBorder(null);setOpaque(false);
        var overview=section("Tiến độ");
        byCount.setStringPainted(true);byHours.setStringPainted(true);
        for(var p:new JProgressBar[]{byCount,byHours}){p.setUI(new javax.swing.plaf.basic.BasicProgressBarUI());p.setForeground(new Color(0x2748D8));p.setBackground(new Color(0xE8EDFD));}
        var personal=section("Tiến độ của tôi");
        personal.add(stack(line(summary),line(byCount,byHours)),BorderLayout.CENTER);
        var statuses=stats(new String[]{"Chưa thực hiện","Đang thực hiện","Hoàn thành","Quá hạn"},statusValues);
        var controls=line(button("Cá nhân",()->load("PROGRESS_MINE")));controls.getComponent(0).setEnabled(group!=0);
        if(leader)controls.add(button("Nhân sự trong nhóm",()->load("PROGRESS_GROUP")));
        var titleRow=new JPanel(new BorderLayout());titleRow.setOpaque(false);
        var caption=((BorderLayout)overview.getLayout()).getLayoutComponent(BorderLayout.NORTH);
        titleRow.add(caption);titleRow.add(controls,BorderLayout.EAST);overview.add(titleRow,BorderLayout.NORTH);
        var upper=new JPanel(new BorderLayout(12,8));upper.setOpaque(false);upper.add(personal,BorderLayout.WEST);upper.add(statuses);
        tabs.addTab("Công việc",details);tabs.addTab("Cha chờ đóng",parents);
        if(leader){
            tabs.addTab("Thành viên",people);
            people.onOpen(()->{var p=people.selected();if(p==null)return;var filtered=new JsonArray();
                for(var t:tasks)if(t.getAsJsonObject().get("owner").equals(p.get("userId")))filtered.add(t);
                details.showRows(filtered);tabs.setSelectedComponent(details);});
        }
        tabs.setPreferredSize(new Dimension(500,170));
        overview.add(stack(upper,line(alerts),tabs,line(cutoff)));
        var document=new JPanel(new BorderLayout(0,18));document.setBackground(getBackground());document.add(overview,BorderLayout.NORTH);
        var reportCard=section("Thống kê và báo cáo");
        var reportBody=stack(stats(new String[]{"Tổng task lá","% hoàn thành","Hoàn thành đúng hạn","Hoàn thành trễ hạn"},reportValues));
        chart.setPreferredSize(new Dimension(500,174));chart.setBackground(Color.WHITE);reportBody.add(chart);
        if(leader){
            reportBody.add(memberFilters,0);
            var priority=section("Phân bố độ ưu tiên hiện tại");var bars=new JPanel(new GridLayout(3,1,0,4));bars.setOpaque(false);
            priority.add(bars);reportBody.add(priority);
            caller.send("TASK_LIST",input(),r->{
                var rows=r.getAsJsonArray("tasks");
                for(String key:new String[]{"high","medium","low"}){
                    int n=0;for(var e:rows)if(e.getAsJsonObject().get("priority").getAsString().equals(key))n++;
                    var p=new JProgressBar(0,Math.max(1,rows.size()));p.setUI(new javax.swing.plaf.basic.BasicProgressBarUI());
                    p.setForeground(switch(key){case "high"->new Color(0xA3231B);case "medium"->new Color(0xBA801C);default->new Color(0x657187);});p.setValue(n);
                    var row=new JPanel(new BorderLayout(10,0));row.setOpaque(false);
                    row.add(new JLabel(key.equals("high")?"Cao":key.equals("medium")?"Trung bình":"Thấp"),BorderLayout.WEST);
                    row.add(p);row.add(new JLabel(n+" task"),BorderLayout.EAST);bars.add(row);
                }bars.revalidate();bars.repaint();
            });
            reportBody.add(line("Từ ngày",from,"đến",to,"Mã thành viên",member,button("Xem báo cáo",()->load("REPORT_VIEW"))));
            reportBody.add(line(button("Xuất PDF",()->export("pdf")),button("Xuất Word",()->export("docx"))));
            var history=section("Lịch sử bản xuất");exports.setPreferredSize(new Dimension(350,110));
            history.add(exports);reportBody.add(history);refreshExports();
        }
        reportCard.add(reportBody);document.add(reportCard);
        var anchor=new JPanel(new BorderLayout());anchor.setBackground(getBackground());anchor.add(document,BorderLayout.NORTH);
        var scroll=new JScrollPane(anchor);scroll.setBorder(null);scroll.getVerticalScrollBar().setUnitIncrement(20);add(scroll);
        if(group!=0){load("PROGRESS_MINE");if(leader)load("REPORT_VIEW");}
        else{summary.setText("Chưa có công việc");for(var v:statusValues)v.setText("0");}
    }
    private JsonObject report(){
        var d=input();d.addProperty("from",from.getText());d.addProperty("to",to.getText());d.addProperty("memberId",member.getText());return d;
    }
    private void load(String action){caller.send(action,action.equals("REPORT_VIEW")?report():input(),r->{
        var s=r.getAsJsonObject("summary");var a=r.getAsJsonObject("alerts");
        if(action.equals("REPORT_VIEW")||!leader){
            if(leader&&!memberFiltersReady&&member.getText().isBlank()){
                memberFiltersReady=true;memberFilters.add(button("Cả nhóm",()->{member.setText("");load("REPORT_VIEW");}));
                for(var entry:r.getAsJsonArray("members")){var m=entry.getAsJsonObject();
                    memberFilters.add(button(val(m,"name"),()->{member.setText(val(m,"userId"));load("REPORT_VIEW");}));}
                memberFilters.revalidate();
            }
            reportValues[0].setText(val(s,"total"));reportValues[1].setText(val(s,"countPct")+"%");
            int late=s.has("lateCompleted")?s.get("lateCompleted").getAsInt():0;
            reportValues[2].setText(Integer.toString(s.get("completed").getAsInt()-late));reportValues[3].setText(Integer.toString(late));
            chart.set(s,r.getAsJsonArray("members"));
        }
        if(action.equals("REPORT_VIEW"))return;
        String[] keys={"notStarted","inProgress","completed","lateOpen"};
        for(int i=0;i<keys.length;i++)statusValues[i].setText(val(s,keys[i]));
        alerts.setText("Xanh "+a.get("safe")+"     Vàng "+a.get("warning")+"     Đỏ "+a.get("danger")
                +"     Chờ chấm / đạt "+a.get("pendingOrApproved")+"     Cha chờ đóng quá hạn "+a.get("overdueParents"));
        summary.setText("Hoàn thành "+s.get("completed")+"/"+s.get("total")+" việc");
        for(var key:new String[]{"countPct","hoursPct"}){
            var bar=key.equals("countPct")?byCount:byHours;var v=s.get(key);
            bar.setValue(v.isJsonNull()?0:(int)Math.round(v.getAsDouble()));
            bar.setString(v.isJsonNull()?"Chưa có việc":val(s,key)+(bar==byCount?"% số việc":"% số giờ"));
        }
        cutoff.setText("Mốc xét "+val(r,"asOf")+" (UTC+7)");
        var members=r.getAsJsonArray("members");
        for(var e:members){var m=e.getAsJsonObject();m.addProperty("membership",m.get("leftGroup").getAsBoolean()?"Đã rời nhóm":"Trong nhóm");}
        people.showRows(members);tasks=r.getAsJsonArray("tasks");
        for(var e:tasks){var t=e.getAsJsonObject();t.addProperty("reviewLabel","1".equals(t.get("self_review").getAsString())?"Tự duyệt":"");}
        details.showRows(tasks);var ready=r.getAsJsonArray("parentsToClose");
        for(var e:ready){var p=e.getAsJsonObject();p.addProperty("label",p.get("overdue").getAsBoolean()?"Quá hạn":"Chờ đóng");}
        parents.showRows(ready);tabs.setSelectedComponent(action.equals("PROGRESS_MINE")?details:people);
    });}
    private void refreshExports(){
        var q=input();q.addProperty("action","REPORT_EXPORT");
        caller.send("AUDIT_LIST",q,r->exports.showRows(r.getAsJsonArray("rows")));
    }
    private void export(String format){
        var picker=new JFileChooser();picker.setSelectedFile(new File("bao-cao-nhom-"+group+"."+format));
        if(picker.showSaveDialog(this)!=JFileChooser.APPROVE_OPTION)return;
        Path path=picker.getSelectedFile().toPath();
        if(Files.exists(path)){JOptionPane.showMessageDialog(this,"Hãy chọn tên tệp mới.");return;}
        var d=report();d.addProperty("format",format);caller.send("REPORT_EXPORT",d,r->{
            try {Files.write(path,Base64.getDecoder().decode(r.get("content").getAsString()),StandardOpenOption.CREATE_NEW);
                refreshExports();JOptionPane.showMessageDialog(this,"Đã lưu "+path);}
            catch(IOException ex){JOptionPane.showMessageDialog(this,"Không lưu được tệp: "+ex.getMessage());}
        });
    }
    private static final class Charts extends JPanel {
        private final String[] labels={"Chưa thực hiện","Đang thực hiện","Hoàn thành","Đã hủy"};
        private final Color[] colors={new Color(0xBFC8D8),new Color(0x2748D8),new Color(0x218055),new Color(0x788699)};
        private int[] values=new int[4];
        private JsonArray members=new JsonArray();
        void set(JsonObject s,JsonArray rows){members=rows;values=new int[]{s.get("notStarted").getAsInt(),s.get("inProgress").getAsInt(),s.get("completed").getAsInt(),s.get("cancelled").getAsInt()};repaint();}
        protected void paintComponent(Graphics graphics){
            super.paintComponent(graphics);Graphics2D g=(Graphics2D)graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            int half=getWidth()/2,base=getHeight()-22;
            g.setColor(new Color(0x141B2D));g.drawString("% hoàn thành theo thành viên",12,24);g.drawString("Trạng thái task lá",half+12,24);
            int count=members.size();
            for(int i=0;i<count;i++){
                JsonObject m=members.get(i).getAsJsonObject();int width=Math.max(1,(half-30)/Math.max(1,count));
                int pct=m.get("countPct").isJsonNull()?0:m.get("countPct").getAsInt(),h=pct*(base-55)/100,x=14+i*width;
                g.setColor(new Color(0x2748D8));g.fillRoundRect(x,base-h,Math.max(2,width-6),h,4,4);
                g.setColor(Color.DARK_GRAY);if(width>25){g.drawString(pct+"%",x,base-h-4);String n=val(m,"name");g.drawString(n.substring(n.lastIndexOf(' ')+1),x,base+15);}
            }
            int total=java.util.Arrays.stream(values).sum(),size=Math.min(114,Math.max(28,half/3)),x=half+14,y=42;
            g.setColor(new Color(0xE3E8F0));g.fillOval(x,y,size,size);int angle=90;
            for(int i=0;i<4;i++){int arc=total==0?0:(int)Math.round(360.0*values[i]/total);
                g.setColor(colors[i]);g.fillArc(x,y,size,size,angle,-arc);angle-=arc;
                g.fillRoundRect(x+size+14,y+4+i*24,10,10,3,3);g.setColor(Color.DARK_GRAY);g.drawString(labels[i]+"   "+values[i],x+size+30,y+14+i*24);}
            g.setColor(Color.WHITE);g.fillOval(x+size/5,y+size/5,size*3/5,size*3/5);g.setColor(Color.DARK_GRAY);
            g.drawString(total==0?"—":Math.round(100f*values[2]/total)+"%",x+size/2-12,y+size/2+5);g.dispose();
        }
    }
}
