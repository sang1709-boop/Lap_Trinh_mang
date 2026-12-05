package vn.ktd.taskhub.server.feature.account;

import java.util.function.BiConsumer;

/** Local operator delivers account notices after verifying the recipient in person. */
public final class Mail {
    private static volatile BiConsumer<String, String> operator;
    private Mail() {}
    public static void setOperator(BiConsumer<String, String> sink) { operator = sink; }
    public static boolean configured() { return operator != null; }
    public static void send(String recipient, String body) {
        var sink = operator;
        if (sink != null) sink.accept(recipient, body);
    }
}
