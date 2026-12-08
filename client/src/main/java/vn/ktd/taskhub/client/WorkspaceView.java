package vn.ktd.taskhub.client;

import com.google.gson.*;
import java.awt.*;
import java.util.function.Consumer;
import javax.swing.*;
import vn.ktd.taskhub.client.feature.TeamPanel;
import vn.ktd.taskhub.client.feature.notification.InboxPanel;
import vn.ktd.taskhub.client.feature.progress.ProgressPanel;
import vn.ktd.taskhub.client.feature.workload.WorkloadPanel;

/** Signed-in screens share one navigation bar and the current group. */
final class WorkspaceView extends JPanel {
    private enum Page {
        HOME("Tổng quan"), GROUPS("Nhóm của tôi"), GROUP("Chi tiết nhóm"), TASKS("Công việc"),
        TASK("Chi tiết công việc"), CHAT("Trao đổi"), PROFILE("Hồ sơ"), INBOX("Thông báo"),
        WORKLOAD("Phân công và cân bằng tải"), ACCOUNT("Cài đặt tài khoản");
        final String title;
        Page(String title){this.title=title;}
    }
    private record Group(long id,String name,boolean leader,int memberCount){
        public String toString(){return name;}
    }
    private final JPanel header=new JPanel(new BorderLayout());
    private static final class WorkspaceBody extends JPanel implements Scrollable {
        WorkspaceBody(){super(new BorderLayout(0,18));}
        public Dimension getPreferredScrollableViewportSize(){return getPreferredSize();}
        public int getScrollableUnitIncrement(Rectangle view,int axis,int direction){return Theme.SPACE_16;}
        public int getScrollableBlockIncrement(Rectangle view,int axis,int direction){
            return Math.max(16,(axis==SwingConstants.VERTICAL?view.height:view.width)-16);
        }
        public boolean getScrollableTracksViewportWidth(){return getParent().getWidth()>=getMinimumSize().width;}
        public boolean getScrollableTracksViewportHeight(){return getParent().getHeight()>=getMinimumSize().height;}
    }
    private final JPanel main=new WorkspaceBody();
    private final JPanel content=new JPanel(new BorderLayout(0,14));
    private final JPanel nav=new JPanel(new GridLayout(0,1,0,Theme.SPACE_4));
    private final JComboBox<Group> groups=new JComboBox<>();
    private final JButton bell=new JButton();
    private final JLabel unreadBadge=AccountView.label("",12,Font.BOLD,Theme.BAD);
    private final JButton profileButton;
    private final TeamPanel.Caller api;
    private final Consumer<Integer> account;
    private String name;
    private final long userId;
    private boolean updatingGroups;
    private final JPanel statusBar=actions();
    private final JLabel context=heading("",13);
    private final JButton[] alerts=new JButton[3];
    private final JTextField taskSearch=new JTextField();
    private int initialDeadline;
    private int[] taskFilters=new int[4];
    private boolean onlyMyTasks;
    private String taskOwnerFilter="";
    private record MemberOption(String id,String label){
        @Override public String toString(){return label;}
    }
    private int taskListTab;
    private int taskDetailTab;
    private Runnable taskFilter;
    private final JPanel alertPills=actions();
    private long headerGroup=-1;
    private final JComponent accountForm;
    private final InboxPanel inbox;
    private Page page;
    private int visit;
    private JsonObject selectedTask;
    private JLabel profileMeta;

