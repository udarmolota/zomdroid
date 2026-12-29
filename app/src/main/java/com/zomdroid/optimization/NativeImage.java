package com.zomdroid.optimization;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.zomdroid.R;
import com.zomdroid.TaskProgressListener;
import com.zomdroid.game.GameInstance;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * The game's Java code compiled ahead of time for this phone: a shared library the player made on
 * their own PC (GraalVM native image) from their own copy of the game. An instance that has one
 * starts it instead of the Java runtime; everything else of the instance stays in use.
 *
 * <p>The package is a ZIP: {@code image.json} says what it is, {@code lib/} holds the image and the
 * native libraries that belong to it, {@code files/} loose game files (a mod's media) for the time the
 * image runs. It is unpacked next to the game folder, never into it.
 *
 * <p>The files of {@code files/} are in the game folder only for the image: the start of an image lays
 * them, and every start with Java and every installer task puts the originals back first.
 */
public final class NativeImage {
    private static final String TYPE = "zomdroid-native-image";
    private static final int FORMAT = 1;
    private static final String ABI = "arm64-v8a";
    private static final String MANIFEST = "image.json";
    private static final String FILES = "files";
    /** There from the start of the image until the main menu; see {@link #takeFailure}. */
    private static final String STARTING = "starting";
    /** In the backup folder once all loose files are laid: an interrupted run lays them again. */
    private static final String LAID = "laid";
    private static final int MAX_MANIFEST_BYTES = 8 * 1024 * 1024;

    /** Why a package or an image is refused, as a text for the player. */
    public static final class Refused extends IOException {
        public final int messageRes;
        public final Object[] args;

        public Refused(int messageRes, Object... args) {
            super("Native image refused: " + java.util.Arrays.toString(args));
            this.messageRes = messageRes;
            this.args = args;
        }
    }

    /** image.json. Unknown keys are ignored, missing ones are found by {@link #check}. */
    static final class Manifest {
        int format;
        String type;
        String name;
        Game game;
        String abi;
        int minSdk;
        String library;
        String mainClass;
        List<String> vmArgs;
        int minHeapMb;
        int heapMb;
        List<Entry> entries;

        static final class Game {
            String version;
            String revision;
            String jarSha256;
        }

        static final class Entry {
            String path;
            long size;
            String sha256;
        }
    }

    /** The package can be read twice: first what it is, then its files. */
    public interface Source {
        InputStream open() throws IOException;
    }

    private final Path dir;
    private final Manifest manifest;

    private NativeImage(Path dir, Manifest manifest) {
        this.dir = dir;
        this.manifest = manifest;
    }

    // -------------------- the image of an instance --------------------

    private static Path dir(GameInstance instance) {
        return new File(instance.getHomePath(), "native-image").toPath();
    }

    private static Path backups(GameInstance instance) {
        return new File(instance.getHomePath(), ".zomdroid-backups/native-image").toPath();
    }

    private static Path game(GameInstance instance) {
        return new File(instance.getGamePath()).toPath();
    }

    /** The image imported into this instance, switched on or not; null when there is none. */
    public static NativeImage of(GameInstance instance) {
        try {
            return read(dir(instance));
        } catch (IOException e) {
            return null;
        }
    }

    static NativeImage read(Path dir) throws IOException {
        Path file = dir.resolve(MANIFEST);
        if (!Files.isRegularFile(file)) return null;
        return new NativeImage(dir, parse(Files.readAllBytes(file)));
    }

    /** True when a normal start of this instance uses the image. */
    public static boolean isOn(GameInstance instance) {
        return instance.settings().isNativeImage() && of(instance) != null;
    }

    /** Refuses an image that is not whole any more or does not fit the game as it is now. */
    public static NativeImage checked(GameInstance instance) throws IOException {
        NativeImage image = read(dir(instance));
        if (image == null) throw new Refused(R.string.native_image_damaged, MANIFEST);
        image.checkInstalled(game(instance));
        return image;
    }

    /** The image to start, checked and with its loose files in the game folder. */
    public static synchronized NativeImage prepareStart(GameInstance instance) throws IOException {
        NativeImage image = checked(instance);
        image.layFiles(game(instance), backups(instance));
        return image;
    }

    /** Takes the loose files of an image out of the game folder again; does nothing without any. */
    public static synchronized void putFilesBack(GameInstance instance) throws IOException {
        putFilesBack(game(instance), backups(instance));
    }

    public static synchronized void remove(GameInstance instance) throws IOException {
        putFilesBack(instance);
        // First the file that makes it an image: a removal that is cut short leaves no half one.
        Files.deleteIfExists(dir(instance).resolve(MANIFEST));
        PzOptInstaller.deleteTree(dir(instance));
    }

    // -------------------- import --------------------

    /** Checks the package against the phone and the instance and replaces the instance's image. */
    public static synchronized NativeImage importPackage(Source source, GameInstance instance, int sdk,
                                                         TaskProgressListener progress) throws IOException {
        Path parent = dir(instance).getParent();
        // Left by an import that was cut short; before the free space is asked for.
        PzOptInstaller.deleteTree(parent.resolve(".native-image-new"));
        Path stage = unpack(source, game(instance), parent.resolve(".native-image-new"), sdk,
                parent.toFile().getUsableSpace(), progress);
        remove(instance);
        Files.move(stage, dir(instance));
        return read(dir(instance));
    }

    static Path unpack(Source source, Path game, Path stage, int sdk, long freeBytes,
                       TaskProgressListener progress) throws IOException {
        try {
            byte[] json = readManifest(source);
            Manifest manifest = parse(json);
            check(manifest, sdk);
            checkFits(manifest, game);
            long total = 0;
            for (Manifest.Entry entry : manifest.entries) total += entry.size;
            // The rest is for the loose files, which are copied into the game folder at the start.
            long needed = total + total / 4;
            if (needed > freeBytes) {
                throw new Refused(R.string.native_image_no_space, needed >> 20, freeBytes >> 20);
            }
            extract(source, manifest, stage, total, progress);
            // Last: a folder without it is not an image.
            Files.write(stage.resolve(MANIFEST), json);
            return stage;
        } catch (ZipException | EOFException e) {
            PzOptInstaller.deleteTree(stage);
            throw new Refused(R.string.native_image_damaged, String.valueOf(e.getMessage()));
        } catch (IOException e) {
            PzOptInstaller.deleteTree(stage);
            throw e;
        }
    }

    private static byte[] readManifest(Source source) throws IOException {
        try (InputStream in = source.open(); ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (!MANIFEST.equals(entry.getName())) continue;
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = zip.read(buffer)) != -1) {
                    out.write(buffer, 0, count);
                    if (out.size() > MAX_MANIFEST_BYTES) throw new Refused(R.string.native_image_not_a_package);
                }
                return out.toByteArray();
            }
        }
        throw new Refused(R.string.native_image_not_a_package);
    }

    private static Manifest parse(byte[] json) throws IOException {
        try {
            Manifest manifest = new Gson().fromJson(new String(json, StandardCharsets.UTF_8), Manifest.class);
            if (manifest != null) return manifest;
        } catch (JsonParseException ignored) {
        }
        throw new Refused(R.string.native_image_not_a_package);
    }

    static void check(Manifest m, int sdk) throws IOException {
        if (!TYPE.equals(m.type)) throw new Refused(R.string.native_image_not_a_package);
        if (m.format > FORMAT) throw new Refused(R.string.native_image_newer_format);
        if (!ABI.equals(m.abi) || m.minSdk > sdk) throw new Refused(R.string.native_image_wrong_phone, m.abi, m.minSdk);
        if (m.format < 1 || m.game == null || m.library == null || m.entries == null
                || m.mainClass == null || !m.mainClass.matches("[\\w$]+(/[\\w$]+)*")) {
            throw new Refused(R.string.native_image_damaged, MANIFEST);
        }
        Set<String> paths = new LinkedHashSet<>();
        for (Manifest.Entry entry : m.entries) {
            if (entry == null || entry.size < 0 || entry.sha256 == null || !allowed(entry.path)
                    || !paths.add(entry.path)) {
                throw new Refused(R.string.native_image_damaged, entry == null ? MANIFEST : entry.path);
            }
        }
        if (!m.library.startsWith("lib/") || !paths.contains(m.library)) {
            throw new Refused(R.string.native_image_damaged, m.library);
        }
    }

    /**
     * Libraries directly in lib/, loose files anywhere below files/. Not among them: the libraries
     * and the jar of the game, which the start with Java needs as they are.
     */
    private static boolean allowed(String path) {
        try {
            PzOptInstaller.validateRelativePath(path);
        } catch (IOException | java.nio.file.InvalidPathException e) {
            return false;
        }
        if (path.startsWith("lib/")) return path.indexOf('/', 4) < 0 && path.endsWith(".so");
        return path.startsWith(FILES + "/") && !path.endsWith(".so")
                && !path.equalsIgnoreCase(FILES + "/projectzomboid.jar");
    }

    private static void extract(Source source, Manifest manifest, Path stage, long total,
                                TaskProgressListener progress) throws IOException {
        Map<String, Manifest.Entry> missing = new HashMap<>();
        for (Manifest.Entry entry : manifest.entries) missing.put(entry.path, entry);
        long done = 0;
        byte[] buffer = new byte[128 * 1024];
        try (InputStream in = source.open(); ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry zipEntry;
            while ((zipEntry = zip.getNextEntry()) != null) {
                String path = zipEntry.getName();
                if (zipEntry.isDirectory() || MANIFEST.equals(path)) continue;
                // Only paths image.json lists, which check() has seen, and each of them once.
                Manifest.Entry entry = missing.remove(path);
                if (entry == null) throw new Refused(R.string.native_image_damaged, path);
                Path target = PzOptInstaller.safeResolve(stage, path);
                Files.createDirectories(target.getParent());
                MessageDigest digest = sha256();
                long size = 0;
                DigestInputStream hashed = new DigestInputStream(zip, digest);
                try (OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE)) {
                    int count;
                    while (size <= entry.size && (count = hashed.read(buffer)) != -1) {
                        out.write(buffer, 0, count);
                        size += count;
                        done += count;
                        if (progress != null) progress.onProgressUpdate(null, (int) (done >> 10), (int) (total >> 10));
                    }
                }
                if (size != entry.size || !hex(digest).equalsIgnoreCase(entry.sha256)) {
                    throw new Refused(R.string.native_image_damaged, path);
                }
            }
        }
        if (!missing.isEmpty()) {
            throw new Refused(R.string.native_image_damaged, missing.keySet().iterator().next());
        }
    }

    // -------------------- does it fit the game --------------------

    /** The libraries as image.json lists them (sizes only, the hashes were checked at the import). */
    private void checkInstalled(Path game) throws IOException {
        for (Manifest.Entry entry : manifest.entries) {
            Path file = dir.resolve(entry.path);
            if (!Files.isRegularFile(file) || Files.size(file) != entry.size) {
                throw new Refused(R.string.native_image_damaged, entry.path);
            }
        }
        checkFits(manifest, game);
    }

    /** An image holds the game's code of one revision; with the files of another one it misbehaves. */
    static void checkFits(Manifest manifest, Path game) throws IOException {
        Path jar = game.resolve("projectzomboid.jar");
        if (Files.isRegularFile(jar) && (hasRevision(jar, manifest.game.revision)
                || PzOptInstaller.sha256(jar).equalsIgnoreCase(manifest.game.jarSha256))) {
            return;
        }
        // With the revision: two builds of one version look the same otherwise.
        throw new Refused(R.string.native_image_wrong_game, manifest.game.version + " " + manifest.game.revision);
    }

    /**
     * True when the game in this jar calls itself by this revision: zombie.GitVersion.REVISION, a
     * string constant in the class file (one byte tag, two bytes length, the text).
     */
    private static boolean hasRevision(Path jar, String revision) throws IOException {
        if (revision == null || !revision.matches("[0-9a-f]{7,40}")) return false;
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry("zombie/GitVersion.class");
            if (entry == null || entry.getSize() > 64 * 1024) return false;
            byte[] content = new byte[(int) entry.getSize()];
            try (InputStream in = zip.getInputStream(entry)) {
                new java.io.DataInputStream(in).readFully(content);
            }
            return new String(content, StandardCharsets.ISO_8859_1)
                    .contains("\1\0" + (char) revision.length() + revision);
        } catch (ZipException e) {
            return false; // not a jar; the comparison of the whole file has the last word
        }
    }

    // -------------------- loose files --------------------

    void layFiles(Path game, Path backups) throws IOException {
        Path source = dir.resolve(FILES);
        if (!Files.isDirectory(source) || Files.exists(backups.resolve(LAID))) return;
        Set<String> files = new LinkedHashSet<>();
        for (Manifest.Entry entry : manifest.entries) {
            if (entry.path.startsWith(FILES + "/")) files.add(entry.path.substring(FILES.length() + 1));
        }
        // The originals and the list of them are complete before the first game file changes.
        if (!PzOptInstaller.hasManagedInstall(backups)) {
            Files.createDirectories(backups.getParent());
            PzOptInstaller.prepareBackups(game, backups, new java.util.LinkedHashMap<>(), files, false);
        }
        for (String file : files) {
            PzOptInstaller.copyReplacing(PzOptInstaller.safeResolve(source, file),
                    PzOptInstaller.safeResolve(game, file));
        }
        Files.write(backups.resolve(LAID), new byte[0]);
    }

    static void putFilesBack(Path game, Path backups) throws IOException {
        if (PzOptInstaller.hasManagedInstall(backups)) {
            Files.deleteIfExists(backups.resolve(LAID));
            PzOptInstaller.restoreTrackedFiles(game, backups, PzOptInstaller.readBackupManifest(
                    backups.resolve(PzOptInstaller.BACKUP_MANIFEST)));
            // Before the originals: without it nothing asks for them any more.
            Files.delete(backups.resolve(PzOptInstaller.BACKUP_MANIFEST));
        }
        PzOptInstaller.deleteTree(backups);
    }

    // -------------------- start --------------------

    /** The name the maker gave it, shown to the player. */
    public String name() {
        return manifest.name == null ? "" : manifest.name;
    }

    public String mainClass() {
        return manifest.mainClass;
    }

    public File library() {
        return dir.resolve(manifest.library).toFile();
    }

    public File libraryDir() {
        return dir.resolve("lib").toFile();
    }

    /**
     * The arguments an image is created with. An image refuses every option it does not know, so of
     * the ones put together for HotSpot only the system properties go over, after its own.
     *
     * @param hotspotArgs what the Java runtime would get, the player's own arguments included
     * @param presetHeap  the player's arguments are the unchanged preset on a phone with much memory
     */
    public List<String> vmArgs(List<String> hotspotArgs, boolean presetHeap, String game, String home, String temp) {
        String lib = libraryDir().getAbsolutePath();
        List<String> args = new ArrayList<>();
        if (manifest.vmArgs != null) for (String arg : manifest.vmArgs) {
            args.add(arg.replace("@LIB@", lib).replace("@GAME@", game).replace("@HOME@", home).replace("@TMP@", temp));
        }
        long heapMb = 0;
        for (String arg : hotspotArgs) {
            if (arg.startsWith("-Xmx")) heapMb = megabytes(arg.substring(4));
            // Its own libraries win over the launcher's of the same name.
            else if (arg.startsWith("-Djava.library.path=")) {
                args.add("-Djava.library.path=" + lib + ":" + arg.substring(arg.indexOf('=') + 1));
            }
            else if (arg.startsWith("-Djava.class.path=")) continue;
            else if (arg.startsWith("-D")) args.add(arg);
        }
        if (heapMb <= 0 || presetHeap && manifest.heapMb > 0) heapMb = manifest.heapMb;
        heapMb = Math.max(heapMb, manifest.minHeapMb);
        if (heapMb > 0) args.add("-Xmx" + heapMb + "m");
        // The launcher's own window library: the class of LWJGL in an image does not know the folder.
        args.add("-Dorg.lwjgl.glfw.libname=libglfw.so");
        return args;
    }

    private static long megabytes(String value) {
        try {
            char unit = Character.toLowerCase(value.charAt(value.length() - 1));
            if (Character.isDigit(unit)) return Long.parseLong(value) >> 20;
            long number = Long.parseLong(value.substring(0, value.length() - 1));
            return unit == 'g' ? number << 10 : unit == 'm' ? number : unit == 'k' ? number >> 10 : 0;
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /**
     * Notes that the image is being started. The game takes the whole process down with it, so a
     * note found by a later process means that the start before it did not reach the main menu.
     */
    public void markStarting() throws IOException {
        Files.write(dir.resolve(STARTING), new byte[0]);
    }

    public void markReachedMenu() {
        takeFailure();
    }

    /** True, once, when the last start failed. Not to be asked while a game runs in this process. */
    public boolean takeFailure() {
        try {
            return Files.deleteIfExists(dir.resolve(STARTING));
        } catch (IOException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------------------------------

    private static MessageDigest sha256() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 is unavailable", e);
        }
    }

    private static String hex(MessageDigest digest) {
        StringBuilder value = new StringBuilder(64);
        for (byte b : digest.digest()) value.append(String.format("%02x", b));
        return value.toString();
    }
}
