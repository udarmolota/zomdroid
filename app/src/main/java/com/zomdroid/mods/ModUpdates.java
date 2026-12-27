package com.zomdroid.mods;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import androidx.annotation.Nullable;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Whether an installed mod has a newer version on the Steam Workshop (the mods screen's update
 * buttons; ported from RimDroid's ModUpdates, 2026-12-02).
 *
 * A PZ mod does not know its own Workshop ID: mod.info has no such field, and the folder is named
 * after the mod. So the ID is remembered in a marker file ({@link #MARKER}) in the mod's folder,
 * written by the Import mods install: from the zip's comment (our Steam download writes
 * "zomdroid workshop=ID manifest=M" there), else from the "_ID.zip" our downloads are named with.
 * Mods installed before that get it from {@link #backfill}: the zips our downloads leave in
 * Downloads/zomdroid name the mod folders they hold. The player can also link a mod by hand.
 * A mod with no ID cannot be checked: a mod from anywhere but the Workshop has nothing to ask.
 *
 * The version: every Workshop update gets a new content manifest. One GetPublishedFileDetails
 * request answers for up to 100 mods (no key, no login). A different manifest means an update;
 * without a recorded manifest, a Steam update newer than the files (the archive's date in the
 * marker, else mod.info's, see {@link #infoTime}) does.
 */
public final class ModUpdates {
    private static final String TAG = "Zomdroid/ModUpdates";
    /** Left in each installed mod's folder. */
    public static final String MARKER = ".zomdroid_workshop";
    private static final Pattern TAG_IN_ZIP = Pattern.compile("zomdroid workshop=(\\d+) manifest=(\\d+)");
    private static final Pattern ID_IN_ZIP_NAME = Pattern.compile("_(\\d{6,})\\.zip$", Pattern.CASE_INSENSITIVE);

    public enum Status { CURRENT, UPDATE, UNKNOWN }

    /** Where an archive came from: its Workshop ID (0 when unknown) and manifest (0 when unknown). */
    public static final class Tag {
        public final long id, manifest;
        Tag(long id, long manifest) { this.id = id; this.manifest = manifest; }
    }

    private ModUpdates() {}

    // ---- the marker ----

    /**
     * Writes the marker into a mod folder. {@code installed}: how old the mod's files are, for a
     * folder that was just installed ({@link #versionTime}); 0 when an existing mod is only linked
     * to its ID.
     */
    public static void writeMarker(File modDir, long id, long manifest, long installed) {
        if (id <= 0) return;
        Properties p = new Properties();
        p.setProperty("id", String.valueOf(id));
        if (manifest != 0) p.setProperty("manifest", Long.toUnsignedString(manifest));
        if (installed > 0) p.setProperty("installed", String.valueOf(installed));
        try (FileOutputStream out = new FileOutputStream(new File(modDir, MARKER))) {
            p.store(out, "Zomdroid: the Workshop item this mod was installed from");
        } catch (IOException e) {
            Log.w(TAG, "cannot write " + MARKER + " in " + modDir + ": " + e);
        }
    }

    /**
     * The time to record for a mod installed now from an archive: the archive's own when it does not
     * say which version it holds. An old zip installed after a Steam update is still the old version
     * (2026-12-27). Now when the version is known, or the archive's time is not.
     */
    public static long versionTime(long manifest, long archiveTime, long now) {
        return manifest == 0 && archiveTime > 0 && archiveTime < now ? archiveTime : now;
    }

    /** True when the mod was installed or linked again after {@code time}: an older check's answer is void. */
    public static boolean changedSince(File modDir, long time) {
        return new File(modDir, MARKER).lastModified() > time;
    }

    private static Properties marker(File modDir) {
        Properties p = new Properties();
        File f = new File(modDir, MARKER);
        if (f.isFile()) {
            try (FileInputStream in = new FileInputStream(f)) { p.load(in); } catch (IOException ignored) { }
        }
        return p;
    }

    /** The mod's Workshop ID, or 0 when we do not know it. */
    public static long workshopId(File modDir) {
        try {
            String id = marker(modDir).getProperty("id");
            return id != null ? Long.parseLong(id) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long installedAt(File modDir) {
        try {
            String t = marker(modDir).getProperty("installed");
            if (t != null) return Long.parseLong(t);
        } catch (NumberFormatException ignored) { }
        return infoTime(modDir);
    }

    /**
     * When the mod's files were put there: the oldest mod.info in the places the game reads it from
     * (the top, common/, a 42.x folder), as the mods screen may rewrite one of them later. The
     * folder's own time only when there is none: writing the marker into it makes it "now", which
     * hid the updates of every mod linked to its ID after the install (2026-12-27).
     */
    private static long infoTime(File modDir) {
        long oldest = 0;
        List<File> places = new ArrayList<>();
        places.add(modDir);
        File[] children = modDir.listFiles();
        if (children != null) for (File c : children) if (isVersionFolder(c.getName())) places.add(c);
        for (File place : places) {
            long t = new File(place, "mod.info").lastModified();   // 0 when there is none
            if (t > 0 && (oldest == 0 || t < oldest)) oldest = t;
        }
        return oldest > 0 ? oldest : modDir.lastModified();
    }

    private static boolean isVersionFolder(String name) {
        return name.equals("common") || name.matches("4[12](\\.[0-9.]*)?");
    }

    // ---- where an archive came from ----

    /** What our Steam download writes as each mod zip's comment (the manifest is unsigned). */
    public static String zipCommentFor(long id, long manifest) {
        return "zomdroid workshop=" + id + " manifest=" + Long.toUnsignedString(manifest);
    }

    /** From the zip's comment, else from its name; never throws. */
    public static Tag tagOf(ContentResolver resolver, Uri zipUri, @Nullable String displayName) {
        String comment = null;
        try (ParcelFileDescriptor fd = resolver.openFileDescriptor(zipUri, "r");
             FileInputStream fis = new FileInputStream(fd.getFileDescriptor());
             FileChannel channel = fis.getChannel()) {
            channel.position(0);   // throws on a pipe
            comment = zipComment(channel);
        } catch (Exception e) {
            Log.i(TAG, "no zip comment for " + zipUri + ": " + e);
        }
        return tagOf(comment, displayName);
    }

    static Tag tagOf(@Nullable String comment, @Nullable String fileName) {
        if (comment != null) {
            Matcher m = TAG_IN_ZIP.matcher(comment);
            if (m.find()) {
                try {
                    return new Tag(Long.parseLong(m.group(1)), Long.parseUnsignedLong(m.group(2)));
                } catch (NumberFormatException ignored) { }
            }
        }
        return new Tag(idInZipName(fileName), 0);
    }

    static long idInZipName(@Nullable String fileName) {
        if (fileName == null) return 0;
        Matcher m = ID_IN_ZIP_NAME.matcher(fileName);
        try { return m.find() ? Long.parseLong(m.group(1)) : 0; } catch (NumberFormatException e) { return 0; }
    }

    /**
     * The zip's comment, from the end-of-central-directory record: the last 22 + 65535 bytes hold
     * it. Read by hand, as the archive libraries at hand do not expose it.
     */
    @Nullable
    static String zipComment(FileChannel channel) throws IOException {
        long size = channel.size();
        int tail = (int) Math.min(size, 22 + 65535);
        java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(tail);
        channel.position(size - tail);
        while (buf.hasRemaining() && channel.read(buf) > 0) { }
        byte[] b = buf.array();
        for (int i = tail - 22; i >= 0; i--) {
            if (b[i] == 0x50 && b[i + 1] == 0x4b && b[i + 2] == 0x05 && b[i + 3] == 0x06) {
                int len = (b[i + 20] & 0xff) | ((b[i + 21] & 0xff) << 8);
                if (len == 0 || i + 22 + len > tail) return null;
                return new String(b, i + 22, len, StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    // ---- mods installed before the marker ----

    /**
     * Gives the mods without a marker their ID from the zips our Steam download left in
     * {@code downloadsDir} ("Title_ID.zip"): a mod folder named in such a zip (the folder holding
     * mod.info, or the one above a 42.x/ or common/ holding it) is that item. Only the ID is
     * recorded - the zip may be a newer download than what is installed - so these mods are
     * checked by time. Returns how many got one. Reads only the zips' directories.
     */
    public static int backfill(List<File> modDirs, File downloadsDir) {
        Map<String, List<File>> unknown = new HashMap<>();
        for (File d : modDirs) {
            if (workshopId(d) == 0) unknown.computeIfAbsent(d.getName(), k -> new ArrayList<>()).add(d);
        }
        if (unknown.isEmpty()) return 0;
        File[] zips = downloadsDir.listFiles((dir, name) -> idInZipName(name) != 0);
        if (zips == null) return 0;
        // Newest first: a mod in two downloads belongs to the latest one.
        java.util.Arrays.sort(zips, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        int found = 0;
        for (File zip : zips) {
            if (unknown.isEmpty()) break;
            long id = idInZipName(zip.getName());
            try (ZipFile z = ZipFile.builder().setFile(zip).get()) {
                for (String folder : modFolders(z)) {
                    List<File> dirs = unknown.remove(folder);
                    if (dirs == null) continue;
                    for (File d : dirs) { writeMarker(d, id, 0, 0); found++; }
                }
            } catch (IOException e) {
                Log.i(TAG, "backfill: cannot read " + zip.getName() + ": " + e);
            }
        }
        return found;
    }

    /** Names of the mod folders in a zip, from its directory. */
    static List<String> modFolders(ZipFile zip) {
        List<String> out = new ArrayList<>();
        Enumeration<ZipArchiveEntry> entries = zip.getEntries();
        while (entries.hasMoreElements()) {
            String folder = modFolderOf(entries.nextElement().getName());
            if (folder != null && !out.contains(folder)) out.add(folder);
        }
        return out;
    }

    /** "mods/MyMod/42/mod.info" -> "MyMod"; null for anything that is not a mod.info. */
    @Nullable
    static String modFolderOf(String entry) {
        String[] parts = entry.replace('\\', '/').split("/");
        int n = parts.length;
        if (n < 2 || !parts[n - 1].equalsIgnoreCase("mod.info")) return null;
        String dir = parts[n - 2];
        if (isVersionFolder(dir)) return n >= 3 ? parts[n - 3] : null;
        return dir;
    }

    // ---- asking Steam ----

    /**
     * Asks Steam about every given mod folder (network: call off the UI thread). Folders without a
     * Workshop ID, or ones Steam does not answer for, come back UNKNOWN.
     */
    public static Map<File, Status> check(List<File> modDirs) {
        Map<File, Status> out = new HashMap<>();
        Map<Long, List<File>> byId = new HashMap<>();
        for (File d : modDirs) {
            long id = workshopId(d);
            if (id == 0) { out.put(d, Status.UNKNOWN); continue; }
            byId.computeIfAbsent(id, k -> new ArrayList<>()).add(d);
        }
        List<Long> ids = new ArrayList<>(byId.keySet());
        for (int from = 0; from < ids.size(); from += 100) {
            List<Long> chunk = ids.subList(from, Math.min(ids.size(), from + 100));
            Map<Long, long[]> details = details(chunk);   // id -> {manifest, time_updated seconds}
            for (long id : chunk) {
                long[] d = details.get(id);
                for (File dir : byId.get(id)) out.put(dir, d == null ? Status.UNKNOWN : compare(dir, d[0], d[1]));
            }
        }
        return out;
    }

    static Status compare(File modDir, long manifest, long updatedSeconds) {
        String mine = marker(modDir).getProperty("manifest");
        if (mine != null && manifest != 0) {
            try { return Long.parseUnsignedLong(mine) == manifest ? Status.CURRENT : Status.UPDATE; }
            catch (NumberFormatException ignored) { }
        }
        if (updatedSeconds <= 0) return Status.UNKNOWN;
        // A minute of slack: installing the newest version itself comes a little after Steam's time.
        return updatedSeconds * 1000L > installedAt(modDir) + 60_000L ? Status.UPDATE : Status.CURRENT;
    }

    /** {manifest, time_updated} per Workshop ID from one GetPublishedFileDetails request; missing on failure. */
    private static Map<Long, long[]> details(List<Long> ids) {
        Map<Long, long[]> result = new HashMap<>();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("https://api.steampowered.com/ISteamRemoteStorage/GetPublishedFileDetails/v1/").openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            StringBuilder body = new StringBuilder("itemcount=" + ids.size());
            for (int i = 0; i < ids.size(); i++) body.append("&publishedfileids%5B").append(i).append("%5D=").append(ids.get(i));
            try (OutputStream os = c.getOutputStream()) { os.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            int code = c.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
            StringBuilder sb = new StringBuilder();
            if (in != null) {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
            }
            JSONObject resp = new JSONObject(sb.toString()).optJSONObject("response");
            JSONArray arr = resp != null ? resp.optJSONArray("publishedfiledetails") : null;
            for (int i = 0; arr != null && i < arr.length(); i++) {
                JSONObject d = arr.getJSONObject(i);
                if (d.optInt("result", 0) != 1) continue;
                long manifest = 0;
                try { manifest = Long.parseUnsignedLong(d.optString("hcontent_file", "0")); } catch (NumberFormatException ignored) { }
                try {
                    result.put(Long.parseLong(d.optString("publishedfileid", "")), new long[] { manifest, d.optLong("time_updated", 0) });
                } catch (NumberFormatException ignored) { }
            }
        } catch (Exception e) {
            Log.w(TAG, "update check failed: " + e);
        } finally {
            if (c != null) c.disconnect();
        }
        return result;
    }
}