    WorkspaceView(JsonObject login, TeamPanel.Caller api, Consumer<Integer> account,JComponent accountForm){
        super(new BorderLayout());
        this.api=api;this.account=account;this.accountForm=accountForm;
        name=value(login,"fullName");
        userId=login.has("userId")?login.get("userId").getAsLong():0;
        for(var row:login.getAsJsonArray("groups"))groups.addItem(group(row.getAsJsonObject()));
        groups.addActionListener(e->{if(!updatingGroups)open(page==Page.TASK?Page.TASKS:page);});
        AccountView.styleComboBox(groups);
        header.setBackground(Color.WHITE);nav.setOpaque(false);groups.setPrototypeDisplayValue(new Group(0,"Chọn nhóm làm việc      ",false,0));
        header.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0,0,1,0,AccountView.LINE),BorderFactory.createEmptyBorder(12,20,12,20)));
        var sidebar=new JPanel(new BorderLayout(0,Theme.SPACE_24));
        sidebar.setBorder(BorderFactory.createEmptyBorder(24,12,24,12));
        sidebar.setBackground(Theme.INK);
        var logo=AccountView.label("KTD Task Hub",18,Font.BOLD,Theme.SURFACE);
        sidebar.add(logo,BorderLayout.NORTH);
        var rail=new JPanel(new BorderLayout());
        rail.setOpaque(false);rail.add(nav,BorderLayout.NORTH);
        sidebar.add(rail);add(sidebar,BorderLayout.WEST);
        taskSearch.putClientProperty("JTextField.placeholderText","Tìm công việc theo tên hoặc mã…");
        taskSearch.getAccessibleContext().setAccessibleName("Tìm công việc theo tên hoặc mã");
        taskSearch.addActionListener(e->{if(page!=Page.TASKS)open(Page.TASKS);});
        AccountView.onChange(taskSearch,()->{if(taskFilter!=null)taskFilter.run();});
        header.add(taskSearch,BorderLayout.CENTER);
        AccountView.buttonSecondary(bell);
        bell.setIcon(new Icon(){
            public int getIconWidth(){return 20;}
            public int getIconHeight(){return 20;}
            public void paintIcon(Component c,Graphics g,int x,int y){
                Graphics2D pen=(Graphics2D)g.create();
                pen.translate(x,y);
                pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                pen.setColor(c.getForeground());
                pen.setStroke(new BasicStroke(1.7f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                var outline=new java.awt.geom.Path2D.Float();
                outline.moveTo(3,14);outline.quadTo(5,12,5,8);
                outline.curveTo(5,1,15,1,15,8);outline.quadTo(15,12,17,14);
                outline.closePath();pen.draw(outline);pen.drawArc(8,14,4,4,180,180);
                pen.dispose();
            }
        });
        bell.addActionListener(e->open(Page.INBOX));
        var sessionActions=actions();
        sessionActions.setOpaque(false);
        var bellArea=new JPanel(new BorderLayout(2,0));
        bellArea.setOpaque(false);
        bellArea.add(bell);
        bellArea.add(unreadBadge,BorderLayout.EAST);
        sessionActions.add(bellArea);
        var accountMenu=new JPopupMenu();
        for(String item:new String[]{"Hồ sơ cá nhân","Đổi nhóm","Đăng xuất"}){
            var option=new JMenuItem(item);
            option.setFont(logo.getFont().deriveFont(Font.PLAIN,14f));
            option.setBorder(BorderFactory.createEmptyBorder(9,14,9,20));
            option.addActionListener(e->{
                switch(item){
                    case "Hồ sơ cá nhân"->open(Page.PROFILE);
                    case "Đổi nhóm"->open(Page.GROUPS);
                    default->account.accept(7);
                }
            });
            accountMenu.add(option);
        }
        profileButton=new JButton();
        profileButton.setBorder(BorderFactory.createEmptyBorder(2,2,2,2));
        profileButton.setContentAreaFilled(false);
        profileButton.setLayout(new BorderLayout());
        updateAvatar();
        profileButton.addActionListener(e->accountMenu.show(profileButton,0,profileButton.getHeight()));
        sessionActions.add(profileButton);
        header.add(sessionActions,BorderLayout.EAST);
        badge(login.get("unreadCount").getAsInt());
        inbox=new InboxPanel(api,this::badge,this::openNotification);
        main.setBackground(AccountView.CANVAS);
        main.setBorder(BorderFactory.createEmptyBorder(28,32,56,32));
        content.setOpaque(false);main.add(content);
        statusBar.add(context);
        Color[] bg={Theme.OK_BG,Theme.WARN_BG,Theme.BAD_BG};
        Color[] fg={Theme.OK,Theme.WARN,Theme.BAD};
        for(int i=0;i<alerts.length;i++){
            int deadline=i+1;
            alerts[i]=button("",()->{
                initialDeadline=deadline;
                taskSearch.setText("");
                open(Page.TASKS);
            });
            Theme.button(alerts[i],bg[i],fg[i]);
            alertPills.add(alerts[i]);
        }
        statusBar.add(alertPills);
        var workspace=new JPanel(new BorderLayout());
        workspace.add(header,BorderLayout.NORTH);add(workspace);
        var center=scroll(main);
        workspace.add(center);
        center.getViewport().addComponentListener(new java.awt.event.ComponentAdapter(){
            @Override public void componentResized(java.awt.event.ComponentEvent e){
                int pad=center.getViewport().getWidth()<760?Theme.SPACE_12:Theme.SPACE_24;
                main.setBorder(BorderFactory.createEmptyBorder(pad,pad,pad,pad));
            }
        });
        open(Page.HOME);
    }
    private void updateAvatar(){
        profileButton.removeAll();profileButton.add(Theme.avatar(name,32));
        profileButton.setToolTipText("Menu tài khoản · "+name);
        profileButton.getAccessibleContext().setAccessibleName(profileButton.getToolTipText());
    }
    private static Group group(JsonObject row){
        return new Group(row.get("group_id").getAsLong(),value(row,"name"),"leader".equals(value(row,"member_role")),row.has("member_count")?row.get("member_count").getAsInt():1);
    }
    private static String value(JsonObject data,String key){
        return !data.has(key)||data.get(key).isJsonNull()?"—":data.get(key).getAsString();
    }
    void badge(int count){
        unreadBadge.setText(count>99?"99+":Integer.toString(count));
        unreadBadge.setVisible(count>0);
        bell.setToolTipText("Thông báo ("+count+" chưa đọc)");
        bell.getAccessibleContext().setAccessibleName(bell.getToolTipText());
    }
    void refreshNotifications(){
        if(page==Page.INBOX)inbox.refresh();
        else api.send("NOTIFICATION_COUNT",new JsonObject(),r->badge(r.get("unreadCount").getAsInt()));
    }
    private JButton button(String text,Runnable click){
        JButton b=new JButton(text);
        b.putClientProperty("html.disable",true);
        AccountView.buttonSecondary(b);
        b.addActionListener(e->click.run());return b;
    }
    private JPanel card(){
        return AccountView.card();
    }
    private static JPanel actions(){
        JPanel p=new JPanel(new FlowLayout(FlowLayout.LEADING,6,3));p.setOpaque(false);return p;
    }
    private static JLabel heading(String text,int size){
        JLabel label=AccountView.label(text,size,Font.BOLD,AccountView.INK);
        label.putClientProperty("html.disable",true);return label;
    }
    private Group current(){return (Group)groups.getSelectedItem();}
    private void request(String action,JsonObject args,Consumer<JsonObject> done){
        int expected=visit;
        api.send(action,args,r->{if(visit==expected)done.accept(r);});
    }
    private JsonObject groupArgs(){
        JsonObject d=new JsonObject();d.addProperty("groupId",current().id);return d;
    }
    private void changeStatus(long taskId,String status){
        var d=new JsonObject();d.addProperty("taskId",taskId);d.addProperty("newStatus",status);
        request("TASK_STATUS_CHANGE",d,ok->open(Page.TASKS));
    }
    private void chooseAndSubmitEvidence(long taskId){
        var chooser=new JFileChooser();chooser.setMultiSelectionEnabled(true);
        chooser.setDialogTitle("Chọn tệp minh chứng (tối đa "+vn.ktd.taskhub.shared.dto.task.TaskRules.MAX_EVIDENCE_FILES+" tệp)");
        if(chooser.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;
        var files=chooser.getSelectedFiles();
        if(files.length<1||files.length>vn.ktd.taskhub.shared.dto.task.TaskRules.MAX_EVIDENCE_FILES){
            JOptionPane.showMessageDialog(this,"Chọn từ 1 đến "+vn.ktd.taskhub.shared.dto.task.TaskRules.MAX_EVIDENCE_FILES+" tệp.");return;}
        var array=new JsonArray();
        try{
            for(var f:files){
                if(!vn.ktd.taskhub.shared.dto.task.TaskRules.validEvidenceExtension(f.getName())){
                    JOptionPane.showMessageDialog(this,"Định dạng không hỗ trợ: "+f.getName()+"\nChỉ nhận pdf, docx, xlsx, pptx, png, jpg, jpeg, zip.");return;}
                if(f.length()<=0||f.length()>vn.ktd.taskhub.shared.dto.task.TaskRules.MAX_EVIDENCE_FILE_BYTES){
                    JOptionPane.showMessageDialog(this,"Kích thước tệp không hợp lệ (tối đa 20MB): "+f.getName());return;}
                var o=new JsonObject();o.addProperty("fileName",f.getName());
                String type=java.nio.file.Files.probeContentType(f.toPath());
                o.addProperty("contentType",type==null?"application/octet-stream":type);
                o.addProperty("base64Content",java.util.Base64.getEncoder().encodeToString(java.nio.file.Files.readAllBytes(f.toPath())));
                array.add(o);
            }
        }catch(java.io.IOException ex){JOptionPane.showMessageDialog(this,"Không đọc được tệp: "+ex.getMessage());return;}
        var d=new JsonObject();d.addProperty("taskId",taskId);d.add("files",array);
        if(d.toString().length()>vn.ktd.taskhub.shared.protocol.MessageCodec.MAX_BYTES-4096){
            JOptionPane.showMessageDialog(this,"Tổng dung lượng các tệp vượt giới hạn một lần gửi của giao thức (khoảng 700KB sau khi mã hóa).\nHãy chọn ít tệp hơn hoặc nén nhỏ lại.");return;}
        request("EVIDENCE_SUBMIT",d,ok->{JOptionPane.showMessageDialog(this,"Đã nộp minh chứng.");refreshEvidenceTask(taskId);});
    }
    private void refreshEvidenceTask(long taskId){
        request("TASK_LIST",groupArgs(),r->{
            for(var entry:r.getAsJsonArray("tasks")){
                var task=entry.getAsJsonObject();
                if(task.get("task_id").getAsLong()==taskId){
                    task.entrySet().forEach(field->selectedTask.add(field.getKey(),field.getValue()));
                    break;
                }
            }
            open(Page.TASK);
        });
    }
    private void reviewEvidence(long taskId,JsonObject submission,String decision){
        if(submission==null){JOptionPane.showMessageDialog(this,"Chưa có bản nộp để duyệt.");return;}
        String reason="";
        if(decision.equals("returned")){
            reason=JOptionPane.showInputDialog(this,"Nhập lý do trả lại:");
            if(reason==null||reason.isBlank())return;
        }
        boolean self=value(submission,"submitted_by").equals(Long.toString(userId));
        if(self&&JOptionPane.showConfirmDialog(this,"Bạn đang duyệt minh chứng do chính mình nộp. Tiếp tục xác nhận?",
                "Xác nhận tự duyệt",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
        var d=new JsonObject();d.addProperty("taskId",taskId);d.add("submissionId",submission.get("submission_id"));
        d.addProperty("decision",decision);if(!reason.isBlank())d.addProperty("reason",reason.trim());
        d.addProperty("selfReviewConfirmed",self);
        request("EVIDENCE_REVIEW",d,ok->{JOptionPane.showMessageDialog(this,"Đã ghi nhận kết quả duyệt.");refreshEvidenceTask(taskId);});
    }
    private void openNotification(JsonObject notice){
        String kind=value(notice,"kind");
        if("invitation".equals(kind) && notice.has("incomingInvitation") && notice.get("incomingInvitation").getAsBoolean()){
            open(Page.GROUPS,notice);return;
        }
        request("GROUP_DIRECTORY",new JsonObject(),directory->{
            Group target=null;
            for(var entry:directory.getAsJsonArray("groups")){
                var row=entry.getAsJsonObject();
                if(value(row,"group_id").equals(value(notice,"groupId"))){target=group(row);break;}
            }
            if(target==null){open(Page.GROUPS,notice);return;}
            updatingGroups=true;
            groups.removeAllItems();
            for(var entry:directory.getAsJsonArray("groups"))groups.addItem(group(entry.getAsJsonObject()));
            groups.setSelectedItem(target);
            updatingGroups=false;
            if("task".equals(value(notice,"targetType"))){
                request("TASK_LIST",groupArgs(),data->{
                    for(var entry:data.getAsJsonArray("tasks")){
                        var task=entry.getAsJsonObject();
                        if(!value(task,"task_id").equals(value(notice,"targetId")))continue;
                        selectedTask=task;open(Page.TASK,notice);return;
                    }
                    JOptionPane.showMessageDialog(this,"Công việc đã bị xóa hoặc bạn không còn quyền xem.");
                });
            }else if(kind.equals("private_chat")||kind.equals("group_chat"))open(Page.CHAT,notice);
            else open(Page.GROUP,notice);
        });
    }
    private void open(Page next){open(next,null);}
    private void open(Page next,JsonObject notice){
        if(next==Page.TASKS && (page!=Page.TASK || initialDeadline!=0)){
            taskFilters=new int[]{0,0,0,initialDeadline};
            initialDeadline=0;onlyMyTasks=false;taskListTab=0;taskOwnerFilter="";
        }
        if(next!=Page.TASK || page!=Page.TASK)taskDetailTab=0;
        if(next==Page.TASK && notice!=null)taskDetailTab=switch(value(notice,"kind")){
            case "evidence_submitted","evidence_review","self_review"->1;
            case "comment"->4;
            default->0;
        };
        taskFilter=null;page=next;visit++;
        nav.removeAll();
        for(Page item:new Page[]{Page.HOME,Page.TASKS,Page.GROUPS,Page.CHAT,Page.PROFILE}){
            boolean active=item==next || item==Page.GROUPS&&next==Page.GROUP || item==Page.TASKS&&(next==Page.TASK||next==Page.WORKLOAD) || item==Page.PROFILE&&next==Page.ACCOUNT;
            var b=new JButton(item==Page.GROUPS?"Nhóm":item.title);
            b.putClientProperty("html.disable",true);
            Theme.button(b,active?Theme.BLUE:Theme.INK,Theme.SURFACE);
            b.setHorizontalAlignment(SwingConstants.LEADING);
            b.addActionListener(e->open(item));nav.add(b);
        }
        main.removeAll();content.removeAll();
        Group active=current();statusBar.setVisible(active!=null);alertPills.setVisible(active!=null);
        if(active!=null){
            context.setText(active.name+"   ·   "+active.memberCount+" thành viên");
            context.setToolTipText(active.name+" · Cảnh báo hạn mỗi 30 phút (UTC+7)");
            if(active.id!=headerGroup){
                headerGroup=active.id;
                String[] captions={"An toàn","Sắp hạn","Quá hạn"};
                for(int i=0;i<3;i++)alerts[i].setText(captions[i]+" —");
                api.send("TASK_LIST",groupArgs(),r->{if(current()==null||current().id!=active.id)return;
                    int[] counts=new int[3];for(var entry:r.getAsJsonArray("tasks")){
                        switch(value(entry.getAsJsonObject(),"threshold")){case "safe"->counts[0]++;case "warning"->counts[1]++;case "overdue"->counts[2]++;}
                    }
                    for(int i=0;i<3;i++)alerts[i].setText(captions[i]+" "+counts[i]);
                });
            }
        }else headerGroup=-1;
        JPanel top=new JPanel(new BorderLayout());top.setOpaque(false);
        var titles=AccountView.column();
        String title=switch(next){
            case GROUP -> active==null?next.title:active.name;case PROFILE -> name;case TASK -> value(selectedTask,"title");default -> next.title;
        };
        if(next==Page.GROUP||next==Page.TASK)titles.add(button(next==Page.GROUP?"Nhóm của tôi  /  Quản lý nhóm":"Công việc  /  TASK-"+value(selectedTask,"task_id"),()->open(next==Page.GROUP?Page.GROUPS:Page.TASKS)));
        titles.add(heading(title,28));titles.add(Box.createVerticalStrut(4));
        var subtitle=AccountView.label(switch(next){
            case HOME,TASKS,GROUP,TASK -> active==null?"Tiến độ và công việc của bạn":active.name+"   ·   "+(active.leader?"Trưởng nhóm":"Thành viên");
            case GROUPS -> "Vai trò gắn với từng nhóm bạn tham gia.";
            case CHAT -> "Kênh trò chuyện của nhóm";case PROFILE,ACCOUNT -> "Tài khoản cá nhân";
            case WORKLOAD -> active==null?"":active.name+"   ·   "+(active.leader?"Trưởng nhóm":"Thành viên");
            default -> next.title;
        },14,Font.PLAIN,AccountView.MUTED);titles.add(subtitle);
        if(next==Page.HOME && active!=null)top.add(statusBar,BorderLayout.SOUTH);
        if(next==Page.PROFILE){profileMeta=subtitle;var identity=actions();identity.add(AccountView.avatar(name,60));identity.add(titles);top.add(identity);}
        else top.add(titles);
        boolean scoped=switch(next){case HOME,GROUP,TASKS,TASK,CHAT,WORKLOAD->true;default->false;};
        if(scoped && current()!=null){
            var picker=actions();picker.add(groups);top.add(picker,BorderLayout.EAST);
            if(next==Page.TASKS&&active.leader){
                picker.add(button("+ Tạo (Nhiều GĐ)",this::openCreateTaskDialog));
                picker.add(primary("+ Tạo công việc",()->open(Page.WORKLOAD)));
            }
        }
        main.add(top,BorderLayout.NORTH);main.add(content);
        if(scoped && current()==null && next!=Page.HOME && next!=Page.TASKS){
            var empty=card();empty.add(heading("Bạn chưa tham gia nhóm nào",20),BorderLayout.NORTH);
            var line=actions();line.add(button("Đến trang nhóm",()->open(Page.GROUPS)));empty.add(line);content.add(empty,BorderLayout.NORTH);
        }else switch(next){
            case HOME -> showHome();
            case GROUPS -> showGroups(notice);
            case GROUP -> showGroup(notice);
            case TASKS -> showTasks();
            case TASK -> showTask();
            case CHAT -> showChat(notice);
            case INBOX -> {content.add(inbox);inbox.refresh();}
            case WORKLOAD -> content.add(new WorkloadPanel(api,current().id,current().leader));
            case PROFILE -> showProfile();
            case ACCOUNT -> content.add(accountForm);
        }
        revalidate();repaint();
    }
    private JButton primary(String title,Runnable action){
        var b=button(title,action);b.setBackground(AccountView.BLUE);b.setForeground(Color.WHITE);return b;
    }
    private void showHome(){
        var g=current();
        if(g!=null){
            content.add(new ProgressPanel(api,g.id,g.leader));
            return;
        }
        var welcome=card();
        welcome.add(heading("Bắt đầu với nhóm đầu tiên",20),BorderLayout.NORTH);
        welcome.add(new JLabel("Tạo nhóm hoặc tham gia bằng mã mời để theo dõi tiến độ công việc."));
        var actions=actions();
        actions.add(primary("Đến trang nhóm",()->open(Page.GROUPS)));
        welcome.add(actions,BorderLayout.SOUTH);
        content.add(welcome,BorderLayout.NORTH);
    }
    private void showGroups(JsonObject notice){
        JPanel wrap=AccountView.column();
        var controls=new JPanel(new FlowLayout(FlowLayout.TRAILING));controls.setOpaque(false);
        controls.add(button("Tham gia bằng mã mời",()->{
            String code=JOptionPane.showInputDialog(this,"Mã mời của nhóm");
            if(code==null||code.isBlank())return;
            var d=new JsonObject();d.addProperty("code",code.trim());
            request("GROUP_JOIN",d,r->open(Page.GROUPS));
        }));
        controls.add(primary("+ Tạo nhóm",()->{
            String name=JOptionPane.showInputDialog(this,"Tên nhóm (3–50 ký tự)");
            if(name==null)return;
            var d=new JsonObject();d.addProperty("name",name.trim());
            request("GROUP_CREATE",d,r->{Group g=group(r);updatingGroups=true;
                groups.addItem(g);groups.setSelectedItem(g);updatingGroups=false;open(Page.GROUP);});
        }));
        content.add(controls,BorderLayout.NORTH);
        var feed=new JPanel(new BorderLayout());feed.setBackground(AccountView.CANVAS);feed.add(wrap,BorderLayout.NORTH);
        content.add(scroll(feed));
        request("GROUP_DIRECTORY",new JsonObject(),data->{
            Group old=current();updatingGroups=true;groups.removeAllItems();
            var invitations=card();invitations.add(heading("Lời mời đang chờ phản hồi",18),BorderLayout.NORTH);
            var pending=AccountView.column();
            for(var entry:data.getAsJsonArray("invites")){
                var invite=entry.getAsJsonObject();var row=new JPanel(new BorderLayout());row.setOpaque(false);
                var details=AccountView.column();details.add(heading(value(invite,"name"),16));
                details.add(new JLabel(value(invite,"full_name")+" mời bạn · Hết hạn "+value(invite,"expires_at")));row.add(details);
                var buttons=actions();
                for(String decision:new String[]{"decline","accept"}){
                    Runnable respond=()->{var d=new JsonObject();d.add("groupId",invite.get("group_id"));d.add("invitationId",invite.get("invitation_id"));
                        d.addProperty("decision",decision);request("GROUP_RESPOND",d,r->open(Page.GROUPS));};
                    buttons.add(decision.equals("accept")?primary("Chấp nhận",respond):button("Từ chối",respond));
                }
                row.add(buttons,BorderLayout.EAST);pending.add(row);
                if(notice!=null && "invitation".equals(value(notice,"targetType"))
                        && value(invite,"invitation_id").equals(value(notice,"targetId"))){
                    row.setBorder(BorderFactory.createLineBorder(Theme.BLUE));
                    SwingUtilities.invokeLater(()->row.scrollRectToVisible(new Rectangle(row.getSize())));
                }
            }
            if(pending.getComponentCount()==0)pending.add(new JLabel("Chưa có lời mời mới."));
            invitations.add(pending);wrap.add(invitations);wrap.add(Box.createVerticalStrut(18));
            var tiles=new JPanel(new GridLayout(0,Math.max(1,Math.min(3,getWidth()/290)),16,16));tiles.setOpaque(false);
            for(var entry:data.getAsJsonArray("groups")){
                var row=entry.getAsJsonObject();Group g=group(row);groups.addItem(g);
                if(old!=null&&old.id==g.id)groups.setSelectedItem(g);
                var item=card();item.add(heading(g.name,17),BorderLayout.NORTH);
                var info=AccountView.column();info.add(AccountView.label("Đang hoạt động",13,Font.BOLD,Theme.OK));
                info.add(Box.createVerticalStrut(10));info.add(new JLabel((g.leader?"Trưởng nhóm":"Thành viên")+"    "+value(row,"member_count")+" thành viên"));
                info.add(new JLabel(value(row,"task_count")+" công việc"));item.add(info);
                var enter=primary("Mở nhóm",()->{updatingGroups=true;groups.setSelectedItem(g);updatingGroups=false;open(Page.GROUP);});
                item.add(enter,BorderLayout.SOUTH);tiles.add(item);
            }
            updatingGroups=false;
            for(var entry:data.getAsJsonArray("pending")){
                var item=card();item.add(heading(value(entry.getAsJsonObject(),"name"),17));
                item.add(new JLabel("Chờ Trưởng nhóm duyệt"),BorderLayout.SOUTH);tiles.add(item);
            }
            for(var entry:data.getAsJsonArray("archived")){
                var archived=entry.getAsJsonObject();var item=card();item.add(heading(value(archived,"name"),17),BorderLayout.NORTH);
                item.add(new JLabel("Đã lưu trữ · "+value(archived,"disbanded_at")));
                item.add(button("Xem lịch sử",()->{var d=new JsonObject();d.add("groupId",archived.get("group_id"));
                    request("GROUP_ARCHIVE_HISTORY",d,r->{var grid=new TeamPanel.Grid(new String[]{"occurred_at","action","result"},"Thời điểm","Hoạt động","Kết quả");
                        grid.showRows(r.getAsJsonArray("rows"));JOptionPane.showMessageDialog(this,grid,"Lịch sử nhóm",JOptionPane.PLAIN_MESSAGE);});}),BorderLayout.SOUTH);
                tiles.add(item);
            }
            if(tiles.getComponentCount()==0){
                var empty=card();
                empty.add(heading("Bạn chưa có nhóm",18),BorderLayout.NORTH);
                empty.add(new JLabel("Chọn Tạo nhóm hoặc Tham gia bằng mã mời để bắt đầu."));
                wrap.add(empty);
            }else wrap.add(tiles);
            wrap.revalidate();wrap.repaint();
        });
    }
    private static JScrollPane scroll(Component child){
        var pane=new JScrollPane(child);pane.setBorder(null);pane.getViewport().setBackground(AccountView.CANVAS);
        pane.getVerticalScrollBar().setUnitIncrement(18);return pane;
    }
    private void showGroup(JsonObject notice){
        Group g=current();var pages=AccountView.tabs();content.add(pages);
        var members=card();var grid=new TeamPanel.Grid(new String[]{"full_name","student_id","role","task_count"},"Thành viên","MSSV","Vai trò","Việc phụ trách");
        members.add(grid);
        var query=new JTextField(20);AccountView.input(query);var role=new JComboBox<>(new String[]{"Tất cả","Trưởng nhóm","Thành viên"});AccountView.styleComboBox(role);
        var filters=actions();filters.add(new JLabel("Tìm thành viên"));filters.add(query);filters.add(new JLabel("Vai trò"));filters.add(role);members.add(filters,BorderLayout.NORTH);
        var split=new JPanel(new BorderLayout(14,0));split.setOpaque(false);split.add(members);
        pages.addTab("Thành viên",split);
        request("GROUP_MEMBERS",groupArgs(),data->{
            var rows=data.getAsJsonArray("members");
            Runnable apply=()->{var matches=new JsonArray();String term=query.getText().strip().toLowerCase(java.util.Locale.ROOT);
                for(var entry:rows){var m=entry.getAsJsonObject();String label=value(m,"member_role").equals("leader")?"Trưởng nhóm":"Thành viên";
                    m.addProperty("role",label);
                    if((role.getSelectedIndex()==0||label.equals(role.getSelectedItem()))&&(value(m,"full_name")+" "+value(m,"student_id")).toLowerCase(java.util.Locale.ROOT).contains(term))matches.add(m);}
                grid.showRows(matches);};
            AccountView.onChange(query,apply);role.addActionListener(e->apply.run());apply.run();
            if(g.leader){
                var invite=card();invite.setPreferredSize(new Dimension(292,200));invite.add(heading("Mời thành viên",19),BorderLayout.NORTH);
                var fields=AccountView.column();fields.add(new JLabel("Email hoặc MSSV"));
                var target=new JTextField();AccountView.input(target);target.setMaximumSize(new Dimension(Integer.MAX_VALUE,44));fields.add(target);fields.add(Box.createVerticalStrut(10));
                fields.add(primary("Gửi lời mời",()->{var d=groupArgs();d.addProperty("recipient",target.getText());request("GROUP_INVITE",d,r->open(Page.GROUP));}));
                fields.add(Box.createVerticalStrut(18));var invites=data.getAsJsonArray("invites");fields.add(heading("Lời mời đang chờ ("+invites.size()+")",15));
                for(var entry:invites){var i=entry.getAsJsonObject();fields.add(new JLabel(value(i,"email")));
                    fields.add(button("Thu hồi",()->{var d=groupArgs();d.add("invitationId",i.get("invitation_id"));request("GROUP_REVOKE",d,r->open(Page.GROUP));}));}
                var anchor=new JPanel(new BorderLayout());anchor.setOpaque(false);anchor.add(fields,BorderLayout.NORTH);invite.add(scroll(anchor));split.add(invite,BorderLayout.EAST);
                var requests=card();var lines=AccountView.column();
                for(var entry:data.getAsJsonArray("requests")){
                    var join=entry.getAsJsonObject();var line=actions();line.add(heading(value(join,"full_name")+" · "+value(join,"student_id"),15));
                    for(String decision:new String[]{"accept","decline"})line.add(button(decision.equals("accept")?"Duyệt":"Từ chối",()->{
                        var d=groupArgs();d.add("requestId",join.get("request_id"));d.addProperty("decision",decision);request("GROUP_DECIDE",d,r->open(Page.GROUP));}));
                    lines.add(line);
                }
                if(lines.getComponentCount()==0)lines.add(new JLabel("Chưa có yêu cầu tham gia."));
                requests.add(lines,BorderLayout.NORTH);pages.addTab("Yêu cầu tham gia",scroll(requests));
                if(notice!=null && "join_request".equals(value(notice,"kind")))pages.setSelectedIndex(pages.getTabCount()-1);
                var settings=card();var settingsBox=AccountView.column();settingsBox.add(heading("Thông tin nhóm",20));
                var conf=data.getAsJsonObject("settings");settingsBox.add(new JLabel(value(conf,"name")));
                var code=new JTextField(value(conf,"invite_code"),16);code.setEditable(false);var codeLine=actions();
                codeLine.add(new JLabel("Mã mời"));codeLine.add(code);codeLine.add(button("Tạo mã mời mới",()->request("GROUP_CODE",groupArgs(),r->code.setText(value(r,"code")))));
                settingsBox.add(codeLine);settings.add(settingsBox,BorderLayout.NORTH);pages.addTab("Cài đặt nhóm",settings);
            }else{
                var leave=button("Rời nhóm",()->{if(JOptionPane.showConfirmDialog(this,"Rời nhóm "+g.name+"?","Rời nhóm",JOptionPane.OK_CANCEL_OPTION)==JOptionPane.OK_OPTION)
                    request("GROUP_LEAVE",groupArgs(),r->open(Page.GROUPS));});members.add(leave,BorderLayout.SOUTH);
            }
            var history=new TeamPanel.Grid(new String[]{"occurred_at","action","result"},"Thời điểm","Hoạt động","Kết quả");pages.addTab("Lịch sử nhóm",history);
            pages.addChangeListener(e->{if(pages.getSelectedComponent()==history)request("AUDIT_LIST",groupArgs(),r->history.showRows(r.getAsJsonArray("rows")));});
            split.revalidate();split.repaint();
        });
    }
    private void showTasks(){
        var panel=new JPanel(new BorderLayout(0,14));panel.setOpaque(false);
        var filters=card();var query=taskSearch;
        var mine=new JCheckBox("Chỉ task của tôi");mine.setOpaque(false);mine.setSelected(onlyMyTasks);
        var search=new JPanel(new BorderLayout(10,0));search.setOpaque(false);
        var commands=actions();commands.add(mine);search.add(commands,BorderLayout.EAST);filters.add(search,BorderLayout.NORTH);
        var members=new JComboBox<MemberOption>();
        members.addItem(new MemberOption("","Tất cả thành viên"));
        boolean filterByMember=current()!=null && current().leader;
        if(filterByMember){
            var memberRow=actions();
            var label=new JLabel("Người nhận");label.setLabelFor(members);
            memberRow.add(label);memberRow.add(members);search.add(memberRow,BorderLayout.WEST);
        }
        var grid=new TeamPanel.Grid(new String[]{"title","priorityLabel","task_status","full_name","deadline","limitLabel","progressLabel"},
                "Task","Ưu tiên","Trạng thái","Người nhận","Hạn chót","Cảnh báo","Tiến độ");
        Runnable detail=()->{if(grid.selected()!=null){selectedTask=grid.selected();open(Page.TASK);}};
        grid.onOpen(detail);
        var board=new JPanel(new GridLayout(1,0,8,0));board.setBackground(AccountView.CANVAS);
        var views=AccountView.tabs();views.addTab("Bảng",grid);views.addTab("Kanban",scroll(board));panel.add(views);
        views.setSelectedIndex(taskListTab);views.addChangeListener(e->taskListTab=views.getSelectedIndex());
        var bar=actions();var count=heading("Đang tải công việc…",14);bar.add(count);bar.add(button("Mở chi tiết",detail));
        if(current()!=null)bar.add(button("Phân công và cân bằng tải",()->open(Page.WORKLOAD)));
        else bar.add(button("Đến trang nhóm",()->open(Page.GROUPS)));
        panel.add(bar,BorderLayout.SOUTH);
        String[][] labels={{"Tất cả","Chưa thực hiện","Đang thực hiện","Hoàn thành","Đã hủy"},{"Tất cả","Cao","Trung bình","Thấp"},{"Tất cả","Đơn giản","Nhiều giai đoạn"},{"Tất cả","An toàn","Sắp hạn","Quá hạn"}};
        String[][] codes={{"","not_started","in_progress","completed","cancelled"},{"","high","medium","low"},{"","simple","multi_stage"},{"","safe","warning","overdue"}};
        String[] keys={"task_status","priority","task_type","threshold"},captions={"Trạng thái","Ưu tiên","Loại","Hạn chót"};
        int[] selected=taskFilters;var all=new JsonArray();
        Runnable apply=()->{
            var visible=new JsonArray();String term=query.getText().trim().toLowerCase(java.util.Locale.ROOT);
            for(var entry:all){
                var t=entry.getAsJsonObject();boolean match=(value(t,"title")+" task-"+value(t,"task_id")).toLowerCase(java.util.Locale.ROOT).contains(term);
                for(int i=0;i<keys.length;i++)if(selected[i]!=0&&!codes[i][selected[i]].equals(value(t,keys[i])))match=false;
                if(mine.isSelected()&&!Long.toString(userId).equals(value(t,"owner")))match=false;
                if(filterByMember&&!taskOwnerFilter.isEmpty()&&!taskOwnerFilter.equals(value(t,"owner")))match=false;
                if(match)visible.add(t);
            }
            grid.showRows(visible);count.setText(visible.size()+" task");board.removeAll();
            for(int i=1;i<codes[0].length;i++){
                var lane=card();lane.add(heading(labels[0][i],15),BorderLayout.NORTH);var items=AccountView.column();
                for(var entry:visible){var t=entry.getAsJsonObject();if(codes[0][i].equals(value(t,"task_status"))){
                    var task=button(value(t,"title"),()->{selectedTask=t;open(Page.TASK);});
                    Color accent=switch(value(t,"priority")){case "high"->Theme.BAD;case "medium"->Theme.WARN;default->Theme.OK;};
                    var tile=Theme.rounded(Theme.SURFACE,Theme.LINE,12);
                    tile.setLayout(new BorderLayout(Theme.SPACE_8,0));
                    tile.setBorder(BorderFactory.createEmptyBorder(4,6,4,6));
                    var stripe=Theme.rounded(accent,accent,4);
                    stripe.setPreferredSize(new Dimension(4,1));tile.add(stripe,BorderLayout.WEST);
                    task.setHorizontalAlignment(SwingConstants.LEADING);
                    task.putClientProperty("flat.noOutline",true);tile.add(task);
                    tile.setMaximumSize(new Dimension(Integer.MAX_VALUE,tile.getPreferredSize().height));items.add(tile);items.add(Box.createVerticalStrut(6));}}
                lane.add(items);board.add(lane);
            }
            board.revalidate();board.repaint();
        };
        var chips=new JPanel(new GridLayout(0,main.getWidth()>=1100?2:1,8,3));chips.setOpaque(false);
        chips.addComponentListener(new java.awt.event.ComponentAdapter(){
            @Override public void componentResized(java.awt.event.ComponentEvent e){
                var layout=(GridLayout)chips.getLayout();
                int columns=chips.getWidth()>=1080?2:1;
                if(layout.getColumns()!=columns){layout.setColumns(columns);chips.revalidate();}
            }
        });
        var resets=new java.util.ArrayList<Runnable>();
        for(int i=0;i<keys.length;i++){
            final int axis=i;var line=new JPanel(new FlowLayout(FlowLayout.LEADING,3,2));line.setOpaque(false);line.add(new JLabel(captions[i]));
            var choices=new JButton[labels[i].length];
            Runnable paint=()->{for(int j=0;j<choices.length;j++){
                boolean active=selected[axis]==j;choices[j].setBackground(active?AccountView.INK:Color.WHITE);
                choices[j].setForeground(active?Color.WHITE:AccountView.INK);}};
            for(int j=0;j<choices.length;j++){
                final int option=j;var choice=button(labels[i][j],()->{selected[axis]=option;paint.run();apply.run();});
                choice.setFont(choice.getFont().deriveFont(12f));choice.setBorder(BorderFactory.createEmptyBorder(7,6,7,6));
                choices[j]=choice;line.add(choice);
            }
            paint.run();chips.add(line);resets.add(()->{selected[axis]=0;paint.run();});
        }
        commands.add(button("Xóa bộ lọc",()->{query.setText("");mine.setSelected(false);onlyMyTasks=false;taskOwnerFilter="";members.setSelectedIndex(0);resets.forEach(Runnable::run);apply.run();}));
        taskFilter=apply;mine.addActionListener(e->{
            onlyMyTasks=mine.isSelected();
            if(onlyMyTasks)members.setSelectedIndex(0);
            apply.run();
        });filters.add(chips);
        if(filterByMember){
            members.addActionListener(e->{
                var choice=(MemberOption)members.getSelectedItem();
                taskOwnerFilter=choice.id();
                if(!taskOwnerFilter.isEmpty()){onlyMyTasks=false;mine.setSelected(false);}
                apply.run();
            });
            request("GROUP_MEMBERS",groupArgs(),data->{
                String saved=taskOwnerFilter;
                for(var entry:data.getAsJsonArray("members")){
                    var member=entry.getAsJsonObject();
                    var choice=new MemberOption(value(member,"user_id"),value(member,"full_name")+" ("+value(member,"student_id")+")");
                    members.addItem(choice);
                    if(choice.id().equals(saved))members.setSelectedItem(choice);
                }
                if(members.getSelectedIndex()==0){taskOwnerFilter="";apply.run();}
            });
        }
        panel.add(filters,BorderLayout.NORTH);content.add(panel);
        if(current()==null){apply.run();return;}
        request("TASK_LIST",groupArgs(),r->{for(var entry:r.getAsJsonArray("tasks")){
            var t=entry.getAsJsonObject();
            t.addProperty("progressLabel",t.has("pct")&&!t.get("pct").isJsonNull()?value(t,"pct")+"%":"—");
            t.addProperty("priorityLabel",switch(value(t,"priority")){case "high"->"Cao";case "low"->"Thấp";default->"Trung bình";});
            t.addProperty("limitLabel",switch(value(t,"threshold")){case "safe"->"An toàn";case "warning"->"Sắp hạn";case "overdue"->"Quá hạn";default->"—";});
            all.add(t);}apply.run();});
    }
    private void showTask(){
        var panel=card();panel.add(heading("Thông tin công việc",20),BorderLayout.NORTH);
        var info=AccountView.column();var titleRow=actions();titleRow.add(heading(value(selectedTask,"title"),20));info.add(titleRow);
        var tags=actions();tags.add(new JLabel(value(selectedTask,"task_type").equals("multi_stage")?"Nhiều giai đoạn":"Đơn giản"));
        tags.add(heading("Ưu tiên "+switch(value(selectedTask,"priority")){case "high"->"Cao";case "low"->"Thấp";default->"Trung bình";},13));info.add(tags);
        int phase=switch(value(selectedTask,"task_status")){case "not_started"->0;case "in_progress"->1;case "completed"->2;default->-1;};
        var phases=new JPanel(new GridLayout(1,3,5,0));phases.setOpaque(false);
        String[] phaseLabels={"1. Chưa thực hiện","2. Đang thực hiện","3. Hoàn thành"};
        for(int i=0;i<3;i++){var step=new JLabel(phaseLabels[i]);
            step.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(3,0,0,0,i<=phase?AccountView.BLUE:AccountView.LINE),BorderFactory.createEmptyBorder(5,0,8,0)));
            phases.add(step);}
        info.add(phases);
        var metrics=new JPanel(new GridLayout(1,3,10,0));metrics.setOpaque(false);
        for(String[] pair:new String[][]{{"Giờ dự kiến","estimated_hours"},{"Hạn chót","deadline"},{"Người phụ trách","full_name"}}){
            var cell=AccountView.column();
            cell.add(new JLabel(pair[0]));cell.add(heading(value(selectedTask,pair[1]),14));
            metrics.add(cell);
        }info.add(metrics);info.add(Box.createVerticalStrut(8));
        var sections=AccountView.tabs();
        var stageArgs = groupArgs();
        stageArgs.add("taskId", selectedTask.get("task_id"));
        var stagePanel = new PersonalStagePanel(this::request, stageArgs, value(selectedTask,"deadline"),
                "multi_stage".equals(value(selectedTask,"task_type")),
                value(selectedTask,"owner").equals(Long.toString(userId))
                        && java.util.Set.of("not_started","in_progress").contains(value(selectedTask,"task_status")));
        stagePanel.onOpenStage(stage -> { selectedTask = stage; open(Page.TASK); });
        sections.addTab("Công đoạn",stagePanel);
        var evidence=new TeamPanel.Grid(new String[]{"version_no","file_name","submitted_at","review_status","review_reason"},"Phiên bản","Tệp","Thời gian nộp","Trạng thái","Lý do");
        var history=new TeamPanel.Grid(new String[]{"changed_at","full_name","new_status"},"Thời điểm","Người cập nhật","Trạng thái");
        var evidencePanel = new JPanel(new BorderLayout(0, 6));
        var quickOpenBar = actions();
        var evidenceActions = actions();
        var fileArgs = groupArgs();
        fileArgs.add("taskId", selectedTask.get("task_id"));
        var viewer = new EvidenceViewer(this, this::request, fileArgs);
        var latest=new JsonObject[1];
        Runnable openFile = () -> {
            var target = evidence.selected() != null ? evidence.selected() : latest[0];
            viewer.select(target, true);
        };
        evidence.onOpen(openFile);
        evidenceActions.add(primary("Mở tệp", openFile));
        evidenceActions.add(button("Tải xuống", () -> {
            var target = evidence.selected() != null ? evidence.selected() : latest[0];
            viewer.select(target, false);
        }));
        evidencePanel.add(quickOpenBar, BorderLayout.NORTH);
        evidencePanel.add(evidence);
        evidencePanel.add(evidenceActions, BorderLayout.SOUTH);
        sections.addTab("Minh chứng",evidencePanel);sections.addTab("Lịch sử",history);
        var description=new JTextArea();description.setEditable(false);description.setLineWrap(true);description.setWrapStyleWord(true);
        var descBar=actions();
        var descPanel=new JPanel(new BorderLayout(6,6));descPanel.setOpaque(false);
        descPanel.add(scroll(description));descPanel.add(descBar,BorderLayout.SOUTH);
        var comments=new ChatHistory();
        var commentInput=new JTextField();
        AccountView.input(commentInput);
        commentInput.putClientProperty("JTextField.placeholderText","Viết bình luận…");
        commentInput.putClientProperty("JComponent.roundRect",true);
        commentInput.getAccessibleContext().setAccessibleName("Nội dung bình luận");
        long commentTask=selectedTask.get("task_id").getAsLong();
        var commentPanel=new JPanel(new BorderLayout(6,6));commentPanel.setOpaque(false);
        var readMarks=java.util.prefs.Preferences.userNodeForPackage(WorkspaceView.class).node("readComments/"+userId);
        var readKey=Long.toString(commentTask);
        var unreadDot=new Icon(){
            public int getIconWidth(){return 10;}
            public int getIconHeight(){return 10;}
            public void paintIcon(Component c,Graphics g,int x,int y){
                var dot=(Graphics2D)g.create();
                dot.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                dot.setColor(new Color(0xD52E40));dot.fillOval(x+1,y+1,8,8);dot.dispose();
            }
        };
        var showComments=new Consumer<JsonArray>(){
            long latestOther;
            JsonArray previous;
            private void updateDot(){
                int tab=sections.indexOfComponent(commentPanel);
                if(tab<0)return;
                boolean unread=latestOther>readMarks.getLong(readKey,0);
                if(unread && commentPanel.isShowing()){
                    readMarks.putLong(readKey,latestOther);
                    unread=false;
                }
                sections.setIconAt(tab,unread?unreadDot:null);
                sections.setToolTipTextAt(tab,unread?"Có bình luận chưa đọc":null);
            }
            public void accept(JsonArray rows){
                if(rows.equals(previous)){updateDot();return;}
                previous=rows;
                latestOther=0;
                comments.clear();
                boolean visible=false;
                for(var entry:rows){
                    var row=entry.getAsJsonObject();
                    if(row.has("hidden_at")&&!row.get("hidden_at").isJsonNull())continue;
                    visible=true;
                    if(!Long.toString(userId).equals(value(row,"user_id")))
                        latestOther=Math.max(latestOther,row.get("comment_id").getAsLong());
                    JButton hide=null;
                    if(current().leader){
                        hide=new JButton("Ẩn");
                        hide.setToolTipText("Ẩn bình luận này");
                        hide.addActionListener(e->{
                            if(JOptionPane.showConfirmDialog(comments,"Ẩn bình luận này?","Ẩn bình luận",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
                            var data=new JsonObject();data.add("commentId",row.get("comment_id"));
                            request("COMMENT_HIDE",data,ok->accept(ok.getAsJsonArray("comments")));
                        });
                    }
                    comments.append(value(row,"full_name"),value(row,"created_at"),value(row,"body"),
                            Long.toString(userId).equals(value(row,"user_id")),true,hide);
                }
                if(visible)comments.finish();else comments.empty("Chưa có bình luận.");
                updateDot();
            }
        };
        var sendComment=primary("Gửi",()->{
            String text=commentInput.getText().trim();
            if(!vn.ktd.taskhub.shared.dto.discussion.DiscussionRules.validCommentBody(text)){
                JOptionPane.showMessageDialog(this,"Bình luận phải từ 1 đến 500 ký tự.");return;}
            var cd=new JsonObject();cd.addProperty("taskId",commentTask);cd.addProperty("body",text);
            request("COMMENT_CREATE",cd,ok->{if(commentInput.getText().trim().equals(text))commentInput.setText("");showComments.accept(ok.getAsJsonArray("comments"));});
        });
        commentInput.addActionListener(e->sendComment.doClick());
        var commentActions=actions();commentActions.add(sendComment);
        var commentForm=new JPanel(new BorderLayout(6,0));commentForm.setOpaque(false);
        commentForm.add(commentInput);commentForm.add(commentActions,BorderLayout.EAST);
        commentPanel.add(comments);commentPanel.add(commentForm,BorderLayout.SOUTH);
        sections.addTab("Mô tả",descPanel);sections.addTab("Bình luận",commentPanel);
        sections.setSelectedIndex(taskDetailTab);sections.addChangeListener(e->taskDetailTab=sections.getSelectedIndex());
        commentPanel.addHierarchyListener(e->{
            if((e.getChangeFlags()&java.awt.event.HierarchyEvent.SHOWING_CHANGED)!=0)showComments.updateDot();
        });
        var commentArgs=new JsonObject();commentArgs.addProperty("taskId",commentTask);
        var commentRefresh=new javax.swing.Timer(5000,e->request("COMMENT_LIST",commentArgs,
                reply->showComments.accept(reply.getAsJsonArray("comments"))));
        sections.addHierarchyListener(e->{
            if((e.getChangeFlags()&java.awt.event.HierarchyEvent.SHOWING_CHANGED)!=0){
                if(sections.isShowing())commentRefresh.start();else commentRefresh.stop();
            }
        });
        var bar=actions();
        long taskId=selectedTask.get("task_id").getAsLong();
        String taskStatus=value(selectedTask,"task_status");
        boolean mine=value(selectedTask,"owner").equals(Long.toString(userId));
        boolean leaf=value(selectedTask,"task_type").equals("simple");
        boolean leader=current().leader;
        var startBtn=primary("Bắt đầu",()->changeStatus(taskId,"in_progress"));
        var finishBtn=primary("Hoàn thành",()->changeStatus(taskId,"completed"));
        var submitBtn=primary("Nộp minh chứng",()->chooseAndSubmitEvidence(taskId));
        var approveBtn=button("Duyệt Đạt",()->reviewEvidence(taskId,latest[0],"approved"));
        var returnBtn=button("Trả lại",()->reviewEvidence(taskId,latest[0],"returned"));
        startBtn.setEnabled(mine&&taskStatus.equals("not_started"));
        finishBtn.setEnabled(mine&&taskStatus.equals("in_progress"));
        submitBtn.setEnabled(mine&&leaf&&taskStatus.equals("in_progress"));
        approveBtn.setEnabled(false);returnBtn.setEnabled(false);
        if(mine){bar.add(startBtn);bar.add(finishBtn);bar.add(submitBtn);}
        if(leader){bar.add(approveBtn);bar.add(returnBtn);}
        boolean openStatus=taskStatus.equals("not_started")||taskStatus.equals("in_progress");
        if((leader||mine)&&openStatus)bar.add(button("+ Chia nhỏ",()->openSubtaskDialog(taskId,leader)));
        if(leader&&openStatus){
            bar.add(button("Gia hạn",()->openExtendDialog(taskId)));
            bar.add(button("Tăng giờ",()->openBudgetDialog(taskId)));
            var cancelBtn=button("Hủy việc",()->openCancelDialog(taskId));
            cancelBtn.setForeground(new Color(0xA3231B));bar.add(cancelBtn);
        }
        if(leader&&taskStatus.equals("completed"))bar.add(button("Mở lại",()->openReopenDialog(taskId)));
        var d=groupArgs();d.add("taskId",selectedTask.get("task_id"));
        request("TASK_DETAIL",d,r->{
            if(current().leader){
                var edit=button("Sửa công việc",()->{
                    var title=new JTextField(value(r,"title"),24);var body=new JTextArea(r.get("description").isJsonNull()?"":value(r,"description"),4,24);
                    var priority=new JComboBox<>(new String[]{"Cao","Trung bình","Thấp"});String[] levels={"high","medium","low"};
                    priority.setSelectedIndex(java.util.List.of(levels).indexOf(value(r,"priority")));body.setLineWrap(true);
                    var fields=AccountView.column();fields.add(new JLabel("Tên công việc"));fields.add(title);fields.add(new JLabel("Mô tả"));
                    fields.add(scroll(body));fields.add(new JLabel("Ưu tiên"));fields.add(priority);
                    if(JOptionPane.showConfirmDialog(this,fields,"Sửa công việc",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
                    var editData=d.deepCopy();editData.add("version",r.get("version"));editData.addProperty("title",title.getText());editData.addProperty("description",body.getText());
                    editData.addProperty("priority",levels[priority.getSelectedIndex()]);request("TASK_EDIT",editData,ok->open(Page.TASKS));
                });
                var archive=button("Xóa",()->{
                    if(JOptionPane.showConfirmDialog(this,"Xóa công việc này và các công đoạn chưa bắt đầu?","Xóa công việc",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
                    var arg=d.deepCopy();arg.add("version",r.get("version"));request("TASK_ARCHIVE",arg,ok->open(Page.TASKS));
                });
                archive.setForeground(Theme.BAD);boolean editable=value(selectedTask,"task_status").equals("not_started");
                edit.setEnabled(editable);archive.setEnabled(editable);titleRow.add(edit);titleRow.add(archive);titleRow.revalidate();
                var editDescription=button("Sửa mô tả",()->{
                    var body=new JTextArea(r.get("description").isJsonNull()?"":value(r,"description"),6,32);
                    body.setLineWrap(true);body.setWrapStyleWord(true);
                    if(JOptionPane.showConfirmDialog(this,scroll(body),"Sửa mô tả",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
                    var data=d.deepCopy();data.add("version",r.get("version"));data.addProperty("description",body.getText());
                    request("TASK_EDIT",data,ok->open(Page.TASK));
                });
                editDescription.setEnabled(openStatus);descBar.add(editDescription);descBar.revalidate();
            }
            stagePanel.load(r.getAsJsonArray("stages"), r.getAsJsonArray("personalStages"));
            history.showRows(r.getAsJsonArray("history"));evidence.showRows(r.getAsJsonArray("evidence"));
            var evRows=r.getAsJsonArray("evidence");
            quickOpenBar.removeAll();
            if(evRows.size()>0&&evRows.get(0).getAsJsonObject().has("submission_id")){
                latest[0]=evRows.get(0).getAsJsonObject();
                long latestSubId=latest[0].get("submission_id").getAsLong();
                var latestFiles=new java.util.ArrayList<JsonObject>();
                for(var el:evRows){
                    var row=el.getAsJsonObject();
                    if(row.has("submission_id")&&row.get("submission_id").getAsLong()==latestSubId
                            &&row.has("slot_no")&&!row.get("slot_no").isJsonNull()){
                        latestFiles.add(row);
                    }
                }
                if(!latestFiles.isEmpty()){
                    quickOpenBar.add(heading("Bản mới nhất (v"+value(latest[0],"version_no")+"):",13));
                    for(var fileRow:latestFiles){
                        String rawName=value(fileRow,"file_name").replace((char)92,'/');
                        String shortName=rawName.substring(rawName.lastIndexOf('/')+1);
                        quickOpenBar.add(button("Mở: "+shortName,()->viewer.select(fileRow,true)));
                    }
                    if(latestFiles.size()>1){
                        quickOpenBar.add(primary("Mở tất cả ("+latestFiles.size()+")",()->{
                            for(var fileRow:latestFiles)viewer.select(fileRow,true);
                        }));
                    }
                }
                boolean pending=value(latest[0],"review_status").equals("pending");
                boolean open=leader&&taskStatus.equals("in_progress")&&pending;
                approveBtn.setEnabled(open);returnBtn.setEnabled(open);
            }
            quickOpenBar.revalidate();quickOpenBar.repaint();
            String savedDescription=r.get("description").isJsonNull()?"":value(r,"description");
            description.setText(savedDescription.isBlank()?"Chưa có mô tả.":savedDescription);
            showComments.accept(r.getAsJsonArray("comments"));
        });
        panel.add(info,BorderLayout.NORTH);
        panel.add(sections);bar.add(button("Danh sách công việc",()->open(Page.TASKS)));
        panel.add(bar,BorderLayout.SOUTH);
        var side=card();side.add(heading("Phân công và cân bằng tải",18),BorderLayout.NORTH);
        var loads=AccountView.column();var anchor=new JPanel(new BorderLayout());anchor.setOpaque(false);anchor.add(loads,BorderLayout.NORTH);side.add(scroll(anchor));
        side.add(primary("Xem phân công",()->open(Page.WORKLOAD)),BorderLayout.SOUTH);
        var split=new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,panel,side);split.setResizeWeight(.62);split.setBorder(null);content.add(split);
        var week=groupArgs();week.addProperty("date",java.time.LocalDate.now().toString());week.addProperty("period","week");
        request("WORKLOAD_VIEW",week,r->{for(var entry:r.getAsJsonArray("members")){
            var m=entry.getAsJsonObject();loads.add(heading(value(m,"name"),15));var load=new JProgressBar(0,100);
            int pct=m.has("loadPct")&&!m.get("loadPct").isJsonNull()?m.get("loadPct").getAsInt():0;
            load.setValue(pct);
            AccountView.styleProgressBar(load,pct>100?AccountView.BAD:pct>=70?AccountView.WARN:AccountView.OK);
            loads.add(load);loads.add(new JLabel(value(m,"usedHours")+" giờ đã phân / "+value(m,"capacity")+" giờ rảnh"));loads.add(Box.createVerticalStrut(12));
        }
            if(current().leader){
                var suggestions=AccountView.column();
                loads.add(heading("Gợi ý người phù hợp",16));loads.add(button("Tìm người nhận",()->{
                    var selectedStage = stagePanel.selected();
                    var t = selectedStage == null ? selectedTask : selectedStage;
                    if(!value(t,"task_type").equals("simple")||!value(t,"task_status").equals("not_started")||value(t,"owner").equals("—")){
                        JOptionPane.showMessageDialog(this,"Chọn công đoạn đã có người nhận và chưa bắt đầu để mô phỏng chuyển việc.");return;}
                    var draft=week.deepCopy();draft.add("hours",t.get("estimated_hours"));draft.addProperty("deadline",value(t,"deadline").substring(0,10));
                    request("WORKLOAD_SUGGEST",draft,reply->{suggestions.removeAll();
                        for(var e:reply.getAsJsonArray("candidates")){var m=e.getAsJsonObject();if(value(m,"userId").equals(value(t,"owner")))continue;
                            suggestions.add(button(value(m,"name")+" · "+value(m,"score")+" điểm",()->{
                                open(Page.WORKLOAD);((WorkloadPanel)content.getComponent(0)).prepareTransfer(t,m);
                            }));
                        }if(suggestions.getComponentCount()==0)suggestions.add(new JLabel("Chưa có người nhận phù hợp."));
                        suggestions.revalidate();suggestions.repaint();
                    });
                }));loads.add(suggestions);
            }
            loads.revalidate();loads.repaint();});
    }
    private void showChat(JsonObject notice){
        var panel=card();var bar=actions();bar.add(heading(current().name,18));
        var history=new ChatHistory();
        history.getAccessibleContext().setAccessibleName("Lịch sử trao đổi nhóm");
        Consumer<JsonObject> display=r->{
            var rows=r.getAsJsonArray("messages");
            history.clear();
            if(rows.isEmpty()){history.empty("Chưa có tin nhắn trong nhóm.");return;}
            for(int i=rows.size()-1;i>=0;i--){
                var message=rows.get(i).getAsJsonObject();
                String author=value(message,"full_name");
                boolean mine=message.has("sender_user_id")?message.get("sender_user_id").getAsLong()==userId:author.equals(name);
                history.append(author,value(message,"created_at"),value(message,"body"),mine);
            }
            history.finish();
        };
        bar.add(button("Làm mới",()->request("GROUP_CHAT_LIST",groupArgs(),display)));panel.add(bar,BorderLayout.NORTH);
        panel.add(history);var compose=new JPanel(new BorderLayout(8,0));compose.setOpaque(false);
        var draft=new JTextField();AccountView.input(draft);draft.getAccessibleContext().setAccessibleName("Tin nhắn");compose.add(draft);
        JButton send=primary("Gửi",()->{
            String body=draft.getText().trim();if(body.isEmpty()||body.length()>1000){JOptionPane.showMessageDialog(this,"Nhập từ 1 đến 1000 ký tự.");return;}
            var d=groupArgs();d.addProperty("body",body);request("GROUP_CHAT_SEND",d,r->{
                if(draft.getText().trim().equals(body))draft.setText("");display.accept(r);
            });
        });
        var count=AccountView.label("0 / 1000",12,Font.PLAIN,AccountView.MUTED);
        var sendActions=actions();sendActions.add(count);sendActions.add(send);
        send.setEnabled(false);
        AccountView.onChange(draft,()->{
            String body=draft.getText().trim();
            count.setText(body.length()+" / 1000");
            send.setEnabled(!body.isEmpty()&&body.length()<=1000);
            count.setForeground(body.length()>1000?Theme.BAD:AccountView.MUTED);
        });
        draft.addActionListener(e->send.doClick());compose.add(sendActions,BorderLayout.EAST);
        var composer=new JPanel(new BorderLayout(0,4));
        composer.setOpaque(false);
        var draftLabel=heading("Tin nhắn",13);
        draftLabel.setLabelFor(draft);
        composer.add(draftLabel,BorderLayout.NORTH);
        composer.add(compose);
        panel.add(composer,BorderLayout.SOUTH);

        var privPanel=card();var privBar=actions();privBar.add(heading("Chat riêng 1–1 · "+current().name,18));
        var peerBox=new JComboBox<Group>();
        var privMessages=new JTextPane();
        privMessages.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES,true);
        privMessages.setFont(context.getFont().deriveFont(Font.PLAIN,15f));
        privMessages.setEditable(false);privMessages.setBackground(Color.WHITE);
        privMessages.setBorder(BorderFactory.createEmptyBorder(10,12,10,12));
        var privHistory=scroll(privMessages);
        var author=privMessages.addStyle("author",null);
        javax.swing.text.StyleConstants.setBold(author,true);
        javax.swing.text.StyleConstants.setForeground(author,AccountView.BLUE);
        var timestamp=privMessages.addStyle("time",null);
        javax.swing.text.StyleConstants.setForeground(timestamp,AccountView.MUTED);
        javax.swing.text.StyleConstants.setFontSize(timestamp,12);
        Consumer<JsonObject> displayPriv=r->{
            var rows=r.getAsJsonArray("messages");privMessages.setText("");
            var doc=privMessages.getStyledDocument();
            try{
                if(rows.isEmpty())doc.insertString(0,"Chưa có tin nhắn riêng với thành viên này.",timestamp);
                for(int i=rows.size()-1;i>=0;i--){
                    var msg=rows.get(i).getAsJsonObject();
                    doc.insertString(doc.getLength(),value(msg,"full_name"),author);
                    doc.insertString(doc.getLength(),"   "+value(msg,"created_at")+"\n",timestamp);
                    doc.insertString(doc.getLength(),value(msg,"body")+(i==0?"":"\n\n"),null);
                }
            }catch(javax.swing.text.BadLocationException ex){throw new IllegalStateException(ex);}
            SwingUtilities.invokeLater(()->privHistory.getVerticalScrollBar().setValue(privHistory.getVerticalScrollBar().getMaximum()));
        };
        Runnable loadPriv=()->{
            var peer=(Group)peerBox.getSelectedItem();
            if(peer==null){privMessages.setText("Chưa có thành viên khác để nhắn riêng.");return;}
            var d=groupArgs();d.addProperty("peerUserId",peer.id);
            request("CHAT_PRIVATE_LIST",d,displayPriv);
        };
        privBar.add(new JLabel("Người nhận:"));privBar.add(peerBox);
        privBar.add(button("Làm mới",loadPriv));privPanel.add(privBar,BorderLayout.NORTH);
        privPanel.add(privHistory);
        var privDraft=new JTextField();AccountView.input(privDraft);
        var privSend=primary("Gửi riêng",()->{
            var peer=(Group)peerBox.getSelectedItem();if(peer==null)return;
            String body=privDraft.getText().trim();if(body.isEmpty()||body.length()>1000){JOptionPane.showMessageDialog(this,"Nhập từ 1 đến 1000 ký tự.");return;}
            var d=groupArgs();d.addProperty("recipientId",peer.id);d.addProperty("body",body);
            request("CHAT_PRIVATE_SEND",d,r->{if(privDraft.getText().trim().equals(body))privDraft.setText("");displayPriv.accept(r);});
        });
        privDraft.addActionListener(e->privSend.doClick());
        var privCompose=new JPanel(new BorderLayout(8,0));privCompose.setOpaque(false);
        privCompose.add(privDraft);privCompose.add(privSend,BorderLayout.EAST);
        privPanel.add(privCompose,BorderLayout.SOUTH);

        var chatTabs=AccountView.tabs();
        chatTabs.addTab("Chat nhóm",panel);
        chatTabs.addTab("Chat riêng (1–1)",privPanel);
        boolean privateNotice=notice!=null && "private_chat".equals(value(notice,"kind"));
        if(privateNotice)chatTabs.setSelectedIndex(1);
        content.add(chatTabs);
        request("GROUP_CHAT_LIST",groupArgs(),display);
        request("GROUP_MEMBERS",groupArgs(),r->{
            peerBox.removeAllItems();
            for(var e:r.getAsJsonArray("members")){
                var m=e.getAsJsonObject();long uid=m.has("user_id")?m.get("user_id").getAsLong():0;
                if(uid>0&&uid!=userId)peerBox.addItem(new Group(uid,value(m,"full_name")+" ("+value(m,"student_id")+")",false,1));
            }
            if(privateNotice){
                peerBox.setSelectedIndex(-1);
                for(int i=0;i<peerBox.getItemCount();i++)
                    if(Long.toString(peerBox.getItemAt(i).id).equals(value(notice,"peerId")))peerBox.setSelectedIndex(i);
            }
            peerBox.addActionListener(e->loadPriv.run());
            loadPriv.run();
        });
    }

    private void openCreateTaskDialog(){
        request("GROUP_MEMBERS",groupArgs(),r->{
            var members=new JComboBox<Group>();
            for(var e:r.getAsJsonArray("members")){
                var m=e.getAsJsonObject();long uid=m.has("user_id")?m.get("user_id").getAsLong():0;
                if(uid>0)members.addItem(new Group(uid,value(m,"full_name")+" ("+value(m,"student_id")+")",false,1));
            }
            var title=new JTextField(20);var desc=new JTextField(20);
            var type=new JComboBox<>(new String[]{"multi_stage","simple"});
            var prio=new JComboBox<>(new String[]{"medium","high","low"});
            var hours=new JTextField("4",8);var dl=new JTextField(java.time.LocalDate.now().plusDays(7)+" 23:59:00",18);
            var p=new JPanel(new GridLayout(0,2,6,6));
            p.add(new JLabel("Tên công việc (3–100 ký tự):"));p.add(title);
            p.add(new JLabel("Mô tả:"));p.add(desc);
            p.add(new JLabel("Loại:"));p.add(type);
            p.add(new JLabel("Ưu tiên:"));p.add(prio);
            p.add(new JLabel("Ước tính (giờ > 0):"));p.add(hours);
            p.add(new JLabel("Hạn chót (yyyy-MM-dd HH:mm:ss):"));p.add(dl);
            p.add(new JLabel("Người phụ trách:"));p.add(members);
            if(JOptionPane.showConfirmDialog(this,p,"Tạo công việc (3.1.1)",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
            var chosen=(Group)members.getSelectedItem();if(chosen==null)return;
            double h;try{h=Double.parseDouble(hours.getText().trim());}catch(NumberFormatException ex){JOptionPane.showMessageDialog(this,"Giờ không hợp lệ.");return;}
            var d=groupArgs();d.addProperty("title",title.getText());d.addProperty("description",desc.getText());
            d.addProperty("taskType",(String)type.getSelectedItem());d.addProperty("priority",(String)prio.getSelectedItem());
            d.addProperty("estimatedHours",h);d.addProperty("deadline",dl.getText());d.addProperty("assigneeId",chosen.id);
            request("TASK_CREATE",d,ok->{JOptionPane.showMessageDialog(this,"Đã tạo công việc.");open(Page.TASKS);});
        });
    }

    private void openSubtaskDialog(long parentId,boolean leader){
        Runnable showForm=()->{
            var title=new JTextField(20);var hours=new JTextField("2",8);
            var dl=new JTextField(value(selectedTask,"deadline"),18);
            var members=new JComboBox<Group>();
            var p=new JPanel(new GridLayout(0,2,6,6));
            p.add(new JLabel("Tên công đoạn:"));p.add(title);
            p.add(new JLabel("Tổng giờ tối đa cho các việc con:"));p.add(new JLabel(value(selectedTask,"estimated_hours")+" giờ"));
            p.add(new JLabel("Ước tính (giờ):"));p.add(hours);
            p.add(new JLabel("Hạn mốc:"));p.add(dl);
            if(leader){
                request("GROUP_MEMBERS",groupArgs(),r->{
                    for(var e:r.getAsJsonArray("members")){
                        var m=e.getAsJsonObject();long uid=m.has("user_id")?m.get("user_id").getAsLong():0;
                        if(uid>0)members.addItem(new Group(uid,value(m,"full_name")+" ("+value(m,"student_id")+")",false,1));
                    }
                    p.add(new JLabel("Người phụ trách:"));p.add(members);
                    submitSubtask(parentId,p,title,hours,dl,members);
                });
            }else submitSubtask(parentId,p,title,hours,dl,null);
        };
        showForm.run();
    }

    private void submitSubtask(long parentId,JPanel p,JTextField title,JTextField hours,JTextField dl,JComboBox<Group> members){
        if(JOptionPane.showConfirmDialog(this,p,"Chia nhỏ công việc (3.1.3)",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
        double h;try{h=Double.parseDouble(hours.getText().trim());}catch(NumberFormatException ex){JOptionPane.showMessageDialog(this,"Giờ không hợp lệ.");return;}
        var d=new JsonObject();d.addProperty("parentTaskId",parentId);d.addProperty("title",title.getText());
        d.addProperty("estimatedHours",h);d.addProperty("deadline",dl.getText());
        if(members!=null&&members.getSelectedItem() instanceof Group g)d.addProperty("assigneeId",g.id);
        request("SUBTASK_CREATE",d,ok->{JOptionPane.showMessageDialog(this,"Đã thêm công đoạn con.");open(Page.TASK);});
    }

    private void openExtendDialog(long taskId){
        var dl=new JTextField(value(selectedTask,"deadline"),18);var reason=new JTextField(20);
        var p=new JPanel(new GridLayout(0,2,6,6));
        p.add(new JLabel("Hạn mới (yyyy-MM-dd HH:mm:ss):"));p.add(dl);p.add(new JLabel("Lý do gia hạn:"));p.add(reason);
        if(JOptionPane.showConfirmDialog(this,p,"Gia hạn công việc",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
        var d=new JsonObject();d.addProperty("taskId",taskId);d.addProperty("newDeadline",dl.getText());d.addProperty("reason",reason.getText());
        request("TASK_EXTEND",d,ok->{JOptionPane.showMessageDialog(this,"Đã gia hạn.");open(Page.TASKS);});
    }

    private void openBudgetDialog(long taskId){
        var hrs=new JTextField(value(selectedTask,"estimated_hours"),10);var reason=new JTextField(20);
        var p=new JPanel(new GridLayout(0,2,6,6));
        p.add(new JLabel("Ngân sách giờ mới:"));p.add(hrs);p.add(new JLabel("Lý do tăng:"));p.add(reason);
        if(JOptionPane.showConfirmDialog(this,p,"Tăng ngân sách giờ (QT-04)",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
        double h;try{h=Double.parseDouble(hrs.getText().trim());}catch(NumberFormatException ex){JOptionPane.showMessageDialog(this,"Giờ không hợp lệ.");return;}
        var d=new JsonObject();d.addProperty("taskId",taskId);d.addProperty("newHours",h);d.addProperty("reason",reason.getText());
        request("TASK_BUDGET_INCREASE",d,ok->{JOptionPane.showMessageDialog(this,"Đã tăng ngân sách giờ.");open(Page.TASKS);});
    }

    private void openCancelDialog(long taskId){
        String reason=JOptionPane.showInputDialog(this,"Nhập lý do hủy (sẽ hủy cả các việc con còn mở):");
        if(reason==null||reason.isBlank())return;
        var d=new JsonObject();d.addProperty("taskId",taskId);d.addProperty("reason",reason.trim());
        request("TASK_CANCEL",d,ok->{JOptionPane.showMessageDialog(this,"Đã hủy công việc.");open(Page.TASKS);});
    }

    private void openReopenDialog(long taskId){
        var dl=new JTextField(java.time.LocalDate.now().plusDays(3)+" 23:59:00",18);var reason=new JTextField(20);
        var p=new JPanel(new GridLayout(0,2,6,6));
        p.add(new JLabel("Hạn vòng mới (yyyy-MM-dd HH:mm:ss):"));p.add(dl);p.add(new JLabel("Lý do mở lại:"));p.add(reason);
        if(JOptionPane.showConfirmDialog(this,p,"Mở lại công việc (QT-03)",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
        var d=new JsonObject();d.addProperty("taskId",taskId);d.addProperty("newDeadline",dl.getText());d.addProperty("reason",reason.getText());
        request("TASK_REOPEN",d,ok->{JOptionPane.showMessageDialog(this,"Đã mở lại công việc.");open(Page.TASKS);});
    }
    private void showProfile(){
        var tabs=AccountView.tabs();var panel=card();
        panel.add(heading("Thông tin cá nhân",20),BorderLayout.NORTH);
        JPanel form=new JPanel(new GridLayout(2,2,16,16));form.setOpaque(false);
        var full=new JTextField();var student=new JTextField();var email=new JTextField();var birth=new JTextField();
        int index=0;String[] labels={"Họ và tên (2–100 ký tự)","MSSV","Email","Ngày sinh (dd/MM/yyyy)"};
        for(var field:new JTextField[]{full,student,email,birth}){
            AccountView.input(field);
            var box=new JPanel(new BorderLayout(0,6));box.setOpaque(false);var label=heading(labels[index++],14);
            label.setLabelFor(field);box.add(label,BorderLayout.NORTH);box.add(field);form.add(box);
        }
        student.setEditable(false);email.setEditable(false);student.setBackground(AccountView.CANVAS);
        panel.add(form);
        var line=actions();((FlowLayout)line.getLayout()).setAlignment(FlowLayout.TRAILING);line.add(button("Đổi email",()->{open(Page.ACCOUNT);account.accept(2);}));
        var save=primary("Lưu thay đổi",()->{
            try{vn.ktd.taskhub.shared.dto.AccountRules.birthDate(birth.getText().strip());}
            catch(IllegalArgumentException ex){JOptionPane.showMessageDialog(this,"Nhập ngày sinh theo dạng dd/MM/yyyy, đủ 16 tuổi.");return;}
            var d=new JsonObject();d.addProperty("fullName",full.getText().trim());d.addProperty("birthDate",birth.getText().trim());
            request("PROFILE_UPDATE",d,r->{name=value(r.getAsJsonObject("profile"),"full_name");updateAvatar();open(Page.PROFILE);
                JOptionPane.showMessageDialog(this,"Đã lưu thay đổi.");});
        });
        save.setEnabled(false);line.add(save);panel.add(line,BorderLayout.SOUTH);
        var info=new JPanel(new BorderLayout());info.setBackground(AccountView.CANVAS);info.add(panel,BorderLayout.NORTH);
        tabs.addTab("Thông tin",info);
        var security=card();security.add(heading("Bảo mật tài khoản",20),BorderLayout.NORTH);
        var options=actions();
        for(int i:new int[]{4,2,3}){final int action=i;
            options.add(button(i==4?"Đổi mật khẩu":i==2?"Đổi email":"Xác minh email",()->{open(Page.ACCOUNT);account.accept(action);}));}
        security.add(options);tabs.addTab("Bảo mật",security);
        var schedule=card();schedule.add(heading("Khung giờ có thể làm việc",20),BorderLayout.NORTH);
        tabs.addTab("Lịch rảnh",schedule);
        var history=new TeamPanel.Grid(new String[]{"name","joined_at","finished_at","ended_at"},
                "Nhóm","Thời gian tham gia","Hoàn tất công việc được giao","Thời gian rời nhóm");
        tabs.addTab("Lịch sử tham gia nhóm",history);
        tabs.addChangeListener(e->{if(tabs.getSelectedComponent()==history)
                request("GROUP_HISTORY",new JsonObject(),r->history.showRows(r.getAsJsonArray("rows")));
            if(tabs.getSelectedComponent()==schedule){
                if(current()==null)schedule.add(new JLabel("Tham gia nhóm để khai báo lịch rảnh."));
                else request("SCHEDULE_VIEW",groupArgs(),r->renderSchedule(schedule,r));}
        });
        content.add(tabs);
        request("PROFILE_GET",new JsonObject(),r->{var p=r.getAsJsonObject("profile");
            full.setText(value(p,"full_name"));student.setText(value(p,"student_id"));email.setText(value(p,"email"));
            profileMeta.setText("MSSV "+student.getText()+(current()==null?"":" · "+(current().leader?"Trưởng nhóm ":"Thành viên ")+current().name));
            String date=value(p,"birth_date");
            try{date=java.time.LocalDate.parse(date).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));}catch(java.time.DateTimeException ignored){}
            birth.setText(date);save.setEnabled(true);
        });
    }
    private void renderSchedule(JPanel panel,JsonObject data){
        panel.removeAll();panel.add(heading("Khung giờ có thể làm việc · "+current().name,20),BorderLayout.NORTH);
        var grid=new JPanel(new GridLayout(7,8,6,6));grid.setOpaque(false);grid.add(new JLabel());
        for(String day:new String[]{"T2","T3","T4","T5","T6","T7","CN"})grid.add(heading(day,14));
        var slots=data.getAsJsonArray("slots");int minutes=0;
        for(var e:slots){var r=e.getAsJsonObject();minutes+=r.get("end_minute").getAsInt()-r.get("start_minute").getAsInt();}
        for(int start:new int[]{420,540,780,900,1140,1260}){
            grid.add(new JLabel(String.format("%02d–%02dh",start/60,start/60+2)));
            for(int day=0;day<7;day++){
                boolean filled=false;
                for(var e:slots){var r=e.getAsJsonObject();if(r.get("weekday").getAsInt()==day&&r.get("start_minute").getAsInt()==start&&r.get("end_minute").getAsInt()==start+120)filled=true;}
                final int weekday=day;final boolean enabled=!filled;
                var cell=button(filled?"Rảnh":"—",()->{var d=groupArgs();d.addProperty("day",weekday);d.addProperty("start",start);d.addProperty("enabled",enabled);
                    request("SCHEDULE_SLOT",d,r->renderSchedule(panel,r));});
                if(filled){cell.setBackground(AccountView.BLUE);cell.setForeground(Color.WHITE);}grid.add(cell);
            }
        }
        grid.setPreferredSize(new Dimension(540,260));var anchor=new JPanel(new BorderLayout());anchor.setOpaque(false);anchor.add(grid,BorderLayout.NORTH);
        panel.add(anchor);panel.add(new JLabel("Tổng lịch rảnh trong tuần: "+(minutes/60.0)+" giờ. Bấm vào một ô để cập nhật."),BorderLayout.SOUTH);
        panel.revalidate();panel.repaint();
    }
}
