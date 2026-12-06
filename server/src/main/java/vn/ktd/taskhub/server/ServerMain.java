package vn.ktd.taskhub.server;

import java.io.*;
import java.net.*;
import java.awt.GraphicsEnvironment;
import javax.swing.SwingUtilities;
import vn.ktd.taskhub.server.feature.account.Mail;
import vn.ktd.taskhub.server.feature.account.ResetRequests;
import vn.ktd.taskhub.shared.protocol.SecureSockets;
import java.nio.file.*;
import java.util.Properties;
import java.util.concurrent.*;
import vn.ktd.taskhub.shared.protocol.MessageCodec;
import vn.ktd.taskhub.server.routing.RequestRouter;
import vn.ktd.taskhub.server.feature.notification.NotificationJobs;

public class ServerMain {
    private static final class ConnectionWorkers extends ThreadPoolExecutor implements Closeable {
        ConnectionWorkers() { super(0, 64, 60, TimeUnit.SECONDS, new SynchronousQueue<>()); }
        @Override public void close() { shutdownNow(); }
    }
    public static void main(String[] args) throws IOException {
        boolean login = args.length > 0 && "--login".equals(args[0]);
        Properties config = new Properties();
        try (var in = login && args.length > 1 ? Files.newInputStream(Path.of(args[1]))
                : args.length > 0 && !login ? Files.newInputStream(Path.of(args[0]))
                : ServerMain.class.getResourceAsStream("/server.properties.example")) {
            if (in == null) throw new FileNotFoundException("server.properties.example");
            config.load(in);
        }
        String password = login ? System.getenv("KTD_DB_PASSWORD") : null;
        if (login && password == null) {
            if (System.console() == null) throw new IOException("Run in an integrated terminal");
            char[] secret = System.console().readPassword("MySQL password (%s): ", config.getProperty("db.user"));
            if (secret == null) return;
            password = new String(secret);
            java.util.Arrays.fill(secret, (char) 0);
        }
        final String dbPassword = password;
        var monitor = new ServerMonitor();
        try (var workers = new ConnectionWorkers();
                var server = SecureSockets.listen(config.getProperty("server.host", "127.0.0.1"),
                        Integer.parseInt(config.getProperty("server.port")));
                var jobs = new NotificationJobs(config, dbPassword)) {
            String endpoint = server.getInetAddress().getHostAddress() + ":" + server.getLocalPort();
            Runnable stop = () -> {
                try { server.close(); } catch (IOException ignored) {}
            };
            var terminated = new CountDownLatch(1);
            var shutdown = new Thread(() -> {
                stop.run();
                try { terminated.await(15, TimeUnit.SECONDS); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            });
            Runtime.getRuntime().addShutdownHook(shutdown);
            try {
                if (!GraphicsEnvironment.isHeadless()) {
                    Mail.setOperator(monitor::notice);
                    SwingUtilities.invokeLater(() -> monitor.show(endpoint, stop));
                }
                if (login) jobs.start();
                System.out.println("Listening TCP " + endpoint);
                while (!server.isClosed()) {
                    Socket socket = server.accept();
                    monitor.clients.add(socket);
                    try {
                        workers.execute(() -> {
                            try (socket) {
                                serve(socket, new RequestRouter(config, dbPassword,
                                        socket.getInetAddress().getHostAddress()), jobs, monitor);
                            } catch (IOException ex) { System.err.println(ex.getMessage()); }
                            finally { monitor.clients.remove(socket); }
                        });
                    } catch (RejectedExecutionException busy) {
                        monitor.clients.remove(socket);
                        socket.close();
                    }
                }
            } catch (SocketException ex) {
                if (!server.isClosed()) throw ex;
            } finally {
                stop.run();
                monitor.stopped();
                for (Socket client : monitor.clients) {
                    try { client.close(); } catch (IOException ignored) {}
                }
                workers.shutdown();
                try { workers.awaitTermination(12, TimeUnit.SECONDS); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
                ResetRequests.shutdown();
                jobs.close();
                Mail.setOperator(null);
                terminated.countDown();
                try { Runtime.getRuntime().removeShutdownHook(shutdown); }
                catch (IllegalStateException ignored) { /* JVM is already stopping. */ }
                System.out.println("Stopped TCP " + endpoint);
            }
        }
    }

    static void serve(Socket socket, RequestRouter router, NotificationJobs jobs, ServerMonitor monitor) {
        String reason = "DISCONNECT";
        try (socket; var in = new DataInputStream(socket.getInputStream());
                var out = new DataOutputStream(socket.getOutputStream())) {
            socket.setSoTimeout(90000);
            while (!router.finished()) {
                var request = MessageCodec.read(in);
                monitor.packet(socket, "RX", request);
                var response = router.route(request);
                synchronized (out) {
                    if (response.get("ok").getAsBoolean() && "NOTIFICATION_SUBSCRIBE".equals(request.get("action").getAsString())) {
                        jobs.listen(router.socketId(),router.userId(),event -> {
                            synchronized (out) { MessageCodec.write(out,event); monitor.packet(socket, "TX", event); }
                        });
                    }
                    MessageCodec.write(out,response);
                    monitor.packet(socket, "TX", response, request.get("action"));
                }
            }
        } catch (SocketTimeoutException timeout) {
            reason = "SESSION_TIMEOUT";
        } catch (EOFException closed) {
            // Client đã ngắt kết nối.
        } catch (IOException | java.sql.SQLException ex) { System.err.println(ex.getMessage()); }
        finally {
            jobs.forget(router.socketId());
            try { router.close(reason); }
            catch (java.sql.SQLException ex) { System.err.println("Session cleanup: " + ex.getMessage()); }
        }
    }
}


