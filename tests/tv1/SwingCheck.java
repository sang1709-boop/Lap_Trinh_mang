package vn.ktd.taskhub.server;

import vn.ktd.taskhub.client.AccountDesktop;
import java.awt.Component;
import java.awt.Container;
import java.awt.Frame;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;
import javax.swing.*;

final class SwingCheck {
    static void run(int port) throws Exception {
        Path classes = Path.of(System.getenv("TEST_CLASSES"));
        Files.writeString(classes.resolve("client.properties"), "server.host=localhost\nserver.port=" + port + "\n");
        AccountDesktop.main(new String[0]);
        SwingUtilities.invokeAndWait(() -> {});
        JFrame window = null;
        for (Frame item : Frame.getFrames()) {
            if (item instanceof JFrame f && f.getTitle().startsWith("KTD Task Hub")) window = f;
        }
        if (window == null) throw new AssertionError("Không thấy cửa sổ TV1");
        final JFrame frame = window;
        try {
            SwingUtilities.invokeAndWait(() -> {
                get(frame, JTextField.class, c -> "studentId".equals(c.getName())).setText("SV1234");
                get(frame, JTextField.class, c -> "password".equals(c.getName())).setText("Second123!");
                submit(frame);
            });
            waitFor(frame, "New Name");
            SwingUtilities.invokeAndWait(() -> submit(frame)); // default selection after login: profile
            waitFor(frame, "new@example.invalid");
            SwingUtilities.invokeAndWait(() -> {
                var menu = get(frame, JComboBox.class, c -> true);
                menu.setSelectedIndex(menu.getItemCount() - 1);
                submit(frame);
            });
            waitFor(frame, "Thành công");
            System.out.println("PASS Swing: login, profile, logout");
        } finally { SwingUtilities.invokeAndWait(frame::dispose); }
    }

    private static void submit(JFrame f) {
        get(f, JButton.class, b -> "Thực hiện".equals(b.getText())).doClick();
    }

    private static void waitFor(JFrame f,String expected) throws Exception {
        long end = System.nanoTime() + 12_000_000_000L;
        boolean[] found = {false};
        while(System.nanoTime() < end) {
            SwingUtilities.invokeAndWait(() -> found[0] =
                get(f,JTextArea.class,c -> true).getText().contains(expected)
                && get(f,JButton.class,b -> "Thực hiện".equals(b.getText())).isEnabled());
            if(found[0]) return;
            Thread.sleep(60);
        }
        throw new AssertionError("Swing: không thấy " + expected);
    }

    private static <T extends Component> T get(Container parent,Class<T> type, Predicate<T> match) {
        T result = find(parent,type,match);
        if(result == null) throw new AssertionError("Không thấy " + type.getSimpleName());
        return result;
    }

    private static <T extends Component> T find(Container parent,Class<T> type, Predicate<T> match) {
        for(Component c:parent.getComponents()) {
            if(type.isInstance(c) && match.test(type.cast(c))) return type.cast(c);
            if(c instanceof Container child) {
                T result = find(child,type,match);
                if(result != null) return result;
            }
        }
        return null;
    }
}
