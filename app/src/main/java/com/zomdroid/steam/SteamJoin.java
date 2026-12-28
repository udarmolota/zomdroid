package com.zomdroid.steam;

import com.google.protobuf.ByteString;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import in.dragonbra.javasteam.base.ClientMsgProtobuf;
import in.dragonbra.javasteam.base.IPacketMsg;
import in.dragonbra.javasteam.enums.EMsg;
import in.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserver.CMsgClientP2PConnectionInfo;
import in.dragonbra.javasteam.steam.handlers.ClientMsgHandler;
import in.dragonbra.javasteam.steam.handlers.steamauthticket.SteamAuthTicket;
import in.dragonbra.javasteam.steam.handlers.steamauthticket.TicketInfo;
import in.dragonbra.javasteam.steam.steamclient.SteamClient;

/**
 * Joining a Steam Project Zomboid server with the game in no-Steam mode. What the game's own Steam
 * library does before a player gets in is done here, over the launcher's Steam session: ask the server
 * for its SteamID, announce the player to it over Steam's peer-to-peer link, get an auth ticket. The
 * game's half (the agent's SteamServerJoin) asks for it over a loopback socket and keeps that socket
 * open for as long as it is on the server.
 *
 * One request line: token, host, port, game version (tab-separated). Answer lines: "PLAIN" (not a Steam
 * server, join as always), "ERR" and a text for the player, or "OK udpPort steamId ticketHex" and the
 * text to show if the server refuses the ticket.
 *
 * No Android classes here on purpose: the same file runs in the PC test rig.
 */
public final class SteamJoin implements AutoCloseable {
    public enum Problem { VAC, NO_SESSION, NO_ANSWER, VERSION, TICKET, REFUSED }

    /** A text for the player; {@code detail} is the server's version for VERSION, otherwise empty. */
    public interface Texts { String of(Problem problem, String detail); }

    private static final int APP = 108600;
    /** The longest wait for a lost session to come back; the agent waits 90 s for the whole answer. */
    private static final int SESSION_WAIT_MS = 25_000;
    private static final int TAG = 0xFEE1DEAD, VERSION_MESSAGE = 1, SERVER_INFO = 0x65;

    private final SteamClient client;
    private final BooleanSupplier playing;
    private final BooleanSupplier reconnect;
    private final Consumer<String> log;
    private Texts texts;
    private ServerSocket server;
    private File tokenFile;
    private String token;
    private SteamP2pLink link;   // guarded by this
    private long linkPeer;
    private Socket current;

    private static final class Failure extends Exception {
        final Problem problem;
        final String detail;
        Failure(Problem problem, String detail) { super(problem + " " + detail); this.problem = problem; this.detail = detail; }
    }

    /**
     * Create it before the client connects: it adds the handlers it needs. {@code reconnect} asks for a
     * lost session at once and is called repeatedly while waiting; false = the session is over for good.
     */
    public SteamJoin(SteamClient client, BooleanSupplier playing, BooleanSupplier reconnect, Consumer<String> log) {
        this.client = client;
        this.playing = playing;
        this.reconnect = reconnect;
        this.log = log;
        if (client.getHandler(SteamAuthTicket.class) == null) client.addHandler(new SteamAuthTicket());
        client.addHandler(new Candidates());
    }

    /** Opens the loopback socket for one game run. Returns "port:token file", the agent's property. */
    public synchronized String open(File dir, Texts texts) throws IOException {
        if (server != null) throw new IOException("already open");
        this.texts = texts;
        byte[] raw = new byte[16];
        new SecureRandom().nextBytes(raw);
        token = hex(raw);
        tokenFile = new File(dir, "steam-join.token");
        try (FileOutputStream out = new FileOutputStream(tokenFile)) { out.write(token.getBytes(StandardCharsets.US_ASCII)); }
        ServerSocket s = new ServerSocket(0, 4, InetAddress.getByAddress(new byte[]{127, 0, 0, 1}));
        server = s;
        thread(() -> {
            while (!s.isClosed()) {
                try {
                    Socket c = s.accept();
                    thread(() -> serve(c));
                } catch (IOException e) {
                    if (!s.isClosed()) log.accept("join socket: " + e);
                }
            }
        });
        return s.getLocalPort() + ":" + tokenFile.getAbsolutePath();
    }

