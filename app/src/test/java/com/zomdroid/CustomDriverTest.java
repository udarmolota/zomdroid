package com.zomdroid;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertThrows;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class CustomDriverTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static byte[] elf(int machine, int size) {
        byte[] b = new byte[size];
        b[0] = 0x7f; b[1] = 'E'; b[2] = 'L'; b[3] = 'F'; b[4] = 2; b[18] = (byte) machine;
        b[size - 1] = 42;
        return b;
    }

    private static byte[] zip(Object... namesAndData) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (int i = 0; i < namesAndData.length; i += 2) {
                z.putNextEntry(new ZipEntry((String) namesAndData[i]));
                z.write((byte[]) namesAndData[i + 1]);
            }
        }
        return out.toByteArray();
    }

    private File install(byte[] source) throws IOException {
        File target = new File(tmp.getRoot(), "libs/custom_driver.so");
        CustomDriver.install(new ByteArrayInputStream(source), target);
        return target;
    }

    @Test public void takesABareLibrary() throws IOException {
        byte[] so = elf(0xb7, 200_000);
        assertArrayEquals(so, Files.readAllBytes(install(so).toPath()));
    }

    @Test public void takesTheFirstArm64LibraryOfAZip() throws IOException {
        byte[] so = elf(0xb7, 200_000);
        byte[] z = zip("meta.json", "{}".getBytes(), "__MACOSX/._a.so", new byte[]{1, 2},
                "x86/a.so", elf(0x3e, 100), "lib/vulkan.ad8xx.so", so, "z.so", elf(0xb7, 50));
        assertArrayEquals(so, Files.readAllBytes(install(z).toPath()));
    }

    @Test public void keepsTheOldDriverWhenTheFileIsWrong() throws IOException {
        byte[] old = elf(0xb7, 100);
        File target = install(old);
        assertThrows(IOException.class, () -> install(zip("readme.txt", new byte[30])));
        assertThrows(IOException.class, () -> install("not a driver, just some text".getBytes()));
        assertThrows(IOException.class, () -> install(new byte[0]));
        assertArrayEquals(old, Files.readAllBytes(target.toPath()));
    }

    @Test
    public void readsTheMesaVersionWhereverItLies() throws Exception {
        String text = "Mesa 26.3.0-devel (git-jc3batman)";
        int block = 256 * 1024;
        for (int at : new int[]{0, 1000, block - 60, block - 34, block - 33, block - 10, block, 3 * block - 5}) {
            byte[] file = new byte[3 * block + 1000];
            byte[] bytes = text.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            System.arraycopy(bytes, 0, file, at, bytes.length);
            java.io.File f = java.io.File.createTempFile("driver", ".so");
            try {
                java.nio.file.Files.write(f.toPath(), file);
                org.junit.Assert.assertEquals("at " + at, text, CustomDriver.version(f));
                java.nio.file.Files.write(f.toPath(), new byte[block + 7]);
                org.junit.Assert.assertNull(CustomDriver.version(f));
            } finally {
                f.delete();
            }
        }
    }
}
