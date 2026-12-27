package com.zomdroid.patch;

import android.util.Log;

import com.zomdroid.game.GameInstance;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Pattern;

/**
 * Finds out whether this game ignores the controller's A on tile cursors (harvest, dig furrow, build,
 * grave and every other "pick a tile" action), broken by the game itself in Build 42.22.
 *
 * <p>42.22's DoTileBuilding() (media/lua/server/BuildingObjects/ISBuildingObject.lua) stopped reading
 * the build button for controller players, so draggingItem.build is never set. The agent sets it the
 * way 42.21 did (ControllerBuild in zomdroid-agent), told so by {@link #jvmArg}. 42.23 is fixed.
 *
 * <p>Until 1.6.0 the launcher added a Lua file to the game for this. A server that compares Lua files
 * refuses a player who has one more ("File doesn't exist on the server"), so that file is removed.
 */
public final class ControllerTileCursorFix {
    private static final String LOG_TAG = ControllerTileCursorFix.class.getSimpleName();

    private static final String BUILDING_OBJECT_REL = "media/lua/server/BuildingObjects/ISBuildingObject.lua";
    private static final String OLD_FIX_REL = "media/lua/client/ZomdroidControllerFix.lua";
    /**
     * The 42.22 branch that skips the build button for controller players: the button is read only in
     * its "else". 42.23 has the same "if" line, but inside the check of the button.
     */
    private static final Pattern BROKEN = Pattern.compile(
            "if JoypadState\\.players\\[draggingItem\\.player \\+ 1\\] then\\s+"
            + "draggingItem\\.isLeftDown = false\\s+else\\s+if playerObj:isBuildButtonDown\\(\\) then");

    private ControllerTileCursorFix() {}

    static boolean isBroken(String buildingObjectLua) {
        return BROKEN.matcher(buildingObjectLua).find();
    }

    public static void removeOldFile(GameInstance gameInstance) {
        File fix = new File(gameInstance.getGamePath(), OLD_FIX_REL);
        if (fix.isFile()) Log.i(LOG_TAG, "Old controller fix file " + (fix.delete() ? "removed" : "could not be removed"));
    }

    /** The agent's switch for a game that needs the fix, or null. */
    public static String jvmArg(GameInstance gameInstance) {
        if (!"42".equals(gameInstance.getBuildVersion())) return null;
        File buildingObject = new File(gameInstance.getGamePath(), BUILDING_OBJECT_REL);
        try {
            if (!buildingObject.isFile() || !isBroken(new String(
                    Files.readAllBytes(buildingObject.toPath()), StandardCharsets.UTF_8))) return null;
        } catch (Exception e) {
            Log.e(LOG_TAG, "Cannot read " + buildingObject, e);
            return null;
        }
        return "-Dzomdroid.controllerBuild=true";
    }
}
