package vn.ktd.taskhub.shared.protocol;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.CertificateFactory;
import java.util.Arrays;
import javax.net.ssl.*;

public final class SecureSockets {
    private SecureSockets() {}

    public static Socket connect(String host, int port) throws IOException {
        try {
            KeyStore trusted = KeyStore.getInstance("PKCS12");
            trusted.load(null, null);
            try (var in = Files.newInputStream(Path.of(System.getenv().getOrDefault("KTD_SERVER_CERT", "cert/server.pem")))) {
                trusted.setCertificateEntry("taskhub", CertificateFactory.getInstance("X.509").generateCertificate(in));
            }
            var trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trust.init(trusted);
            var tls = SSLContext.getInstance("TLSv1.3");
            tls.init(null, trust.getTrustManagers(), null);
            var socket = (SSLSocket) tls.getSocketFactory().createSocket();
            try {
                socket.setEnabledProtocols(new String[]{"TLSv1.3"});
                var params = socket.getSSLParameters();
                params.setEndpointIdentificationAlgorithm("HTTPS"); // DNS/IP certificate matching only
                socket.setSSLParameters(params);
                socket.connect(new InetSocketAddress(host, port), 5000);
                socket.setSoTimeout(5000);
                socket.startHandshake();
                socket.setSoTimeout(0);
                return socket;
            } catch (IOException | RuntimeException ex) {
                socket.close();
                throw ex;
            }
        } catch (GeneralSecurityException ex) { throw new IOException("TLS client", ex); }
    }

    public static ServerSocket listen(String host, int port) throws IOException {
        String secret = System.getenv("KTD_TLS_PASSWORD");
        if (secret == null) throw new IOException("Cần đặt KTD_TLS_PASSWORD cho kho khóa Server");
        char[] password = secret.toCharArray();
        try (var in = Files.newInputStream(Path.of(System.getenv().getOrDefault("KTD_KEYSTORE", "cert/server.p12")))) {
            KeyStore keys = KeyStore.getInstance("PKCS12");
            keys.load(in, password);
            var manager = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            manager.init(keys, password);
            var tls = SSLContext.getInstance("TLSv1.3");
            tls.init(manager.getKeyManagers(), null, null);
            var server = (SSLServerSocket) tls.getServerSocketFactory().createServerSocket();
            try {
                server.setEnabledProtocols(new String[]{"TLSv1.3"});
                server.setReuseAddress(true);
                server.bind(new InetSocketAddress(host, port), 50);
                return server;
            } catch (IOException | RuntimeException ex) {
                server.close();
                throw ex;
            }
        } catch (GeneralSecurityException ex) { throw new IOException("TLS server", ex); }
        finally { Arrays.fill(password, (char) 0); }
    }
}
