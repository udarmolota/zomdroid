package com.zomdroid.game;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

public class GraphicsPresetTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private File file;

    @Before
    public void setUp() {
        file = new File(folder.getRoot(), "Zomboid/options.ini");
    }

    private List<String> lines() throws Exception {
        return Files.readAllLines(file.toPath());
    }

    @Test
    public void newProfileGetsTheSetAndTheScreen() throws Exception {
        GraphicsPreset.prepare(file, GraphicsPreset.LOW, 1425, 648);
        assertEquals(GraphicsPreset.LOW, GraphicsPreset.current(file));
        assertEquals("version=8", lines().get(0));
        assertTrue(lines().containsAll(Arrays.asList("width=1425", "height=648", "fullScreen=true",
                "uncappedFPS=false", "tieredZombieUpdates=true", "frameRate=45", "textureCompression=true")));
    }

    @Test
    public void setPickedBeforeTheFirstStartIsKept() throws Exception {
        GraphicsPreset.HIGH.apply(file);
        GraphicsPreset.prepare(file, GraphicsPreset.LOW, 1425, 648);
        assertEquals(GraphicsPreset.HIGH, GraphicsPreset.current(file));
        assertTrue(lines().contains("width=1425"));
    }

    @Test
    public void playersFileIsNotTouchedAtStart() throws Exception {
        Files.createDirectories(file.getParentFile().toPath());
        byte[] own = "version=8\r\nwater=0\r\nwidth=1000\r\nheight=500\r\n".getBytes();
        Files.write(file.toPath(), own);
        GraphicsPreset.prepare(file, GraphicsPreset.LOW, 1425, 648);
        assertEquals(new String(own), new String(Files.readAllBytes(file.toPath())));
        assertNull(GraphicsPreset.current(file));
    }

    @Test
    public void pickingASetKeepsEverythingElse() throws Exception {
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), Arrays.asList("version=8", "language=RU", "water=0", "soundVolume=3", "width=1000",
                "zoomLevels2x=50;75;125;150;175;200"));
        GraphicsPreset.NORMAL.apply(file);
        assertEquals(GraphicsPreset.NORMAL, GraphicsPreset.current(file));
        assertEquals(Arrays.asList("version=8", "language=RU", "water=1", "soundVolume=3", "width=1000"),
                lines().subList(0, 5));
        GraphicsPreset.HIGH.apply(file);
        assertEquals(1, lines().stream().filter(l -> l.startsWith("zoomLevels2x=")).count());
        assertEquals(GraphicsPreset.HIGH, GraphicsPreset.current(file));
    }

    @Test
    public void phoneDecidesTheStartingSet() {
        assertEquals(GraphicsPreset.LOW, GraphicsPreset.forPhone(7_500_000, "Adreno (TM) 740"));
        assertEquals(GraphicsPreset.NORMAL, GraphicsPreset.forPhone(11_344_808, "Adreno (TM) 840")); // OPPO CPH2841, 12 GB
        assertEquals(GraphicsPreset.NORMAL, GraphicsPreset.forPhone(11_344_808, null));
        assertEquals(GraphicsPreset.LOW, GraphicsPreset.forPhone(11_344_808, "Mali-G57 MC2")); // Helio G99, 12 GB
        assertEquals(GraphicsPreset.LOW, GraphicsPreset.forPhone(-1, null));
    }

    private String above(GraphicsPreset recommended) {
        StringBuilder text = new StringBuilder();
        for (GraphicsPreset.Excess e : recommended.above(file)) text.append(e.key).append(e.heavy ? "! " : " ");
        return text.toString().trim();
    }

    @Test
    public void onlyWhatIsHeavierThanRecommendedIsReported() throws Exception {
        assertEquals("", above(GraphicsPreset.LOW)); // no file
        GraphicsPreset.LOW.apply(file);
        assertEquals("", above(GraphicsPreset.LOW));
        assertEquals("", above(GraphicsPreset.NORMAL)); // lower than recommended is fine
        GraphicsPreset.HIGH.apply(file);
        assertEquals("fogQuality uiRenderFPS zoomLevels2x! maxActiveRagdolls corpseShadows bloodDecals "
                + "simpleClothingTextures water puddles perfPuddles bPerfReflections! perfSkybox", above(GraphicsPreset.NORMAL));

        Files.write(file.toPath(), Arrays.asList("uncappedFPS=true", "frameRate=30", "zoomLevels2x=",
                "textureCompression=false", "tieredZombieUpdates=false", "maxVehicleTextureSize=4", "water=2",
                "puddles=what", "bPerfReflections=false"));
        assertEquals("textureCompression! frameRate! zoomLevels2x! maxVehicleTextureSize! tieredZombieUpdates",
                above(GraphicsPreset.LOW));
        Files.write(file.toPath(), Arrays.asList("frameRate=60", "zoomLevels2x=50"));
        assertEquals("frameRate", above(GraphicsPreset.LOW));
    }
}
