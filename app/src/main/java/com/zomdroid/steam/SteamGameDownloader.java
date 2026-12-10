package com.zomdroid.steam;

import android.os.Environment;
import android.util.Log;

import in.dragonbra.javasteam.enums.EDepotFileFlag;
import in.dragonbra.javasteam.enums.EResult;
import in.dragonbra.javasteam.steam.authentication.AuthPollResult;
import in.dragonbra.javasteam.steam.authentication.AuthSessionDetails;
import in.dragonbra.javasteam.steam.authentication.CredentialsAuthSession;
import in.dragonbra.javasteam.steam.authentication.IAuthenticator;
import in.dragonbra.javasteam.steam.authentication.SteamAuthentication;
import in.dragonbra.javasteam.steam.cdn.Client;
import in.dragonbra.javasteam.steam.cdn.Server;
import in.dragonbra.javasteam.steam.handlers.steamapps.License;
import in.dragonbra.javasteam.steam.handlers.steamapps.PICSProductInfo;
import in.dragonbra.javasteam.steam.handlers.steamapps.PICSRequest;
import in.dragonbra.javasteam.steam.handlers.steamapps.SteamApps;
import in.dragonbra.javasteam.steam.handlers.steamapps.callback.DepotKeyCallback;
import in.dragonbra.javasteam.steam.handlers.steamapps.callback.LicenseListCallback;
import in.dragonbra.javasteam.steam.handlers.steamapps.callback.PICSProductInfoCallback;
import in.dragonbra.javasteam.steam.handlers.steamapps.callback.PICSTokensCallback;
import in.dragonbra.javasteam.steam.handlers.steamcontent.CDNAuthToken;
import in.dragonbra.javasteam.steam.handlers.steamcontent.SteamContent;
import in.dragonbra.javasteam.steam.handlers.steamuser.LogOnDetails;
import in.dragonbra.javasteam.steam.handlers.steamuser.SteamUser;
import in.dragonbra.javasteam.steam.handlers.steamuser.callback.LoggedOnCallback;
import in.dragonbra.javasteam.steam.steamclient.SteamClient;
import in.dragonbra.javasteam.steam.steamclient.callbackmgr.CallbackManager;
import in.dragonbra.javasteam.steam.steamclient.callbacks.ConnectedCallback;
import in.dragonbra.javasteam.steam.steamclient.callbacks.DisconnectedCallback;
import in.dragonbra.javasteam.types.AsyncJobMultiple;
import in.dragonbra.javasteam.types.ChunkData;
import in.dragonbra.javasteam.types.DepotManifest;
import in.dragonbra.javasteam.types.FileData;
import in.dragonbra.javasteam.types.KeyValue;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.RandomAccessFile;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import kotlinx.coroutines.Deferred;
import kotlinx.coroutines.GlobalScope;

/**
 * In-app Steam downloader for the Project Zomboid <b>Linux</b> build, ported & adapted from RimDroid
 * (MIT, same author).
 *
 * <p>Uses the same LOW-MEMORY manual SteamPipe pipeline as the anonymous mod downloader (download one
 * chunk → decrypt/decompress → write → next) instead of JavaSteam's high-level DepotDownloader. The
 * high-level downloader pre-allocates all ~30k files and buffers chunks in parallel, which OOMs a
 * 256 MB app heap on a ~5 GB game; the manual loop keeps the footprint to a few MB.
 *
 * <p>Logs in (credentials → Steam Mobile approval push, or Steam Guard code) because the game depot
 * key requires ownership. Output is a plain folder under the public
 * Downloads/zomdroid/ProjectZomboid_&lt;build&gt; — no instance is created here; the download
 * screen then offers to create one straight from that folder (no ZIP needed).
 *
 * <p>Manifest: blank → the latest public build; a specific manifest id → exactly that build.
 * Refresh token kept ONLY in memory (never on disk).
 */
public class SteamGameDownloader implements Runnable, Cancellable {
    /** Chunks in flight; memory stays at one chunk buffer per worker (about 1 MB). */
    private static final int MAX_WORKERS = 12;

    /** The servers of the running download; the chunk loop widens them when they keep failing. */
    private volatile CdnServers cdnServers;


    private static final String TAG = "Zomdroid/SteamDL";

    public static final int PROJECT_ZOMBOID_APP_ID = 108600;

    public interface Listener {
        CompletableFuture<String> requestSteamGuardCode(boolean previousWrong, String email);
        void onProgress(String message);
        default void onPercent(int percent) {}
        void onDone(String message);
        /** The game finished downloading into dir; called just before {@link #onDone}. */
        default void onGameDownloaded(File dir) {}
    }

    private final String username, password;
    private final long manifestId;       // 0 = latest build on the branch; >0 = pin this build
    private boolean knownGood;           // Build 42: the build known to work in Zomdroid, not the newest

    /**
     * The newest Build 42 known to work in Zomdroid, so a player is not handed a fresh TIS build
     * (black screen, crashes) before we have tested it. Read from the repository at download time,
     * so a newly tested build reaches every launcher without a release; the values below are the
     * fallback when GitHub cannot be reached. Verified 2026-11-19 against the public branch:
     * depot 108603, 42.22.2, pre-release 2026-11-06, public since 2026-11-09.
     */
    private static final String KNOWN_GOOD_URL =
            "https://raw.githubusercontent.com/udarmolota/zomdroid/master/downloads/known_good.json";
    private static final long B42_KNOWN_GOOD_MANIFEST = 7642676132386718371L;
    private static final long B42_KNOWN_GOOD_BUILD = 26486631L;
    private static final String B42_KNOWN_GOOD_VERSION = "42.22.2";
    private final String branch;         // Current branches: public = stable B42, legacy41 = B41.
    private final String buildLabel;     // "41" or "42" — for the output folder name only
    private final Listener listener;
    private File librariesGameDir;
    private String librariesInstanceName; // macOS pack: whose "Libraries in use" to switch on
    private LibraryPack libraryPack;

