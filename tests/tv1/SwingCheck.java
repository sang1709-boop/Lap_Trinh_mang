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
            var profile=awaitButton(frame,"New Name");
            SwingUtilities.invokeAndWait(profile::doClick);
            SwingUtilities.invokeAndWait(()->{
                JMenuItem item=(JMenuItem)((JPopupMenu)MenuSelectionManager.defaultManager().getSelectedPath()[0]).getComponent(0);
                item.doClick();
            });
            SwingUtilities.invokeAndWait(profile::doClick);
            SwingUtilities.invokeAndWait(()->{
                var menu=(JPopupMenu)MenuSelectionManager.defaultManager().getSelectedPath()[0];
                get(menu,JMenuItem.class,item->"Đăng xuất".equals(item.getText())).doClick();
            });
            awaitButton(frame,"Đăng nhập");
            System.out.println("PASS Swing: login, profile, logout");
        } finally { SwingUtilities.invokeAndWait(frame::dispose); }
    }

    static void checkServer() throws Exception {
        Path config=Path.of(System.getenv("TEST_CLASSES"), "server.properties");
        Files.writeString(config,"server.host=127.0.0.1\nserver.port=0\n");
        var failure=new java.util.concurrent.atomic.AtomicReference<Throwable>();
        var main=new Thread(()->{
            try { ServerMain.main(new String[]{config.toString()}); }
            catch(Throwable ex) { failure.set(ex); }
        });
        main.start();
        JFrame[] frame={null};
        for(int i=0;i<120 && frame[0]==null;i++){
            SwingUtilities.invokeAndWait(()->{
                for(Frame f:Frame.getFrames())if(f instanceof JFrame w && w.isShowing()
                        && find(w,JButton.class,b->"Dừng Server".equals(b.getText()))!=null)frame[0]=w;
            });
            Thread.sleep(100);
        }
        if(frame[0]==null)throw new AssertionError("Missing Server monitor",failure.get());
        try {
            String[] endpoint={null};
            SwingUtilities.invokeAndWait(()->endpoint[0]=get(frame[0],JLabel.class,l->l.getText().startsWith("Đang lắng nghe")).getText());
            int port=Integer.parseInt(endpoint[0].substring(endpoint[0].lastIndexOf(':')+1));
            try(var client=vn.ktd.taskhub.shared.protocol.SecureSockets.connect("localhost",port)){
                Smoke.ok(Smoke.call(client,"PING"));
                awaitCount(frame[0],1);
                try(var second=vn.ktd.taskhub.shared.protocol.SecureSockets.connect("localhost",port)){
                    Smoke.ok(Smoke.call(second,"PING"));
                    awaitCount(frame[0],2);
                }
                awaitCount(frame[0],1);
                SwingUtilities.invokeAndWait(()->get(frame[0],JButton.class,b->"Dừng Server".equals(b.getText())).doClick());
                main.join(15000);
                awaitCount(frame[0],0);
                if(main.isAlive() || failure.get()!=null)throw new AssertionError("Stop failed",failure.get());
                client.setSoTimeout(3000);
                if(client.getInputStream().read()!=-1)throw new AssertionError("Client still connected");
                try(var rebound=vn.ktd.taskhub.shared.protocol.SecureSockets.listen("127.0.0.1",port)){
                    if(rebound.getLocalPort()!=port)throw new AssertionError("Port still busy");
                }
            }
            System.out.println("PASS Swing Server stop with active client and port rebind");
        }finally{SwingUtilities.invokeAndWait(frame[0]::dispose);}
    }

    private static void awaitCount(JFrame frame,int expected)throws Exception{
        for(int attempt=0;attempt<50;attempt++){
            String[] count={null};
            SwingUtilities.invokeAndWait(()->count[0]=get(frame,JLabel.class,l->"clientCount".equals(l.getName())).getText());
            if(Integer.toString(expected).equals(count[0]))return;
            Thread.sleep(100);
        }
        throw new AssertionError("Sai số client đang kết nối, mong đợi "+expected);
    }

    private static void submit(JFrame f) {
        f.getRootPane().getDefaultButton().doClick();
    }

    private static JButton awaitButton(JFrame f,String label) throws Exception {
        long end=System.nanoTime()+15_000_000_000L;
        JButton[] found={null};
        while(System.nanoTime()<end) {
            SwingUtilities.invokeAndWait(()->found[0]=find(f,JButton.class,b->b.isShowing() && b.isEnabled() && label.equals(b.getText())));
            if(found[0]!=null)return found[0];
            Thread.sleep(75);
        }
        throw new AssertionError("Missing button: "+label);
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
