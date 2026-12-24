package com.zomdroid.steam;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * One peer-to-peer link of the old Steam networking (ISteamNetworking), which Project Zomboid servers
 * use for a client's first message. The candidates travel over the Steam connection; the link itself is
 * libjingle's: RFC 3489 STUN checks, then a PseudoTcp stream for reliable messages.
 *
 * No Android classes here on purpose: the same file runs in the PC test rig.
 */
final class SteamP2pLink implements AutoCloseable {
    private static final byte[] GOODBYE = {(byte) 0xBE, (byte) 0xEF, (byte) 0xFA, (byte) 0xCE};
    private static final int REQUEST = 0x0001, RESPONSE = 0x0101, MAPPED = 0x0001, USERNAME = 0x0006;
    /** The checks also keep the way through a router open; once the join is done they need not be fast. */
    private static final long CHECK_MS = 200, KEEP_ALIVE_MS = 2000;

    private final SecureRandom random = new SecureRandom();
    private final Consumer<String> log;
    private final DatagramSocket socket;
    private final Candidate local;
    private final List<Candidate> remotes = new CopyOnWriteArrayList<>();
    /** Where the peer answered from; null until then. */
    private volatile InetSocketAddress peer;
    private volatile long checkEvery = CHECK_MS;
    private final ByteArrayOutputStream received = new ByteArrayOutputStream();
    private final PseudoTcp tcp = new PseudoTcp();

    SteamP2pLink(Consumer<String> log) throws java.io.IOException {
        this.log = log;
        InetAddress here;
        try (DatagramSocket s = new DatagramSocket()) {
            s.connect(InetAddress.getByAddress(new byte[]{8, 8, 8, 8}), 53);   // picks the route, sends nothing
            here = s.getLocalAddress();
        }
        socket = new DatagramSocket(new InetSocketAddress(here, 0));
        local = new Candidate("valvep2p", "udp", here.getHostAddress(), socket.getLocalPort(), 1f,
                text(16), text(16), "local", new byte[]{'0', 0, 0, 0, 0, 0, 0});
        start(this::receive);
        start(this::check);
    }

    byte[] localCandidate() { return local.encode(); }

    void addRemote(byte[] candidate) {
        Candidate c = Candidate.parse(candidate);
        if (c.protocol.equals("udp") && remotes.size() < 16) remotes.add(c);
    }

    /** Sends one reliable message on channel 0, waiting for the link to come up first. */
    boolean send(byte[] message, long timeoutMs) throws InterruptedException {
        byte[] framed = ByteBuffer.allocate(5 + message.length).putInt(1 + message.length).put((byte) 0).put(message).array();
        long end = System.currentTimeMillis() + timeoutMs;
        while (!tcp.send(framed)) {
            if (socket.isClosed() || System.currentTimeMillis() > end) return false;
            Thread.sleep(50);
        }
        return true;
    }

    /** The next whole message on any channel, or null. */
    byte[] take(long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (!socket.isClosed() && System.currentTimeMillis() < end) {
            synchronized (received) {
                byte[] all = received.toByteArray();
                int n = all.length < 4 ? -1 : ByteBuffer.wrap(all).getInt();
                if (all.length >= 4 && (n < 1 || n > 1 << 20)) return null;   // not our framing
                if (n > 0 && all.length >= 4 + n) {
                    received.reset();
                    received.write(all, 4 + n, all.length - 4 - n);
                    return java.util.Arrays.copyOfRange(all, 5, 4 + n);
                }
            }
            Thread.sleep(50);
        }
        return null;
    }

    void relax() { checkEvery = KEEP_ALIVE_MS; }

    /**
     * Says goodbye the way Steam does. Without it the peer keeps the old session and leaves the next
     * link's messages unanswered for minutes, so a player who gave up could not try again.
     */
    @Override public void close() {
        InetSocketAddress to = peer;
        if (to == null || socket.isClosed()) {
            socket.close();
            return;
        }
        peer = null;
        remotes.clear();
        start(() -> {   // the caller may be Android's main thread, where the network is off limits
            try {
                for (int i = 0; i < 3; i++) send(GOODBYE, to);
            } catch (java.io.IOException | RuntimeException ignored) {}
            socket.close();
        });
    }