    public static SteamGameDownloader macos(String username, String password, String instanceName,
                                            File gameDir, Listener listener) {
        SteamGameDownloader downloader = libraries(username, password, gameDir, LibraryPack.MACOS, listener);
        downloader.librariesInstanceName = instanceName;
        return downloader;
    }

    public static SteamGameDownloader libraries(String username, String password, File gameDir,
                                                LibraryPack pack, Listener listener) {
        SteamGameDownloader downloader = new SteamGameDownloader(username, password, pack.manifest, pack.branch, "42", listener);
        downloader.librariesGameDir = gameDir;
        downloader.libraryPack = pack;
        return downloader;
    }

    private String outputRelative(FileData file) {
        return libraryPack == null ? sanitizeRel(file.getFileName())
                : libraryPack.selectedName(file.getFileName());
    }

    private SteamClient steamClient;
    private CallbackManager manager;
    private SteamUser steamUser;
    private List<License> licenseList;

    private volatile String accountName;
    private volatile String refreshToken;   // in-memory only

    private volatile boolean running;
    private volatile boolean started;
    private int connectAttempts = 0;
    private static final int MAX_CONNECT_ATTEMPTS = 10;
    private volatile Thread workerThread;   // the thread running download()
    private volatile boolean finished;      // ensure done() fires once

    public SteamGameDownloader(String username, String password, long manifestId,
                              String branch, String buildLabel, Listener listener) {
        this.username = username;
        this.password = password;
        this.manifestId = manifestId;
        this.branch = (branch != null && !branch.isEmpty()) ? branch : "public";
        this.buildLabel = (buildLabel != null && !buildLabel.isEmpty()) ? buildLabel : "41";
        this.listener = listener;
    }

    /** Build 42 game download: take the newest build known to work in Zomdroid instead of the newest on Steam. */
    public SteamGameDownloader knownGoodBuild(boolean knownGood) {
        this.knownGood = knownGood;
        return this;
    }

    /** {manifest, build id} of the Build 42 known to work in Zomdroid: from GitHub, else built in. */
    private long[] knownGoodB42() {
        java.net.HttpURLConnection conn = null;
        try {
            conn = (java.net.HttpURLConnection) new java.net.URL(KNOWN_GOOD_URL).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setUseCaches(false);
            if (conn.getResponseCode() == java.net.HttpURLConnection.HTTP_OK) {
                StringBuilder sb = new StringBuilder();
                try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(
                        conn.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                    for (String line; (line = r.readLine()) != null; ) sb.append(line).append('\n');
                }
                org.json.JSONObject o = new org.json.JSONObject(sb.toString()).getJSONObject("b42");
                long gid = Long.parseUnsignedLong(o.getString("manifest"));
                long build = o.optLong("build", 0L);
                if (gid != 0L) {
                    progress("Latest Build 42 tested with Zomdroid: " + o.optString("version", "?")
                            + " (build " + build + ")");
                    return new long[]{gid, build};
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "known-good list not fetched, using the built-in one", e);
        } finally {
            if (conn != null) conn.disconnect();
        }
        progress("Latest Build 42 tested with Zomdroid: " + B42_KNOWN_GOOD_VERSION + " (build "
                + B42_KNOWN_GOOD_BUILD + ", built in)");
        return new long[]{B42_KNOWN_GOOD_MANIFEST, B42_KNOWN_GOOD_BUILD};
    }

    /** Public Downloads/zomdroid folder (created on demand). Requires All-files access on Android 11+. */
    public static File getDownloadsDir() {
        File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        return new File(dl, "zomdroid");
    }

    /**
     * Game folders this downloader finished in Downloads/zomdroid, newest first. A folder counts as
     * finished once it holds {@link MacosLibraries#LINUX_METADATA}, which is written only after
     * every file was downloaded. Empty without All-files access.
     */
    public static List<File> listDownloadedGames() {
        List<File> result = new java.util.ArrayList<>();
        File[] dirs = getDownloadsDir().listFiles(f -> f.isDirectory()
                && f.getName().startsWith("ProjectZomboid_")
                && new File(f, MacosLibraries.LINUX_METADATA).isFile());
        if (dirs == null) return result;
        Collections.addAll(result, dirs);
        result.sort((a, b) -> Long.compare(
                new File(b, MacosLibraries.LINUX_METADATA).lastModified(),
                new File(a, MacosLibraries.LINUX_METADATA).lastModified()));
        return result;
    }

    /**
     * The installed libraries live only inside the instance, and the next download replaces them
     * with whatever Steam carries then - a newer game build's, which may not fit the player's game.
     * This exact set is also kept as a ZIP in Downloads/zomdroid, named after the Steam build, so
     * "Additional libraries" can load it again into this or any other instance. A failure here
     * never fails the install.
     */
    private void archiveLibraries(File dir, String version) {
        String date = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT)
                .format(new java.util.Date());
        File out = new File(getDownloadsDir(), libraryPack.id + "-libs-" + version + "-" + date + ".zip");
        File tmp = new File(out.getPath() + ".part");
        try {
            File parent = out.getParentFile();
            if (!parent.isDirectory() && !parent.mkdirs())
                throw new java.io.IOException("Cannot create " + parent);
            java.util.List<String> names = new java.util.ArrayList<>(libraryPack.names);
            names.add(libraryPack.metadataName);
            try (java.util.zip.ZipOutputStream zip =
                         new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(tmp))) {
                for (String name : names) {
                    File file = new File(dir, name);
                    if (!file.isFile()) continue;
                    zip.putNextEntry(new java.util.zip.ZipEntry(name));
                    java.nio.file.Files.copy(file.toPath(), zip);
                    zip.closeEntry();
                }
            }
            java.nio.file.Files.move(tmp.toPath(), out.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            progress("A copy is saved to " + out.getAbsolutePath());
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            Log.w(TAG, "Could not save a copy of the libraries to Downloads", e);
        }
    }

