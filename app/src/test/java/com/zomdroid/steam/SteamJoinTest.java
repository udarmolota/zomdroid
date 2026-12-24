package com.zomdroid.steam;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

public class SteamJoinTest {
    private static final byte[] PING = "ping".getBytes(StandardCharsets.US_ASCII);

    @Test
    public void linksExchangeReliableMessages() throws Exception {
        try (SteamP2pLink a = new SteamP2pLink(s -> {}); SteamP2pLink b = new SteamP2pLink(s -> {})) {
            // An address nobody answers from comes first, the way a server's private address does.
            SteamP2pLink.Candidate real = SteamP2pLink.Candidate.parse(b.localCandidate());
            a.addRemote(new SteamP2pLink.Candidate(real.name, real.protocol, real.address, 9, 1f,
                    real.username, real.password, "local", real.tail).encode());
            a.addRemote(b.localCandidate());
            b.addRemote(a.localCandidate());
            assertTrue(a.send(PING, 8000));
            assertArrayEquals(PING, b.take(5000));
            byte[] big = new byte[900];
            assertTrue(b.send(big, 5000));
            assertTrue(b.send(PING, 5000));
            assertArrayEquals(big, a.take(5000));
            assertArrayEquals(PING, a.take(5000));
        }
    }

    @Test
    public void closedLinkGivesUpAtOnce() throws Exception {
        SteamP2pLink a = new SteamP2pLink(s -> {});
        a.close();
        long t = System.currentTimeMillis();
        assertEquals(false, a.send(PING, 10_000));
        assertNull(a.take(10_000));
        assertTrue(System.currentTimeMillis() - t < 2000);
    }

    @Test
    public void candidateSurvivesARoundTrip() throws Exception {
        try (SteamP2pLink a = new SteamP2pLink(s -> {})) {
            byte[] d = a.localCandidate();
            assertArrayEquals(d, SteamP2pLink.Candidate.parse(d).encode());
        }
    }

    private static ByteBuffer info(boolean vac, int flags, long id) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int i = 0; i < 4; i++) o.write(0xFF);
        o.write(0x49);
        o.write(17);
        for (String s : new String[]{"name", "map", "zomboid", "Project Zomboid"}) {
            byte[] b = s.getBytes(StandardCharsets.US_ASCII);
            o.write(b, 0, b.length);
            o.write(0);
        }
        byte[] fixed = {0, 0, 1, 32, 0, 'd', 'l', 1, (byte) (vac ? 1 : 0), '1', 0, (byte) flags};
        o.write(fixed, 0, fixed.length);
        ByteBuffer tail = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN);
        if ((flags & 0x80) != 0) tail.putShort((short) 16261);
        if ((flags & 0x10) != 0) tail.putLong(id);
        o.write(tail.array(), 0, tail.position());
        return ByteBuffer.wrap(o.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
    }

    @Test
    public void readsTheServersSteamId() throws Exception {
        assertEquals(90300450094812167L, SteamJoin.readInfo(info(false, 0x90, 90300450094812167L)));
        assertEquals(0, SteamJoin.readInfo(info(false, 0x80, 0)));   // no SteamID: not a Steam server
    }

    @Test
    public void refusesVac() {
        try {
            SteamJoin.readInfo(info(true, 0x90, 90300450094812167L));
            fail("a VAC server was accepted");
        } catch (Exception e) {
            assertTrue(e.getMessage(), e.getMessage().startsWith("VAC"));
        }
    }
}