    private void check() {
        try {
            for (long next = 0; !socket.isClosed(); Thread.sleep(100)) {
                tcp.tick();
                if (System.currentTimeMillis() < next) continue;
                next = System.currentTimeMillis() + checkEvery;
                InetSocketAddress known = peer;
                for (Candidate r : remotes) {
                    InetSocketAddress to = new InetSocketAddress(r.address, r.port);
                    if (known != null && !known.equals(to)) continue;
                    byte[] id = new byte[16];
                    random.nextBytes(id);
                    try {
                        send(stun(REQUEST, id, attribute(USERNAME, latin(r.username + local.username))), to);
                    } catch (java.io.IOException | RuntimeException ignored) {}   // one unreachable address is normal
                }
            }
        } catch (InterruptedException ignored) {}
    }

    private void receive() {
        byte[] buf = new byte[2048];
        while (!socket.isClosed()) {
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                socket.receive(p);
                handle(java.util.Arrays.copyOf(buf, p.getLength()), (InetSocketAddress) p.getSocketAddress());
            } catch (java.net.SocketException e) {
                if (socket.isClosed()) return;
            } catch (Exception e) {
                log.accept("p2p packet dropped: " + e);
            }
        }
    }

    private void handle(byte[] d, InetSocketAddress from) throws java.io.IOException {
        if (d.length == 0) return;
        ByteBuffer b = ByteBuffer.wrap(d);
        if (from.equals(peer) && java.util.Arrays.equals(d, GOODBYE)) {
            log.accept("the server closed the p2p link");
            socket.close();
            return;
        }
        boolean stun = d.length >= 20 && (d[0] & 0xC0) == 0 && b.getShort(2) == d.length - 20;
        int type = stun ? b.getShort(0) & 0xFFFF : -1;
        if (type == RESPONSE && peer == null) {
            peer = from;
            log.accept("p2p link up");
            tcp.connect();
        }
        // Only the peer whose answer matched may feed the stream.
        if (!stun && d[0] == 1 && from.equals(peer)) tcp.input(java.util.Arrays.copyOfRange(d, 1, d.length));
        if (type != REQUEST) return;
        byte[] id = java.util.Arrays.copyOfRange(d, 4, 20);
        byte[] user = new byte[0];
        for (int i = 20; i + 4 <= d.length; ) {
            int len = b.getShort(i + 2) & 0xFFFF;
            if (b.getShort(i) == USERNAME && i + 4 + len <= d.length) user = java.util.Arrays.copyOfRange(d, i + 4, i + 4 + len);
            i += 4 + len;
        }
        if (!new String(user, StandardCharsets.ISO_8859_1).startsWith(local.username)) return;
        byte[] address = from.getAddress().getAddress();
        if (address.length != 4) return;
        byte[] mapped = ByteBuffer.allocate(8).put((byte) 0).put((byte) 1).putShort((short) from.getPort()).put(address).array();
        send(stun(RESPONSE, id, attribute(USERNAME, user), attribute(MAPPED, mapped)), from);
    }

    private void send(byte[] d, InetSocketAddress to) throws java.io.IOException {
        socket.send(new DatagramPacket(d, d.length, to));
    }

    private static byte[] attribute(int type, byte[] value) {
        return ByteBuffer.allocate(4 + value.length).putShort((short) type).putShort((short) value.length).put(value).array();
    }

    private static byte[] stun(int type, byte[] id, byte[]... attributes) {
        int n = 0;
        for (byte[] a : attributes) n += a.length;
        ByteBuffer b = ByteBuffer.allocate(20 + n).putShort((short) type).putShort((short) n).put(id);
        for (byte[] a : attributes) b.put(a);
        return b.array();
    }

    private static byte[] latin(String s) { return s.getBytes(StandardCharsets.ISO_8859_1); }

    private String text(int n) {
        String set = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        StringBuilder s = new StringBuilder();
        while (s.length() < n) s.append(set.charAt(random.nextInt(64)));
        return s.toString();
    }

    private static void start(Runnable r) {
        Thread t = new Thread(r, "zd-steam-p2p");
        t.setDaemon(true);
        t.start();
    }

    /** NUL-terminated strings and big-endian numbers, in this order. */
    static final class Candidate {
        final String name, protocol, address, username, password, type;
        final int port;
        final float preference;
        final byte[] tail;

        Candidate(String name, String protocol, String address, int port, float preference,
                  String username, String password, String type, byte[] tail) {
            this.name = name; this.protocol = protocol; this.address = address; this.port = port;
            this.preference = preference; this.username = username; this.password = password;
            this.type = type; this.tail = tail;
        }

        static Candidate parse(byte[] data) {
            ByteBuffer b = ByteBuffer.wrap(data);
            String name = str(b), protocol = str(b), address = str(b);
            int port = b.getShort() & 0xFFFF;
            float preference = b.getFloat();
            String username = str(b), password = str(b), type = str(b);
            byte[] tail = new byte[b.remaining()];
            b.get(tail);
            return new Candidate(name, protocol, address, port, preference, username, password, type, tail);
        }

        byte[] encode() {
            ByteBuffer b = ByteBuffer.allocate(512);
            for (String s : new String[]{name, protocol, address}) b.put(latin(s)).put((byte) 0);
            b.putShort((short) port).putFloat(preference);
            for (String s : new String[]{username, password, type}) b.put(latin(s)).put((byte) 0);
            b.put(tail);
            return java.util.Arrays.copyOf(b.array(), b.position());
        }

        private static String str(ByteBuffer b) {
            StringBuilder s = new StringBuilder();
            for (byte c; (c = b.get()) != 0; ) s.append((char) (c & 0xFF));
            return s.toString();
        }
    }

    /**
     * The least of libjingle's PseudoTcp: connects, acknowledges in-order data, resends the one segment
     * it has in flight. Segment: conv, seq, ack (u32), 0, flags (u8), window (u16), time, time echo (u32), data.
     */
    private final class PseudoTcp {
        private static final int FLAG_CTL = 2;
        private int sndUna, rcvNxt, lastTime, conv, pendingFlags;
        private boolean connectSent, established;
        private byte[] pending;
        private long pendingAt;

        synchronized void connect() {
            if (connectSent) return;
            connectSent = true;
            queue(new byte[]{0}, FLAG_CTL);
        }

        synchronized boolean send(byte[] data) {
            if (!established || pending != null) return false;
            queue(data, 0);
            return true;
        }

        synchronized void tick() {
            if (pending != null && System.currentTimeMillis() - pendingAt > 500) transmit();
        }

        synchronized void input(byte[] s) {
            if (s.length < 24) return;
            ByteBuffer b = ByteBuffer.wrap(s);
            conv = b.getInt(0);
            int seq = b.getInt(4), ack = b.getInt(8), flags = s[13] & 0xFF;
            lastTime = b.getInt(16);
            byte[] data = java.util.Arrays.copyOfRange(s, 24, s.length);
            if (pending != null && ack == sndUna + pending.length) { sndUna = ack; pending = null; }
            boolean fresh = data.length > 0 && seq == rcvNxt;
            if (fresh) rcvNxt += data.length;
            if ((flags & FLAG_CTL) != 0) connect();
            if (rcvNxt > 0 && sndUna > 0) established = true;
            if (data.length > 0) segment(0, new byte[0]);
            if (fresh && (flags & FLAG_CTL) == 0) synchronized (received) { received.write(data, 0, data.length); }
        }

        private void queue(byte[] data, int flags) { pending = data; pendingFlags = flags; transmit(); }

        private void transmit() { pendingAt = System.currentTimeMillis(); segment(pendingFlags, pending); }

        private void segment(int flags, byte[] data) {
            InetSocketAddress to = peer;
            if (to == null) return;
            byte[] d = ByteBuffer.allocate(25 + data.length).put((byte) 1).putInt(conv)
                    .putInt(sndUna + (data.length == 0 && pending != null ? pending.length : 0))
                    .putInt(rcvNxt).put((byte) 0).put((byte) flags).putShort((short) 0xF000)
                    .putInt((int) System.currentTimeMillis()).putInt(lastTime).put(data).array();
            try {
                SteamP2pLink.this.send(d, to);
            } catch (java.io.IOException | RuntimeException ignored) {}   // resent, or the join times out
        }
    }
}
