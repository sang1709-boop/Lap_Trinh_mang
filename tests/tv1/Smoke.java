package vn.ktd.taskhub.server;

import com.google.gson.*;
import java.net.*;
import java.io.*;
import vn.ktd.taskhub.shared.protocol.MessageCodec;
import java.sql.*;
import java.util.*;

import vn.ktd.taskhub.server.routing.RequestRouter;
import static vn.ktd.taskhub.server.feature.account.Sql.*;
class Smoke {
 static Connection db;
 static JsonObject call(Socket r,String action,String... args)throws Exception{
    var in=new JsonObject();for(int i=0;i<args.length;i+=2)in.addProperty(args[i],args[i+1]);
    var req=new JsonObject();req.addProperty("type","request");req.addProperty("requestId","test");req.addProperty("action",action);req.add("data",in);
    MessageCodec.write(new DataOutputStream(r.getOutputStream()), req);
    return MessageCodec.read(new DataInputStream(r.getInputStream()));
 }
 static JsonObject ok(JsonObject r){if(!r.get("ok").getAsBoolean())throw new AssertionError(r);return r.getAsJsonObject("data");}
 static void fail(JsonObject r){if(r.get("ok").getAsBoolean())throw new AssertionError(r);}
 static String lastCode;
 static String code(String purpose)throws Exception{
    var message=notices.poll(15,java.util.concurrent.TimeUnit.SECONDS);
    if(message==null || !message.contains(purpose))throw new AssertionError("Missing operator notice");
    var lines=message.split("\n");
    lastCode=lines[2].split(": ")[1];return lines[1].split(": ")[1];
 }
 static final java.util.concurrent.BlockingQueue<String> notices=new java.util.concurrent.LinkedBlockingQueue<>();
 public static void main(String[] args)throws Exception{
 try {run(args);}catch(Throwable e){e.printStackTrace();System.exit(1);}
 }
 static void run(String[] args)throws Exception{
    String url="jdbc:mysql://127.0.0.1:"+args[0]+"/ktd_task_hub";
    Properties p=new Properties();p.setProperty("db.url",url);p.setProperty("db.user","root");
    db=DriverManager.getConnection(url,"root","");
    p.setProperty("registration.emailDomain","example.invalid");
    vn.ktd.taskhub.server.feature.account.Mail.setOperator((address,body)->{if(body.contains("OTP: "))notices.add(body);});
    var jobs=new vn.ktd.taskhub.server.feature.notification.NotificationJobs(p,"");
    var monitor=new ServerMonitor();
    var listener=vn.ktd.taskhub.shared.protocol.SecureSockets.listen("127.0.0.1",0);
    var accept=new Thread(()->{
        try {
            while(!listener.isClosed()){
                Socket client=listener.accept();
                new Thread(()->ServerMain.serve(client,new RequestRouter(p,"",client.getInetAddress().getHostAddress()),jobs,monitor)).start();
            }
        } catch(IOException ex){if(!listener.isClosed())throw new UncheckedIOException(ex);}
    });
    accept.setDaemon(true);accept.start();
    Socket r=vn.ktd.taskhub.shared.protocol.SecureSockets.connect("localhost",listener.getLocalPort());
    r.setSoTimeout(15000);
    String[] registration={"studentId","SV1234","email","demo@example.invalid","fullName","Demo","birthDate","01/01/2000","password","First123!","confirmation","First123!"};
    ok(call(r,"REGISTER",registration));
    var notice=call(r,"LOGIN","studentId","SV1234","password","First123!");
    if(!notice.get("error").getAsString().equals("VERIFY_REQUIRED"))throw new AssertionError(notice);
    String id=code("register");
    fail(call(r,"VERIFY_OTP","challengeId",id,"purpose","register","code",lastCode.equals("000000")?"000001":"000000"));
    ok(call(r,"VERIFY_OTP","challengeId",id,"purpose","register","code",lastCode));
    fail(call(r,"VERIFY_OTP","challengeId",id,"purpose","register","code",lastCode));
    ok(call(r,"LOGIN","studentId","SV1234","password","First123!"));
    ok(call(r,"PROFILE_UPDATE","fullName","New Name","birthDate","01/01/2000"));
    ok(call(r,"EMAIL_CHANGE","email","new@example.invalid","password","First123!"));
    id=code("change_email");ok(call(r,"VERIFY_OTP","challengeId",id,"purpose","change_email","code",lastCode));
    ok(call(r,"AUDIT_LIST"));fail(call(r,"AUDIT_EXPORT","groupId","1"));
    update(db,"INSERT INTO student_groups(name,created_by) VALUES('Demo',1)");
    update(db,"INSERT INTO memberships(group_id,user_id,member_role) VALUES(1,1,'leader')");
    var csv = ok(call(r,"AUDIT_EXPORT","groupId","1"));
    if(!csv.get("csv").getAsString().startsWith("audit_id,")) throw new AssertionError("CSV header");
    update(db,"UPDATE memberships SET member_role='member' WHERE group_id=1 AND user_id=1");
    var denied=call(r,"AUDIT_EXPORT","groupId","1");
    if(!denied.get("error").getAsString().equals("PERMISSION_DENIED")) throw new AssertionError(denied);
    ok(call(r,"RESET_REQUEST","studentId","SV1234","email","new@example.invalid"));
    id=code("reset_password");
    ok(call(r,"VERIFY_OTP","challengeId",id,"purpose","reset_password","code",lastCode,"password","Second123!","confirmation","Second123!"));
    fail(call(r,"PROFILE_GET"));
    r.close();
    r=vn.ktd.taskhub.shared.protocol.SecureSockets.connect("localhost",listener.getLocalPort());
    r.setSoTimeout(15000);
    ok(call(r,"LOGIN","studentId","SV1234","password","Second123!"));
    ok(call(r,"LOGOUT"));r.close();
    SwingCheck.run(listener.getLocalPort());
    try(Socket a=vn.ktd.taskhub.shared.protocol.SecureSockets.connect("localhost",listener.getLocalPort());
        Socket b=vn.ktd.taskhub.shared.protocol.SecureSockets.connect("localhost",listener.getLocalPort())){
        ok(call(a,"LOGIN","studentId","SV1234","password","Second123!"));
        ok(call(b,"LOGIN","studentId","SV1234","password","Second123!"));
        ok(call(a,"CHANGE_PASSWORD","oldPassword","Second123!","newPassword","Third123!","confirmation","Third123!"));
        var expired=call(b,"HEARTBEAT");
        if(!expired.get("error").getAsString().equals("SESSION_EXPIRED")) throw new AssertionError(expired);
    }
    try(Socket login=vn.ktd.taskhub.shared.protocol.SecureSockets.connect("localhost",listener.getLocalPort())){
        ok(call(login,"LOGIN","studentId","SV1234","password","Third123!"));
        ok(call(login,"LOGOUT"));
    }
    listener.close();db.close();jobs.close();
    SwingCheck.checkServer();
    System.out.println("PASS account and audit database smoke");System.exit(0);
 }
}
