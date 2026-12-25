package com.zomdroid.game;

import android.content.Context;

import com.zomdroid.R;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sets of the game's own graphics options (Build 42, Zomboid/options.ini) for players who do not
 * want to pick them one by one. Everything else in that file is left alone.
 *
 * <p>Written only when the profile has no options.ini yet or when the player picks a set in the
 * settings: the game rewrites the whole file on exit, so later edits by the player cannot be told
 * from ours. The values were read out of 42.22.2; the renderer, the resolution scale and the memory
 * saver are not here, {@link SuggestedPreset} has them.
 */
public enum GraphicsPreset {
    LOW(R.string.graphics_low,
            "true", "1", "10", "20", "45", "150;125;75;50", "5", "false", "false", "2", "3", "true", "1",
            "false", "2", "2", "3", "false", "2", "2", "false"),
    NORMAL(R.string.graphics_normal,
            "true", "1", "15", "30", "60", "175;150;125;75;50", "10", "true", "false", "5", "2", "false", "2",
            "true", "1", "1", "2", "false", "1", "1", "true"),
    HIGH(R.string.graphics_high,
            "true", "0", "15", "60", "60", "200;175;150;125;75;50", "20", "true", "true", "10", "1", "false", "2",
            "true", "0", "0", "0", "true", "0", "1", "true");

    /** The order of the values above. fogQuality is never 2, the legacy fog misbehaves while walking. */
    private static final String[] KEYS = {
            "textureCompression", "fogQuality", "lightFPS", "uiRenderFPS", "frameRate", "zoomLevels2x",
            "maxActiveRagdolls", "usePhysicsHitReaction", "corpseShadows", "bloodDecals", "simpleClothingTextures",
            "simpleWeaponTextures", "maxVehicleTextureSize",
            "highResPlacedItems", "water", "puddles", "perfPuddles", "bPerfReflections", "perfSkybox",
            "renderPrecipitation", "doDoorSpriteEffects"};

    /** Phones sold with 12 GB report 10.8 GB and more. */
    private static final long NORMAL_MIN_MEM_KB = 10L * 1024 * 1024;

    private final int labelRes;
    private final String[] values;

    GraphicsPreset(int labelRes, String... values) {
        this.labelRes = labelRes;
        this.values = values;
    }

    public int getLabelRes() {
        return labelRes;
    }

    public String targetFps() {
        return options().get("frameRate");
    }

    /** Every option of the set, one per line, for the player to read. */
    public String describe(Context context) {
        String[] names = context.getResources().getStringArray(R.array.graphics_option_names);
        StringBuilder text = new StringBuilder();
        int i = 0;
        for (Map.Entry<String, String> option : options().entrySet()) {
            if (option.getKey().equals("uncappedFPS")) continue; // part of the FPS limit
            if (i > 0) text.append('\n');
            text.append("• ").append(names[i++]).append(": ").append(describe(context, option.getKey(), option.getValue()));
        }
        return text.toString();
    }

    private static String describe(Context context, String key, String value) {
        switch (key) {
            case "zoomLevels2x": return farthestZoom(value) + "%";
            case "maxVehicleTextureSize": return String.valueOf(128 << Integer.parseInt(value));
            default: break;
        }
        if (value.equals(NO_LIMIT)) return context.getString(R.string.graphics_value_no_limit);
        int res = wordFor(key, value);
        return res == 0 ? value : context.getString(res);
    }

    /** The word for a value, or 0 when the number speaks for itself. */
    private static int wordFor(String key, String value) {
        if (value.equals("true")) return R.string.graphics_value_on;
        if (value.equals("false")) return R.string.graphics_value_off;
        int n = value.charAt(0) - '0';
        switch (key) {
            case "fogQuality":
            case "water":
            case "puddles":
                return new int[]{R.string.graphics_value_high, R.string.graphics_value_medium, R.string.graphics_value_low}[n];
            case "perfSkybox":
                return new int[]{R.string.graphics_value_high, R.string.graphics_value_medium, R.string.graphics_value_none}[n];
            case "perfPuddles":
                return n == 0 ? R.string.graphics_value_everywhere : n == 1 ? R.string.graphics_value_ruts
                        : n == 2 ? R.string.graphics_value_ground : R.string.graphics_value_none;
            case "simpleClothingTextures":
                return n == 1 ? R.string.graphics_value_off
                        : n == 2 ? R.string.graphics_value_zombies : R.string.graphics_value_everyone;
            case "renderPrecipitation":
                return n == 1 ? R.string.graphics_value_always : R.string.graphics_value_outdoors;
            default:
                return 0;
        }
    }

