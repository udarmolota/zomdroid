/*
 * SPDX-License-Identifier: MIT
 *
 * Anonymous Steam Workshop mod downloader — original mechanism by udarmolota.
 * Copyright (c) 2026 udarmolota
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software
 * and associated documentation files (the "Software"), to deal in the Software without restriction,
 * including without limitation the rights to use, copy, modify, merge, publish, distribute,
 * sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following condition: the above copyright notice and this
 * permission notice shall be included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT
 * NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
 * DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package com.zomdroid.steam;

import android.util.Log;

import com.zomdroid.AppStorage;
import com.zomdroid.ZipUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import in.dragonbra.javasteam.enums.EDepotFileFlag;
import in.dragonbra.javasteam.enums.EResult;
import in.dragonbra.javasteam.steam.cdn.Client;
import in.dragonbra.javasteam.steam.cdn.Server;
import in.dragonbra.javasteam.steam.handlers.steamapps.PICSRequest;
import in.dragonbra.javasteam.steam.handlers.steamapps.PICSProductInfo;
import in.dragonbra.javasteam.steam.handlers.steamapps.SteamApps;
import in.dragonbra.javasteam.steam.handlers.steamapps.callback.DepotKeyCallback;
import in.dragonbra.javasteam.steam.handlers.steamapps.callback.PICSProductInfoCallback;
import in.dragonbra.javasteam.steam.handlers.steamapps.callback.PICSTokensCallback;
import in.dragonbra.javasteam.steam.handlers.steamcontent.CDNAuthToken;
import in.dragonbra.javasteam.steam.handlers.steamcontent.SteamContent;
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
import in.dragonbra.javasteam.util.log.DefaultLogListener;
import in.dragonbra.javasteam.util.log.LogManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import kotlinx.coroutines.Deferred;
import kotlinx.coroutines.GlobalScope;

/**
 * ANONYMOUS in-app Workshop mod downloader (no Steam login), ported to Zomdroid. An anonymous account
 * CAN obtain the workshop depot key for public items.
 *
 * App-agnostic: reads the mod's owning game from the item (GetPublishedFileDetails → consumer_app_id),
 * so it downloads any public Workshop item. Items requiring ownership return EResult != OK on the depot
 * key and are skipped.
 *
 * Manual SteamPipe download (resolve workshop depot via PICS → depot key → CDN server → manifest request
 * code → download/decrypt manifest → download/decrypt/decompress each chunk), reusing JavaSteam's CDN
 * {@link Client} + crypto. (DepotDownloader's high-level processPublishedFile has a file-type-gate bug
 * that skips Community items, hence the manual path.)
 *
 * Output: each item packed into Downloads/zomdroid/&lt;Mod Title&gt;_&lt;id&gt;.zip.
 * Run on a background thread.
 */
public class SteamModDownloader implements Runnable, Cancellable {

    private static final String TAG = "Zomdroid/AnonMod";

    public interface Listener {
        void onProgress(String message);
        default void onPercent(int percent) {}
        void onDone(String message);
        /** An item's zip is finished in Downloads. */
        default void onModZip(long workshopId, File zip) {}
    }

    private static final class PubInfo {
        int consumerAppId;
        long hcontentFile;
        String title = "(workshop item)";
        boolean ok;
    }

    private final List<Long> workshopIds;
    private final Listener listener;

    private SteamClient steamClient;
    private CallbackManager manager;
    private SteamUser steamUser;
    private volatile boolean running;
    private volatile boolean started;       // anonymous logon succeeded → real work began
    private int connectAttempts = 0;
    /** Reconnects after the connection dropped while the download was already running. */
    private int reconnects = 0;
    private static final int MAX_RECONNECTS = 10;
    private static final int MAX_CONNECT_ATTEMPTS = 10;
    private volatile String lastTitle;
    private volatile long lastManifest;
    private volatile Thread workerThread;   // the thread running downloadAll()
    private volatile boolean finished;      // ensure done() fires once

    public SteamModDownloader(List<Long> workshopIds, Listener listener) {
        this.workshopIds = workshopIds;
        this.listener = listener;
    }

