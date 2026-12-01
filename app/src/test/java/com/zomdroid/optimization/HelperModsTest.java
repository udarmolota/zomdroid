package com.zomdroid.optimization;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.zomdroid.R;

import org.apache.commons.compress.archivers.zip.ZipFile;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class HelperModsTest {
    private Path dir;

    @Before
    public void setUp() throws IOException {
        dir = Files.createTempDirectory("helper-mods-test");
    }

    @After
    public void tearDown() throws IOException {
        try (java.util.stream.Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    @Test
    public void findsAHelperModBehindBigFilesByTheDirectory() throws Exception {
        // The mod.info sits after 24 MB of incompressible data: the directory read does not care.
        Path zip = zip(24, "mods/ZBBetterFPS/42/mod.info", "id=ZBBetterFPS\nname=Zed's Better FPS\n");
        try (ZipFile zf = ZipFile.builder().setPath(zip).get()) {
            assertEquals(Integer.valueOf(R.string.optimization_group_zbbetterfps), HelperMods.byDirectory(zf));
        }
    }

    @Test
    public void aMarkerFileIsEnough() throws Exception {
        Path zip = zip(0, "PZ_Optimization/pzopt-files.txt", "x");
        try (ZipFile zf = ZipFile.builder().setPath(zip).get()) {
            assertEquals(Integer.valueOf(R.string.optimization_group_pzopt), HelperMods.byDirectory(zf));
        }
        try (InputStream in = Files.newInputStream(zip)) {
            assertEquals(Integer.valueOf(R.string.optimization_group_pzopt), HelperMods.byContent(in, 0));
        }
    }

    @Test
    public void anOrdinaryModIsNotOne() throws Exception {
        Path zip = zip(1, "mods/Cats/42/mod.info", "id=CompanionCat\nname=CD: Cats\n");
        try (ZipFile zf = ZipFile.builder().setPath(zip).get()) {
            assertNull(HelperMods.byDirectory(zf));
        }
        try (InputStream in = Files.newInputStream(zip)) {
            assertNull(HelperMods.byContent(in, 0));
        }
    }

    /** A zip with {@code megabytes} of random data first, then the one named text entry. */
    private Path zip(int megabytes, String name, String text) throws IOException {
        Path zip = dir.resolve("mod.zip");
        byte[] block = new byte[1024 * 1024];
        Random random = new Random(1);
        try (OutputStream out = Files.newOutputStream(zip); ZipOutputStream z = new ZipOutputStream(out)) {
            if (megabytes > 0) {
                z.putNextEntry(new ZipEntry("mods/Big/42/media/textures/big.pack"));
                for (int i = 0; i < megabytes; i++) {
                    random.nextBytes(block);
                    z.write(block);
                }
                z.closeEntry();
            }
            z.putNextEntry(new ZipEntry(name));
            z.write(text.getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        return zip;
    }
}