    @Override
    public void cancel() {
        running = false;
        Thread w = workerThread;   // break the blocking chunk download / sleeps
        if (w != null) w.interrupt();
    }

    private void progress(String m) { Log.i(TAG, m); if (listener != null) listener.onProgress(m); }
    private void done(String m)     {
        if (finished) return;
        finished = true;
        Log.i(TAG, "DONE: " + m);
        if (listener != null) listener.onDone(m);
    }

    @Override
    public void run() {
        try {
            SteamLog.install();
            steamClient = new SteamClient();
            manager = new CallbackManager(steamClient);
            steamUser = steamClient.getHandler(SteamUser.class);
            manager.subscribe(ConnectedCallback.class, this::onConnected);
            manager.subscribe(DisconnectedCallback.class, this::onDisconnected);
            manager.subscribe(LoggedOnCallback.class, this::onLoggedOn);
            manager.subscribe(LicenseListCallback.class, this::onLicenseList);

            running = true;
            progress("Connecting to Steam...");
            steamClient.connect();
            while (running) manager.runWaitCallbacks(1000L);
            Log.i(TAG, "Download loop ended");
            // Safety net: never leave the UI stuck in "downloading" if the loop ended without
            // a terminal result.
            // Once started, download() owns completion, including draining cancelled workers.
            if (!finished && !started) done("Stopped before finishing — please try again.");
        } catch (Throwable t) {
            if (running) {   // a real crash, not our cancel/stop
                Log.e(TAG, "SteamGameDownloader crashed", t);
                cancel();
                if (!started) done("crash: " + t);
            } else {
                Log.i(TAG, "Callback loop stopped: " + t);
            }
        }
    }

    private void onConnected(ConnectedCallback cb) {
        try {
            if (refreshToken != null) { logOnWithToken(); return; }
            progress("Connected. Authenticating '" + username + "'...");
            AuthSessionDetails details = new AuthSessionDetails();
            details.username = username;
            details.password = password;
            details.persistentSession = false;          // ephemeral — no token stored on disk
            details.deviceFriendlyName = "Zomdroid";
            details.authenticator = new PushAuthenticator();

            CredentialsAuthSession session =
                    new SteamAuthentication(steamClient).beginAuthSessionViaCredentials(details).get();
            progress("Approve the sign-in in your Steam Mobile app...");
            AuthPollResult poll = session.pollingWaitForResult().get();
            accountName = poll.getAccountName();
            refreshToken = poll.getRefreshToken();       // memory only
            logOnWithToken();
        } catch (Throwable t) {
            Log.e(TAG, "Auth failed", t);
            done("auth error: " + describe(t));
            running = false;
        }
    }

    private void logOnWithToken() {
        LogOnDetails lod = new LogOnDetails();
        lod.setUsername(accountName);
        lod.setAccessToken(refreshToken);
        lod.setLoginID(149);
        progress("Logging in...");
        steamUser.logOn(lod);
    }

    private void onDisconnected(DisconnectedCallback cb) {
        if (!running) return;
        // Before the download starts, a disconnect means the connection/auth dropped — Steam often
        // drops the first connect attempts. Five was not enough: four or five drops in a row happen
        // on an ordinary home connection, and the whole download died on a run of them (2026-09-27).
        if (!started && connectAttempts < MAX_CONNECT_ATTEMPTS) {
            connectAttempts++;
            progress("Connection dropped — retrying (" + connectAttempts + "/" + MAX_CONNECT_ATTEMPTS + ")...");
            // Backing off instead of hammering: a Steam CM that just dropped us rarely takes the
            // next connect two seconds later either. 2, 3, 4 ... seconds, capped at 10.
            long backoffMs = Math.min(10000L, 1000L + connectAttempts * 1000L);
            try { Thread.sleep(backoffMs); } catch (InterruptedException ignored) {}
            if (!running) return;   // cancelled while waiting to reconnect
            steamClient.connect();
            return;
        }
        if (!started) {
            done("Could not connect to Steam after " + connectAttempts
                    + " attempts. Check your connection and try again.");
        }
        running = false;
    }

    private void onLoggedOn(LoggedOnCallback cb) {
        if (cb.getResult() != EResult.OK) {
            done("logOn failed: " + cb.getResult());
            running = false;
            return;
        }
        progress("Logged on. Waiting for license list...");
    }

    private void onLicenseList(LicenseListCallback cb) {
        if (cb.getResult() != EResult.OK) {
            done("license list failed: " + cb.getResult());
            running = false;
            return;
        }
        licenseList = cb.getLicenseList();
        progress("Got " + (licenseList == null ? 0 : licenseList.size()) + " licenses.");
        if (started) return;
        started = true;
        workerThread = new Thread(this::download, "zd-game-dl");
        workerThread.start();
    }

    /** Resolved Linux depot id + manifest GID + build id from PICS. */
    private static final class DepotInfo { int depot = -1; long gid = 0L; long buildId = 0L; }