    /** What a new profile starts with. High is only ever the player's own choice. */
    public static GraphicsPreset forPhone(long totalMemKb, String glRenderer) {
        // A weak GPU gets Low whatever the memory: Helio G99 phones are sold with 12 GB too.
        return totalMemKb >= NORMAL_MIN_MEM_KB && !Build42Requirements.isBelow(totalMemKb, glRenderer) ? NORMAL : LOW;
    }

    /** The same for the phone we run on. Probes the GPU, see {@link com.zomdroid.GpuInfo#query}. */
    public static GraphicsPreset forThisPhone() {
        return forPhone(HeapSizing.totalMemKb(), com.zomdroid.GpuInfo.query().renderer);
    }

    private Map<String, String> options() {
        Map<String, String> options = new LinkedHashMap<>();
        for (int i = 0; i < KEYS.length; i++) options.put(KEYS[i], values[i]);
        // Zombies out of sight are updated less often; on by default, but some players turn it off.
        options.put("tieredZombieUpdates", "true");
        // Without this line the game drops frameRate and goes back to 60.
        options.put("uncappedFPS", "false");
        return options;
    }

    /** The set the file holds, or null when there is no file or the player has settings of their own. */
    public static GraphicsPreset current(File optionsFile) {
        Map<String, String> found = parse(optionsFile);
        if (found == null) return null;
        for (GraphicsPreset preset : values()) {
            boolean same = true;
            for (Map.Entry<String, String> option : preset.options().entrySet()) {
                String value = found.get(option.getKey());
                same &= value != null && parts(value).equals(parts(option.getValue()));
            }
            if (same) return preset;
        }
        return null;
    }

    private static Map<String, String> parse(File optionsFile) {
        Map<String, String> found = new LinkedHashMap<>();
        try {
            for (String line : read(optionsFile)) {
                int equals = line.indexOf('=');
                if (equals > 0) found.put(line.substring(0, equals).trim(), line.substring(equals + 1).trim());
            }
        } catch (IOException e) {
            return null;
        }
        return found;
    }

    /** An option set to more than this phone is recommended. */
    public static final class Excess {
        public final String key;
        /** Costs a lot of memory or GPU time by how it works; none of them was measured alone. */
        public final boolean heavy;
        private final String value, recommended;

        private Excess(String key, String value, String recommended, boolean heavy) {
            this.key = key;
            this.value = value;
            this.recommended = recommended;
            this.heavy = heavy;
        }
    }

    /**
     * What the file holds above this set; empty when nothing is. Options below it are fine: the
     * player gave up looks for speed. An option missing from the file or unreadable is passed over.
     */
    public List<Excess> above(File optionsFile) {
        List<Excess> result = new ArrayList<>();
        Map<String, String> found = parse(optionsFile);
        if (found == null) return result;
        boolean uncapped = "true".equals(found.get("uncappedFPS"));
        for (Map.Entry<String, String> option : options().entrySet()) {
            String key = option.getKey();
            String value = found.get(key);
            if (key.equals("uncappedFPS") || value == null) continue;
            boolean noLimit = uncapped && key.equals("frameRate");
            if (noLimit) value = NO_LIMIT;
            try {
                if (cost(key, value) <= cost(key, option.getValue())) continue;
            } catch (NumberFormatException e) {
                continue;
            }
            boolean heavy = noLimit || key.equals("textureCompression") || key.equals("zoomLevels2x")
                    || key.equals("bPerfReflections") || key.equals("maxVehicleTextureSize");
            result.add(new Excess(key, value, option.getValue(), heavy));
        }
        return result;
    }

    private static final String NO_LIMIT = "-";