    @Override public synchronized void close() {
        try { if (server != null) server.close(); } catch (IOException ignored) {}
        try { if (current != null) current.close(); } catch (IOException ignored) {}
        if (tokenFile != null) tokenFile.delete();
        closeLink(link);
    }

    private void serve(Socket c) {
        TicketInfo ticket = null;
        SteamP2pLink mine = null;
        try (Socket socket = c) {
            socket.setSoTimeout(3000);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            String line = in.readLine();
            String[] q = line == null ? new String[0] : line.split("\t");
            if (q.length != 4 || !q[0].equals(token)) return;
            synchronized (this) {   // a new join ends the one before it
                if (current != null) current.close();
                current = socket;
                closeLink(link);
            }
            String answer;
            try {
                long id = steamIdOf(q[1], Integer.parseInt(q[2]));
                if (id == 0) {
                    log.accept("not a Steam server, plain join");
                    answer = "PLAIN";
                } else {
                    waitUntilPlaying(socket);
                    mine = openLink(id);
                    int udp = knock(mine, q[3]);
                    ticket = ticket();
                    mine.relax();
                    answer = "OK " + udp + " " + Long.toUnsignedString(client.getSteamID().convertToUInt64())
                            + " " + hex(ticket.getTicket()) + "\n" + texts.of(Problem.REFUSED, "");
                }
            } catch (Failure e) {
                log.accept("join failed: " + e.getMessage());
                answer = "ERR " + texts.of(e.problem, e.detail);
            }
            socket.getOutputStream().write((answer + "\n").getBytes(StandardCharsets.UTF_8));
            if (!answer.startsWith("OK")) return;
            socket.setSoTimeout(0);
            while (in.read() >= 0) { }   // the game closes it when it leaves the server
        } catch (Exception e) {
            if (!c.isClosed()) log.accept("join: " + e);
        } finally {
            synchronized (this) {
                if (current == c) current = null;
                closeLink(mine);
            }
            if (ticket != null) try { ticket.close(); } catch (Throwable ignored) {}
        }
    }

    /** Steam gives a useful ticket only to a session marked as playing, which follows the game's start. */
    private void waitUntilPlaying(Socket socket) throws Failure, InterruptedException {
        if (playing.getAsBoolean()) return;
        log.accept("no Steam session at the moment, waiting for it");
        for (int i = 0; i < SESSION_WAIT_MS / 100 && !playing.getAsBoolean() && !socket.isClosed(); i++) {
            if (!reconnect.getAsBoolean()) break;
            Thread.sleep(100);
        }
        if (!playing.getAsBoolean()) throw new Failure(Problem.NO_SESSION, "");
        log.accept("the Steam session is back");
    }

    private synchronized SteamP2pLink openLink(long peer) throws IOException {
        closeLink(link);
        SteamP2pLink l = new SteamP2pLink(log);
        link = l;
        linkPeer = peer;
        ClientMsgProtobuf<CMsgClientP2PConnectionInfo.Builder> msg =
                new ClientMsgProtobuf<>(CMsgClientP2PConnectionInfo.class, EMsg.ClientP2PConnectionInfo);
        msg.getBody().setSteamIdDest(peer).setSteamIdSrc(client.getSteamID().convertToUInt64())
                .setAppId(APP).setCandidate(ByteString.copyFrom(l.localCandidate()));
        client.send(msg);
        return l;
    }

    private synchronized void closeLink(SteamP2pLink l) {
        if (l == null) return;
        l.close();
        if (link == l) link = null;
    }