    private DepotInfo resolveDepot(String targetOs) {
        DepotInfo out = new DepotInfo();
        if (libraryPack != null && libraryPack.manifest != 0) {
            out.depot = libraryPack.depot;
            out.gid = libraryPack.manifest;
            return out;
        }
        try {
            SteamApps apps = steamClient.getHandler(SteamApps.class);
            long appToken = 0L;
            try {
                PICSTokensCallback tk = apps.picsGetAccessTokens(
                                Collections.singletonList(PROJECT_ZOMBOID_APP_ID), Collections.<Integer>emptyList())
                        .toFuture().get(30, TimeUnit.SECONDS);
                Long t = tk.getAppTokens().get(PROJECT_ZOMBOID_APP_ID);
                if (t != null) appToken = t;
            } catch (Throwable ignored) {}

            AsyncJobMultiple.ResultSet<PICSProductInfoCallback> rs = apps.picsGetProductInfo(
                            Collections.singletonList(new PICSRequest(PROJECT_ZOMBOID_APP_ID, appToken)),
                            Collections.<PICSRequest>emptyList())
                    .toFuture().get(60, TimeUnit.SECONDS);
            for (PICSProductInfoCallback cb : rs.getResults()) {
                PICSProductInfo app = cb.getApps().get(PROJECT_ZOMBOID_APP_ID);
                if (app == null) continue;
                KeyValue depots = app.getKeyValues().get("depots");

                // Diagnostic only: Valve reshuffles branches without notice (e.g. the 2026-07-29
                // 42.20 release), and a branch we hardcode against can silently stop covering the
                // Linux depot. Logging every branch's buildid here means the next reshuffle shows
                // up in a tester's logcat instead of us guessing from SteamDB history.
                StringBuilder branchList = new StringBuilder();
                for (KeyValue b : depots.get("branches").getChildren()) {
                    if (branchList.length() > 0) branchList.append(", ");
                    branchList.append(b.getName()).append('=').append(b.get("buildid").asLong(0L));
                }
                Log.i(TAG, "Steam branches for Project Zomboid: " + branchList);

                out.buildId = depots.get("branches").get(branch).get("buildid").asLong(0L);
                for (KeyValue depot : depots.getChildren()) {
                    int depotId;
                    try { depotId = Integer.parseInt(depot.getName()); }
                    catch (NumberFormatException e) { continue; }     // skip "branches" etc.
                    String os = depot.get("config").get("oslist").asString();
                    if (os == null || !java.util.Arrays.asList(os.split(",")).contains(targetOs)) continue;

                    // A manually pinned manifest (e.g. an old build id copied from SteamDB, for a
                    // version no branch currently points at — 42.15 and the like) needs only the
                    // depot id, found above by OS match alone. It must NOT require this branch to
                    // have its own manifest override for this depot: that requirement used to make
                    // a pinned manifest unusable whenever the selected branch itself didn't resolve
                    // (branch is still passed to the CDN request-code call further down, for
                    // authorization — just not consulted here to find the manifest gid).
                    if (manifestId > 0) {
                        out.depot = depotId;
                        out.gid = manifestId;
                        return out;
                    }

                    String gid = depot.get("manifests").get(branch).get("gid").asString();
                    if (gid == null || gid.isEmpty()) {
                        Log.i(TAG, targetOs + " depot " + depotId + " has no manifest override for branch '"
                                + branch + "'");
                        continue;
                    }
                    try {
                        out.depot = depotId;
                        out.gid = Long.parseUnsignedLong(gid);
                        return out;
                    } catch (NumberFormatException ignored) {}
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "resolveDepot(" + targetOs + ") failed", t);
        }
        return out;
    }

    private void download() {
        try {
            String targetOs = libraryPack == null ? "linux" : libraryPack.os;
            progress("Resolving " + targetOs + " depot...");
            DepotInfo info = resolveDepot(targetOs);
            if (info.depot <= 0) { done("Could not find the " + targetOs + " depot for Project Zomboid."); running = false; return; }
            if (libraryPack != null && info.depot != libraryPack.depot)
                throw new java.io.IOException("Unexpected depot for " + libraryPack.id + ": " + info.depot);

            long gid = manifestId > 0 ? manifestId : info.gid;
            long buildId = manifestId > 0 ? 0 : info.buildId;
            if (knownGood && manifestId <= 0 && libraryPack == null) {
                long[] kg = knownGoodB42();
                if (kg[0] != gid) progress("Steam's newest build " + buildId + " is not tested yet; downloading the tested one.");
                gid = kg[0];
                buildId = kg[1];
            }
            if (gid == 0L) { done("Could not resolve a manifest to download."); running = false; return; }

            int appId = PROJECT_ZOMBOID_APP_ID;
            int depot = info.depot;
            progress("Depot " + depot + ", manifest " + gid + (buildId > 0 ? (", build " + buildId) : ""));

            byte[] depotKey = getDepotKey(depot, appId);
            if (depotKey == null) { done("No depot key (is the game owned on this account?)."); running = false; return; }

            File outDir = new File(getDownloadsDir(),
                    "ProjectZomboid_B" + buildLabel + "_" + (manifestId > 0
                            ? Long.toUnsignedString(manifestId) : buildId > 0 ? Long.toString(buildId) : "latest"));
            if (libraryPack != null) {
                if (!librariesGameDir.isDirectory()) throw new java.io.IOException("Instance no longer exists");
                if (libraryPack == LibraryPack.MACOS) MacosLibraries.recover(librariesGameDir);
                else MultiplayerLibraries.recover(librariesGameDir);
                outDir = new File(librariesGameDir, "." + libraryPack.id + "-download-" + depot + "-" + Long.toUnsignedString(gid));
                if (java.nio.file.Files.isSymbolicLink(outDir.toPath())
                        || !outDir.getCanonicalFile().getParentFile().equals(librariesGameDir.getCanonicalFile()))
                    throw new java.io.IOException("Unsafe library staging directory");
                if (outDir.isDirectory()) {
                    File[] children = outDir.listFiles();
                    if (children == null) throw new java.io.IOException("Cannot inspect library staging directory");
                    for (File child : children)
                        if (java.nio.file.Files.isSymbolicLink(child.toPath()))
                            throw new java.io.IOException("Symlink in library staging directory: " + child.getName());
                }
            }
            if (!outDir.exists() && !outDir.mkdirs()) {
                done("Cannot create download folder: " + outDir + " (grant All-files access?)");
                running = false; return;
            }

            SteamContent content = steamClient.getHandler(SteamContent.class);
            Client cdn = new Client(steamClient);

            CdnServers cdnServers = CdnServers.fetch(content);
            List<Server> servers = cdnServers.list;
            if (servers.isEmpty()) { done("No CDN servers available."); running = false; return; }
            this.cdnServers = cdnServers;

            long requestCode = awaitDeferred(
                    content.getManifestRequestCode(depot, appId, gid, branch, null, GlobalScope.INSTANCE), 30000);

            Map<String, String> tokenCache = new HashMap<>();
            DepotManifest manifest = null;
            Exception lastErr = null;
            int serverIdx = 0;
            for (int i = 0; i < servers.size(); i++) {
                Server s = servers.get(i);
                try {
                    manifest = cdn.downloadManifestFuture(depot, gid, requestCode, s, depotKey, null,
                            cdnTokenFor(content, appId, depot, s, tokenCache)).get(120, TimeUnit.SECONDS);
                    serverIdx = i;
                    break;
                } catch (Exception e) {
                    lastErr = e;
                    Log.w(TAG, "manifest via " + s.getHost() + " failed: " + describe(e));
                }
            }
            if (manifest == null) { done("Manifest download failed: " + describe(lastErr)); running = false; return; }

            List<FileData> files = manifest.getFiles();
            if (libraryPack != null) {
                Map<String, FileData> selected = new java.util.LinkedHashMap<>();
                for (FileData f : files) {
                    String name = outputRelative(f);
                    if (name == null || f.getFlags().contains(EDepotFileFlag.Directory)) continue;
                    if (selected.put(name, f) != null) throw new java.io.IOException("Ambiguous depot basename: " + name);
                }
                if (!selected.keySet().equals(libraryPack.names))
                    throw new java.io.IOException("Missing " + libraryPack.id + " libraries; found " + selected.keySet());
                files = new java.util.ArrayList<>(selected.values());
            }
            long totalBytes = 0;
            for (FileData f : files) {
                if (!f.getFlags().contains(EDepotFileFlag.Directory)) totalBytes += f.getTotalSize();
            }
            progress("Manifest OK: " + files.size() + " files, " + (totalBytes / (1024 * 1024)) + " MB. Downloading...");

            // Resume: skip files already fully downloaded in a previous run of this same build.
            File doneListFile = new File(outDir, ".zomdroid_complete_" + depot + "_" + Long.toUnsignedString(gid));
            java.util.Set<String> doneSet = loadDoneSet(doneListFile);
            if (!doneSet.isEmpty()) progress("Resuming — " + doneSet.size() + " files already downloaded.");

            // Files are downloaded by a small pool rather than one at a time. The single-threaded loop
            // this replaces spent nearly all its wall clock waiting on CDN round-trips, not on disk or
            // CPU, so a handful of files in flight multiplies throughput without touching the reason
            // the manual pipeline exists: peak memory stays at one chunk buffer per worker (~1 MB
            // each) instead of JavaSteam's DepotDownloader buffering the whole depot.
            //
            // A free worker first takes a CHUNK of a file already started, and only with none left
            // opens the next file: most of the bytes sit in a few big files, which one worker per
            // file fetched over a single connection (ValDroid, 4 GB in 10 minutes, 2026-10-29). Few
            // files are open at a time for the same reason. Resume stays per file - a name reaches
            // .zomdroid_complete only after that whole file is written.
            final int workers = MAX_WORKERS;
            final java.util.concurrent.atomic.AtomicLong doneBytes =
                    new java.util.concurrent.atomic.AtomicLong(0);
            final java.util.concurrent.atomic.AtomicInteger serverCursor =
                    new java.util.concurrent.atomic.AtomicInteger(serverIdx);
            final java.util.concurrent.atomic.AtomicInteger lastPct =
                    new java.util.concurrent.atomic.AtomicInteger(-1);
            final java.util.concurrent.atomic.AtomicLong lastEmit =
                    new java.util.concurrent.atomic.AtomicLong(0);
            final java.util.concurrent.atomic.AtomicReference<Throwable> firstError =
                    new java.util.concurrent.atomic.AtomicReference<>();

            final List<FileData> pending = new java.util.ArrayList<>();
            for (FileData f : files) {
                String rel = outputRelative(f);
                if (rel == null) continue;
                File outFile = new File(outDir, rel);
                if (f.getFlags().contains(EDepotFileFlag.Directory)) { outFile.mkdirs(); continue; }
                // Already complete on a previous run -> skip (count toward progress).
                if (doneSet.contains(rel) && outFile.isFile() && outFile.length() == f.getTotalSize()
                        && (libraryPack == null || matchesManifestHash(outFile, f))) {
                    doneBytes.addAndGet(f.getTotalSize());
                    continue;
                }
                pending.add(f);
            }

            final long fTotalBytes = totalBytes;
            final int fDepot = depot;
            final byte[] fDepotKey = depotKey;
            final List<Server> fServers = servers;
            final Client fCdn = cdn;
            final SteamContent fContent = content;
            final Map<String, String> fTokenCache = tokenCache;
            final File fOutDir = outDir;
            final File fDoneListFile = doneListFile;

            final java.util.concurrent.ConcurrentLinkedQueue<FileData> queue =
                    new java.util.concurrent.ConcurrentLinkedQueue<>(pending);
            final java.util.concurrent.ConcurrentLinkedQueue<ChunkJob> chunks =
                    new java.util.concurrent.ConcurrentLinkedQueue<>();
            final java.util.Set<OpenFile> open = java.util.concurrent.ConcurrentHashMap.newKeySet();
            final java.util.concurrent.atomic.AtomicInteger opening =
                    new java.util.concurrent.atomic.AtomicInteger(0);
            final java.util.concurrent.CountDownLatch latch =
                    new java.util.concurrent.CountDownLatch(workers);
            final List<Thread> pool = new java.util.ArrayList<>(workers);

            for (int w = 0; w < workers; w++) {
                Thread t = new Thread(() -> {
                    try {
                        while (running && firstError.get() == null) {
                            ChunkJob job = chunks.poll();
                            if (job != null) {
                                downloadChunk(job, open, fDoneListFile, fCdn, fContent, fServers,
                                        fDepot, fDepotKey, fTokenCache, serverCursor,
                                        doneBytes, fTotalBytes, lastPct, lastEmit);
                                continue;
                            }
                            // Counted before the poll: a file being opened still brings chunks, and
                            // a worker leaving now would leave a big last file to fewer connections.
                            opening.incrementAndGet();
                            FileData f = queue.poll();
                            if (f != null) {
                                try {
                                    openFile(f, fOutDir, fDoneListFile, chunks, open, doneBytes,
                                            fTotalBytes, lastPct, lastEmit);
                                } finally {
                                    opening.decrementAndGet();
                                }
                                continue;
                            }
                            if (opening.decrementAndGet() == 0 && chunks.isEmpty()) return;
                            Thread.sleep(20);
                        }
                    } catch (InterruptedException cancelled) {
                        // The running flag says so.
                    } catch (Throwable e) {
                        firstError.compareAndSet(null, e);
                    } finally {
                        latch.countDown();
                    }
                }, "zd-game-dl-" + w);
                t.setDaemon(true);
                pool.add(t);
                t.start();
            }

            try {
                latch.await();
            } catch (InterruptedException cancelled) {
                // cancel() interrupts the download thread; the workers see running=false and unwind
                // on their own. Interrupt them too so anyone parked in a backoff sleep leaves now
                // instead of after its remaining 10 seconds.
                running = false;
                for (Thread t : pool) t.interrupt();
                // Do not release the download UI/resume directory while workers still write it.
                boolean drained = false;
                while (!drained) {
                    try { latch.await(); drained = true; }
                    catch (InterruptedException ignored) { /* cancellation is already recorded */ }
                }
                for (OpenFile o : open) o.close();
                done("Download cancelled.");
                return;
            }
            for (OpenFile o : open) o.close();   // what a failure or a cancel left half written

            if (!running) { done("Aborted."); return; }
            Throwable workerError = firstError.get();
            if (workerError != null) throw workerError;

            org.json.JSONObject metadata = new org.json.JSONObject();
            // A manually pinned GID is not an app build ID.
            metadata.put("appBuildId", manifestId > 0 ? 0 : buildId);
            metadata.put("depotId", depot);
            metadata.put("manifestGid", Long.toUnsignedString(gid));
            metadata.put("branch", branch);
            if (libraryPack != null) {
                org.json.JSONObject entries = new org.json.JSONObject();
                for (FileData f : files) {
                    File file = new File(fOutDir, outputRelative(f));
                    if (file.length() != f.getTotalSize() || !matchesManifestHash(file, f))
                        throw new java.io.IOException("Verification failed: " + file.getName());
                    if (libraryPack == LibraryPack.B41_MULTIPLAYER) MultiplayerLibraries.verifyArm64(file);
                    org.json.JSONObject entry = new org.json.JSONObject();
                    entry.put("size", file.length());
                    entry.put("sha256", MacosLibraries.hash(file, "SHA-256"));
                    entries.put(file.getName(), entry);
                }
                metadata.put("files", entries);
                metadata.put("pack", libraryPack.id);
                java.nio.file.Files.write(new File(fOutDir, libraryPack.metadataName).toPath(), metadata.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                if (!running) { done("Download cancelled."); return; }
                archiveLibraries(fOutDir, manifestId > 0
                        ? "manifest" + Long.toUnsignedString(gid) : "build" + info.buildId);
                if (libraryPack == LibraryPack.MACOS) {
                    MacosLibraries.publish(librariesGameDir, fOutDir);
                    // A download is the player's request to use what it installed (no switch above
                    // the libraries since 2026-09-16).
                    if (librariesInstanceName != null)
                        new com.zomdroid.game.InstanceSettings(librariesInstanceName)
                                .enableMacosModules(MacosLibraries.installed(librariesGameDir));
                } else {
                    MultiplayerLibraries.publish(librariesGameDir, fOutDir);
                }
                done(libraryPack.id + " libraries installed, manifest " + Long.toUnsignedString(gid));
            } else {
                java.nio.file.Files.write(new File(fOutDir, MacosLibraries.LINUX_METADATA).toPath(), metadata.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                if (listener != null) listener.onGameDownloaded(fOutDir);
                done("Game downloaded to " + fOutDir.getAbsolutePath());
            }
        } catch (Throwable t) {
            if (!running) {
                done("Download cancelled.");
            } else {
                Log.e(TAG, "download crashed", t);
                done("download error: " + describe(t));
            }
        } finally {
            running = false;
            try { steamUser.logOff(); } catch (Throwable ignored) {}
        }
    }

    private byte[] getDepotKey(int depot, int appId) {
        try {
            SteamApps apps = steamClient.getHandler(SteamApps.class);
            DepotKeyCallback dk = apps.getDepotDecryptionKey(depot, appId).toFuture().get(30, TimeUnit.SECONDS);
            if (dk.getResult() == EResult.OK && dk.getDepotKey() != null && dk.getDepotKey().length == 32) {
                return dk.getDepotKey();
            }
            Log.w(TAG, "depot key result=" + dk.getResult());
        } catch (Throwable t) {
            Log.e(TAG, "getDepotKey failed", t);
        }
        return null;
    }

    /** A file being written: open until its last chunk is in, so only a few are open at a time. */
    private static final class OpenFile {
        final FileData data;
        final File file;
        final String rel;
        final RandomAccessFile raf;
        final java.util.concurrent.atomic.AtomicInteger chunksLeft;

        OpenFile(FileData data, File file, String rel, RandomAccessFile raf, int chunks) {
            this.data = data;
            this.file = file;
            this.rel = rel;
            this.raf = raf;
            this.chunksLeft = new java.util.concurrent.atomic.AtomicInteger(chunks);
        }

        void close() {
            try { raf.close(); } catch (Exception ignored) { }
        }
    }

    private static final class ChunkJob {
        final OpenFile file;
        final ChunkData chunk;

        ChunkJob(OpenFile file, ChunkData chunk) {
            this.file = file;
            this.chunk = chunk;
        }
    }

    /** Keeps the file if the phone already has this version of it, otherwise queues its chunks. */
    private void openFile(FileData f, File outDir, File doneListFile,
                          java.util.Queue<ChunkJob> chunks, java.util.Set<OpenFile> open,
                          java.util.concurrent.atomic.AtomicLong doneBytes, long totalBytes,
                          java.util.concurrent.atomic.AtomicInteger lastPct,
                          java.util.concurrent.atomic.AtomicLong lastEmit) throws Exception {
        String rel = outputRelative(f);
        if (rel == null) return;
        File outFile = new File(outDir, rel);
        File parent = outFile.getParentFile();
        if (parent != null) parent.mkdirs();

        if (sameFile(outFile, f)) {
            appendDone(doneListFile, rel);
            emitProgress(doneBytes.addAndGet(f.getTotalSize()), totalBytes, lastPct, lastEmit);
            return;
        }
        RandomAccessFile raf = new RandomAccessFile(outFile, "rw");
        raf.setLength(f.getTotalSize());
        List<ChunkData> list = f.getChunks();
        if (list.isEmpty()) {
            try { raf.close(); } catch (Exception ignored) { }
            appendDone(doneListFile, rel);
            return;
        }
        OpenFile o = new OpenFile(f, outFile, rel, raf, list.size());
        open.add(o);
        for (ChunkData c : list) chunks.add(new ChunkJob(o, c));
    }

    /** Whether the file on the phone is the manifest's: same size, same SHA-1. */
    private boolean sameFile(File file, FileData f) {
        byte[] want = f.getFileHash();
        if (want == null || want.length == 0 || f.getTotalSize() == 0
                || !file.isFile() || file.length() != f.getTotalSize()) return false;
        try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
            java.security.MessageDigest sha1 = java.security.MessageDigest.getInstance("SHA-1");
            byte[] buf = new byte[256 * 1024];
            for (int n; (n = in.read(buf)) > 0; ) {
                if (!running) return false;
                sha1.update(buf, 0, n);
            }
            return java.util.Arrays.equals(sha1.digest(), want);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * One chunk, written at its offset. Runs on a pool thread; everything shared with the other
     * workers is passed in as an atomic or guarded internally.
     */
    private void downloadChunk(ChunkJob job, java.util.Set<OpenFile> open, File doneListFile,
                               Client cdn, SteamContent content, List<Server> servers,
                               int depot, byte[] depotKey, Map<String, String> tokenCache,
                               java.util.concurrent.atomic.AtomicInteger serverCursor,
                               java.util.concurrent.atomic.AtomicLong doneBytes, long totalBytes,
                               java.util.concurrent.atomic.AtomicInteger lastPct,
                               java.util.concurrent.atomic.AtomicLong lastEmit) throws Exception {
        ChunkData chunk = job.chunk;
        byte[] dest = new byte[Math.max(chunk.getCompressedLength(), chunk.getUncompressedLength())];
        int written = -1;
        Exception chunkErr = null;
        // Steam CDN edge nodes routinely 503/timeout under load. Retry patiently with
        // exponential backoff + server rotation instead of aborting the whole download.
        final int maxTries = 30;
        for (int t = 0; t < maxTries && written < 0; t++) {
            if (!running) return;
            // Round-robin, not sticky: the single-threaded version stayed on one healthy
            // server and only moved after a failure, which with several workers would point
            // all of them at the same edge node - the very thing that makes those nodes
            // start returning 503. Advancing per attempt spreads the load and also lands a
            // retry somewhere else by construction.
            Server s = servers.get(Math.floorMod(serverCursor.getAndIncrement(), servers.size()));
            try {
                written = cdn.downloadDepotChunkFuture(depot, chunk, s, dest, depotKey, null,
                        cdnTokenFor(content, PROJECT_ZOMBOID_APP_ID, depot, s, tokenCache))
                        .get(120, TimeUnit.SECONDS);
            } catch (Exception e) {
                chunkErr = e;
                Log.w(TAG, "chunk via " + s.getHost() + " failed (try " + (t + 1) + "/" + maxTries + "): " + describe(e));
                long now = System.currentTimeMillis();
                long prev = lastEmit.get();
                if (now - prev > 1500 && lastEmit.compareAndSet(prev, now) && listener != null) {
                    listener.onProgress("Steam CDN busy — retrying… ("
                            + (doneBytes.get() / (1024 * 1024)) + " / " + (totalBytes / (1024 * 1024)) + " MB)");
                }
                // Ten failures in a row on this chunk: the servers near the player may all
                // be refusing (503 for hours from every Frankfurt node, 2026-10-23) - add
                // other regions once for the whole download (CdnServers.widen).
                CdnServers pool = cdnServers;
                if (t == 9 && pool != null && pool.widen() && listener != null) {
                    listener.onProgress("Steam servers near you are busy - trying other regions...");
                }
                long backoff = Math.min(10000L, 500L * (1L << Math.min(t, 4))); // 0.5..10s
                try { Thread.sleep(backoff); } catch (InterruptedException ignored) { return; }
            }
        }
        if (written < 0) throw chunkErr != null ? chunkErr : new java.io.IOException("chunk download failed");
        // Positional: other workers write other chunks of this file at the same time.
        java.nio.ByteBuffer buf = java.nio.ByteBuffer.wrap(dest, 0, written);
        long pos = chunk.getOffset();
        while (buf.hasRemaining()) pos += job.file.raf.getChannel().write(buf, pos);
        emitProgress(doneBytes.addAndGet(written), totalBytes, lastPct, lastEmit);

        if (job.file.chunksLeft.decrementAndGet() == 0) {
            job.file.close();
            open.remove(job.file);
            // Only reached when every chunk landed, so a half-written file is never marked complete.
            if (running) {
                if (libraryPack != null && !matchesManifestHash(job.file.file, job.file.data))
                    throw new java.io.IOException("File hash mismatch: " + job.file.rel);
                appendDone(doneListFile, job.file.rel);
            }
        }
    }

    private void emitProgress(long total, long totalBytes,
                              java.util.concurrent.atomic.AtomicInteger lastPct,
                              java.util.concurrent.atomic.AtomicLong lastEmit) {
        long now = System.currentTimeMillis();
        int pct = totalBytes > 0 ? (int) (total * 100 / totalBytes) : 0;
        long prev = lastEmit.get();
        if (pct != lastPct.get() && now - prev > 500 && lastEmit.compareAndSet(prev, now)) {
            lastPct.set(pct);
            progress(pct + "%  (" + (total / (1024 * 1024)) + " / " + (totalBytes / (1024 * 1024)) + " MB)");
            if (listener != null) listener.onPercent(pct);
        }
    }

    private static boolean matchesManifestHash(File file, FileData data) throws Exception {
        StringBuilder expected = new StringBuilder();
        for (byte b : data.getFileHash()) expected.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        return expected.toString().equals(MacosLibraries.hash(file, "SHA-1"));
    }

    private String cdnTokenFor(SteamContent content, int appId, int depot, Server s, Map<String, String> cache) {
        String host = s.getHost() != null ? s.getHost() : s.getVHost();
        if (host == null) return null;
        // Guarded rather than a ConcurrentHashMap because a null token is a real cached answer and
        // that map forbids null values. Holding the lock across the fetch is deliberate: the workers
        // all want the same host's token at the same moment, and one request beats six identical ones.
        synchronized (cache) {
            if (cache.containsKey(host)) return cache.get(host);
            String token = null;
            try {
                CDNAuthToken tok = awaitDeferred(content.getCDNAuthToken(appId, depot, host, GlobalScope.INSTANCE), 15000);
                if (tok != null && tok.getResult() == EResult.OK) token = tok.getToken();
            } catch (Throwable ignored) {}
            cache.put(host, token);
            return token;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T awaitDeferred(Deferred<T> d, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (!d.isCompleted()) {
            if (System.currentTimeMillis() > deadline) throw new TimeoutException("deferred timed out");
            Thread.sleep(40);
        }
        return (T) d.getCompleted();
    }

    /** Reads the set of already-completed relative file paths from the resume marker. */
    private static java.util.Set<String> loadDoneSet(File f) {
        java.util.Set<String> s = new java.util.HashSet<>();
        if (f == null || !f.isFile()) return s;
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty()) s.add(line);
            }
        } catch (Exception ignored) {}
        return s;
    }

    /** Appends one completed relative path to the resume marker (flushed immediately). */
    // synchronized: several download workers finish files at once and all append to this one list.
    private static synchronized void appendDone(File f, String rel) {
        try (FileWriter w = new FileWriter(f, true)) {
            w.write(rel);
            w.write('\n');
        } catch (Exception ignored) {}
    }

    private static String sanitizeRel(String name) {
        if (name == null) return null;
        String rel = name.replace('\\', '/');
        while (rel.startsWith("/")) rel = rel.substring(1);
        if (rel.isEmpty() || rel.contains("../")) return null;
        return rel;
    }

    private static String describe(Throwable t) {
        if (t == null) return "null";
        StringBuilder sb = new StringBuilder(t.getClass().getSimpleName());
        if (t.getMessage() != null) sb.append(": ").append(t.getMessage());
        Throwable c = t.getCause();
        if (c != null && c != t) {
            sb.append("  <- ").append(c.getClass().getSimpleName());
            if (c.getMessage() != null) sb.append(": ").append(c.getMessage());
        }
        return sb.toString();
    }

    /** Approves via Steam Mobile push when possible; otherwise asks the UI for a Steam Guard code. */
    private class PushAuthenticator implements IAuthenticator {
        @Override
        public CompletableFuture<Boolean> acceptDeviceConfirmation() {
            return CompletableFuture.completedFuture(Boolean.TRUE);
        }
        @Override
        public CompletableFuture<String> getDeviceCode(boolean previousCodeWasIncorrect) {
            return listener != null
                    ? listener.requestSteamGuardCode(previousCodeWasIncorrect, null)
                    : CompletableFuture.completedFuture("");
        }
        @Override
        public CompletableFuture<String> getEmailCode(String email, boolean previousCodeWasIncorrect) {
            return listener != null
                    ? listener.requestSteamGuardCode(previousCodeWasIncorrect, email)
                    : CompletableFuture.completedFuture("");
        }
    }
}
