package com.zomdroid.steam;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.concurrent.CompletableFuture;

import in.dragonbra.javasteam.base.ClientMsgProtobuf;
import in.dragonbra.javasteam.enums.EMsg;
import in.dragonbra.javasteam.enums.EResult;
import in.dragonbra.javasteam.protobufs.steamclient.SteammessagesClientserver.CMsgClientGamesPlayed;
import in.dragonbra.javasteam.steam.handlers.steamuser.LogOnDetails;
import in.dragonbra.javasteam.steam.handlers.steamuser.SteamUser;
import in.dragonbra.javasteam.steam.handlers.steamuser.callback.LoggedOnCallback;
import in.dragonbra.javasteam.steam.steamclient.SteamClient;
import in.dragonbra.javasteam.steam.steamclient.callbackmgr.CallbackManager;
import in.dragonbra.javasteam.steam.steamclient.callbacks.ConnectedCallback;
import in.dragonbra.javasteam.steam.steamclient.callbacks.DisconnectedCallback;

/**
 * Steam play time (ported from ValDroid): while the game runs, a Steam session stays up, marked as
 * playing Project Zomboid, and Steam counts the hours. Opt-in.
 *
 * The launcher signs in before the game starts ({@link #signIn}), behind a window that always
 * offers to play without Steam; the game then marks the session as playing ({@link #gameStarted})
 * and ends it ({@link #stop}). The game runs in the launcher's process, so the session simply
 * carries over. A failure here never touches the game.
 */
public final class SteamPlaytime {
    private static final String TAG = "Zomdroid/SteamPlaytime";
    private static final String PREFS = "steam_account";
    private static final String KEY_ENABLED = "playtime";
    private static final String KEY_JOIN = "steam_servers";
    private static final int PROJECT_ZOMBOID = 108600;
    /** A dropped connection is retried this often, for as long as the game runs. */
    private static final long RECONNECT_MS = 30_000L;
    /** Signed in, but the game never came up (the launch failed): the session ends by itself. */
    private static final long GAME_START_WAIT_MS = 10 * 60 * 1000L;
    /** The longest wait for Steam's account data before the session is marked as playing. */
    private static final long SETTLE_MS = 5000L;

    /** The sign-in before a launch, for the waiting window. Called on a worker thread. */
    public interface Listener {
        CompletableFuture<String> requestSteamGuardCode(boolean previousWrong, String email);
        /** approve = waiting for the player in Steam Mobile; otherwise connecting. */
        void onProgress(boolean approve);
        /** Signed in: start the game. */
        void onReady();
        /** Not signed in; nothing is left running. */
        void onFailed(String message);
    }

    private static Session current;

    private SteamPlaytime() {}

    public static boolean isEnabled(Context context) {
        return prefs(context).getBoolean(KEY_ENABLED, false);
    }

    public static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    /** Joining Steam servers (experimental): needs the same signed-in session, see {@link SteamJoin}. */
    public static boolean isJoinEnabled(Context context) {
        return prefs(context).getBoolean(KEY_JOIN, false);
    }

