package vn.ktd.taskhub.server.feature.account;

import jakarta.mail.*;
import jakarta.mail.internet.*;
import java.util.Properties;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

/**
 * Gửi email thật tới địa chỉ trong bảng users qua SMTP (cấu hình bằng biến môi trường).
 */
public final class Mail {
    private static volatile BiConsumer<String, String> operator;
    private static final ExecutorService sender = new ThreadPoolExecutor(1, 2, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(256), new ThreadPoolExecutor.AbortPolicy());
    private Mail() {}

    private static String env(String name) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? null : value.trim();
    }
    public static void setOperator(BiConsumer<String, String> sink) { operator = sink; }
    public static boolean smtpConfigured() { return env("KTD_SMTP_HOST") != null && env("KTD_MAIL_FROM") != null; }
    public static void send(String recipient, String body) {
        if (!smtpConfigured()) return;
        try { sender.execute(() -> {
            try { deliver(recipient, body); }
            catch (MessagingException ex) { report(recipient,"Gửi email thất bại."); }
        }); } catch (RejectedExecutionException ex) { report(recipient,"Hàng đợi email đầy."); }
    }

    static void sendRegistrationOtp(String recipient,String body) {
        try { deliver(recipient,body); }
        catch (MessagingException ex) {
            report(recipient,"Gửi email OTP thất bại.");
            throw new IllegalArgumentException("OTP_EMAIL_FAILED",ex);
        }
    }

    private static void report(String recipient,String status) {
        var sink=operator;
        if(sink!=null)sink.accept(recipient,status);else System.out.println(status);
    }

    private static void deliver(String address, String text) throws MessagingException {
        var p = new Properties();
        String port = env("KTD_SMTP_PORT") == null ? "587" : env("KTD_SMTP_PORT");
        String user = env("KTD_SMTP_USER");
        p.setProperty("mail.smtp.host", env("KTD_SMTP_HOST"));
        p.setProperty("mail.smtp.port", port);
        if (port.equals("465")) p.setProperty("mail.smtp.ssl.enable", "true");
        else { p.setProperty("mail.smtp.starttls.enable", "true"); p.setProperty("mail.smtp.starttls.required", "true"); }
        p.setProperty("mail.smtp.ssl.checkserveridentity", "true");
        p.setProperty("mail.smtp.auth", String.valueOf(user != null));
        for (String k : new String[]{"connectiontimeout", "timeout", "writetimeout"}) p.setProperty("mail.smtp." + k, "10000");
        var message = new MimeMessage(Session.getInstance(p));
        message.setFrom(new InternetAddress(env("KTD_MAIL_FROM"), true));
        message.setRecipient(Message.RecipientType.TO, new InternetAddress(address, true));
        message.setSubject("KTD Task Hub – tài khoản", "UTF-8");
        message.setText(text, "UTF-8");
        Transport.send(message, user, env("KTD_SMTP_PASSWORD"));
        report(address,"Máy chủ SMTP đã tiếp nhận email.");
    }
}
