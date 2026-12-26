package com.zomdroid;

import android.content.ContentResolver;
import android.net.Uri;

import androidx.annotation.Nullable;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The player's own Vulkan driver, one file for the whole app. It comes as a bare .so or as the ZIP
 * drivers are published in (Turnip packages hold a meta.json next to the library); from a ZIP the
 * first .so built for 64-bit ARM is taken. Told apart by content, so the file name does not matter.
 */
public final class CustomDriver {
    private static final int HEADER = 20; // up to and including e_machine
    private static final Pattern MESA =
            Pattern.compile("Mesa \\d+\\.\\d+[\\w.-]{0,24}( \\(git-\\w{1,40}\\))?");

    private CustomDriver() {
    }

    public static File file() {
        return new File(AppStorage.requireSingleton().getHomePath(), C.deps.CUSTOM_DRIVER);
    }

    public static boolean isInstalled() {
        return file().isFile();
    }

    /** "Mesa 26.3.0-devel (git-...)" from inside the file, or null: which driver the player loaded. */
    @Nullable
    public static String version() {
        try {
            return version(file());
        } catch (IOException e) {
            return null;
        }
    }

    @Nullable
    static String version(File driver) throws IOException {
        // One byte is one char in Latin-1, and the text may lie across two blocks.
        final int overlap = 128;
        try (InputStream in = new BufferedInputStream(new FileInputStream(driver))) {
            byte[] buf = new byte[256 * 1024];
            String tail = "";
            int n;
            while ((n = in.read(buf)) != -1) {
                String text = tail + new String(buf, 0, n, StandardCharsets.ISO_8859_1);
                Matcher m = MESA.matcher(text);
                if (m.find() && (m.end() < text.length() || in.available() == 0)) return m.group();
                tail = text.substring(Math.max(0, text.length() - overlap));
            }
        }
        return null;
    }

    /** Copies the driver in. On any failure the one loaded before stays. Not for the main thread. */
    public static void install(ContentResolver resolver, Uri source) throws IOException {
        try (InputStream in = resolver.openInputStream(source)) {
            if (in == null) throw new IOException("Cannot open the file");
            install(in, file());
        }
    }

    static void install(InputStream source, File target) throws IOException {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("Cannot create " + parent);
        }
        File part = new File(parent, target.getName() + ".part");
        try {
            BufferedInputStream in = new BufferedInputStream(source);
            in.mark(4);
            boolean zip = in.read() == 'P' && in.read() == 'K';
            in.reset();
            if (!(zip ? copyFromZip(in, part) : copyIfDriver(in, part))) {
                throw new IOException(zip ? "No 64-bit ARM .so in the ZIP" : "Not a 64-bit ARM .so");
            }
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            part.delete();
        }
    }

    private static boolean copyFromZip(InputStream in, File out) throws IOException {
        ZipInputStream zip = new ZipInputStream(in);
        ZipEntry entry;
        while ((entry = zip.getNextEntry()) != null) {
            if (!entry.isDirectory() && entry.getName().toLowerCase(Locale.ROOT).endsWith(".so")
                    && copyIfDriver(zip, out)) return true;
        }
        return false;
    }

    /** Writes the stream to the file if it is an ELF for AArch64, else leaves the file alone. */
    private static boolean copyIfDriver(InputStream in, File out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        int n = 0;
        while (n < HEADER) {
            int r = in.read(buf, n, HEADER - n);
            if (r < 0) return false;
            n += r;
        }
        boolean arm64 = buf[0] == 0x7f && buf[1] == 'E' && buf[2] == 'L' && buf[3] == 'F'
                && buf[4] == 2 && (buf[18] & 0xff) == 0xb7 && buf[19] == 0;
        if (!arm64) return false;
        try (OutputStream os = new FileOutputStream(out)) {
            do os.write(buf, 0, n); while ((n = in.read(buf)) != -1);
        }
        return true;
    }
}
