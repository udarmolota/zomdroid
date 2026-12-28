package com.zomdroid.steam;

import android.util.Log;

import in.dragonbra.javasteam.util.log.LogListener;
import in.dragonbra.javasteam.util.log.LogManager;

/**
 * JavaSteam's own log, sent to logcat. Without it a failed connect left only our
 * "Connection dropped" lines and no reason (2026-12-10: nobody could download anything).
 * Errors always; ordinary lines only from the connection classes, the rest is per-chunk noise.
 */
final class SteamLog implements LogListener {
    private static final String TAG = "Zomdroid/JavaSteam";
    private static boolean installed;

    private SteamLog() {}

    static synchronized void install() {
        if (installed) return;
        installed = true;
        LogManager.addListener(new SteamLog());
    }

    @Override
    public void onLog(Class<?> clazz, String message, Throwable throwable) {
        String name = clazz == null ? "" : clazz.getSimpleName();
        if (throwable == null && !name.contains("Connection") && !name.contains("CMClient")
                && !name.contains("CMServerList")) {
            return;
        }
        Log.i(TAG, name + ": " + message, throwable);
        SteamEventLog.add("[steam] " + name + ": " + message + (throwable == null ? "" : " - " + throwable));
    }

    @Override
    public void onError(Class<?> clazz, String message, Throwable throwable) {
        String line = (clazz == null ? "" : clazz.getSimpleName()) + ": " + message;
        Log.w(TAG, line, throwable);
        SteamEventLog.add("[steam] error, " + line + (throwable == null ? "" : " - " + throwable));
    }
}
