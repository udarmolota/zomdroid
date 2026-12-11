package com.zomdroid;

import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;

import com.zomdroid.game.GameInstance;

import java.util.ArrayList;
import java.util.List;

/**
 * Home-screen shortcuts that start an instance straight away (ported from RimDroid): a pinned one
 * per instance from the card's menu, and the instances as the app icon's long-press actions. The
 * shortcut carries the launcher's own icon and the instance's name. It does not start the game
 * itself: LauncherActivity reads the intent and LauncherFragment presses Play, so every check and
 * window in front of a start (missing files, the driver, the Steam sign-in) applies as usual.
 */
public final class InstanceShortcuts {
    private static final int MAX_DYNAMIC = 4;

    private InstanceShortcuts() {}

    private static Intent launchIntent(Context context, GameInstance gi) {
        Intent i = new Intent(context, LauncherActivity.class);
        i.setAction(LauncherActivity.ACTION_LAUNCH_INSTANCE);
        i.putExtra(LauncherActivity.EXTRA_LAUNCH_INSTANCE, gi.getName());
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return i;
    }

    /**
     * A game already running comes back to the front instead of a second start: the game runs in
     * this process, one at a time. Returns false when no game is running.
     */
    public static boolean bringRunningGameToFront(Context context) {
        if (!GameActivity.running) return false;
        Intent i = new Intent(context, GameActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        try {
            context.startActivity(i);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static ShortcutInfoCompat shortcut(Context context, GameInstance gi) {
        return new ShortcutInfoCompat.Builder(context, "instance:" + gi.getName())
                .setShortLabel(gi.getName())
                .setLongLabel(context.getString(R.string.instance_shortcut_long, gi.getName()))
                .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
                .setIntent(launchIntent(context, gi))
                .build();
    }

    /** Asks the home screen to pin a shortcut for the instance (the system confirms with the player). */
    public static void pin(Context context, GameInstance gi) {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            Toast.makeText(context, R.string.instance_shortcut_unsupported, Toast.LENGTH_SHORT).show();
            return;
        }
        ShortcutManagerCompat.requestPinShortcut(context, shortcut(context, gi), null);
    }

    /** The app icon's long-press actions: the instances, the first few. Never throws. */
    public static void publish(Context context, List<GameInstance> instances) {
        try {
            List<ShortcutInfoCompat> list = new ArrayList<>();
            for (GameInstance gi : instances) {
                if (list.size() >= MAX_DYNAMIC) break;
                list.add(shortcut(context, gi));
            }
            ShortcutManagerCompat.setDynamicShortcuts(context, list);
        } catch (RuntimeException e) {
            android.util.Log.w("Zomdroid/Shortcuts", "dynamic shortcuts: " + e);
        }
    }
}
