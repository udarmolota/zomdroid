package com.zomdroid.steam;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.zomdroid.DownloadKeepAliveService;

import java.io.File;
import java.util.concurrent.CompletableFuture;

/**
 * Process-wide state for an in-progress Steam download. The download itself runs on a background
 * thread that outlives the fragment, so this singleton holds the log buffer / progress / running
 * flag and re-attaches whichever {@link View} (fragment) is currently on screen. That lets the user
 * leave the download screen and come back without losing the log or the "still downloading" state.
 *
 * It is the {@link SteamGameDownloader.Listener} / {@link SteamModDownloader.Listener} passed to the
 * downloaders, so all their callbacks land here first, then get forwarded to the attached view.
 */
public final class SteamDownloadState
        implements SteamGameDownloader.Listener, SteamModDownloader.Listener {

    private static final SteamDownloadState INSTANCE = new SteamDownloadState();
    public static SteamDownloadState get() { return INSTANCE; }
    private SteamDownloadState() {}

    /** The currently-attached UI (fragment). Null when the screen isn't shown. */
    public interface View {
        void onLog(CharSequence fullLog);
        void onPercent(int percent, boolean indeterminate);
        void onFinished(String message);
        CompletableFuture<String> requestSteamGuardCode(boolean previousWrong, String email);
    }


    private final Handler main = new Handler(Looper.getMainLooper());
    private final StringBuilder log = new StringBuilder();
    private volatile boolean downloading;
    private volatile int percent = -1;
    private volatile boolean indeterminate = true;
    private View view;
    private Context appCtx;
    private volatile Cancellable active;
    private volatile Thread activeThread;
    private volatile boolean cancelling;
    /** The game folder the current session downloaded, once it is complete; null otherwise. */
    private volatile File downloadedGameDir;
    /** The mod zips this session made, in order. */
    private final java.util.List<File> modZips = new java.util.ArrayList<>();
    /** The instance this session's mods are to be installed into once done (mod updates); null otherwise. */
    private volatile String installInstance;

    public boolean isDownloading() { return downloading; }
    public boolean isCancelling() { return cancelling; }
    public File getDownloadedGameDir() { return downloadedGameDir; }

    /** Register the running downloader + its thread so the user can cancel it. */
    public void setActive(Cancellable c, Thread t) { active = c; activeThread = t; cancelling = false; }

    /** Stop the running download: flag the downloader to bail and interrupt its blocking I/O. */
    public void cancel() {
        if (!downloading) return;
        cancelling = true;
        appendLine("Cancelling…");
        main.post(() -> { if (view != null) view.onLog(getLog()); });
        Cancellable c = active;
        if (c != null) c.cancel();   // downloader sets its running=false + interrupts its worker thread
    }
    public CharSequence getLog() { return log.toString(); }
    public int getPercent() { return percent; }
    public boolean isIndeterminate() { return indeterminate; }

    /** Called on the main thread by the fragment when it (re)appears or goes away. */
    public void setView(View v) { this.view = v; }
    public void clearView(View v) { if (this.view == v) this.view = null; }

    /** Start a new download session: clears the log and raises the keep-alive service. */
    public void begin(Context context) {
        appCtx = context.getApplicationContext();
        synchronized (log) { log.setLength(0); }
        downloading = true;
        downloadedGameDir = null;
        synchronized (modZips) { modZips.clear(); }
        installInstance = null;
        indeterminate = true;
        percent = -1;
        DownloadKeepAliveService.start(appCtx);
    }

    private void appendLine(String line) {
        synchronized (log) {
            log.append(line).append('\n');
            if (log.length() > 40000) log.delete(0, log.length() - 30000);
        }
    }

    // ---- downloader callbacks (background threads) ----
    @Override
    public void onProgress(String message) {
        appendLine(message);
        main.post(() -> { if (view != null) view.onLog(getLog()); });
    }

    @Override
    public void onPercent(int p) {
        percent = Math.max(0, Math.min(100, p));
        indeterminate = false;
        main.post(() -> { if (view != null) view.onPercent(percent, false); });
    }

    @Override
    public void onModZip(long workshopId, File zip) {
        synchronized (modZips) { modZips.add(zip); }
    }

    /** After {@link #begin}: install this session's mods into that instance when it ends. */
    public void setInstallInstance(String instanceName) { installInstance = instanceName; }

    /** Mod updates: this session's zips go to the installer, whatever screen is open (or none). */
    private void queueInstall() {
        String name = installInstance;
        installInstance = null;
        if (name == null || appCtx == null) return;
        java.util.List<File> zips;
        synchronized (modZips) { zips = new java.util.ArrayList<>(modZips); }
        if (zips.isEmpty()) return;
        com.zomdroid.mods.ModUpdateInstaller.enqueue(appCtx, name, zips);
        com.zomdroid.mods.ModUpdateInstaller.run(appCtx, 0);
    }

    @Override
    public void onGameDownloaded(File dir) {
        downloadedGameDir = dir;
    }

    @Override
    public void onDone(String message) {
        appendLine((isError(message) ? "✗ " : "✓ ") + message);
        queueInstall();   // before a new session can begin and clear the zips
        downloading = false;
        cancelling = false;
        active = null;
        activeThread = null;
        if (appCtx != null) DownloadKeepAliveService.stop(appCtx);
        main.post(() -> {
            if (view != null) { view.onLog(getLog()); view.onFinished(message); }
        });
    }

    @Override
    public CompletableFuture<String> requestSteamGuardCode(boolean previousWrong, String email) {
        // JavaSteam calls this on a background coroutine worker. The fragment builds an
        // AlertDialog/EditText, which MUST happen on the main thread (otherwise Android throws
        // "Can't create handler inside thread ... that has not called Looper.prepare()").
        final CompletableFuture<String> result = new CompletableFuture<>();
        main.post(() -> {
            View v = this.view;
            if (v == null) { result.complete(""); return; }
            try {
                CompletableFuture<String> f = v.requestSteamGuardCode(previousWrong, email);
                f.whenComplete((code, err) -> {
                    if (err != null) result.completeExceptionally(err);
                    else result.complete(code != null ? code : "");
                });
            } catch (Throwable t) {
                result.completeExceptionally(t);
            }
        });
        return result;
    }

    private static boolean isError(String m) {
        if (m == null) return true;
        String s = m.toLowerCase();
        return s.contains("error") || s.contains("fail") || s.contains("crash")
                || s.contains("lost") || s.contains("cannot") || s.contains("could not");
    }
}
