package com.zomdroid.mods;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import com.zomdroid.GameActivity;
import com.zomdroid.InstallerService;
import com.zomdroid.R;
import com.zomdroid.game.GameInstance;
import com.zomdroid.game.GameInstanceManager;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Installs downloaded mod updates, whatever screen the player is on. It used to be the download
 * screen's job, so leaving that screen left the mods downloaded but not replaced (2026-12-27).
 *
 * The queue (instance -> zips) is on disk: it waits for the game to close, and the launcher's
 * process ends with the game. {@link #run} is called when a download ends and whenever the
 * launcher comes to the front; the latter also covers Android refusing a foreground service start
 * while we are in the background. A queued install is taken off the queue when it starts: one that
 * fails is reported by the import itself, and its zip stays in Downloads.
 */
public final class ModUpdateInstaller {
    private static final String TAG = "Zomdroid/ModUpdates";
    private static final String PREFS = "zomdroid_pending_mod_updates";
    /** Another installer task has the service: look again after this long. */
    private static final long RETRY_MS = 2000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Context app;
    private static final Runnable RUN = ModUpdateInstaller::runNow;

    private ModUpdateInstaller() {}

    /** Adds zips to an instance's queue; any thread. */
    public static synchronized void enqueue(Context context, String instanceName, Collection<File> zips) {
        if (zips.isEmpty()) return;
        SharedPreferences prefs = prefs(context);
        // A copy: the set SharedPreferences hands out must not be changed.
        Set<String> paths = new HashSet<>(prefs.getStringSet(instanceName, new HashSet<>()));
        for (File zip : zips) paths.add(zip.getAbsolutePath());
        prefs.edit().putStringSet(instanceName, paths).commit();
    }

    /** Starts what is queued after {@code delayMs}, or as soon as the installer is free. */
    public static void run(Context context, long delayMs) {
        app = context.getApplicationContext();
        MAIN.removeCallbacks(RUN);
        MAIN.postDelayed(RUN, delayMs);
    }

    private static void runNow() {
        SharedPreferences prefs = prefs(app);
        Map<String, ?> queue = prefs.getAll();
        if (queue.isEmpty()) return;
        // The game reads those folders. The launcher coming back to the front asks again.
        if (GameActivity.running || GameActivity.hasGameJvm()) {
            Toast.makeText(app, R.string.mods_update_after_game, Toast.LENGTH_LONG).show();
            return;
        }
        if (InstallerService.isTaskRunning()) { run(app, RETRY_MS); return; }

        for (String name : queue.keySet()) {
            GameInstance gi = GameInstanceManager.requireSingleton().getInstanceByName(name);
            ArrayList<Uri> uris = new ArrayList<>();
            if (gi != null) for (File zip : existing(prefs.getStringSet(name, new HashSet<>()))) uris.add(Uri.fromFile(zip));
            if (uris.isEmpty()) {   // the instance or the zips are gone
                prefs.edit().remove(name).commit();
                continue;
            }
            Intent i = new Intent(app, InstallerService.class);
            i.putExtra(InstallerService.EXTRA_COMMAND, InstallerService.Task.INSTALL_MOD_WITH_FIX.ordinal());
            i.putExtra(InstallerService.EXTRA_GAME_INSTANCE_NAME, gi.getName());
            i.putExtra(InstallerService.EXTRA_BUILD_VERSION, gi.getBuildVersion());
            i.putExtra(InstallerService.EXTRA_STOP_WHEN_DONE, true);
            i.putParcelableArrayListExtra(InstallerService.EXTRA_MODS_URIS, uris);
            try {
                app.startForegroundService(i);
            } catch (RuntimeException e) {
                // In the background: Android 12+ refuses. Stays queued for the next visit.
                Log.w(TAG, "mod updates wait for the launcher: " + e);
                return;
            }
            prefs.edit().remove(name).commit();
            Toast.makeText(app, R.string.mods_update_installing, Toast.LENGTH_SHORT).show();
            // One instance at a time; the next one once this install is over.
            if (queue.size() > 1) run(app, RETRY_MS);
            return;
        }
    }

    static List<File> existing(Set<String> paths) {
        List<File> out = new ArrayList<>();
        for (String p : paths) {
            File f = new File(p);
            if (f.isFile()) out.add(f);
        }
        java.util.Collections.sort(out);
        return out;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
