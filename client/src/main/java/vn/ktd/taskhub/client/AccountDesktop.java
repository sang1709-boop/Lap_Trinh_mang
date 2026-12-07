package vn.ktd.taskhub.client;

import com.google.gson.*;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import vn.ktd.taskhub.shared.protocol.SecureSockets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

public final class AccountDesktop {
    private record Form(String label,String action,String... fields){public String toString(){return label;}}
    private static final Form[] PUBLIC={
        new Form("Đăng nhập","LOGIN","studentId","password"),
        new Form("Đăng ký","REGISTER","fullName","studentId","email","birthDate","password","confirmation"),
        new Form("Xác minh đăng ký","VERIFY_OTP","challengeId","code"),
        new Form("Gửi lại mã đăng ký","OTP_RESEND","requestId","password"),
        new Form("Quên mật khẩu","RESET_REQUEST","studentId","email"),
        new Form("Nhập mã OTP","VERIFY_OTP","code"),
        new Form("Đặt mật khẩu mới","VERIFY_OTP","password","confirmation")
    };
    private static final Form[] PRIVATE={
        new Form("Xem hồ sơ","PROFILE_GET"),
        new Form("Sửa họ tên, ngày sinh","PROFILE_UPDATE","fullName","birthDate"),
        new Form("Đổi email / gửi lại mã","EMAIL_CHANGE","email","password"),
        new Form("Xác minh email mới","VERIFY_OTP","challengeId","code"),
        new Form("Đổi mật khẩu","CHANGE_PASSWORD","oldPassword","newPassword","confirmation"),
        new Form("Tra nhật ký","AUDIT_LIST","groupId","from","to","actorId","action","targetId","beforeId"),
        new Form("Xuất CSV của nhóm","AUDIT_EXPORT","groupId","from","to","actorId","action","targetId"),
        new Form("Đăng xuất","LOGOUT")
    };
    private static final Map<String,String> LABEL=Map.ofEntries(
        Map.entry("studentId","MSSV"),Map.entry("password","Mật khẩu"),Map.entry("oldPassword","Mật khẩu hiện tại"),
        Map.entry("newPassword","Mật khẩu mới"),Map.entry("confirmation","Nhập lại mật khẩu mới"),Map.entry("email","Email"),
        Map.entry("birthDate","Ngày sinh (dd/MM/yyyy)"),Map.entry("fullName","Họ tên"),Map.entry("requestId","Mã hồ sơ đăng ký"),
        Map.entry("challengeId","Mã yêu cầu do quản trị viên cung cấp"),Map.entry("code","OTP 6 chữ số"),Map.entry("groupId","Mã nhóm (trống = cá nhân)"),
        Map.entry("from","Từ ngày giờ (yyyy-MM-dd HH:mm:ss)"),Map.entry("to","Đến ngày giờ"),Map.entry("actorId","Mã người thực hiện"),
        Map.entry("action","Loại hành động"),Map.entry("targetId","Mã đối tượng"),Map.entry("beforeId","Trước mã nhật ký (trang sau)"));
    private final JFrame frame=new JFrame("KTD Task Hub – Tài khoản và nhật ký");
    private final JComboBox<Form> menu=new JComboBox<>(PUBLIC);
    private final JPanel fields=AccountView.column();
    private final JPanel links=new JPanel(new GridLayout(0,2,6,6));
    private final JPanel tabs=new JPanel(new GridLayout(1,2,4,0));
    private final JLabel title=AccountView.label("",24,Font.BOLD,AccountView.INK);
    private final JLabel hint=AccountView.label("",14,Font.PLAIN,AccountView.MUTED);
    private final Map<String,JTextField> inputs=new LinkedHashMap<>();
    private final JTextArea result=new JTextArea();
    private final JButton submit=new JButton("Thực hiện");
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
    private final Properties settings=new Properties();
    private Socket socket;
    private vn.ktd.taskhub.client.network.SessionChannel channel;
    private JPanel registrationGrid;
    private JPanel signIn;
    private JScrollPane accountForm;
    private WorkspaceView workspace;
    private boolean authenticated;
    private final JCheckBox agreement=new JCheckBox("<html>Tôi đồng ý với điều khoản sử dụng và chính sách<br>lưu nhật ký hoạt động.</html>");
    private String registrationChallenge, registrationRequest;
    private String resetStudent, resetCode; // trạng thái 3 bước Quên mật khẩu (chỉ giữ trong bộ nhớ)

