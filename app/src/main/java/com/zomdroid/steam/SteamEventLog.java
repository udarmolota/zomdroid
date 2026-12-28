package com.zomdroid.steam;

import android.util.Log;

import com.zomdroid.AppStorage;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * What happened to the Steam session, in a file of our own that goes into the bug report. Logcat alone
 * is not enough: some phones keep our lines out of it (Xiaomi, report 27122026_1854), and a player whose
 * session was gone after the start sent a report without a word about Steam.
 *
 * No account names and no addresses of the servers being joined: the file leaves the phone.
 */
public final class SteamEventLog {
    private static final String FILE = "steam.log";
    /** At this size the file becomes steam.log.1, replacing the one before it. */
    private static final long MAX_BYTES = 128 * 1024;

    private SteamEventLog() {}

    public static File file() { return new File(AppStorage.requireSingleton().getHomePath(), FILE); }

    public static File previousFile() { return new File(AppStorage.requireSingleton().getHomePath(), FILE + ".1"); }

    /** Never throws: a log must not take the session down. */
    static synchronized void add(String line) {
        try {
            File f = file();
            if (f.length() > MAX_BYTES)
                Files.move(f.toPath(), previousFile().toPath(), StandardCopyOption.REPLACE_EXISTING);
            String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(new Date());
            try (FileOutputStream out = new FileOutputStream(f, true)) {
                out.write((time + " " + line + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException | RuntimeException e) {
            Log.w("Zomdroid/SteamEventLog", "cannot write: " + e);
        }
    }
}