    /**
     * Workshop IDs from what the player typed: numbers, or links (…/filedetails/?id=NUMBER, with
     * or without more parameters) to mods or collections, separated by spaces or commas. A
     * collection stays one ID here; {@link #expandCollections} unfolds it once Steam is reached.
     */
    public static List<Long> parseWorkshopIds(String text) {
        List<Long> ids = new java.util.ArrayList<>();
        if (text == null) return ids;
        java.util.regex.Pattern link = java.util.regex.Pattern.compile("[?&]id=(\\d+)");
        for (String tok : text.trim().split("[\\s,]+")) {
            if (tok.isEmpty()) continue;
            java.util.regex.Matcher m = link.matcher(tok);
            String number = m.find() ? m.group(1) : tok;
            try {
                long id = Long.parseLong(number);
                if (!ids.contains(id)) ids.add(id);
            } catch (NumberFormatException ignored) { /* not a number or a link */ }
        }
        return ids;
    }

    @Override
    public void cancel() {
        running = false;
        Thread w = workerThread;
        if (w != null) w.interrupt();
    }

    private void progress(String m) { Log.i(TAG, m); if (listener != null) listener.onProgress(m); }
    private void done(String m)     {
        if (finished) return;
        finished = true;
        Log.i(TAG, "DONE: " + m);
        if (listener != null) listener.onDone(m);
    }
    private void percent(int p)     { if (listener != null) listener.onPercent(p); }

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
            running = true;
            progress("Connecting to Steam (anonymous)...");
            steamClient.connect();
            while (running) manager.runWaitCallbacks(1000L);
            Log.i(TAG, "Anon downloader loop ended");
            // Safety net: if the loop ended without any terminal result (e.g. disconnect before
            // logon), still fire done() so the UI leaves the "downloading" state and the
            // keep-alive service is stopped — otherwise the screen looks frozen.
            if (!finished) done("Stopped before finishing — please try again.");
        } catch (Throwable t) {
            if (running) {
                Log.e(TAG, "SteamModDownloader crashed", t);
                done("crash: " + t);
            } else {
                Log.i(TAG, "Callback loop stopped: " + t);
                if (!finished) done("Stopped.");
            }
        }
    }

    private void onConnected(ConnectedCallback cb) {
        progress("Connected. Logging on anonymously (no account)...");
        steamUser.logOnAnonymous();
    }

    private void onDisconnected(DisconnectedCallback cb) {
        if (!running) return;
        // Steam often drops the first connect attempts before logon — five was not enough, four or
        // five drops in a row happen on an ordinary home connection, so the whole download used to
        // die on a run of them (2026-09-27).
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
            running = false;
            return;
        }
        // Already downloading: sign in again and carry on instead of dropping the whole list
        // (2026-12-10: the WebSocket connection servers drop a session now and then).
        if (cb.isUserInitiated() || reconnects >= MAX_RECONNECTS) {
            progress("Disconnected.");
            running = false;
            return;
        }
        reconnects++;
        progress("Connection to Steam lost — reconnecting (" + reconnects + "/" + MAX_RECONNECTS + ")...");
        try { Thread.sleep(2000L); } catch (InterruptedException ignored) {}
        if (!running) return;
        steamClient.connect();
    }

    private void onLoggedOn(LoggedOnCallback cb) {
        if (cb.getResult() != EResult.OK) {
            done("Anonymous logon failed: " + cb.getResult());
            running = false;
            return;
        }
        if (started) { progress("Reconnected to Steam."); return; }
        started = true;
        workerThread = new Thread(this::downloadAll, "zd-anon-mod-dl");
        workerThread.start();
    }

    private void downloadAll() {
        File downloadsDir = SteamGameDownloader.getDownloadsDir();
        File tmpRoot = new File(AppStorage.requireSingleton().getCachePath(), "anon_mod_work");
        Client cdn = new Client(steamClient);
        int ok = 0, skipped = 0;
        try {
            if (!downloadsDir.exists() && !downloadsDir.mkdirs()) {
                done("Cannot create downloads folder: " + downloadsDir + " (grant All-files access?)");
                return;
            }
            // Two passes (from RimDroid): an item that fails - a CDN node answering 503 for one
            // chunk, a dropped connection - is tried once more after the others, so one bad moment
            // does not cost a whole collection. Finished zips are kept either way.
            List<Long> failed = new java.util.ArrayList<>();
            for (Long id : expandCollections(workshopIds)) {
                if (!running) { progress("Aborted (disconnected)."); break; }
                if (downloadItem(cdn, id, tmpRoot, downloadsDir)) ok++; else failed.add(id);
            }
            if (running && !failed.isEmpty()) {
                progress("=== Retrying " + failed.size() + " item(s) that failed ===");
                for (Long id : failed) {
                    if (!running) { progress("Aborted (disconnected)."); break; }
                    if (downloadItem(cdn, id, tmpRoot, downloadsDir)) ok++; else skipped++;
                }
            } else {
                skipped += running ? 0 : failed.size();
            }
            done("Mods done: " + ok + " downloaded, " + skipped + " skipped. Saved to " + downloadsDir);
        } catch (Throwable t) {
            Log.e(TAG, "downloadAll crashed", t);
            done("error: " + describe(t));
        } finally {
            running = false;
            try { steamUser.logOff(); } catch (Throwable ignored) {}
        }
    }

    /**
     * Collections among the IDs become their mods, in the collection's order (Steam's public
     * GetCollectionDetails: no login, no key). Ported from RimDroid. A mod ID comes back unchanged;
     * a mod listed twice, once. A collection that cannot be read stays as it is and fails like any
     * other item.
     */
    private List<Long> expandCollections(List<Long> ids) {
        List<Long> out = new java.util.ArrayList<>();
        for (Long id : ids) {
            List<Long> children;
            try {
                children = collectionChildren(id);
            } catch (Exception e) {
                Log.w(TAG, "collection check for " + id + " failed: " + describe(e));
                children = Collections.emptyList();
            }
            if (children.isEmpty()) {
                if (!out.contains(id)) out.add(id);
                continue;
            }
            String title;
            try { title = resolvePublishedFile(id).title; } catch (Exception e) { title = "(collection)"; }
            progress("Collection '" + title + "' (" + id + "): " + children.size() + " mods");
            // The mods by number and name, as the log shows them when typed in by hand.
            Map<Long, String> titles = resolveTitles(children);
            int n = 0;
            for (Long child : children) {
                n++;
                String name = titles.get(child);
                progress("  " + n + ". " + child + (name != null ? " — " + name : ""));
                if (!out.contains(child)) out.add(child);
            }
        }
        return out;
    }

    /** Titles for many items in one request (GetPublishedFileDetails takes a list); missing on failure. */
    private static Map<Long, String> resolveTitles(List<Long> ids) {
        Map<Long, String> titles = new HashMap<>();
        if (ids.isEmpty()) return titles;
        try {
            StringBuilder body = new StringBuilder("itemcount=" + ids.size());
            for (int i = 0; i < ids.size(); i++) body.append("&publishedfileids%5B").append(i).append("%5D=").append(ids.get(i));
            JSONObject resp = new JSONObject(post(
                    "https://api.steampowered.com/ISteamRemoteStorage/GetPublishedFileDetails/v1/",
                    body.toString())).optJSONObject("response");
            JSONArray arr = resp != null ? resp.optJSONArray("publishedfiledetails") : null;
            for (int i = 0; arr != null && i < arr.length(); i++) {
                JSONObject d = arr.getJSONObject(i);
                if (d.optInt("result", 0) != 1) continue;
                try {
                    titles.put(Long.parseLong(d.optString("publishedfileid", "")), d.optString("title", ""));
                } catch (NumberFormatException ignored) {}
            }
        } catch (Exception e) {
            Log.w(TAG, "titles: " + describe(e));
        }
        return titles;
    }

    /** One item into its zip in {@code downloadsDir}; false when nothing usable came of it. */
    private boolean downloadItem(Client cdn, long id, File tmpRoot, File downloadsDir) {
        progress("=== Workshop item " + id + " (anonymous) ===");
        File work = new File(tmpRoot, String.valueOf(id));
        deleteRecursive(work);
        if (!work.mkdirs()) { progress("✗ " + id + ": cannot create work dir"); return false; }
        boolean ok = false;
        try {
            if (downloadOne(cdn, id, work) && hasContent(work)) {
                File zip = new File(downloadsDir, sanitizeFileName(lastTitle) + "_" + id + ".zip");
                try (FileOutputStream fos = new FileOutputStream(zip)) {
                    // The item and its version, for the update check once the mod is installed.
                    ZipUtils.zipDirectoryToStream(work, fos,
                            com.zomdroid.mods.ModUpdates.zipCommentFor(id, lastManifest));
                }
                progress("✓ " + id + " → " + zip.getAbsolutePath());
                listener.onModZip(id, zip);
                ok = true;
            } else {
                progress("✗ " + id + " — nothing usable downloaded "
                        + "(items that require game ownership can't be downloaded anonymously).");
            }
        } catch (Throwable t) {
            Log.e(TAG, "item " + id + " failed", t);
            progress("✗ " + id + " — " + describe(t));
        }
        deleteRecursive(work);
        return ok;
    }

    /** The mods of a collection in order, or an empty list for anything that is not a collection. */
    private static List<Long> collectionChildren(long id) throws Exception {
        List<Long> children = new java.util.ArrayList<>();
        JSONObject resp = new JSONObject(post(
                "https://api.steampowered.com/ISteamRemoteStorage/GetCollectionDetails/v1/",
                "collectioncount=1&publishedfileids%5B0%5D=" + id)).optJSONObject("response");
        JSONArray details = resp != null ? resp.optJSONArray("collectiondetails") : null;
        if (details == null || details.length() == 0) return children;
        JSONObject d = details.getJSONObject(0);
        if (d.optInt("result", 0) != 1) return children;
        JSONArray arr = d.optJSONArray("children");
        if (arr == null) return children;
        // sortorder is the author's order; the array normally comes that way, but make sure.
        java.util.TreeMap<Integer, Long> ordered = new java.util.TreeMap<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject ch = arr.getJSONObject(i);
            if (ch.optInt("filetype", 0) != 0) continue;   // 0 = an item; a nested collection is skipped
            try {
                ordered.put(ch.optInt("sortorder", i), Long.parseLong(ch.optString("publishedfileid", "")));
            } catch (NumberFormatException ignored) {}
        }
        children.addAll(ordered.values());
        return children;
    }

    /** A form POST to the Steam Web API; the response body (also on an error status). */
    private static String post(String address, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        try {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            try (OutputStream os = c.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (in != null) {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
            }
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    private boolean downloadOne(Client cdn, long id, File work) throws Exception {
        PubInfo info = resolvePublishedFile(id);
        lastTitle = info.title;
        lastManifest = info.hcontentFile;
        if (!info.ok || info.consumerAppId <= 0 || info.hcontentFile == 0) {
            progress("✗ " + id + ": not found / no content manifest.");
            return false;
        }
        int appId = info.consumerAppId;
        progress("item '" + info.title + "' → app " + appId + ", manifest " + info.hcontentFile);

        int depot = resolveWorkshopDepot(appId);
        if (depot <= 0) { progress("✗ could not resolve workshop depot for app " + appId); return false; }

        byte[] depotKey = getDepotKey(depot, appId);
        if (depotKey == null) {
            progress("✗ no depot key (item likely needs game ownership).");
            return false;
        }

        SteamContent content = steamClient.getHandler(SteamContent.class);
        CdnServers cdnServers = CdnServers.fetch(content);
        List<Server> servers = cdnServers.list;
        if (servers.isEmpty()) { progress("✗ no CDN servers"); return false; }
        this.cdnServers = cdnServers;

        long requestCode = awaitDeferred(
                content.getManifestRequestCode(depot, appId, info.hcontentFile, "public", null,
                        GlobalScope.INSTANCE), 30000);

        DepotManifest manifest = null;
        Exception lastErr = null;
        Map<String, String> tokenCache = new java.util.concurrent.ConcurrentHashMap<>();
        int firstGood = -1;
        for (int i = 0; i < servers.size(); i++) {
            Server s = servers.get(i);
            try {
                manifest = cdn.downloadManifestFuture(depot, info.hcontentFile, requestCode, s,
                        depotKey, null, cdnTokenFor(content, appId, depot, s, tokenCache))
                        .get(90, TimeUnit.SECONDS);
                firstGood = i;
                break;
            } catch (Exception e) {
                lastErr = e;
                Log.w(TAG, "manifest via " + s.getHost() + " failed: " + describe(e));
            }
        }
        if (manifest == null) {
            progress("✗ manifest download failed: " + describe(lastErr));
            return false;
        }

        List<FileData> files = manifest.getFiles();
        long totalBytes = 0;
        for (FileData f : files) {
            if (!f.getFlags().contains(EDepotFileFlag.Directory)) totalBytes += f.getTotalSize();
        }
        progress("manifest OK: " + files.size() + " entries, "
                + (totalBytes / (1024 * 1024)) + " MB — downloading...");

        // Chunks in parallel, PARALLEL_CHUNKS at a time from any file, as DepotDownloader and
        // RimDroid do. The wall clock here is CDN round-trips, not disk or CPU; the old pool went by
        // FILE (2-4 workers), so a mod of a few big files - texture packs, sound banks - fetched one
        // chunk at a time per file. Every file is sized up front; each chunk then opens its own
        // RandomAccessFile and writes its own range, so threads never share a handle or a byte.
        // Peak memory stays at one chunk buffer per worker.
        final int workers = PARALLEL_CHUNKS;
        final java.util.concurrent.atomic.AtomicInteger serverCursor =
                new java.util.concurrent.atomic.AtomicInteger(Math.max(firstGood, 0));
        final java.util.concurrent.atomic.AtomicLong doneBytes = new java.util.concurrent.atomic.AtomicLong(0);
        final java.util.concurrent.atomic.AtomicInteger lastPct = new java.util.concurrent.atomic.AtomicInteger(-1);
        final java.util.concurrent.atomic.AtomicReference<Throwable> firstError =
                new java.util.concurrent.atomic.AtomicReference<>();

        final List<ChunkJob> jobs = new java.util.ArrayList<>();
        for (FileData f : files) {
            String rel = sanitizeRel(f.getFileName());
            if (rel == null) continue;
            File out = new File(work, rel);
            if (f.getFlags().contains(EDepotFileFlag.Directory)) {
                //noinspection ResultOfMethodCallIgnored
                out.mkdirs();
                continue;
            }
            File parent = out.getParentFile();
            if (parent != null) //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            try (RandomAccessFile raf = new RandomAccessFile(out, "rw")) {
                raf.setLength(Math.max(f.getTotalSize(), 0));
            }
            for (ChunkData chunk : f.getChunks()) jobs.add(new ChunkJob(out, chunk));
        }

        final long fTotalBytes = totalBytes;
        final int fDepot = depot, fAppId = appId;
        final byte[] fDepotKey = depotKey;
        final List<Server> fServers = servers;
        final Client fCdn = cdn;
        final SteamContent fContent = content;
        final Map<String, String> fTokenCache = tokenCache;
        final File fWork = work;

        final java.util.concurrent.ConcurrentLinkedQueue<ChunkJob> queue =
                new java.util.concurrent.ConcurrentLinkedQueue<>(jobs);
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(workers);
        final List<Thread> pool = new java.util.ArrayList<>(workers);
        for (int w = 0; w < workers; w++) {
            Thread t = new Thread(() -> {
                try {
                    ChunkJob job;
                    while (running && firstError.get() == null && (job = queue.poll()) != null) {
                        try {
                            fetchChunk(job, fCdn, fContent, fServers, fAppId, fDepot,
                                    fDepotKey, fTokenCache, serverCursor, doneBytes, fTotalBytes, lastPct);
                        } catch (Throwable e) {
                            firstError.compareAndSet(null, e);
                            return;
                        }
                    }
                } finally {
                    latch.countDown();
                }
            }, "zd-mod-dl-" + w);
            t.setDaemon(true);
            pool.add(t);
            t.start();
        }

        try {
            latch.await();
        } catch (InterruptedException cancelled) {
            // cancel() interrupts the download thread; wake the workers too so none sits out its
            // retry backoff, and do not return while they still write into the work directory.
            running = false;
            for (Thread t : pool) t.interrupt();
            boolean drained = false;
            while (!drained) {
                try { latch.await(); drained = true; }
                catch (InterruptedException ignored) { /* cancellation is already recorded */ }
            }
            return false;
        }

        if (!running) return false;
        Throwable workerError = firstError.get();
        if (workerError != null) {
            if (workerError instanceof Exception) throw (Exception) workerError;
            throw new java.io.IOException(workerError);
        }

        progress("content fetched (" + (doneBytes.get() / (1024 * 1024)) + " MB)");
        return true;
    }

    /** The servers of the item being downloaded; fetchChunk widens them when they all fail. */
    private volatile CdnServers cdnServers;

    /** How many chunks download at once (DepotDownloader's default, as in RimDroid). */
    private static final int PARALLEL_CHUNKS = 8;

    private static final class ChunkJob {
        final File file;
        final ChunkData chunk;
        ChunkJob(File file, ChunkData chunk) { this.file = file; this.chunk = chunk; }
    }

    /** One chunk, retried across the CDN servers, written at its offset. Runs on a pool thread. */
    private void fetchChunk(ChunkJob job, Client cdn, SteamContent content,
                            List<Server> servers, int appId, int depot, byte[] depotKey,
                            Map<String, String> tokenCache,
                            java.util.concurrent.atomic.AtomicInteger serverCursor,
                            java.util.concurrent.atomic.AtomicLong doneBytes, long totalBytes,
                            java.util.concurrent.atomic.AtomicInteger lastPct) throws Exception {
        if (!running) return;
        ChunkData chunk = job.chunk;
        byte[] dest = new byte[Math.max(chunk.getCompressedLength(), chunk.getUncompressedLength())];
        int written = -1;
        Exception chunkErr = null;
        int tries = Math.min(Math.max(servers.size(), 4), 8);
        for (int t = 0; t < tries && written < 0 && running; t++) {
            Server s = servers.get(Math.floorMod(serverCursor.get(), servers.size()));
            try {
                written = cdn.downloadDepotChunkFuture(depot, chunk, s, dest, depotKey, null,
                        cdnTokenFor(content, appId, depot, s, tokenCache)).get(180, TimeUnit.SECONDS);
            } catch (Exception e) {
                chunkErr = e;
                Log.w(TAG, "chunk via " + s.getHost() + " failed (try " + (t + 1) + "): " + describe(e));
                // Move every worker off a server that just failed, not only this one.
                serverCursor.incrementAndGet();
                Thread.sleep(Math.min(400L * (t + 1), 3000L));   // 503s pass in a moment
            }
        }
        // Every server tried failed: ask Steam for servers of other regions, once per item, and
        // go through them before giving the chunk up.
        CdnServers pool = cdnServers;
        if (written < 0 && running && pool != null && pool.widen()) {
            progress("Steam servers near you are busy - trying other regions...");
            for (int t = 0; t < 8 && written < 0 && running; t++) {
                Server s = servers.get(Math.floorMod(serverCursor.incrementAndGet(), servers.size()));
                try {
                    written = cdn.downloadDepotChunkFuture(depot, chunk, s, dest, depotKey, null,
                            cdnTokenFor(content, appId, depot, s, tokenCache)).get(180, TimeUnit.SECONDS);
                } catch (Exception e) {
                    chunkErr = e;
                    Log.w(TAG, "chunk via " + s.getHost() + " failed (wide try " + (t + 1) + "): " + describe(e));
                    Thread.sleep(Math.min(400L * (t + 1), 3000L));
                }
            }
        }
        if (written < 0) {
            if (!running) return;
            throw chunkErr != null ? chunkErr : new java.io.IOException("chunk download failed");
        }
        try (RandomAccessFile raf = new RandomAccessFile(job.file, "rw")) {
            raf.seek(chunk.getOffset());
            raf.write(dest, 0, written);
        }
        long done = doneBytes.addAndGet(written);
        int pct = totalBytes > 0 ? (int) (done * 100 / totalBytes) : 0;
        if (pct != lastPct.getAndSet(pct)) percent(pct);
    }

    private String cdnTokenFor(SteamContent content, int appId, int depot, Server s, Map<String, String> cache) {
        String host = s.getHost() != null ? s.getHost() : s.getVHost();
        if (host == null) return null;
        // A ConcurrentHashMap cannot hold a null value, so a host with no token is remembered as
        // the empty string - asking Steam again for every chunk would cost more than no token does.
        String cached = cache.get(host);
        if (cached != null) return cached.isEmpty() ? null : cached;
        String token = null;
        try {
            CDNAuthToken tok = awaitDeferred(
                    content.getCDNAuthToken(appId, depot, host, GlobalScope.INSTANCE), 15000);
            if (tok != null && tok.getResult() == EResult.OK) token = tok.getToken();
        } catch (Throwable ignored) {}
        cache.put(host, token == null ? "" : token);
        return token;
    }

    private byte[] getDepotKey(int depot, int appId) {
        try {
            SteamApps apps = steamClient.getHandler(SteamApps.class);
            DepotKeyCallback dk = apps.getDepotDecryptionKey(depot, appId)
                    .toFuture().get(30, TimeUnit.SECONDS);
            if (dk.getResult() == EResult.OK && dk.getDepotKey() != null && dk.getDepotKey().length == 32) {
                return dk.getDepotKey();
            }
            Log.w(TAG, "depot key result=" + dk.getResult());
        } catch (Throwable t) {
            Log.e(TAG, "getDepotKey failed", t);
        }
        return null;
    }

    private int resolveWorkshopDepot(int appId) {
        try {
            SteamApps apps = steamClient.getHandler(SteamApps.class);
            long token = 0L;
            try {
                PICSTokensCallback tk = apps.picsGetAccessTokens(
                        Collections.singletonList(appId), Collections.<Integer>emptyList())
                        .toFuture().get(30, TimeUnit.SECONDS);
                Long t = tk.getAppTokens().get(appId);
                if (t != null) token = t;
            } catch (Throwable ignored) {}
            List<PICSRequest> reqs = Collections.singletonList(new PICSRequest(appId, token));
            AsyncJobMultiple.ResultSet<PICSProductInfoCallback> rs =
                    apps.picsGetProductInfo(reqs, Collections.<PICSRequest>emptyList())
                        .toFuture().get(60, TimeUnit.SECONDS);
            for (PICSProductInfoCallback cb : rs.getResults()) {
                PICSProductInfo app = cb.getApps().get(appId);
                if (app != null) {
                    return app.getKeyValues().get("depots").get("workshopdepot").asInteger(-1);
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "resolveWorkshopDepot failed", t);
        }
        return -1;
    }

    private PubInfo resolvePublishedFile(long id) throws Exception {
        URL url = new URL("https://api.steampowered.com/ISteamRemoteStorage/GetPublishedFileDetails/v1/");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        try {
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(20000);
            c.setReadTimeout(20000);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            String body = "itemcount=1&publishedfileids%5B0%5D=" + id;
            try (OutputStream os = c.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (in != null) {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
            }
            PubInfo pf = new PubInfo();
            JSONObject root = new JSONObject(sb.toString());
            JSONObject resp = root.optJSONObject("response");
            if (resp == null) return pf;
            JSONArray arr = resp.optJSONArray("publishedfiledetails");
            if (arr == null || arr.length() == 0) return pf;
            JSONObject d = arr.getJSONObject(0);
            pf.ok = d.optInt("result", 0) == 1;
            pf.consumerAppId = (int) d.optLong("consumer_app_id", 0L);
            pf.title = d.optString("title", "(workshop item)");
            String h = d.optString("hcontent_file", "");
            if (!h.isEmpty()) {
                try { pf.hcontentFile = Long.parseUnsignedLong(h); } catch (NumberFormatException ignored) {}
            }
            return pf;
        } finally {
            c.disconnect();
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

    private static String sanitizeRel(String name) {
        if (name == null) return null;
        String rel = name.replace('\\', '/');
        while (rel.startsWith("/")) rel = rel.substring(1);
        if (rel.isEmpty() || rel.contains("../")) return null;
        return rel;
    }

    private static String sanitizeFileName(String title) {
        if (title == null) return "workshop";
        String s = title.replaceAll("[\\\\/:*?\"<>|]", " ")
                        .replaceAll("\\s+", " ")
                        .trim();
        if (s.length() > 60) s = s.substring(0, 60).trim();
        return s.isEmpty() ? "workshop" : s;
    }

    /** Proof a real item was downloaded: any non-empty regular file present. */
    private static boolean hasContent(File dir) {
        File[] kids = dir.listFiles();
        if (kids == null) return false;
        for (File f : kids) {
            if (f.isDirectory()) {
                if (hasContent(f)) return true;
            } else if (f.length() > 0) {
                return true;
            }
        }
        return false;
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRecursive(k);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private static String describe(Throwable t) {
        if (t == null) return "null";
        String m = t.getMessage();
        return t.getClass().getSimpleName() + (m != null ? (": " + m) : "");
    }
}
