package vn.ktd.taskhub.client.feature.progress;
import vn.ktd.taskhub.client.Theme;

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
    private final JLabel percent=new JLabel("—"), scope=new JLabel("Tiến độ của tôi");
    private final JLabel hoursLabel=new JLabel();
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
    private static final Color[] TINT={Color.WHITE,Theme.PRIMARY_SOFT,Theme.OK_BG,Theme.BAD_BG};
    private static JPanel section(String title){
        JPanel p=vn.ktd.taskhub.client.AccountView.rounded(Color.WHITE,Theme.LINE,16);
        p.setLayout(new BorderLayout(12,12));p.setBorder(BorderFactory.createEmptyBorder(20,24,20,24));
        var label=new JLabel(title);label.setFont(label.getFont().deriveFont(Font.BOLD,20f));p.add(label,BorderLayout.NORTH);return p;
    }
    private static JPanel stats(String[] captions,JLabel[] numbers){
        var row=new JPanel(new GridLayout(1,captions.length,8,0));row.setOpaque(false);
        for(int i=0;i<captions.length;i++){
            var tile=vn.ktd.taskhub.client.AccountView.rounded(TINT[i],Theme.LINE,12);
            tile.setLayout(new BorderLayout(0,6));
            tile.setBorder(BorderFactory.createEmptyBorder(14,14,14,14));
            var caption=new JLabel(captions[i]);
            Color tone=switch(i){case 1->Theme.PRIMARY_DARK;case 2->Theme.OK;case 3->Theme.BAD;default->Theme.INK2;};
            caption.setForeground(tone);tile.add(caption,BorderLayout.NORTH);
            numbers[i]=new JLabel("—");numbers[i].setForeground(tone);
            numbers[i].setFont(numbers[i].getFont().deriveFont(Font.BOLD,28f));tile.add(numbers[i]);row.add(tile);
        }
        return row;
    }
    public ProgressPanel(Caller caller,long group,boolean leader) {
        super(caller,group,leader);setBorder(null);setOpaque(false);
        var overview=section("Tiến độ");
        byCount.setStringPainted(true);byHours.setStringPainted(false);
        for(var p:new JProgressBar[]{byCount,byHours})vn.ktd.taskhub.client.AccountView.styleProgressBar(p,Theme.BLUE);
        var personal=vn.ktd.taskhub.client.AccountView.rounded(Color.WHITE,Theme.LINE,12);
        personal.setLayout(new BorderLayout(12,8));
        personal.setBorder(BorderFactory.createEmptyBorder(16,20,16,20));
        scope.setFont(scope.getFont().deriveFont(Font.BOLD,15f));
        percent.setFont(scope.getFont().deriveFont(28f));
        var progressTitle=new JPanel(new BorderLayout(14,0));progressTitle.setOpaque(false);
        progressTitle.add(scope);progressTitle.add(percent,BorderLayout.EAST);
        personal.add(progressTitle,BorderLayout.NORTH);
        byCount.setStringPainted(false);byCount.setPreferredSize(new Dimension(byCount.getPreferredSize().width,Theme.SPACE_8));
        personal.add(byCount);
        var notes=new JPanel(new GridLayout(0,1,0,3));notes.setOpaque(false);
        notes.add(summary);notes.add(byHours);notes.add(hoursLabel);personal.add(notes,BorderLayout.SOUTH);
        var statuses=stats(new String[]{"Chưa thực hiện","Đang thực hiện","Hoàn thành","Quá hạn"},statusValues);
        var controls=vn.ktd.taskhub.client.AccountView.rounded(Theme.SUBTLE,Theme.SUBTLE,10);
        var mine=button("Cá nhân",()->load("PROGRESS_MINE"));
        var team=button("Nhân sự trong nhóm",()->load("PROGRESS_GROUP"));
        mine.setEnabled(group!=0);controls.add(mine);
        if(leader)controls.add(team);
        Runnable updateScope=()->{
            boolean personalView=scope.getText().equals("Tiến độ của tôi");
            mine.setBackground(personalView?Color.WHITE:Theme.SUBTLE);
            team.setBackground(personalView?Theme.SUBTLE:Color.WHITE);
            mine.setForeground(personalView?Theme.BLUE:Theme.INK2);
            team.setForeground(personalView?Theme.INK2:Theme.BLUE);
        };
        scope.addPropertyChangeListener("text",e->updateScope.run());
        updateScope.run();
        var titleRow=new JPanel(new BorderLayout());titleRow.setOpaque(false);
        var caption=((BorderLayout)overview.getLayout()).getLayoutComponent(BorderLayout.NORTH);
        titleRow.add(caption);titleRow.add(controls,BorderLayout.EAST);overview.add(titleRow,BorderLayout.NORTH);
        var upper=new JPanel(new BorderLayout(12,8));upper.setOpaque(false);upper.add(personal,BorderLayout.WEST);upper.add(statuses);
        tabs.addTab("Công việc",details);tabs.addTab("Việc cha chờ đóng",parents);
        if(leader){
            tabs.addTab("Thành viên",people);
            people.onOpen(()->{var p=people.selected();if(p==null)return;var filtered=new JsonArray();
                for(var t:tasks)if(t.getAsJsonObject().get("owner").equals(p.get("userId")))filtered.add(t);
                details.showRows(filtered);tabs.setSelectedComponent(details);});
        }
        tabs.setPreferredSize(new Dimension(500,215));
        overview.add(stack(upper,line(alerts),tabs,line(cutoff)));
        var document=new JPanel(new BorderLayout(0,18));document.setBackground(getBackground());document.add(overview,BorderLayout.NORTH);
        var reportCard=section("Thống kê và báo cáo");
        var reportBody=stack(stats(new String[]{"Tổng việc lá","% hoàn thành","Hoàn thành đúng hạn","Hoàn thành trễ hạn"},reportValues));
        chart.setPreferredSize(new Dimension(500,174));chart.setBackground(Color.WHITE);reportBody.add(chart);
        if(leader){
            reportBody.add(memberFilters,0);
            var priority=section("Phân bố độ ưu tiên hiện tại");var bars=new JPanel(new GridLayout(3,1,0,4));bars.setOpaque(false);
            priority.add(bars);reportBody.add(priority);
            caller.send("TASK_LIST",input(),r->{
                var rows=r.getAsJsonArray("tasks");
                for(String key:new String[]{"high","medium","low"}){
                    int n=0;for(var e:rows)if(e.getAsJsonObject().get("priority").getAsString().equals(key))n++;
                    var p=new JProgressBar(0,Math.max(1,rows.size()));
                    Theme.styleProgressBar(p,switch(key){case "high"->Theme.BAD;case "medium"->Theme.WARN;default->Theme.LINE_STRONG;});p.setValue(n);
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
        alerts.setText("<html><b><font color='" + Theme.htmlColor(Theme.OK) + "'>An toàn "+a.get("safe")+"</font></b> &nbsp; <b><font color='" + Theme.htmlColor(Theme.WARN) + "'>Sắp hạn "+a.get("warning")+"</font></b> &nbsp; <b><font color='" + Theme.htmlColor(Theme.BAD) + "'>Quá hạn "+a.get("danger")+"</font></b> &nbsp; Chờ chấm / đạt "+a.get("pendingOrApproved")+" &nbsp; Việc cha chờ đóng quá hạn "+a.get("overdueParents")+"</html>");
        scope.setText(action.equals("PROGRESS_GROUP")?"Tiến độ của nhóm":"Tiến độ của tôi");
        percent.setText(s.get("countPct").isJsonNull()?"—":val(s,"countPct")+"%");
        summary.setText("Hoàn thành "+s.get("completed")+"/"+s.get("total")+" việc");
        for(var key:new String[]{"countPct","hoursPct"}){
            var bar=key.equals("countPct")?byCount:byHours;var v=s.get(key);
            bar.setValue(v.isJsonNull()?0:(int)Math.round(v.getAsDouble()));
            bar.setForeground(v.isJsonNull()?Theme.LINE_STRONG:bar.getValue()>=75?Theme.OK:bar.getValue()>=40?Theme.WARN:Theme.BAD);
            bar.setString(v.isJsonNull()?"Chưa có việc":val(s,key)+(bar==byCount?"% số việc":"% số giờ"));
        }
        hoursLabel.setText(byHours.getString());
        String asOf=val(r,"asOf");
        try{asOf=java.time.LocalDateTime.parse(asOf).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm · dd/MM/yyyy"));}
        catch(java.time.format.DateTimeParseException ignored){}
        cutoff.setForeground(Theme.MUTED);cutoff.setText("Cập nhật lúc "+asOf+" (UTC+7)");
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
        private final Color[] colors={Theme.LINE_STRONG,Theme.BLUE,Theme.OK,Theme.LINE_STRONG};
        private int[] values=new int[4];
        private JsonArray members=new JsonArray();
        void set(JsonObject s,JsonArray rows){members=rows;values=new int[]{s.get("notStarted").getAsInt(),s.get("inProgress").getAsInt(),s.get("completed").getAsInt(),s.get("cancelled").getAsInt()};repaint();}
        protected void paintComponent(Graphics graphics){
            super.paintComponent(graphics);Graphics2D g=(Graphics2D)graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            int half=getWidth()/2,base=getHeight()-22;
            g.setColor(Theme.INK);g.drawString("% hoàn thành theo thành viên",12,24);g.drawString("Trạng thái task lá",half+12,24);
            int count=members.size();
            for(int i=0;i<count;i++){
                JsonObject m=members.get(i).getAsJsonObject();int width=Math.max(1,(half-30)/Math.max(1,count));
                int pct=m.get("countPct").isJsonNull()?0:m.get("countPct").getAsInt(),h=pct*(base-55)/100,x=14+i*width;
                g.setColor(Theme.BLUE);g.fillRoundRect(x,base-h,Math.max(2,width-6),h,4,4);
                g.setColor(Theme.INK2);if(width>25){g.drawString(pct+"%",x,base-h-4);String n=val(m,"name");g.drawString(n.substring(n.lastIndexOf(' ')+1),x,base+15);}
            }
            int total=java.util.Arrays.stream(values).sum(),size=Math.min(114,Math.max(28,half/3)),x=half+14,y=42;
            g.setColor(Theme.LINE);g.fillOval(x,y,size,size);int angle=90;
            for(int i=0;i<4;i++){int arc=total==0?0:(int)Math.round(360.0*values[i]/total);
                g.setColor(colors[i]);g.fillArc(x,y,size,size,angle,-arc);angle-=arc;
                g.fillRoundRect(x+size+14,y+4+i*24,10,10,3,3);g.setColor(Theme.INK2);g.drawString(labels[i]+"   "+values[i],x+size+30,y+14+i*24);}
            g.setColor(Color.WHITE);g.fillOval(x+size/5,y+size/5,size*3/5,size*3/5);g.setColor(Theme.INK2);
            g.drawString(total==0?"—":Math.round(100f*values[2]/total)+"%",x+size/2-12,y+size/2+5);g.dispose();
        }
    }
}