    public static void setJoinEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_JOIN, enabled).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * Before a launch: sign in, then {@link Listener#onReady}. Replaces any session left over.
     * With {@code joinDir} (a private folder) the session also serves {@link #openJoin}.
     */
    public static synchronized void signIn(SteamLogin login, java.io.File joinDir,
                                           SteamJoin.Texts joinTexts, Listener listener) {
        stop();
        current = new Session(login, joinDir, joinTexts, listener);
        Thread thread = new Thread(current, "zd-steam-playtime");
        thread.setDaemon(true);
        thread.start();
    }

    /** The game is up: from here Steam counts. Nothing happens without a signed-in session. */
    public static synchronized void gameStarted() {
        if (current != null) current.gameStarted();
    }

    /**
     * What the game's agent needs to join Steam servers through this session (its
     * zomdroid.steam.join property), or null: switched off, or the player chose to play without Steam.
     */
    public static synchronized String openJoin() {
        Session session = current;
        SteamJoin join = session != null ? session.join : null;
        if (join == null) return null;
        try {
            return join.open(session.joinDir, session.joinTexts);
        } catch (java.io.IOException e) {
            Log.w(TAG, "Steam servers are not available: " + e);
            return null;
        }
    }

    /** Game end, or "play without Steam" while signing in. */
    public static synchronized void stop() {
        Session session = current;
        current = null;
        if (session != null) session.stop();
    }

    private static final class Session implements Runnable {
        private final SteamLogin login;
        private final java.io.File joinDir;   // null: no joining
        private final SteamJoin.Texts joinTexts;
        private volatile SteamJoin join;
        private volatile Listener listener;   // null once it has been answered
        private SteamClient client;
        private SteamUser user;
        private volatile boolean running = true;
        private volatile boolean loggedOn;
        private volatile boolean inGame;
        private volatile boolean playing;
        private volatile boolean accountInfo;   // Steam sent the account data after the logon
        private volatile long loggedOnAt;
        private long playingAt, nextRecordAt;   // the session's own thread only
        private volatile long readyAt;
        private final long startedAt = System.currentTimeMillis();

        Session(SteamLogin login, java.io.File joinDir, SteamJoin.Texts joinTexts, Listener listener) {
            this.login = login;
            this.joinDir = joinDir;
            this.joinTexts = joinTexts;
            this.listener = listener;
        }

        void gameStarted() {
            // Only the flag: the message goes out from the session's own thread (the loop in
            // run()), never from the game's main thread, which called us.
            inGame = true;
            Log.i(TAG, "game started, signed in: " + loggedOn);
        }

        void stop() {
            running = false;
            listener = null;
            // Off the caller's (main) thread: the "not playing" message and the log-off are network I/O.
            Thread end = new Thread(() -> {
                try {
                    if (join != null) join.close();
                    if (playing && client != null) sendPlaying(false);
                    if (loggedOn && user != null) user.logOff();
                } catch (Throwable ignored) {}
                if (inGame) Log.i(TAG, "session ended after "
                        + ((System.currentTimeMillis() - startedAt) / 60000) + " min");
            }, "zd-steam-playtime-end");
            end.setDaemon(true);
            end.start();
        }

        @Override
        public void run() {
            try {
                SteamLog.install();
                client = new SteamClient();
                if (joinDir != null) join = new SteamJoin(client, () -> playing, m -> Log.i("Zomdroid/SteamJoin", m));
                CallbackManager manager = new CallbackManager(client);
                user = client.getHandler(SteamUser.class);
                manager.subscribe(ConnectedCallback.class, cb -> onConnected());
                manager.subscribe(DisconnectedCallback.class, cb -> onDisconnected());
                manager.subscribe(LoggedOnCallback.class, this::onLoggedOn);
                manager.subscribe(in.dragonbra.javasteam.steam.handlers.steamuser.callback.AccountInfoCallback.class,
                        cb -> {
                            accountInfo = true;
                            Log.i(TAG, "account data received");
                        });
                // What Steam itself says about the session: which app it counts as running, and
                // why it ended the session if it did. The only proof that the mark was taken.
                manager.subscribe(in.dragonbra.javasteam.steam.handlers.steamuser.callback.PlayingSessionStateCallback.class,
                        cb -> Log.i(TAG, "Steam: playing app " + cb.getPlayingAppID()
                                + ", blocked " + cb.isPlayingBlocked()));
                manager.subscribe(in.dragonbra.javasteam.steam.handlers.steamuser.callback.LoggedOffCallback.class,
                        cb -> Log.i(TAG, "Steam logged the session off: " + cb.getResult()));
                Listener l = listener;
                if (l != null) l.onProgress(false);
                client.connect();
                while (running) {
                    manager.runWaitCallbacks(1000L);
                    // Not right after the logon: Steam took no notice of a mark sent 0.4 s after it
                    // (2026-12-11). Wait for the account data Steam sends next, or five seconds.
                    if (inGame && loggedOn && !playing && (accountInfo
                            || System.currentTimeMillis() - loggedOnAt > SETTLE_MS)) {
                        markPlaying();
                        playingAt = System.currentTimeMillis();
                        nextRecordAt = playingAt + 90_000L;
                    }
                    if (playing && nextRecordAt != 0 && System.currentTimeMillis() >= nextRecordAt) {
                        logRecord(((System.currentTimeMillis() - playingAt) / 1000) + " s into the game");
                        nextRecordAt = 0;   // once is enough: it shows whether the minutes move
                    }
                    if (!inGame && readyAt != 0 && System.currentTimeMillis() - readyAt > GAME_START_WAIT_MS) {
                        Log.i(TAG, "the game did not start, session closed");
                        running = false;
                    }
                }
            } catch (Throwable t) {
                Log.w(TAG, "session crashed: " + t.getClass().getSimpleName());
                fail(t.getClass().getSimpleName());
            } finally {
                try { if (client != null) client.disconnect(); } catch (Throwable ignored) {}
            }
        }

        private void onConnected() {
            try {
                // A remembered sign-in logs on straight away; otherwise the password sign-in,
                // approved in Steam Mobile (the Steam Guard code as a fallback).
                LogOnDetails details = login.logOnDetails(client, new SteamGameDownloader.Listener() {
                    @Override public CompletableFuture<String> requestSteamGuardCode(boolean wrong, String email) {
                        Listener l = listener;
                        return l != null ? l.requestSteamGuardCode(wrong, email)
                                : CompletableFuture.completedFuture("");
                    }
                    @Override public void onProgress(String message) {
                        Listener l = listener;
                        if (l != null) l.onProgress(true);
                    }
                    @Override public void onDone(String message) {}
                }, 153);   // apart from the downloader's 149
                if (running) user.logOn(details);
            } catch (Throwable t) {
                fail(SteamLogin.authError(t));
                running = false;
            }
        }

        private void onDisconnected() {
            loggedOn = false;
            playing = false;
            accountInfo = false;
            if (!running) return;
            if (listener != null && !login.hasToken()) {   // still signing in, nothing to resume with
                fail("connection lost");
                running = false;
                return;
            }
            Log.i(TAG, "connection lost, next try in " + (RECONNECT_MS / 1000) + " s");
            long wait = listener != null ? 2000L : RECONNECT_MS;   // before the game: do not keep the window waiting
            long until = System.currentTimeMillis() + wait;
            try {
                while (running && System.currentTimeMillis() < until) Thread.sleep(500L);
            } catch (InterruptedException e) {
                return;
            }
            if (running) client.connect();
        }

        private void onLoggedOn(LoggedOnCallback cb) {
            if (cb.getResult() != EResult.OK) {
                // A sign-in Steam no longer takes is forgotten (SteamLogin.logonRejected).
                String message = login.logonRejected(cb.getResult());
                Log.w(TAG, "logon refused: " + cb.getResult());
                if (listener != null || SteamLogin.requiresNewLogin(cb.getResult())) {
                    fail(message);
                    running = false;
                }
                return;
            }
            if (!running) return;
            loggedOnAt = System.currentTimeMillis();
            loggedOn = true;
            logRecord("at the logon");
            String saved = login.logonSucceeded();   // "Remember": saved, or why not
            if (saved != null) Log.i(TAG, saved);
            Listener l = listener;
            listener = null;
            if (l != null) {
                readyAt = System.currentTimeMillis();
                l.onReady();
            }
        }

        private void markPlaying() {
            try {
                // The session stays offline to friends on purpose: only the hours are wanted, not
                // an "online" status (her call, 2026-12-11).
                sendPlaying(true);
                playing = true;
                Log.i(TAG, "playing Project Zomboid as " + login.accountName()
                        + ", " + (System.currentTimeMillis() - loggedOnAt) + " ms after the logon"
                        + (accountInfo ? "" : " (no account data yet)"));
            } catch (Throwable t) {
                Log.w(TAG, "could not mark as playing: " + t.getClass().getSimpleName());
            }
        }

        /**
         * What Steam has on record for the game, straight from Steam (the request its own client
         * fills the library with): the one proof that the time is counted. Read-only. On its own
         * thread, so a slow answer never holds the session.
         */
        private void logRecord(String when) {
            Thread t = new Thread(() -> {
                try {
                    in.dragonbra.javasteam.rpc.service.Player player = client.getHandler(
                            in.dragonbra.javasteam.steam.handlers.steamunifiedmessages.SteamUnifiedMessages.class)
                            .createService(in.dragonbra.javasteam.rpc.service.Player.class);
                    in.dragonbra.javasteam.protobufs.steamclient.SteammessagesPlayerSteamclient
                            .CPlayer_GetLastPlayedTimes_Response.Builder body = player.clientGetLastPlayedTimes(
                            in.dragonbra.javasteam.protobufs.steamclient.SteammessagesPlayerSteamclient
                                    .CPlayer_GetLastPlayedTimes_Request.newBuilder().setMinLastPlayed(0).build())
                            .toFuture().get(20, java.util.concurrent.TimeUnit.SECONDS).getBody();
                    for (in.dragonbra.javasteam.protobufs.steamclient.SteammessagesPlayerSteamclient
                            .CPlayer_GetLastPlayedTimes_Response.Game g : body.getGamesList()) {
                        if (g.getAppid() != PROJECT_ZOMBOID) continue;
                        Log.i(TAG, "Steam record " + when + ": last played "
                                + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.ROOT)
                                        .format(new java.util.Date(g.getLastPlaytime() * 1000L))
                                + ", total " + g.getPlaytimeForever() + " min, two weeks "
                                + g.getPlaytime2Weeks() + " min");
                        return;
                    }
                    Log.i(TAG, "Steam record " + when + ": Project Zomboid is not in the list of "
                            + body.getGamesCount() + " game(s)");
                } catch (Throwable e) {
                    Log.w(TAG, "Steam record " + when + ": " + e.getClass().getSimpleName() + " " + e.getMessage());
                }
            }, "zd-steam-record");
            t.setDaemon(true);
            t.start();
        }

        private void sendPlaying(boolean on) {
            // The form ArchiSteamFarm sends: the "with data blob" message and the client's OS type.
            // Steam took no notice of the plain ClientGamesPlayed with a game id alone (2026-12-11:
            // no playing-session answer, "last played" unchanged).
            ClientMsgProtobuf<CMsgClientGamesPlayed.Builder> msg =
                    new ClientMsgProtobuf<>(CMsgClientGamesPlayed.class, EMsg.ClientGamesPlayedWithDataBlob);
            msg.getBody().setClientOsType(new LogOnDetails().getClientOSType().code());
            if (on) msg.getBody().addGamesPlayedBuilder().setGameId(PROJECT_ZOMBOID);
            client.send(msg);
        }

        private void fail(String message) {
            Listener l = listener;
            listener = null;
            if (l != null) l.onFailed(message);
        }
    }
}