    public static void main(String[] args){SwingUtilities.invokeLater(()->{
        AccountView.installTheme();new AccountDesktop().show();
    });}
    private void show(){
        try(var in=AccountDesktop.class.getResourceAsStream("/client.properties")){settings.load(in);}
        catch(Exception ex){JOptionPane.showMessageDialog(frame,"Không đọc được client.properties");return;}
        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        buildContent();
        frame.addWindowListener(new WindowAdapter(){public void windowClosed(WindowEvent e){worker.execute(()->disconnect());worker.shutdown();}});
        worker.scheduleWithFixedDelay(()->{
            if(authenticated)try{
                var reply=channel.exchange("HEARTBEAT",new JsonObject());
                if(!reply.get("ok").getAsBoolean())throw new IOException();
            }catch(IOException ex){disconnect();render(false,"Phiên đã kết thúc. Vui lòng đăng nhập lại.");}
        },30,30,TimeUnit.SECONDS);
        var bounds=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        frame.setSize(Math.min(1120,bounds.width),Math.min(790,bounds.height));
        frame.setLocationRelativeTo(null);frame.getRootPane().setDefaultButton(submit);frame.setVisible(true);
    }
    private void buildContent(){
        var body=new JPanel(new BorderLayout());
        var intro=AccountView.introduction();
        body.add(intro,BorderLayout.WEST);
        var card=AccountView.rounded(Color.WHITE,AccountView.LINE,16);
        card.setLayout(new GridBagLayout());
        card.setBorder(BorderFactory.createEmptyBorder(32,36,32,36));
        links.setOpaque(false);
        tabs.setBackground(Theme.SUBTLE);
        var row=new GridBagConstraints();
        row.gridx=0;row.weightx=1;row.fill=GridBagConstraints.HORIZONTAL;
        row.insets=new Insets(0,0,10,0);
        result.setEditable(false);result.setLineWrap(true);result.setWrapStyleWord(true);
        result.setColumns(28);result.setFont(hint.getFont());result.setForeground(AccountView.INK);
        result.setBorder(BorderFactory.createEmptyBorder(8,12,8,12));result.setOpaque(true);result.setVisible(false);
        AccountView.onChange(result,()->result.setVisible(result.getDocument().getLength()>0));
        for(var part:new JComponent[]{tabs,menu,title,hint,fields,submit,links,result})card.add(part,row);
        AccountView.button(submit,AccountView.BLUE,Color.WHITE);
        submit.setBorder(BorderFactory.createEmptyBorder(14,18,14,18));
        var stage=new JPanel(new GridBagLayout());
        stage.setBackground(AccountView.CANVAS);
        stage.add(card);
        var scroll=new JScrollPane(stage);
        scroll.setBorder(null);scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getViewport().addChangeListener(e->layoutRegistration(scroll.getViewport().getWidth()));
        body.add(scroll);
        body.addComponentListener(new ComponentAdapter(){public void componentResized(ComponentEvent e){
            intro.setVisible(body.getWidth()>=880);
        }});
        signIn=body;accountForm=scroll;frame.setContentPane(body);
        menu.addActionListener(e->form());submit.addActionListener(e->send());form();
    }
    private void layoutRegistration(int width){
        if(registrationGrid==null || width<=0)return;
        var layout=(GridLayout)registrationGrid.getLayout();
        int columns=width<540?1:2;
        if(layout.getColumns()!=columns){layout.setColumns(columns);registrationGrid.revalidate();}
    }
    private void link(JPanel panel,Form target,String caption){
        var button=new JButton(caption);
        boolean active=menu.getSelectedItem()==target;
        AccountView.button(button,active?Color.WHITE:Theme.SUBTLE,active?AccountView.INK:AccountView.MUTED);
        button.putClientProperty("flat.noOutline",Boolean.TRUE);
        button.setFont(AccountView.font(15,active?Font.BOLD:Font.PLAIN));
        button.addActionListener(e->{if(menu.isEnabled())menu.setSelectedItem(target);});
        panel.add(button);
    }
    private void textLink(JPanel panel,Form target,String caption){
        var button=new JButton(caption);
        button.setUI(new javax.swing.plaf.basic.BasicButtonUI());
        button.setContentAreaFilled(false);button.setOpaque(false);
        button.setBorderPainted(false);button.setFocusPainted(false);
        button.setForeground(AccountView.BLUE);button.setFont(AccountView.font(14,Font.BOLD));
        button.setBorder(BorderFactory.createEmptyBorder(4,0,4,0));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(e->{if(menu.isEnabled())menu.setSelectedItem(target);});
        panel.add(button);
    }
    private void form(){
        var f=(Form)menu.getSelectedItem();inputs.clear();fields.removeAll();
        if(f==null)return;
        if(f==PUBLIC[0]){resetStudent=null;resetCode=null;}
        if(f==PUBLIC[4])resetCode=null;
        if((f==PUBLIC[5]||f==PUBLIC[6])&&(resetStudent==null||(f==PUBLIC[6]&&resetCode==null))){
            menu.setSelectedItem(PUBLIC[4]);return; // chưa qua bước trước thì quay về bước 1
        }
        boolean reset=f==PUBLIC[4]||f==PUBLIC[5]||f==PUBLIC[6];
        boolean accountMenu=menu.getItemAt(0)==PRIVATE[0];
        menu.setVisible(accountMenu);tabs.setVisible(!accountMenu&&!reset);
        tabs.removeAll();links.removeAll();links.setVisible(!accountMenu);
        if(!accountMenu){
            link(tabs,PUBLIC[0],"Đăng nhập");link(tabs,PUBLIC[1],"Đăng ký");
            if(f==PUBLIC[0]){
                links.setLayout(new GridLayout(0,1,6,6));
                textLink(links,PUBLIC[4],"Quên mật khẩu?");
            }else if(reset){
                links.setLayout(new GridLayout(0,1,6,6));
                if(f!=PUBLIC[4])textLink(links,PUBLIC[4],"Gửi lại mã OTP");
                textLink(links,PUBLIC[0],"← Quay lại đăng nhập");
            }else{
                links.setLayout(new GridLayout(0,2,6,6));
                link(links,PUBLIC[2],"Xác minh đăng ký");link(links,PUBLIC[3],"Gửi lại mã");
            }
        }
        title.setText(f==PUBLIC[0]?"Chào mừng quay lại":f==PUBLIC[1]?"Tạo tài khoản":f.label);
        hint.setText(f==PUBLIC[4]?"Nhập MSSV và email đã đăng ký. Hệ thống sẽ gửi mã OTP 6 chữ số để đổi mật khẩu.":
            f==PUBLIC[5]?"Nhập mã OTP 6 chữ số của tài khoản "+resetStudent+". Mã có hiệu lực 5 phút. Chưa nhận được mã? Đợi 60 giây rồi bấm Gửi lại mã OTP.":
            f==PUBLIC[6]?"Mật khẩu cần 8–32 ký tự, có chữ hoa, chữ thường, số và ký tự đặc biệt.":
            f==PUBLIC[0]?"Đăng nhập bằng MSSV và mật khẩu của bạn.":
            f==PUBLIC[1]?"Vai trò Trưởng nhóm chỉ có khi bạn tạo nhóm.":
            f==PUBLIC[2] && registrationChallenge!=null?"Nhập OTP 6 chữ số do quản trị viên cung cấp.":
            f.action.equals("VERIFY_OTP")?"Nhập mã yêu cầu và OTP do quản trị viên cung cấp.":"");
        if(f==PUBLIC[4]||f==PUBLIC[5]||f==PUBLIC[6])hint.setText("<html><body style='width:300px'>"+hint.getText()+"</body></html>");
        hint.setVisible(!hint.getText().isEmpty());
        submit.setText(f==PUBLIC[4]?"Gửi mã OTP":f==PUBLIC[5]?"Xác minh":f==PUBLIC[6]?"Đổi mật khẩu":
            f.action.equals("VERIFY_OTP")?"Xác minh":f==PUBLIC[1]?"Tạo tài khoản":f.label);
        var pairGrid=new JPanel(new GridLayout(0,2,14,2));pairGrid.setOpaque(false);pairGrid.setAlignmentX(Component.LEFT_ALIGNMENT);
        registrationGrid=f==PUBLIC[1]?pairGrid:null;
        if(registrationGrid!=null){
            fields.add(registrationGrid);
            layoutRegistration(accountForm.getViewport().getWidth());
        }
        for(String key:f.fields){
            if(f==PUBLIC[2] && key.equals("challengeId") && registrationChallenge!=null)continue;
            if(f==PUBLIC[3] && key.equals("requestId") && registrationRequest!=null)continue;
            boolean secret=key.toLowerCase(Locale.ROOT).contains("password")||key.equals("confirmation")||(key.equals("code")&&f!=PUBLIC[5]);
            JTextField input=secret?new JPasswordField(22):new JTextField(22);
            var label=AccountView.label(key.equals("challengeId")?"Mã yêu cầu (do quản trị viên cung cấp)":
                (f==PUBLIC[6]&&key.equals("password"))?"Mật khẩu mới":LABEL.get(key),14,Font.BOLD,AccountView.INK);
            JPanel container=fields;
            if(f==PUBLIC[1]){
                container=AccountView.column();pairGrid.add(container);input.setColumns(13);
                if(key.equals("confirmation"))label.setText("Nhập lại mật khẩu");
            }
            input.setName(key);
            label.setLabelFor(input);
            input.setAlignmentX(Component.LEFT_ALIGNMENT);
            if(f==PUBLIC[0] && input instanceof JPasswordField password)
                container.add(AccountView.loginPassword(password));
            else {
                container.add(label);container.add(Box.createVerticalStrut(4));
                if (key.equals("code")) {
                    input = new OtpField(secret);
                    input.setName(key);
                    label.setLabelFor(input);
                } else {
                    AccountView.input(input);
                }
                container.add(input);
            }
            container.add(Box.createVerticalStrut(9));inputs.put(key,input);
        }
        if(f==PUBLIC[6])fields.add(AccountView.passwordMeter((JPasswordField)inputs.get("password"),new JTextField(resetStudent)));
        if(f==PUBLIC[1]){
            fields.add(AccountView.passwordMeter((JPasswordField)inputs.get("password"),inputs.get("studentId")));
            fields.add(Box.createVerticalStrut(6));agreement.setSelected(false);agreement.setOpaque(false);
            agreement.setAlignmentX(Component.LEFT_ALIGNMENT);fields.add(agreement);
        }
        result.setText("");frame.getContentPane().revalidate();frame.getContentPane().repaint();
    }
    private void disconnect(){authenticated=false;if(socket!=null)try{socket.close();}catch(IOException ignored){}socket=null;channel=null;}
    private void inboxChanged(){
        SwingUtilities.invokeLater(()->{
            if(frame.isDisplayable() && workspace!=null)workspace.refreshNotifications();
        });
    }
    private void teamCall(String action,JsonObject data,java.util.function.Consumer<JsonObject> success){
        if(worker.isShutdown())return;
        worker.execute(()->{
            if(!authenticated)return;
            try{
                var reply=channel.exchange(action,data);
                if(reply.get("ok").getAsBoolean())SwingUtilities.invokeLater(()->success.accept(reply.getAsJsonObject("data")));
                else if("SESSION_EXPIRED".equals(reply.get("error").getAsString())){disconnect();render(false,"Phiên đã kết thúc.");}
                else SwingUtilities.invokeLater(()->JOptionPane.showMessageDialog(frame,switch(reply.get("error").getAsString()){
                    case "FORBIDDEN" -> "Bạn không có quyền thực hiện thao tác này trong nhóm.";
                    case "BAD_REQUEST" -> "Kiểm tra các trường đã nhập, ngày yyyy-MM-dd và số giờ lớn hơn 0.";
                    case "INVALID_ASSIGNEE" -> "Người nhận phải là thành viên đang hoạt động trong nhóm.";
                    case "TASK_CHANGED" -> "Công việc đã thay đổi. Tải lại mức tải và mô phỏng lại.";
                    case "STAGE_PARENT_CLOSED" -> "Công việc đã đóng, không thể thay đổi công đoạn.";
                    case "STAGE_CHANGED" -> "Công đoạn đã thay đổi. Mở lại chi tiết công việc để cập nhật.";
                    case "STAGE_TITLE_INVALID" -> "Tên công đoạn phải có từ 1 đến 100 ký tự.";
                    case "STAGE_DEADLINE_INVALID" -> "Hạn công đoạn phải từ hiện tại đến hạn chót của công việc.";
                    case "HISTORY_INCOMPLETE" -> "Thiếu lịch sử công việc để chốt số liệu cho kỳ này.";
                    case "NOTIFICATION_NOT_FOUND" -> "Không tìm thấy thông báo trong hộp của bạn.";
                    case "GROUP_UNAVAILABLE" -> "Kiểm tra lại mã mời và trạng thái tham gia nhóm.";
                    case "INVITATION_CLOSED" -> "Lời mời hoặc yêu cầu này đã đóng. Mở lại trang nhóm để cập nhật.";
                    case "INVITATION_PENDING" -> "Người này đã có lời mời đang chờ phản hồi.";
                    case "USER_NOT_FOUND" -> "Không tìm thấy tài khoản có email hoặc MSSV này.";
                    case "GROUP_RESPONSIBILITY" -> "Hãy bàn giao vai trò trưởng nhóm hoặc công việc đang giữ trước khi rời nhóm.";
                    case "SLOT_OVERLAP" -> "Ô này trùng một khung giờ đã có trong lịch.";
                    case "PERMISSION_DENIED" -> "Bạn không có quyền thực hiện thao tác này.";
                    case "TASK_NOT_IN_PROGRESS" -> "Công việc phải ở trạng thái Đang thực hiện. Hãy bấm Bắt đầu trước.";
                    case "INVALID_STATUS_TRANSITION" -> "Không thể chuyển sang trạng thái này từ trạng thái hiện tại.";
                    case "EVIDENCE_UNAVAILABLE" -> "Không đọc được tệp minh chứng từ máy chủ.";
                    case "EVIDENCE_NOT_APPROVED" -> "Minh chứng mới nhất chưa được trưởng nhóm duyệt Đạt.";
                    case "INVALID_EVIDENCE_FILES" -> "Tệp minh chứng không hợp lệ (1–5 tệp, pdf/docx/xlsx/pptx/png/jpg/jpeg/zip, tối đa 20MB).";
                    case "ONLY_LEAF_TASK_ACCEPTS_EVIDENCE" -> "Chỉ công việc không có công đoạn con mới nhận minh chứng.";
                    case "NOT_LATEST_SUBMISSION", "SUBMISSION_ALREADY_REVIEWED" -> "Bản nộp này đã được xử lý hoặc không còn là bản mới nhất. Hãy tải lại.";
                    case "COMMENT_RATE_LIMITED" -> "Bạn gửi bình luận quá nhanh. Đợi vài giây rồi thử lại.";
                    case "INVALID_COMMENT_BODY" -> "Bình luận phải từ 1 đến 500 ký tự.";
                    case "COMMENT_NOT_FOUND" -> "Không tìm thấy bình luận.";
                    case "COMMENT_ALREADY_HIDDEN" -> "Bình luận này đã bị ẩn.";
                    case "REVIEW_REASON_REQUIRED" -> "Cần nhập lý do khi trả lại.";
                    case "SELF_REVIEW_CONFIRMATION_REQUIRED" -> "Cần xác nhận tự duyệt.";
                    default -> reply.get("error").getAsString();
                }));
            }catch(IOException ex){disconnect();render(false,"Mất kết nối. Vui lòng đăng nhập lại.");}
        });
    }
    private void render(boolean logged,String message){render(logged,message,true,true);}
    private void render(boolean logged,String message,boolean resetForm){render(logged,message,resetForm,!resetForm);}
    private void render(boolean logged,String message,boolean resetForm,boolean error){SwingUtilities.invokeLater(()->{
        if(!logged && workspace!=null){
            workspace=null;signIn.add(accountForm,BorderLayout.CENTER);frame.setContentPane(signIn);
            frame.setTitle("KTD Task Hub – Đăng nhập");frame.getRootPane().setDefaultButton(submit);
        }
        if(menu.getItemAt(0)!=(logged?PRIVATE:PUBLIC)[0])menu.setModel(new DefaultComboBoxModel<>(logged?PRIVATE:PUBLIC));
        if(resetForm)form();feedback(message,error);submit.setEnabled(true);menu.setEnabled(true);
    });}
    private void feedback(String message, boolean error){
        result.setForeground(error?Theme.BAD:Theme.INK);
        result.setBackground(error?Theme.BAD_BG:Theme.PRIMARY_SOFT);
        result.setText(message);
    }
    private void send(){
        var f=(Form)menu.getSelectedItem();var data=new JsonObject();
        inputs.forEach((k,v)->data.addProperty(k,v.getText()));
        if(f==PUBLIC[3] && registrationRequest!=null)data.addProperty("requestId",registrationRequest);
        if(f==PUBLIC[4]){
            String id=data.get("studentId").getAsString().trim(),mail=data.get("email").getAsString().trim();
            if(!vn.ktd.taskhub.shared.dto.AccountRules.student(id)||!vn.ktd.taskhub.shared.dto.AccountRules.email(mail)){
                feedback("Nhập đúng MSSV (6–12 chữ hoặc số) và email đã đăng ký.",true);return;
            }
            data.addProperty("studentId",id);data.addProperty("email",mail);resetStudent=id;resetCode=null;
        }
        if(f==PUBLIC[5]||f==PUBLIC[6]){
            if(resetStudent==null||(f==PUBLIC[6]&&resetCode==null)){menu.setSelectedItem(PUBLIC[4]);return;}
            data.addProperty("studentId",resetStudent);data.addProperty("purpose","reset_password");
            if(f==PUBLIC[5]){
                String code=data.get("code").getAsString().trim();
                if(!code.matches("[0-9]{6}")){feedback("OTP phải gồm đúng 6 chữ số.",true);return;}
                data.addProperty("code",code);data.addProperty("checkOnly","true");
            }else{
                String pw=data.get("password").getAsString();
                if(!vn.ktd.taskhub.shared.dto.AccountRules.password(pw,resetStudent)||!pw.equals(data.get("confirmation").getAsString())){
                    feedback("Mật khẩu cần 8–32 ký tự, có chữ hoa, thường, số và ký tự đặc biệt. Không dùng khoảng trắng hoặc MSSV. Hai lần nhập phải giống nhau.",true);return;
                }
                data.addProperty("code",resetCode);
            }
        }
        if(f.action.equals("VERIFY_OTP") && f!=PUBLIC[5] && f!=PUBLIC[6]){
            if(f==PUBLIC[2] && registrationChallenge!=null)data.addProperty("challengeId",registrationChallenge);
            if(!data.get("challengeId").getAsString().matches("[0-9]+")){
                feedback("Nhập số ở dòng Mã yêu cầu do quản trị viên cung cấp.",true);return;
            }
            if(!inputs.get("code").getText().matches("[0-9]{6}")){
                feedback("OTP phải gồm đúng 6 chữ số.",true);return;
            }
            data.addProperty("purpose",f==PUBLIC[2]?"register":"change_email");
        }
        if(f.action.equals("REGISTER")){
            if(!agreement.isSelected()){feedback("Hãy đọc và xác nhận điều khoản trước khi đăng ký.",true);return;}
            String id=data.get("studentId").getAsString(), pw=data.get("password").getAsString();
            if(!vn.ktd.taskhub.shared.dto.AccountRules.student(id)
                    || !vn.ktd.taskhub.shared.dto.AccountRules.email(data.get("email").getAsString())
                    || data.get("fullName").getAsString().isBlank()){
                feedback("Kiểm tra họ tên, địa chỉ email và MSSV (6–12 chữ hoặc số).",true);return;
            }
            try { vn.ktd.taskhub.shared.dto.AccountRules.birthDate(data.get("birthDate").getAsString()); }
            catch(IllegalArgumentException invalid){feedback("Nhập ngày sinh dd/MM/yyyy, đủ 16 tuổi.",true);return;}
            if(!vn.ktd.taskhub.shared.dto.AccountRules.password(pw,id) || !pw.equals(data.get("confirmation").getAsString())){
                feedback("Mật khẩu cần 8–32 ký tự, có chữ hoa, thường, số và ký tự đặc biệt. Không dùng khoảng trắng hoặc MSSV. Hai lần nhập phải giống nhau.",true);return;
            }
        }
        Path destination=null;
        if(f.action.equals("AUDIT_EXPORT")){
            var picker=new JFileChooser();picker.setSelectedFile(new File("nhat-ky.csv"));
            if(picker.showSaveDialog(frame)!=JFileChooser.APPROVE_OPTION)return;
            destination=picker.getSelectedFile().toPath();
            if(Files.exists(destination)){feedback("Hãy chọn tên tệp mới.",true);return;}
        }
        final Path csvPath=destination;
        menu.setEnabled(false);submit.setEnabled(false);
        worker.execute(()->{
            try{
                if(socket==null){
                    socket=SecureSockets.connect(settings.getProperty("server.host"),Integer.parseInt(settings.getProperty("server.port")));
                    channel=new vn.ktd.taskhub.client.network.SessionChannel(socket,this::inboxChanged);
                }
                var reply=channel.exchange(f.action,data);
                boolean ok=reply.get("ok").getAsBoolean();
                String message;
                if(ok){
                    var payload=reply.getAsJsonObject("data");
                    if(f==PUBLIC[1] || f==PUBLIC[3] || f==PUBLIC[2]){
                        disconnect();
                        SwingUtilities.invokeLater(()->{
                            boolean verified=f==PUBLIC[2];
                            registrationChallenge=!verified && payload.has("challengeId")?payload.get("challengeId").getAsString():null;
                            registrationRequest=!verified && payload.has("requestId")?payload.get("requestId").getAsString():null;
                            menu.setEnabled(true);submit.setEnabled(true);
                            menu.setSelectedItem(verified?PUBLIC[0]:PUBLIC[2]);
                            feedback(verified?"Đã xác minh đăng ký. Bạn có thể đăng nhập.":"Liên hệ quản trị viên để lấy OTP. Mã có hiệu lực 5 phút.",false);
                            inputs.get(verified?"studentId":"code").requestFocusInWindow();
                        });
                        return;
                    }
                    if(f==PUBLIC[4]||f==PUBLIC[5]||f==PUBLIC[6]){
                        disconnect();
                        final String student=resetStudent,code=data.has("code")?data.get("code").getAsString():null;
                        SwingUtilities.invokeLater(()->{
                            menu.setEnabled(true);submit.setEnabled(true);
                            if(f==PUBLIC[4]){
                                menu.setSelectedItem(PUBLIC[5]);
                                feedback("Nếu thông tin phù hợp, mã OTP đã được gửi. Mã có hiệu lực 5 phút.",false);
                                inputs.get("code").requestFocusInWindow();
                            }else if(f==PUBLIC[5]){
                                resetCode=code;menu.setSelectedItem(PUBLIC[6]);
                                feedback("OTP hợp lệ. Hãy nhập mật khẩu mới.",false);
                                inputs.get("password").requestFocusInWindow();
                            }else{
                                menu.setSelectedItem(PUBLIC[0]);
                                inputs.get("studentId").setText(student);
                                feedback("Đã đổi mật khẩu. Hãy đăng nhập bằng mật khẩu mới.",false);
                                inputs.get("password").requestFocusInWindow();
                            }
                        });
                        return;
                    }
                    if(f.action.equals("LOGIN")){
                        authenticated=true;payload.remove("sessionToken");
                        var subscription=channel.exchange("NOTIFICATION_SUBSCRIBE",new JsonObject());
                        if(!subscription.get("ok").getAsBoolean())throw new IOException("Không đăng ký được chuông thông báo.");
                        var count=channel.exchange("NOTIFICATION_COUNT",new JsonObject());
                        if(!count.get("ok").getAsBoolean())throw new IOException("Không tải được số chưa đọc.");
                        payload.add("unreadCount",count.getAsJsonObject("data").get("unreadCount"));
                        SwingUtilities.invokeLater(()->{
                            registrationChallenge=null;registrationRequest=null;
                            menu.setModel(new DefaultComboBoxModel<>(PRIVATE));form();submit.setEnabled(true);menu.setEnabled(true);
                            workspace=new WorkspaceView(payload,this::teamCall,index->{
                                if(!menu.isEnabled())return;
                                menu.setSelectedItem(PRIVATE[index]);if(index==7)send();
                            },accountForm);
                            frame.setContentPane(workspace);frame.getRootPane().setDefaultButton(null);
                            frame.setTitle("KTD Task Hub");frame.revalidate();frame.repaint();
                        });
                        return;
                    }
                    if(f.action.equals("LOGOUT")||f.action.equals("CHANGE_PASSWORD"))disconnect();
                    if(csvPath!=null){
                        Files.writeString(csvPath,"\uFEFF"+payload.get("csv").getAsString(),StandardOpenOption.CREATE_NEW);
                        message="Đã lưu "+csvPath;
                    }else message=describe(payload);
                }else{
                    message=reply.get("error").getAsString();
                    if(message.equals("INVALID_OTP"))message=(f==PUBLIC[5]||f==PUBLIC[6])
                        ?"Mã OTP sai hoặc đã hết hạn. Nhập sai 3 lần thì mã bị khóa, hãy bấm Gửi lại mã OTP."
                        :"Mã xác minh sai hoặc đã hết hạn. Liên hệ quản trị viên để kiểm tra mã.";
                    if(message.equals("OTP_LIMIT"))message="Bạn đã thử quá nhiều lần. Vui lòng đợi một lúc rồi thử lại.";
                    if(message.equals("SCHOOL_EMAIL_REQUIRED"))message="Vui lòng đăng ký bằng email thuộc tên miền của trường.";
                    if(message.equals("LOGIN_FAILED"))message="Không thể đăng nhập với thông tin đã cung cấp.";
                    if(message.equals("SESSION_EXPIRED"))disconnect();
                    if(reply.has("data"))message+=" "+reply.get("data");
                }
                if(!authenticated)disconnect();
                render(authenticated,message,ok);
            }catch(Exception ex){disconnect();render(false,"Không hoàn tất thao tác: "+ex.getMessage());}
        });
    }
    private static String describe(JsonObject payload){
        if(payload.has("message"))return payload.get("message").getAsString();
        if(payload.has("requestId"))return "Mã hồ sơ đăng ký: "+payload.get("requestId").getAsString()+". Liên hệ quản trị viên để lấy mã yêu cầu và OTP.";
        if(payload.has("profile")){
            var p=payload.getAsJsonObject("profile");return p.get("full_name").getAsString()+" · "+p.get("student_id").getAsString()
                +"\n"+p.get("email").getAsString()+"\nNgày sinh: "+p.get("birth_date").getAsString();
        }
        if(payload.has("rows")){
            var text=new StringBuilder();
            for(var entry:payload.getAsJsonArray("rows")){
                for(var field:entry.getAsJsonObject().entrySet())if(!field.getValue().isJsonNull())
                    text.append(field.getKey()).append(": ").append(field.getValue().getAsString()).append('\n');
                text.append('\n');
            }
            if(payload.has("nextBeforeId"))text.append("Mốc trang sau: ").append(payload.get("nextBeforeId"));
            return text.length()==0?"Chưa có mục nhật ký.":text.toString();
        }
        return "Thành công.";
    }
}

