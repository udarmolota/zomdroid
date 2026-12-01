package com.zomdroid.optimization;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import androidx.annotation.Nullable;

import com.zomdroid.R;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Mods the Optimization screen installs itself, adapted to Android: imported through Import mods
 * they arrive unadapted (ZBBetterFPS with a jar for the wrong Java, PZ Optimization's loose
 * classes that are not a Lua mod at all). Recognised by the Workshop ID in a downloaded zip's name
 * ("Title_ID.zip"), or by the zip's content: a marker file or the mod.info id / name.
 */
public final class HelperMods {
    private HelperMods() {}

    private static final Pattern WORKSHOP_ID = Pattern.compile("_(\\d{6,})\\.zip$", Pattern.CASE_INSENSITIVE);
    private static final int MOD_INFO_MAX = 64 * 1024;
    private static final long STREAM_BUDGET_MS = 4000;
    /** Not a string id: "this entry is a mod.info, read it". */
    private static final int MOD_INFO = 0;

    /** The Optimization section's title for the mod, by the zip's file name; null when unknown. */
    @Nullable
    public static Integer byFileName(@Nullable String fileName) {
        if (fileName == null) return null;
        Matcher m = WORKSHOP_ID.matcher(fileName);
        if (!m.find()) return null;
        switch (m.group(1)) {
            case "3805285544": return R.string.optimization_group_pzopt;
            case "3622986450": return R.string.optimization_group_zbbetterfps;
            case "3619862853": return R.string.optimization_group_zombiebuddy;
            case "2970823607": return R.string.optimization_group_rlz;
            default: return null;
        }
    }

    /**
     * The same, by the content of a zip the user picked. Blocking, but short: the entry list comes
     * from the archive directory at its end and only mod.info files are unpacked, so a 2 GB mod
     * pack answers as fast as a small mod. A source that cannot seek (some cloud providers) is read
     * as a stream for at most {@link #STREAM_BUDGET_MS}; past that the archive counts as an
     * ordinary mod, since the check is only advice.
     */
    @Nullable
    public static Integer byUri(ContentResolver resolver, Uri zipUri) throws IOException {
        ParcelFileDescriptor pfd = null;
        try {
            pfd = resolver.openFileDescriptor(zipUri, "r");
        } catch (Exception ignored) {
            // No descriptor for this provider: the stream below.
        }
        if (pfd != null) {
            try (ParcelFileDescriptor fd = pfd;
                 FileInputStream fis = new FileInputStream(fd.getFileDescriptor());
                 FileChannel channel = fis.getChannel()) {
                channel.position(0);   // throws on a pipe: not seekable
                try (ZipFile zip = ZipFile.builder().setSeekableByteChannel(channel).get()) {
                    return byDirectory(zip);
                }
            } catch (IOException e) {
                Log.w("HelperMods", "random-access ZIP read failed, streaming instead: " + e);
            }
        }
        try (InputStream in = resolver.openInputStream(zipUri)) {
            return in == null ? null : byContent(in, STREAM_BUDGET_MS);
        }
    }

    /** By the archive directory: no file data is read except the mod.info entries. */
    @Nullable
    public static Integer byDirectory(ZipFile zip) throws IOException {
        List<ZipArchiveEntry> modInfos = new ArrayList<>();
        Enumeration<ZipArchiveEntry> entries = zip.getEntries();
        while (entries.hasMoreElements()) {
            ZipArchiveEntry e = entries.nextElement();
            if (e.isDirectory()) continue;
            Integer found = byEntryName(e.getName());
            if (found == null) continue;
            if (found != MOD_INFO) return found;
            modInfos.add(e);
        }
        for (ZipArchiveEntry e : modInfos) {
            try (InputStream in = zip.getInputStream(e)) {
                Integer found = byModInfo(readLimited(in));
                if (found != null) return found;
            }
        }
        return null;
    }

    /**
     * By reading the zip front to back; stops at the first match. Reaching the next entry means
     * inflating the current one, so on a big archive this is as slow as unpacking it: give it a
     * budget (milliseconds, 0 for none) after which it answers null.
     */
    @Nullable
    public static Integer byContent(InputStream zipStream, long budgetMs) throws IOException {
        long deadline = budgetMs > 0 ? System.currentTimeMillis() + budgetMs : Long.MAX_VALUE;
        ZipInputStream zip = new ZipInputStream(zipStream);
        ZipEntry e;
        while (System.currentTimeMillis() < deadline && (e = zip.getNextEntry()) != null) {
            if (e.isDirectory()) continue;
            Integer found = byEntryName(e.getName());
            if (found == null) continue;
            if (found != MOD_INFO) return found;
            found = byModInfo(readLimited(zip));
            if (found != null) return found;
        }
        return null;
    }

    /** A marker file's section, {@link #MOD_INFO} for a mod.info to look into, null otherwise. */
    @Nullable
    private static Integer byEntryName(String entryName) {
        String name = entryName.replace('\\', '/').toLowerCase(Locale.ROOT);
        String file = name.substring(name.lastIndexOf('/') + 1);
        if (file.equals("pzopt-files.txt") || name.endsWith("pzopt/buildinfo.class"))
            return R.string.optimization_group_pzopt;
        if (file.equals("zbbetterfps.jar")) return R.string.optimization_group_zbbetterfps;
        if (file.equals("mod.info")) return MOD_INFO;
        return null;
    }

    @Nullable
    private static Integer byModInfo(String modInfo) {
        String id = "", title = "";
        for (String line : modInfo.split("\\r?\\n")) {
            String l = line.trim();
            String lower = l.toLowerCase(Locale.ROOT);
            if (lower.startsWith("id=")) id = l.substring(3).trim().toLowerCase(Locale.ROOT);
            else if (lower.startsWith("name=")) title = l.substring(5).trim().toLowerCase(Locale.ROOT);
        }
        String both = id + " " + title;
        if (id.equals("pz_optimization") || both.contains("pz optimization")) return R.string.optimization_group_pzopt;
        if (both.contains("zbbetterfps") || both.contains("zed's better fps")) return R.string.optimization_group_zbbetterfps;
        if (id.equals("zombiebuddy")) return R.string.optimization_group_zombiebuddy;
        if (both.contains("renderlesszombie")) return R.string.optimization_group_rlz;
        if (both.contains("every texture optimized") || id.startsWith("eto_")) return R.string.optimization_group_eto;
        if (both.contains("betterfps")) return R.string.optimization_group_betterfps;
        return null;
    }

    private static String readLimited(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0 && out.size() < MOD_INFO_MAX) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