    /** Tells the server who is coming; its answer carries the port of the game's own UDP connection. */
    private int knock(SteamP2pLink l, String version) throws Failure, InterruptedException {
        ByteBuffer hello = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).putInt(TAG).putInt(VERSION_MESSAGE);
        byte[] v = version.getBytes(StandardCharsets.US_ASCII);
        hello.put(v, 0, Math.min(v.length, 15));
        if (!l.send(hello.array(), 15_000)) throw new Failure(Problem.NO_ANSWER, "");
        byte[] a = l.take(10_000);
        if (a == null || a.length < 8) throw new Failure(Problem.NO_ANSWER, "");
        ByteBuffer b = ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN);
        int type = b.getInt(0) == TAG ? b.getInt(4) : -1;
        if (type == VERSION_MESSAGE) {
            String theirs = new String(a, 8, a.length - 8, StandardCharsets.US_ASCII);
            int end = theirs.indexOf(0);
            throw new Failure(Problem.VERSION, end < 0 ? theirs : theirs.substring(0, end));
        }
        if (type != SERVER_INFO || a.length < 0xB0) throw new Failure(Problem.NO_ANSWER, "message " + type);
        int udp = ByteBuffer.wrap(a).getShort(0xAE) & 0xFFFF;
        log.accept("the server knows us, udp port " + udp);
        return udp;
    }

    private TicketInfo ticket() throws Failure {
        try {
            TicketInfo t = client.getHandler(SteamAuthTicket.class).getAuthSessionTicket(APP).get(20, TimeUnit.SECONDS);
            if (t.getTicket().length > 0 && t.getTicket().length <= 1024) return t;
            t.close();
        } catch (Exception e) {
            log.accept("no ticket: " + e.getClass().getSimpleName());
        }
        throw new Failure(Problem.TICKET, "");
    }

    /** Valve's A2S_INFO query. 0: nothing there that says it is a Steam server. */
    private long steamIdOf(String host, int port) throws Failure {
        byte[] ask = "....TSource Engine Query\0".getBytes(StandardCharsets.US_ASCII);
        java.util.Arrays.fill(ask, 0, 4, (byte) 0xFF);
        for (int attempt = 0; attempt < 3; attempt++) {
            try (DatagramSocket s = new DatagramSocket()) {
                s.setSoTimeout(1500);
                s.connect(InetAddress.getByName(host), port);
                DatagramPacket p = new DatagramPacket(new byte[4096], 4096);
                s.send(new DatagramPacket(ask, ask.length));
                s.receive(p);
                if (p.getLength() >= 9 && p.getData()[4] == 0x41) {   // challenge
                    byte[] again = java.util.Arrays.copyOf(ask, ask.length + 4);
                    System.arraycopy(p.getData(), 5, again, ask.length, 4);
                    s.send(new DatagramPacket(again, again.length));
                    p.setLength(4096);
                    s.receive(p);
                }
                if (p.getLength() < 6 || p.getData()[4] != 0x49) return 0;
                return readInfo(ByteBuffer.wrap(p.getData(), 0, p.getLength()).order(ByteOrder.LITTLE_ENDIAN));
            } catch (java.net.SocketTimeoutException ignored) {
            } catch (IOException | RuntimeException e) {
                log.accept("server query: " + e.getClass().getSimpleName());
                return 0;
            }
        }
        return 0;
    }

    static long readInfo(ByteBuffer b) throws Failure {
        b.position(6);
        for (int i = 0; i < 4; i++) while (b.get() != 0) { }   // name, map, folder, game
        b.position(b.position() + 8);   // app, players, max, bots, type, system, password
        boolean vac = b.get() != 0;
        while (b.get() != 0) { }   // version
        int flags = b.hasRemaining() ? b.get() : 0;
        if ((flags & 0x80) != 0) b.getShort();
        if ((flags & 0x10) == 0) return 0;
        // Nobody knows what VAC makes of a player without the Steam client, so not at the
        // player's risk (2026-12-23).
        if (vac) throw new Failure(Problem.VAC, "");
        return b.getLong();
    }

    private static String hex(byte[] d) {
        StringBuilder s = new StringBuilder();
        for (byte x : d) s.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }

    private static void thread(Runnable r) {
        Thread t = new Thread(r, "zd-steam-join");
        t.setDaemon(true);
        t.start();
    }

    /** The peer's half of the link's addresses, sent through Steam. */
    private final class Candidates extends ClientMsgHandler {
        @Override public void handleMsg(IPacketMsg msg) {
            if (msg.getMsgType() != EMsg.ClientP2PConnectionInfo) return;
            try {
                CMsgClientP2PConnectionInfo.Builder info = new ClientMsgProtobuf<CMsgClientP2PConnectionInfo.Builder>(
                        CMsgClientP2PConnectionInfo.class, msg).getBody();
                synchronized (SteamJoin.this) {
                    // Only from the server being joined; anyone else on Steam could send one.
                    if (link != null && info.getSteamIdSrc() == linkPeer) link.addRemote(info.getCandidate().toByteArray());
                }
            } catch (Exception e) {
                log.accept("p2p candidate: " + e);
            }
        }
    }
}
