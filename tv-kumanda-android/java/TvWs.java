package com.tvkumanda.lg;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Küçük WebSocket istemcisi (ws:// ve wss://, TV'nin kendi imzaladığı sertifika kabul edilir).
 * LG webOS: ws://IP:3000 (eski) veya wss://IP:3001 (yeni yazılımlar).
 */
public class TvWs {
    public interface Listener { void onEvent(String id, String type, String data); }

    private final Listener listener;
    private final Map<String, Conn> conns = new ConcurrentHashMap<String, Conn>();

    public TvWs(Listener l) { this.listener = l; }

    private class Conn {
        final String id; volatile Socket sock; volatile boolean closed;
        final Object wlock = new Object();
        final java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newSingleThreadExecutor();
        Conn(String id) { this.id = id; }
    }

    public void open(final String id, final String url) {
        close(id);
        final Conn c = new Conn(id);
        conns.put(id, c);
        new Thread(new Runnable() { public void run() {
            try {
                URI u = new URI(url);
                boolean tls = "wss".equalsIgnoreCase(u.getScheme());
                String host = u.getHost();
                int port = u.getPort() > 0 ? u.getPort() : (tls ? 443 : 80);
                String path = (u.getRawPath() == null || u.getRawPath().isEmpty()) ? "/" : u.getRawPath();
                if (u.getRawQuery() != null) path += "?" + u.getRawQuery();
                Socket raw = new Socket();
                raw.connect(new InetSocketAddress(host, port), 4000);
                Socket s = raw;
                if (tls) {
                    SSLContext ctx = SSLContext.getInstance("TLS");
                    ctx.init(null, new TrustManager[]{trustAll()}, new SecureRandom());
                    SSLSocket ss = (SSLSocket) ctx.getSocketFactory().createSocket(raw, host, port, true);
                    ss.setSoTimeout(6000);
                    ss.startHandshake();
                    s = ss;
                }
                s.setSoTimeout(6000);
                c.sock = s;
                byte[] keyb = new byte[16]; new SecureRandom().nextBytes(keyb);
                String key = b64(keyb);
                String req = "GET " + path + " HTTP/1.1\r\nHost: " + host + ":" + port + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                        + "Sec-WebSocket-Key: " + key + "\r\nSec-WebSocket-Version: 13\r\n\r\n";
                OutputStream o = s.getOutputStream();
                o.write(req.getBytes("US-ASCII")); o.flush();
                InputStream in = s.getInputStream();
                String head = readHead(in);
                if (!head.startsWith("HTTP/1.1 101") && !head.startsWith("HTTP/1.0 101")) throw new IOException("el sıkışma reddedildi");
                s.setSoTimeout(0);
                if (c.closed) return;
                listener.onEvent(id, "open", "");
                ByteArrayOutputStream msg = new ByteArrayOutputStream();
                while (!c.closed) {
                    int b0 = in.read(); if (b0 < 0) break;
                    int b1 = in.read(); if (b1 < 0) break;
                    int op = b0 & 0x0f; boolean fin = (b0 & 0x80) != 0;
                    long len = b1 & 0x7f;
                    if (len == 126) len = (rd(in) << 8) | rd(in);
                    else if (len == 127) { len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | rd(in); }
                    byte[] mask = null;
                    if ((b1 & 0x80) != 0) { mask = new byte[4]; readFully(in, mask); }
                    if (len > (8 << 20)) throw new IOException("çok büyük çerçeve");
                    byte[] p = new byte[(int) len]; readFully(in, p);
                    if (mask != null) for (int i = 0; i < p.length; i++) p[i] ^= mask[i % 4];
                    if (op == 8) break;
                    if (op == 9) { frame(c, 10, p); continue; }
                    if (op == 10) continue;
                    if (op == 1 || op == 2 || op == 0) {
                        if (op != 0) msg.reset();
                        msg.write(p, 0, p.length);
                        if (fin) listener.onEvent(id, "message", new String(msg.toByteArray(), "UTF-8"));
                    }
                }
            } catch (Exception e) {
                if (!c.closed) listener.onEvent(id, "error", e.getMessage() == null ? e.toString() : e.getMessage());
            } finally {
                boolean wasClosed = c.closed;
                c.closed = true;
                try { if (c.sock != null) c.sock.close(); } catch (Exception e) { }
                conns.remove(id, c);
                c.ex.shutdown();
                if (!wasClosed) listener.onEvent(id, "close", "");
            }
        }}).start();
    }

    public void send(final String id, final String text) {
        final Conn c = conns.get(id);
        if (c == null || c.sock == null) return;
        try {
            c.ex.execute(new Runnable() { public void run() {
                try { frame(c, 1, text.getBytes("UTF-8")); }
                catch (Exception e) { try { c.sock.close(); } catch (Exception x) { } }
            }});
        } catch (Exception e) { }
    }

    /** Sunucu tarafını beklemeden bağlantıyı kapatır (close olayı gönderilmez). */
    public void close(String id) {
        Conn c = conns.remove(id);
        if (c == null) return;
        c.closed = true;
        try { if (c.sock != null) c.sock.close(); } catch (Exception e) { }
        c.ex.shutdown();
    }

    private void frame(Conn c, int op, byte[] p) throws IOException {
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write(0x80 | op);
        if (p.length < 126) f.write(0x80 | p.length);
        else if (p.length < 65536) { f.write(0x80 | 126); f.write(p.length >> 8); f.write(p.length & 0xff); }
        else { f.write(0x80 | 127); for (int i = 7; i >= 0; i--) f.write((int) ((long) p.length >> (8 * i)) & 0xff); }
        byte[] m = new byte[4]; new SecureRandom().nextBytes(m);
        f.write(m, 0, 4);
        for (int i = 0; i < p.length; i++) f.write(p[i] ^ m[i % 4]);
        synchronized (c.wlock) {
            OutputStream o = c.sock.getOutputStream();
            o.write(f.toByteArray()); o.flush();
        }
    }

    // ---------------------------------------------------------------- tanılama / arama
    /** Portun açık olup olmadığı: "open" | "closed" | "timeout" */
    public static String probe(String host, int port, int ms) {
        Socket s = new Socket();
        try { s.connect(new InetSocketAddress(host, port), ms); return "open"; }
        catch (java.net.SocketTimeoutException e) { return "timeout"; }
        catch (Exception e) { return "closed"; }
        finally { try { s.close(); } catch (Exception e) { } }
    }

    /** prefix.1-254 arasında 3000 veya 3001 portu açık cihazlar */
    public static List<String> scan(String prefix) {
        final List<String> found = new ArrayList<String>();
        List<Thread> ts = new ArrayList<Thread>();
        for (int i = 1; i < 255; i++) {
            final String ip = prefix + "." + i;
            Thread t = new Thread(new Runnable() { public void run() {
                if ("open".equals(probe(ip, 3000, 800)) || "open".equals(probe(ip, 3001, 800))) synchronized (found) { found.add(ip); }
            }});
            ts.add(t); t.start();
        }
        for (Thread t : ts) try { t.join(3000); } catch (Exception e) { }
        synchronized (found) { return new ArrayList<String>(found); }
    }

    // ---------------------------------------------------------------- yardımcılar
    static X509TrustManager trustAll() {
        return new X509TrustManager() {
            public void checkClientTrusted(X509Certificate[] c, String a) { }
            public void checkServerTrusted(X509Certificate[] c, String a) { }
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };
    }
    static long rd(InputStream in) throws IOException { int c = in.read(); if (c < 0) throw new IOException("kapandı"); return c; }
    static void readFully(InputStream in, byte[] b) throws IOException {
        int off = 0;
        while (off < b.length) { int n = in.read(b, off, b.length - off); if (n < 0) throw new IOException("kapandı"); off += n; }
    }
    static String readHead(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int a = 0, b = 0, c2 = 0, d = 0;
        while (true) {
            int c = in.read(); if (c < 0) throw new IOException("kapandı");
            o.write(c);
            a = b; b = c2; c2 = d; d = c;
            if (a == '\r' && b == '\n' && c2 == '\r' && d == '\n') break;
            if (o.size() > 16384) throw new IOException("başlık çok uzun");
        }
        return new String(o.toByteArray(), "ISO-8859-1");
    }
    static String b64(byte[] d) {
        String t = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < d.length; i += 3) {
            int b = (d[i] & 0xff) << 16 | (i + 1 < d.length ? (d[i + 1] & 0xff) << 8 : 0) | (i + 2 < d.length ? (d[i + 2] & 0xff) : 0);
            sb.append(t.charAt(b >> 18 & 63)).append(t.charAt(b >> 12 & 63));
            sb.append(i + 1 < d.length ? t.charAt(b >> 6 & 63) : '=');
            sb.append(i + 2 < d.length ? t.charAt(b & 63) : '=');
        }
        return sb.toString();
    }
}
