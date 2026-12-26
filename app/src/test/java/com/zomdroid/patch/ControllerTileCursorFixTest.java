package com.zomdroid.patch;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Which of the game's own versions of the build button check needs our Lua file. */
public class ControllerTileCursorFixTest {
    private static final String CONTROLLER = "if JoypadState.players[draggingItem.player + 1] then";

    @Test
    public void neededWhereTheControllerNeverReachesTheButton() { // 42.22
        String lua = "    " + CONTROLLER + "\n        draggingItem.isLeftDown = false\n    else\n"
                + "        if playerObj:isBuildButtonDown() then\n            draggingItem.isLeftDown = true\n";
        assertTrue(ControllerTileCursorFix.isBroken(lua));
        assertTrue(ControllerTileCursorFix.isBroken(lua.replace("\n", "\r\n")));
    }

    @Test
    public void notNeededWhereTheControllerIsAskedInsideTheButtonCheck() { // 42.23
        assertFalse(ControllerTileCursorFix.isBroken("    if playerObj:isBuildButtonDown() then\n        "
                + CONTROLLER + "\n            draggingItem.isLeftDown = false\n        else\n"
                + "            draggingItem.isLeftDown = true\n"));
    }

    @Test
    public void notNeededWithoutTheControllerCheck() { // 42.21 and older
        assertFalse(ControllerTileCursorFix.isBroken("if playerObj:isBuildButtonDown() then\n"));
    }
}
