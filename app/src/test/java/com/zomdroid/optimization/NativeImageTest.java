package com.zomdroid.optimization;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.Gson;
import com.zomdroid.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class NativeImageTest {
    private static final String REVISION = "bda9fe80f6";

    private Path root;
    private Path game;
    private Path stage;
    private Path backups;
    private Map<String, Object> manifest;
    private Map<String, byte[]> files;

    @Before
    public void setUp() throws IOException {
        root = Files.createTempDirectory("native-image-test");
        game = Files.createDirectories(root.resolve("game"));
        stage = root.resolve("image");
        backups = root.resolve("backups/native-image");
        writeGameJar(REVISION);
        write(game.resolve("media/lua/a.lua"), "original");

        files = new LinkedHashMap<>();
        files.put("lib/libpzgame.so", bytes("code"));
        files.put("files/media/lua/a.lua", bytes("changed"));
        files.put("files/media/new/b.txt", bytes("added"));
        manifest = new LinkedHashMap<>();
        manifest.put("format", 1);
        manifest.put("type", "zomdroid-native-image");
        manifest.put("name", "Test");
        manifest.put("game", Map.of("version", "42.23", "revision", REVISION, "jarSha256", "00"));
        manifest.put("abi", "arm64-v8a");
        manifest.put("minSdk", 30);
        manifest.put("library", "lib/libpzgame.so");
        manifest.put("mainClass", "pzni/Start");
        manifest.put("vmArgs", List.of("-Da=@LIB@/x", "-Db=@GAME@:@HOME@:@TMP@"));
        manifest.put("minHeapMb", 2048);
        manifest.put("heapMb", 3072);
        manifest.put("somethingNew", Map.of("ignored", true));
    }

    @After
    public void tearDown() throws IOException {
        PzOptInstaller.deleteTree(root);
    }

    @Test
    public void unpacksWhatTheManifestLists() throws Exception {
        NativeImage image = unpack(zip());

        assertEquals("Test", image.name());
        assertEquals("pzni/Start", image.mainClass());
        assertArrayEquals(bytes("code"), Files.readAllBytes(image.library().toPath()));
        assertArrayEquals(bytes("original"), Files.readAllBytes(game.resolve("media/lua/a.lua")));
    }

    @Test
    public void refusesAPackageForSomethingElse() throws Exception {
        assertRefused(R.string.native_image_not_a_package, "not a zip".getBytes(StandardCharsets.UTF_8));
        manifest.put("type", "other");
        assertRefused(R.string.native_image_not_a_package, zip());
        manifest.put("type", "zomdroid-native-image");
        manifest.put("format", 2);
        assertRefused(R.string.native_image_newer_format, zip());
        manifest.put("format", 1);
        manifest.put("abi", "x86_64");
        assertRefused(R.string.native_image_wrong_phone, zip());
        manifest.put("abi", "arm64-v8a");
        manifest.put("minSdk", 99);
        assertRefused(R.string.native_image_wrong_phone, zip());
    }

    @Test
    public void refusesAnotherGameVersion() throws Exception {
        writeGameJar("0123456789");
        assertRefused(R.string.native_image_wrong_game, zip());
        // The same jar, byte for byte, is fine whatever it calls itself.
        manifest.put("game", Map.of("version", "42.23", "jarSha256",
                PzOptInstaller.sha256(game.resolve("projectzomboid.jar"))));
        unpack(zip());
    }

    @Test
    public void refusesDamagedFiles() throws Exception {
        byte[] whole = zip();
        assertRefused(R.string.native_image_damaged, Arrays.copyOf(whole, whole.length / 2));

        List<Map<String, Object>> entries = entries();
        entries.get(0).put("sha256", hash(bytes("edoc")));
        assertRefused(R.string.native_image_damaged, zip(entries, files));

        entries = entries();
        entries.get(0).put("size", 3);
        assertRefused(R.string.native_image_damaged, zip(entries, files));

        Map<String, byte[]> less = new LinkedHashMap<>(files);
        less.remove("files/media/new/b.txt");
        assertRefused(R.string.native_image_damaged, zip(entries(), less));

        Map<String, byte[]> more = new LinkedHashMap<>(files);
        more.put("lib/extra.so", bytes("not listed"));
        assertRefused(R.string.native_image_damaged, zip(entries(), more));
    }

    @Test
    public void refusesPathsOutsideThePackage() throws Exception {
        for (String path : new String[]{"files/../../evil", "../evil", "/evil", "files/a\\..\\b", "lib/sub/x.so",
                "lib/readme.txt", "other/x", "files/android/arm64-v8a/libfmod.so", "files/projectzomboid.jar"}) {
            files.put(path, bytes("evil"));
            assertRefused(R.string.native_image_damaged, zip());
            files.remove(path);
        }
        assertFalse(Files.exists(root.resolve("evil")));
        manifest.put("library", "files/media/new/b.txt");
        assertRefused(R.string.native_image_damaged, zip());
    }

    @Test
    public void refusesWithoutRoom() throws Exception {
        byte[] zip = zip();
        NativeImage.Refused e = assertThrows(NativeImage.Refused.class, () -> NativeImage.unpack(
                () -> new java.io.ByteArrayInputStream(zip), game, stage, 35, 10, null));
        assertEquals(R.string.native_image_no_space, e.messageRes);
        assertFalse(Files.exists(stage));
    }

    @Test
    public void looseFilesComeAndGo() throws Exception {
        NativeImage image = unpack(zip());
        image.layFiles(game, backups);
        image.layFiles(game, backups);
        assertArrayEquals(bytes("changed"), Files.readAllBytes(game.resolve("media/lua/a.lua")));
        assertArrayEquals(bytes("added"), Files.readAllBytes(game.resolve("media/new/b.txt")));

        NativeImage.putFilesBack(game, backups);
        NativeImage.putFilesBack(game, backups);
        assertArrayEquals(bytes("original"), Files.readAllBytes(game.resolve("media/lua/a.lua")));
        assertFalse(Files.exists(game.resolve("media/new")));
        assertFalse(Files.exists(backups));
    }

    @Test
    public void interruptedLayingKeepsTheOriginals() throws Exception {
        NativeImage image = unpack(zip());
        image.layFiles(game, backups);
        // Killed before the last file: a file of the image is in place, the note that all are is not.
        Files.delete(backups.resolve("laid"));
        Files.delete(game.resolve("media/new/b.txt"));

        image.layFiles(game, backups);
        assertTrue(Files.exists(game.resolve("media/new/b.txt")));
        NativeImage.putFilesBack(game, backups);
        assertArrayEquals(bytes("original"), Files.readAllBytes(game.resolve("media/lua/a.lua")));
    }

    @Test
    public void onlyArgumentsAnImageKnowsArePassedOn() throws Exception {
        NativeImage image = unpack(zip());
        String lib = image.libraryDir().getAbsolutePath();
        List<String> args = image.vmArgs(List.of("-Djava.library.path=/libs:.", "-Djava.class.path=a.jar",
                "-javaagent:/agent.jar", "-XX:+UseG1GC", "-Xms512m", "-Xmx2g", "-Dmine=1", "-Xlog:gc"),
                false, "/g", "/h", "/t");
        assertEquals(List.of("-Da=" + lib + "/x", "-Db=/g:/h:/t", "-Djava.library.path=" + lib + ":/libs:.",
                "-Dmine=1", "-Xmx2048m", "-Dorg.lwjgl.glfw.libname=libglfw.so"), args);
    }

    @Test
    public void heapIsThePlayersUnlessTooSmallOrThePreset() throws Exception {
        NativeImage image = unpack(zip());
        assertTrue(image.vmArgs(List.of("-Xmx5000M"), false, "", "", "").contains("-Xmx5000m"));
        assertTrue(image.vmArgs(List.of("-Xmx512m"), false, "", "", "").contains("-Xmx2048m"));
        assertTrue(image.vmArgs(List.of("-Xmx4096M"), true, "", "", "").contains("-Xmx3072m"));
        assertTrue(image.vmArgs(List.of(), false, "", "", "").contains("-Xmx3072m"));
    }

    @Test
    public void aStartThatNeverReachedTheMenuIsToldOnce() throws Exception {
        NativeImage image = unpack(zip());
        assertFalse(image.takeFailure());
        image.markStarting();
        assertTrue(image.takeFailure());
        assertFalse(image.takeFailure());
        image.markStarting();
        image.markReachedMenu();
        assertFalse(image.takeFailure());
    }

    // ---------------------------------------------------------------------------------------

    private NativeImage unpack(byte[] zip) throws IOException {
        PzOptInstaller.deleteTree(stage);
        NativeImage.unpack(() -> new java.io.ByteArrayInputStream(zip), game, stage, 35, 1 << 30, null);
        return NativeImage.read(stage);
    }

    private void assertRefused(int messageRes, byte[] zip) {
        NativeImage.Refused e = assertThrows(NativeImage.Refused.class, () -> unpack(zip));
        assertEquals(messageRes, e.messageRes);
        assertFalse(Files.exists(stage));
    }

    private List<Map<String, Object>> entries() throws IOException {
        List<Map<String, Object>> entries = new ArrayList<>();
        for (Map.Entry<String, byte[]> file : files.entrySet()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("path", file.getKey());
            entry.put("size", file.getValue().length);
            entry.put("sha256", hash(file.getValue()));
            entries.add(entry);
        }
        return entries;
    }

    private byte[] zip() throws IOException {
        return zip(entries(), files);
    }

    private byte[] zip(List<Map<String, Object>> entries, Map<String, byte[]> content) throws IOException {
        manifest.put("entries", entries);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("image.json"));
            zip.write(bytes(new Gson().toJson(manifest)));
            for (Map.Entry<String, byte[]> file : content.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue());
            }
        }
        return out.toByteArray();
    }

    /** The class file bytes around a string constant, as javac writes them. */
    private void writeGameJar(String revision) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(game.resolve("projectzomboid.jar")))) {
            zip.putNextEntry(new ZipEntry("zombie/GitVersion.class"));
            zip.write(bytes("\1\0\10REVISION\1\0" + (char) revision.length() + revision + "\1\0\4Code"));
        }
    }

    private static void write(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, bytes(content));
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static String hash(byte[] content) throws IOException {
        try {
            StringBuilder value = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(content)) value.append(String.format("%02x", b));
            return value.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }
}
