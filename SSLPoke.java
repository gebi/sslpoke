/* Author: Michael Gebetsroither <michael@mgeb.org>
 * License: Apache 2
 */
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.JarURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.jar.Manifest;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/** Establish a TLS connection to a host and port with full certificate and
 * hostname verification, and show which trust store the JVM used and which
 * certificate chain the server sent.
 */
public class SSLPoke {
    private static final int TIMEOUT_MS = 10000;

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--version")) {
            System.out.println("sslpoke " + version());
            return;
        }
        if (args.length != 2) {
            System.err.println("Usage: sslpoke <host> <port>");
            System.err.println("       sslpoke --version");
            System.err.println("   use proxy with: -Dhttps.proxyHost=<proxy_host> -Dhttps.proxyPort=<proxy_port>");
            System.err.println("   use trust store with: -Djavax.net.ssl.trustStore=<file> [-Djavax.net.ssl.trustStorePassword=<pw>]");
            System.exit(2);
        }
        String host = args[0];
        int port;
        try {
            port = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            System.err.println("Invalid port: " + args[1]);
            System.exit(2);
            return;
        }

        try {
            printTrustConfig();

            String tunnel_host = System.getProperty("https.proxyHost");
            Integer tunnel_port = Integer.getInteger("https.proxyPort");

            Socket sock = new Socket();
            sock.setSoTimeout(TIMEOUT_MS);
            if (tunnel_host != null && tunnel_port != null) {
                System.err.println("Using proxy: " + tunnel_host + ":" + tunnel_port);
                sock.connect(new InetSocketAddress(tunnel_host, tunnel_port), TIMEOUT_MS);
                open_http_connect_tunnel(sock, tunnel_host, tunnel_port, host, port);
            } else {
                sock.connect(new InetSocketAddress(host, port), TIMEOUT_MS);
            }

            SSLSocketFactory sslsocketfactory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            SSLSocket sslsocket = (SSLSocket) sslsocketfactory.createSocket(sock, host, port, true);

            // full verification, currently just https style
            SSLParameters sslparams = sslsocket.getSSLParameters();
            sslparams.setEndpointIdentificationAlgorithm("HTTPS");
            sslsocket.setSSLParameters(sslparams);
            sslsocket.startHandshake();

            printSession(sslsocket.getSession());
            sslsocket.close();
            System.out.println("Successfully connected");
        } catch (Exception exception) {
            exception.printStackTrace();
            System.exit(1);
        }
    }

    // Classes in the unnamed package get no Package attributes from the manifest,
    // so read it directly from the jar this class was loaded from.
    private static String version() {
        try {
            URL self = SSLPoke.class.getResource("SSLPoke.class");
            URLConnection c = self == null ? null : self.openConnection();
            if (c instanceof JarURLConnection) {
                Manifest m = ((JarURLConnection) c).getManifest();
                String v = m == null ? null : m.getMainAttributes().getValue("Implementation-Version");
                if (v != null) {
                    return v;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return "unknown (not run from release jar)";
    }

    // Mirrors the lookup order of the JDK's default trust manager.
    private static void printTrustConfig() throws Exception {
        String javaHome = System.getProperty("java.home");
        String security = javaHome + File.separator + "lib" + File.separator + "security" + File.separator;
        String store = System.getProperty("javax.net.ssl.trustStore");
        if (store != null && !store.equals("NONE") && !new File(store).canRead()) {
            // Typo'd trust store paths are silently ignored by the JDK; "Trusted certs" shows what was used instead.
            System.out.println("WARNING:       trust store " + store + " is not a readable file and is not used");
            store = null;
        }
        if (store == null) {
            store = new File(security + "jssecacerts").isFile() ? security + "jssecacerts" : security + "cacerts";
        }
        String type = System.getProperty("javax.net.ssl.trustStoreType", KeyStore.getDefaultType());

        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init((KeyStore) null);
        int trusted = 0;
        for (TrustManager tm : tmf.getTrustManagers()) {
            if (tm instanceof X509TrustManager) {
                trusted += ((X509TrustManager) tm).getAcceptedIssuers().length;
            }
        }

        System.out.println("Java:          " + System.getProperty("java.version") + " (" + javaHome + ")");
        System.out.println("Trust store:   " + store + " (type " + type + ")");
        System.out.println("Trusted certs: " + trusted);
    }

    private static void printSession(SSLSession session) throws Exception {
        System.out.println("Protocol:      " + session.getProtocol());
        System.out.println("Cipher suite:  " + session.getCipherSuite());
        System.out.println("Server certificate chain:");
        Certificate[] chain = session.getPeerCertificates();
        for (int i = 0; i < chain.length; i++) {
            X509Certificate cert = (X509Certificate) chain[i];
            System.out.println(" " + i + " subject: " + cert.getSubjectX500Principal());
            System.out.println("   issuer:  " + cert.getIssuerX500Principal());
            System.out.println("   expires: " + cert.getNotAfter());
            System.out.println("   sha256:  " + hex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded())));
        }
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < b.length; i++) {
            if (i > 0) {
                sb.append(':');
            }
            sb.append(String.format("%02X", b[i]));
        }
        return sb.toString();
    }

    private static void open_http_connect_tunnel(Socket tunnel, String tunnel_host, int tunnel_port, String host, int port)
    throws IOException
    {
        OutputStream out = tunnel.getOutputStream();
        String javaVersion = "Java/" + System.getProperty("java.version");
        String userAgent = System.getProperty("http.agent") == null ? javaVersion : System.getProperty("http.agent") + " " + javaVersion;
        String msg = "CONNECT " + host + ":" + port + " HTTP/1.1\r\n"
                     + "Host: " + host + ":" + port + "\r\n"
                     + "User-Agent: " + userAgent + "\r\n"
                     + "\r\n";
        out.write(msg.getBytes(StandardCharsets.US_ASCII));
        out.flush();

        byte            reply[] = new byte[200];
        int             replyLen = 0;
        int             newlinesSeen = 0;
        boolean         headerDone = false;     /* Done on first newline */

        InputStream     in = tunnel.getInputStream();

        while (newlinesSeen < 2) {
            int i = in.read();
            if (i < 0) {
                throw new IOException("Unexpected EOF from proxy");
            }
            if (i == '\n') {
                headerDone = true;
                ++newlinesSeen;
            } else if (i != '\r') {
                newlinesSeen = 0;
                if (!headerDone && replyLen < reply.length) {
                    reply[replyLen++] = (byte) i;
                }
            }
        }

        String replyStr = new String(reply, 0, replyLen, StandardCharsets.US_ASCII);

        // check if connect request was successfully
        if (!(replyStr.startsWith("HTTP/1.0 200") || replyStr.startsWith("HTTP/1.1 200"))) {
            throw new IOException("Unable to tunnel through " + tunnel_host + ":" + tunnel_port + ".  Proxy returns \"" + replyStr + "\"");
        }
    }
}
