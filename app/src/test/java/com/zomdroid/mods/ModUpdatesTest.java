package com.zomdroid.mods;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.util.Arrays;
import java.util.Collections;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ModUpdatesTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private File zip(String name, String comment, String... entries) throws IOException {
        return zip(tmp.getRoot(), name, comment, entries);
    }

    private File zip(File dir, String name, String comment, String... entries) throws IOException {
        File f = new File(dir, name);
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) {
            if (comment != null) z.setComment(comment);
            for (String e : entries) {
                z.putNextEntry(new ZipEntry(e));
                z.write(1);
                z.closeEntry();
            }
        }
        return f;
    }

    private File mod(String folder) throws IOException {
        File d = new File(tmp.getRoot(), "mods/" + folder);
        assertEquals(true, d.mkdirs());
        assertEquals(true, new File(d, "mod.info").createNewFile());
        return d;
    }

    @Test
    public void theCommentOurDownloadWritesComesBackWithAnUnsignedManifest() throws IOException {
        long manifest = 0x9000000000000001L;   // above Long.MAX_VALUE as Steam has them
        File f = zip("a.zip", ModUpdates.zipCommentFor(123456789L, manifest), "mods/A/mod.info");
        try (FileChannel ch = new FileInputStream(f).getChannel()) {
            ModUpdates.Tag t = ModUpdates.tagOf(ModUpdates.zipComment(ch), "whatever.zip");
            assertEquals(123456789L, t.id);
            assertEquals(manifest, t.manifest);
        }
    }

    @Test
    public void withoutACommentTheIdComesFromTheName() throws IOException {
        File f = zip("No comment.zip", null, "mods/A/mod.info");
        try (FileChannel ch = new FileInputStream(f).getChannel()) {
            assertNull(ModUpdates.zipComment(ch));
        }
        ModUpdates.Tag t = ModUpdates.tagOf(null, "Better Cars_2392709985.zip");
        assertEquals(2392709985L, t.id);
        assertEquals(0, t.manifest);
        assertEquals(0, ModUpdates.tagOf(null, "mods-export-2026.zip").id);
    }

    @Test
    public void modFoldersAreFoundWhereverModInfoSits() {
        assertEquals("A", ModUpdates.modFolderOf("mods/A/mod.info"));
        assertEquals("B", ModUpdates.modFolderOf("mods/B/42/mod.info"));
        assertEquals("C", ModUpdates.modFolderOf("mods/C/42.13/mod.info"));
        assertEquals("D", ModUpdates.modFolderOf("mods/D/common/mod.info"));
        assertNull(ModUpdates.modFolderOf("mods/E/media/lua/x.lua"));
    }

    @Test
    public void aDifferentManifestIsAnUpdateTheSameOneIsNot() throws IOException {
        File d = mod("A");
        ModUpdates.writeMarker(d, 111111L, 42L, System.currentTimeMillis());
        assertEquals(111111L, ModUpdates.workshopId(d));
        assertEquals(ModUpdates.Status.CURRENT, ModUpdates.compare(d, 42L, 0));
        assertEquals(ModUpdates.Status.UPDATE, ModUpdates.compare(d, 43L, 0));
    }

    @Test
    public void withoutAManifestTheTimesDecide() throws IOException {
        File d = mod("A");
        ModUpdates.writeMarker(d, 111111L, 0, 0);   // linked by hand: mod.info's time counts
        long infoSeconds = new File(d, "mod.info").lastModified() / 1000;
        assertEquals(ModUpdates.Status.UPDATE, ModUpdates.compare(d, 42L, infoSeconds + 3600));
        assertEquals(ModUpdates.Status.CURRENT, ModUpdates.compare(d, 42L, infoSeconds - 3600));
    }

    @Test
    public void linkingABuild42ModDoesNotMakeItLookJustInstalled() throws IOException {
        // mod.info only in 42/ and common/: writing the marker changes the folder's own time.
        File d = new File(tmp.getRoot(), "mods/B42");
        long installed = 1_700_000_000_000L;
        for (String place : new String[] { "42", "common" }) {
            File p = new File(d, place);
            assertEquals(true, p.mkdirs());
            File info = new File(p, "mod.info");
            assertEquals(true, info.createNewFile());
            assertEquals(true, info.setLastModified(installed));
        }
        ModUpdates.writeMarker(d, 111111L, 0, 0);
        assertEquals(ModUpdates.Status.UPDATE, ModUpdates.compare(d, 42L, installed / 1000 + 3600));
        assertEquals(ModUpdates.Status.CURRENT, ModUpdates.compare(d, 42L, installed / 1000 - 3600));
        // One of them rewritten by "allow on this build": still the install's time.
        assertEquals(true, new File(d, "42/mod.info").setLastModified(installed + 86_400_000L));
        assertEquals(ModUpdates.Status.UPDATE, ModUpdates.compare(d, 42L, installed / 1000 + 3600));
    }

    @Test
    public void anOldZipInstalledAfterTheUpdateIsStillOld() throws IOException {
        long zipTime = 1_700_000_000_000L, now = zipTime + 30 * 86_400_000L;
        long updated = zipTime / 1000 + 14 * 86_400;   // between the two
        File d = mod("A");
        ModUpdates.writeMarker(d, 111111L, 0, ModUpdates.versionTime(0, zipTime, now));
        assertEquals(ModUpdates.Status.UPDATE, ModUpdates.compare(d, 42L, updated));
        assertEquals(now, ModUpdates.versionTime(0, 0, now));                // date unknown
        assertEquals(now, ModUpdates.versionTime(0, now + 1000, now));       // a date in the future
        assertEquals(now, ModUpdates.versionTime(42L, zipTime, now));        // the version is known
    }

    @Test
    public void installingAgainVoidsAnEarlierAnswer() throws IOException {
        File d = mod("A");
        long asked = 1_700_000_000_000L;
        ModUpdates.writeMarker(d, 111111L, 0, 0);
        File marker = new File(d, ModUpdates.MARKER);
        assertEquals(true, marker.setLastModified(asked - 5000));
        assertEquals(false, ModUpdates.changedSince(d, asked));
        assertEquals(true, marker.setLastModified(asked + 5000));
        assertEquals(true, ModUpdates.changedSince(d, asked));
    }

    @Test
    public void oldInstallsGetTheirIdFromTheNewestZipThatHoldsThem() throws IOException {
        File a = mod("A"), b = mod("B"), other = mod("Other");
        File downloads = tmp.newFolder("downloads");
        File old = zip(downloads, "Old_1111111.zip", null, "mods/A/mod.info");
        File fresh = zip(downloads, "Pack_2222222.zip", null, "mods/A/mod.info", "mods/B/42/mod.info");
        assertEquals(true, old.setLastModified(1_000_000L));
        assertEquals(true, fresh.setLastModified(2_000_000L));
        int found = ModUpdates.backfill(Arrays.asList(a, b, other), downloads);
        assertEquals(2, found);
        assertEquals(2222222L, ModUpdates.workshopId(a));
        assertEquals(2222222L, ModUpdates.workshopId(b));
        assertEquals(0, ModUpdates.workshopId(other));
        // A mod that has its ID keeps it.
        assertEquals(0, ModUpdates.backfill(Collections.singletonList(a), downloads));
    }
}
