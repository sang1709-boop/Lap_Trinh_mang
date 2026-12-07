package vn.ktd.taskhub.server.feature.account;

import jakarta.mail.*;
import jakarta.mail.internet.*;
import java.util.Properties;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

/**
 * Gửi email thật tới địa chỉ trong bảng users qua SMTP (cấu hình bằng biến môi trường).
 * Khi chưa cấu hình SMTP, Server quay về chế độ quản trị viên: nội dung hiện ở thẻ "Thông báo quản trị".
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
    public static boolean configured() { return smtpConfigured() || operator != null; }

    public static void send(String recipient, String body) {
        var sink = operator;
        if (smtpConfigured()) {
            // Cửa sổ Server chỉ ghi nhận đã gửi, không hiện OTP để mã chỉ đến người nhận qua email.
            if (sink != null) sink.accept(recipient, "Đã gửi email tới " + recipient + "\n" + body.replaceAll("OTP: *\\d+", "OTP: ******"));
            try { sender.execute(() -> deliver(recipient, body)); }
            catch (RejectedExecutionException busy) { System.err.println("Hàng đợi email đầy."); }
        } else if (sink != null) {
            sink.accept(recipient, body);
        }
    }

    private static void deliver(String address, String text) {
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
        try {
            var message = new MimeMessage(Session.getInstance(p));
            message.setFrom(new InternetAddress(env("KTD_MAIL_FROM"), true));
            message.setRecipient(Message.RecipientType.TO, new InternetAddress(address, true));
            message.setSubject("KTD Task Hub – tài khoản", "UTF-8");
            message.setText(text, "UTF-8");
            Transport.send(message, user, env("KTD_SMTP_PASSWORD"));
            System.out.println("Đã gửi email KTD tới " + address);
        } catch (MessagingException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            System.err.println("Gửi email KTD thất bại: " + e.getClass().getSimpleName() + " – " + e.getMessage()
                    + (cause == e ? "" : " (" + cause.getClass().getSimpleName() + ": " + cause.getMessage() + ")"));
        }
    }
}