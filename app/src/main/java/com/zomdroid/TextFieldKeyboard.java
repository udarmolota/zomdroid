package com.zomdroid;

import android.os.FileObserver;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.Consumer;

/**
 * Reports taps on the game's text fields, so that the on-screen keyboard opens by itself. The game
 * agent's TextFieldTap writes "1" to {@link #file()} when a field was tapped and "0" when the
 * player is done with it. An agent without that hook writes nothing, and only the button works.
 */
final class TextFieldKeyboard implements AutoCloseable {
    private static final String LOG_TAG = "TextFieldKeyboard";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final FileObserver observer;

    /** @param wanted called on the main thread: true to show the keyboard, false to put it away */
    TextFieldKeyboard(Consumer<Boolean> wanted) {
        File file = file();
        //noinspection ResultOfMethodCallIgnored
        file.delete(); // left from a previous run
        // The agent renames a finished file into place, so there is never half a message to read.
        observer = new FileObserver(file.getParentFile(), FileObserver.MOVED_TO) {
            @Override
            public void onEvent(int event, @Nullable String path) {
                if (!file.getName().equals(path)) return;
                try {
                    boolean show = "1".equals(new String(Files.readAllBytes(file.toPath()), StandardCharsets.US_ASCII).trim());
                    main.post(() -> wanted.accept(show));
                } catch (Exception e) {
                    Log.w(LOG_TAG, "Cannot read " + file, e);
                }
            }
        };
        observer.startWatching();
    }

    /** Passed to the game as -Dzomdroid.textField.file. */
    static File file() {
        return new File(AppStorage.requireSingleton().getCachePath(), "game-text-field");
    }

    @Override
    public void close() {
        observer.stopWatching();
        main.removeCallbacksAndMessages(null);
    }
}