    /** Orders the values of one option by what they cost; the numbers mean nothing across options. */
    private static int cost(String key, String value) {
        if (value.equals(NO_LIMIT)) return Integer.MAX_VALUE;
        if (key.equals("zoomLevels2x")) return farthestZoom(value);
        boolean cheapWhenOn = key.equals("textureCompression") || key.equals("simpleWeaponTextures")
                || key.equals("tieredZombieUpdates");
        if (value.equals("true")) return cheapWhenOn ? 0 : 1;
        if (value.equals("false")) return cheapWhenOn ? 1 : 0;
        int n = Integer.parseInt(value);
        switch (key) { // lists that start with the best looking entry
            case "fogQuality":
            case "water":
            case "puddles":
            case "perfPuddles":
            case "perfSkybox":
            case "simpleClothingTextures":
            case "renderPrecipitation":
                return -n;
            default:
                return n;
        }
    }

    /** An empty list means every level the game has. */
    private static int farthestZoom(String value) {
        if (value.isEmpty()) return 250;
        int max = 100; // always there, whatever is ticked
        for (String level : value.split(";")) max = Math.max(max, Integer.parseInt(level.trim()));
        return max;
    }

    /** "Farthest zoom: 250% → 150%", one line per option. */
    public String describe(Context context, List<Excess> excess) {
        String[] names = context.getResources().getStringArray(R.array.graphics_option_names);
        List<String> keys = new ArrayList<>(options().keySet());
        StringBuilder text = new StringBuilder();
        for (Excess e : excess) {
            if (text.length() > 0) text.append('\n');
            text.append("• ").append(names[keys.indexOf(e.key)]).append(": ")
                    .append(describe(context, e.key, e.value)).append(" → ")
                    .append(describe(context, e.key, e.recommended));
        }
        return text.toString();
    }

    /** The game keeps the zoom levels in either order. */
    private static HashSet<String> parts(String value) {
        return new HashSet<>(Arrays.asList(value.split(";")));
    }

    /** Puts this set into the file, creating it when needed; the other options keep their values. */
    public void apply(File optionsFile) throws IOException {
        List<String> lines = optionsFile.isFile() ? read(optionsFile) : new ArrayList<>(Arrays.asList("version=8"));
        write(optionsFile, merge(lines, options()));
    }

    /**
     * Before the game starts: a profile without options.ini gets a set, and a file only we have
     * written so far gets the screen size, which is known no sooner. The game takes the size from
     * its display on a first start, but falls back to 1280x720 when it finds a file without one.
     */
    public static void prepare(File optionsFile, GraphicsPreset forNewProfile, int width, int height)
            throws IOException {
        if (!optionsFile.isFile()) forNewProfile.apply(optionsFile);
        List<String> lines = read(optionsFile);
        for (String line : lines) if (line.startsWith("width=")) return;
        Map<String, String> screen = new LinkedHashMap<>();
        screen.put("width", String.valueOf(width));
        screen.put("height", String.valueOf(height));
        screen.put("fullScreen", "true");
        write(optionsFile, merge(lines, screen));
    }

    private static List<String> merge(List<String> lines, Map<String, String> options) {
        Map<String, String> left = new LinkedHashMap<>(options);
        List<String> merged = new ArrayList<>();
        for (String line : lines) {
            int equals = line.indexOf('=');
            String key = equals > 0 ? line.substring(0, equals).trim() : "";
            String value = left.remove(key);
            merged.add(value == null ? line : key + "=" + value);
        }
        for (Map.Entry<String, String> option : left.entrySet()) merged.add(option.getKey() + "=" + option.getValue());
        return merged;
    }

    // Byte for byte: a player's file may hold text in any encoding, and none of it is ours to change.
    private static List<String> read(File file) throws IOException {
        return Files.readAllLines(file.toPath(), StandardCharsets.ISO_8859_1);
    }

    private static void write(File file, List<String> lines) throws IOException {
        Path target = file.toPath();
        Files.createDirectories(target.getParent());
        Path fresh = target.resolveSibling(file.getName() + ".zomdroid.tmp");
        Files.write(fresh, lines, StandardCharsets.ISO_8859_1);
        Files.move(fresh, target, StandardCopyOption.REPLACE_EXISTING);
    }
}
