package com.zomdroid.input;

import android.content.Context;
import android.hardware.input.InputManager;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.util.HashSet;
import java.util.Set;

/**
 * Manages gamepad connection and input mapping for Android.
 */
public class GamepadManager implements InputManager.InputDeviceListener {
    // Android input manager
    private final InputManager inputManager;
    // Gamepad event listener
    private final GamepadListener listener;

    // Onscreen controls always shown
    private static boolean touchOverride = false;

    // Set of currently connected gamepad device IDs — avoids full rescan on disconnect
    private final Set<Integer> connectedGamepadIds = new HashSet<>();

    // Number of logical gamepad buttons (no D-Pad)
    public static final int GAMEPAD_BUTTON_COUNT = 11; // 11, D-Pad not included

    // --- NEW: storage indices for triggers in the mapping array ---
    // These positions are used by the Mapper UI to store LT/RT bindings.
    private static final int STORE_IDX_LT = 15; // must match Fragment
    private static final int STORE_IDX_RT = 16; // must match Fragment

    private static final int TYPE_AXIS   = 0x01; // VALUE = target axis index (we target a4/a5 => 4/5)
    private static final int TYPE_BUTTON = 0x02; // VALUE = Android keyCode (e.g. KEYCODE_BUTTON_L2 / R2)
    private static final int TYPE_MASK   = 0xFF000000;
    private static final int VALUE_MASK  = 0x00FFFFFF;

    // --- Target axis indices in our virtual controller / GLFW mapping ---
    private static final int AXIS_LT_INDEX = 4; // a4
    private static final int AXIS_RT_INDEX = 5; // a5

    // Default mapping: [A, B, X, Y, LB, RB, SELECT, START, GUIDE, LSTICK, RSTICK]
    private static final int[] DEFAULT_MAPPING = {
        KeyEvent.KEYCODE_BUTTON_A,      // 0: A
        KeyEvent.KEYCODE_BUTTON_B,      // 1: B
        KeyEvent.KEYCODE_BUTTON_X,      // 2: X
        KeyEvent.KEYCODE_BUTTON_Y,      // 3: Y
        KeyEvent.KEYCODE_BUTTON_L1,     // 4: LB
        KeyEvent.KEYCODE_BUTTON_R1,     // 5: RB
        KeyEvent.KEYCODE_BUTTON_SELECT, // 6: SELECT
        KeyEvent.KEYCODE_BUTTON_START,  // 7: START
        KeyEvent.KEYCODE_BUTTON_MODE,   // 8: GUIDE
        KeyEvent.KEYCODE_BUTTON_THUMBL, // 9: LSTICK
        KeyEvent.KEYCODE_BUTTON_THUMBR  // 10: RSTICK
    };

    // Custom mapping
    private static int[] customMapping = null;

    // SharedPreferences keys
    private static final String PREFS_NAME = "gamepad_prefs";
    private static final String PREFS_KEY_MAPPING = "custom_gamepad_mapping";

    // Listener for gamepad events
    public interface GamepadListener {
        void onGamepadConnected();
        void onGamepadDisconnected();
        void onGamepadButton(int button, boolean pressed);
        void onGamepadAxis(int axis, float value);
        void onGamepadDpad(int dpad, char state);
    }

    // Create GamepadManager
    public GamepadManager(Context context, GamepadListener listener) {
        this.inputManager = (InputManager) context.getSystemService(Context.INPUT_SERVICE);
        this.listener = listener;
    }

    // --- CHANGED: accept variable-length mapping (>= GAMEPAD_BUTTON_COUNT) ---
    // We keep the entire array so that indices 15/16 can store LT/RT sentinel values.
    public static void setCustomMapping(int[] mapping, Context context) {
        if (mapping != null && mapping.length >= GAMEPAD_BUTTON_COUNT) {
            customMapping = java.util.Arrays.copyOf(mapping, mapping.length);
            saveCustomMapping(context);
        } else {
            customMapping = null;
            clearCustomMapping(context);
        }
    }

    // Get current mapping (custom or default)
    public static int[] getCurrentMapping() {
        return (customMapping != null) ? customMapping : DEFAULT_MAPPING;
    }

    public static void setTouchOverride(boolean override) {
        touchOverride = override;
    }

    public static boolean isTouchOverrideEnabled() {
        return touchOverride;
    }

    /**
     * Whether triggers must be reported the way real hardware does: -1 released, +1 fully pressed.
     * Set from the game instance; see the note at the call site in GameActivity.
     */
    private static boolean bipolarTriggers = false;

    public static void setBipolarTriggers(boolean enabled) {
        bipolarTriggers = enabled;
    }

    /** Map a [0..1] trigger reading to the range the current build expects. */
    public static float scaleTrigger(float v01) {
        return bipolarTriggers ? v01 * 2f - 1f : v01;
    }

    // Load custom mapping from SharedPreferences
    // --- CHANGED: load mapping of any length (>= GAMEPAD_BUTTON_COUNT) ---
    public static void loadCustomMapping(Context context) {
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String csv = prefs.getString(PREFS_KEY_MAPPING, null);
        if (csv != null && !csv.isEmpty()) {
            String[] parts = csv.split(",");
            if (parts.length >= GAMEPAD_BUTTON_COUNT) {
                int[] loaded = new int[parts.length];
                try {
                    for (int i = 0; i < parts.length; i++) {
                        loaded[i] = Integer.parseInt(parts[i]);
                    }
                    boolean repaired = repairDoubledLeftTrigger(loaded);
                    customMapping = loaded;
                    if (repaired) saveCustomMapping(context);
                } catch (NumberFormatException e) {
                    customMapping = null;
                }
            }
        }
    }

    /**
     * The mapper up to 1.5.5 saved a single LT press as both triggers on pads that report it as an
     * axis and as BUTTON_L2: LT as the axis, RT as the LT button. Gives RT its own axis back.
     */
    static boolean repairDoubledLeftTrigger(int[] mapping) {
        if (mapping.length <= STORE_IDX_RT
                || mapping[STORE_IDX_LT] != ((TYPE_AXIS << 24) | AXIS_LT_INDEX)
                || mapping[STORE_IDX_RT] != ((TYPE_BUTTON << 24) | KeyEvent.KEYCODE_BUTTON_L2)) return false;
        mapping[STORE_IDX_RT] = (TYPE_AXIS << 24) | AXIS_RT_INDEX;
        return true;
    }

    // Save custom mapping to SharedPreferences
    private static void saveCustomMapping(Context context) {
        if (customMapping == null) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < customMapping.length; i++) {
            sb.append(customMapping[i]);
            if (i < customMapping.length - 1) sb.append(",");
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(PREFS_KEY_MAPPING, sb.toString()).apply();
    }

    // Remove saved custom mapping from SharedPreferences
    private static void clearCustomMapping(Context context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().remove(PREFS_KEY_MAPPING).apply();
    }

    // Register for gamepad device events
    public void register() {
        connectedGamepadIds.clear();
        inputManager.registerInputDeviceListener(this, null);
        // Check on start if a gamepad is already connected
        int[] deviceIds = inputManager.getInputDeviceIds();
        for (int id : deviceIds) {
            // Guard per-device: a transient/virtual device can throw while being queried.
            try {
                InputDevice dev = inputManager.getInputDevice(id);
                if (dev != null && isGamepadDevice(dev)) {
                    connectedGamepadIds.add(id);
                }
            } catch (Throwable t) {
                Log.w("GamepadManager", "register(): scan failed for device " + id, t);
            }
        }
        if (!connectedGamepadIds.isEmpty()) {
            listener.onGamepadConnected();
        }
    }

    // Unregister from gamepad device events
    public void unregister() {
        inputManager.unregisterInputDeviceListener(this);
    }

    // True if InputDevice is a gamepad or joystick
    public static boolean isGamepadDevice(InputDevice device) {
        //Log.d("[keyboadrd]", "isGamepadDevice: " + device);
        if (isTouchOverrideEnabled()) {
            return false;
        }
        return looksLikeGamepad(device);
    }

    private static boolean looksLikeGamepad(InputDevice device) {
        if (device == null) return false;

        // Check if the device reports itself as a gamepad or joystick
        int sources = device.getSources();
        boolean isGamepadSource = ((sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD)
                || ((sources & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK)
                || ((sources & InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD);

        // Check if the device has motion ranges (e.g., analog sticks or triggers)
        boolean hasMotion = device.getMotionRanges() != null && !device.getMotionRanges().isEmpty();

        // Final decision: must be gamepad-like, have motion and keys, be physical, and not ghost
        return isGamepadSource && hasMotion;
    }

    /**
     * For the bug report: every external input device Android lists right now, what it says it
     * is, and whether we take it for a gamepad. "My gamepad is not recognised" reports held no
     * trace of the gamepad at all (report 09122026_1206).
     */
    public static String describeInputDevices(boolean touchControlsForced) {
        StringBuilder sb = new StringBuilder("Input    : ");
        StringBuilder rows = new StringBuilder();
        int external = 0, builtIn = 0;
        for (int id : InputDevice.getDeviceIds()) {
            try {
                InputDevice dev = InputDevice.getDevice(id);
                if (dev == null || dev.isVirtual()) continue;
                boolean gamepad = looksLikeGamepad(dev);
                if (!dev.isExternal() && !gamepad) {
                    builtIn++;
                    continue;
                }
                external++;
                int axes = dev.getMotionRanges() == null ? 0 : dev.getMotionRanges().size();
                rows.append("           ").append(dev.getName())
                        .append(String.format(java.util.Locale.ROOT, " [%04x:%04x] ",
                                dev.getVendorId(), dev.getProductId()))
                        .append(dev.isExternal() ? "external" : "built-in")
                        .append(", sources ").append(sourceNames(dev.getSources()))
                        .append(", ").append(axes).append(" axes -> ")
                        .append(gamepad ? "gamepad" : "not a gamepad").append('\n');
            } catch (Throwable t) {
                rows.append("           device ").append(id).append(": ").append(t).append('\n');
            }
        }
        sb.append(external).append(" external device(s) at report time, ")
                .append(builtIn).append(" built-in not listed");
        if (touchControlsForced) {
            sb.append("; on-screen controls are forced on, so gamepads are ignored");
        }
        return sb.append('\n').append(rows).toString();
    }

    private static String sourceNames(int sources) {
        StringBuilder sb = new StringBuilder();
        int[] bits = {InputDevice.SOURCE_GAMEPAD, InputDevice.SOURCE_JOYSTICK, InputDevice.SOURCE_DPAD,
                InputDevice.SOURCE_KEYBOARD, InputDevice.SOURCE_MOUSE, InputDevice.SOURCE_TOUCHSCREEN,
                InputDevice.SOURCE_TOUCHPAD};
        String[] names = {"gamepad", "joystick", "dpad", "keyboard", "mouse", "touchscreen", "touchpad"};
        for (int i = 0; i < bits.length; i++) {
            if ((sources & bits[i]) == bits[i]) sb.append(sb.length() == 0 ? "" : "+").append(names[i]);
        }
        return sb.length() == 0 ? "0x" + Integer.toHexString(sources) : sb.toString();
    }

    @Override
    public void onInputDeviceAdded(int deviceId) {
        // Dispatched on the main thread; never let a throw (e.g. a screen recorder's transient
        // virtual device) escape and crash the app.
        try {
            InputDevice dev = inputManager.getInputDevice(deviceId);
            if (dev != null && isGamepadDevice(dev)) {
                boolean wasEmpty = connectedGamepadIds.isEmpty();
                connectedGamepadIds.add(deviceId);
                if (wasEmpty) listener.onGamepadConnected();
            }
        } catch (Throwable t) {
            Log.w("GamepadManager", "onInputDeviceAdded failed", t);
        }
    }

    @Override
    public void onInputDeviceRemoved(int deviceId) {
        try {
            connectedGamepadIds.remove(deviceId);
            if (connectedGamepadIds.isEmpty()) {
                listener.onGamepadDisconnected();
            }
        } catch (Throwable t) {
            Log.w("GamepadManager", "onInputDeviceRemoved failed", t);
        }
    }

    @Override
    public void onInputDeviceChanged(int deviceId) {
        try {
            InputDevice dev = inputManager.getInputDevice(deviceId);
            if (dev == null) {
                connectedGamepadIds.remove(deviceId);
                if (connectedGamepadIds.isEmpty()) listener.onGamepadDisconnected();
                return;
            }
            if (isGamepadDevice(dev)) {
                boolean wasEmpty = connectedGamepadIds.isEmpty();
                connectedGamepadIds.add(deviceId);
                if (wasEmpty) listener.onGamepadConnected();
            } else {
                connectedGamepadIds.remove(deviceId);
                if (connectedGamepadIds.isEmpty()) listener.onGamepadDisconnected();
            }
        } catch (Throwable t) {
            Log.w("GamepadManager", "onInputDeviceChanged failed", t);
        }
    }

    // True if KeyEvent is from a gamepad or joystick
    public boolean isGamepadEvent(KeyEvent event) {
        int source = event.getSource();
        return((source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD)
                || ((source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK)
                || ((source & InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD);
    }

    // True if MotionEvent is from a gamepad or joystick
    public boolean isGamepadMotionEvent(MotionEvent event) {
        int source = event.getSource();
        return ((source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD)
                || ((source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK);
    }

    // Handle KeyEvent as gamepad button or trigger-as-button (synthesize axis)
    public boolean handleKeyEvent(KeyEvent event) {
        if (!isGamepadEvent(event)) return false;

        int keyCode = event.getKeyCode();
        boolean isPressed = event.getAction() == KeyEvent.ACTION_DOWN;

        // --- NEW: trigger-as-button handling based on sentinel mapping ---
        if (isTriggerButton(keyCode, true)) {
            // LT is configured as a button: synthesize axis a4 (full travel on down, rest on up)
            listener.onGamepadAxis(AXIS_LT_INDEX, scaleTrigger(isPressed ? 1.0f : 0.0f));
            return true; // consume
        }
        if (isTriggerButton(keyCode, false)) {
            // RT is configured as a button: synthesize axis a5
            listener.onGamepadAxis(AXIS_RT_INDEX, scaleTrigger(isPressed ? 1.0f : 0.0f));
            return true; // consume
        }

        // Regular buttons mapping (A,B,X,Y,LB,RB,SELECT,START,GUIDE,L3,R3)
        int button = mapKeyCodeToGLFWButton(keyCode);
        if (button >= 0) {
            listener.onGamepadButton(button, isPressed);
            return true;
        }
        return false;
    }

    // Handle MotionEvent: sticks, triggers (axis mode), and D-Pad (hat)
    public boolean handleMotionEvent(MotionEvent event) {
        if (!isGamepadMotionEvent(event)) return false;

        // Sticks (keep legacy mapping: X/Y = left, Z/RZ = right)
        float lx = event.getAxisValue(MotionEvent.AXIS_X);
        float ly = event.getAxisValue(MotionEvent.AXIS_Y);
        float rx = event.getAxisValue(MotionEvent.AXIS_Z);
        float ry = event.getAxisValue(MotionEvent.AXIS_RZ);
        listener.onGamepadAxis(0, lx);
        listener.onGamepadAxis(1, ly);
        listener.onGamepadAxis(2, rx);
        listener.onGamepadAxis(3, ry);

        // --- NEW: triggers in axis mode only ---
        // If a trigger is configured as AXIS, read analog value (with fallbacks) and send to a4/a5.
        if (isTriggerAxisMode(true)) {
            float lt = readTriggerAxis(event, true);
            listener.onGamepadAxis(AXIS_LT_INDEX, scaleTrigger(clamp01(lt)));
        }
        if (isTriggerAxisMode(false)) {
            float rt = readTriggerAxis(event, false);
            listener.onGamepadAxis(AXIS_RT_INDEX, scaleTrigger(clamp01(rt)));
        }

        // D-Pad (hat) — unchanged
        float hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X);
        float hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
        char dpadState = 0;
        if (hatY < -0.5f) dpadState |= 0x01; // up
        if (hatY > 0.5f) dpadState |= 0x04; // down
        if (hatX < -0.5f) dpadState |= 0x08; // left
        if (hatX > 0.5f) dpadState |= 0x02; // right
        listener.onGamepadDpad(0, dpadState);

        return true;
    }

    // Map Android keycode to logical button index (0-10), or -1 if not found
    private int mapKeyCodeToGLFWButton(int keyCode) {
        int[] mapping = getCurrentMapping();
        // IMPORTANT: only check the first 11 logical button slots; ignore extended LT/RT storage.
        int len = Math.min(mapping.length, GAMEPAD_BUTTON_COUNT);
        for (int i = 0; i < len; i++) {
            if (mapping[i] == keyCode) return i;
        }
        return -1;
    }

     /* ========================= NEW: helpers for triggers ========================= */

    // Returns true if LT/RT is configured as TYPE_BUTTON matching this keyCode.
    private boolean isTriggerButton(int keyCode, boolean left) {
        int code = getTriggerConfig(left);
        if (!isSentinel(code)) return false;
        int type = (code & TYPE_MASK) >>> 24;
        int val  = (code & VALUE_MASK);
        // If TYPE is BUTTON, check if this keyCode matches the configured one.
        return (type == TYPE_BUTTON) && (val == keyCode);
    }

    // Returns true if LT/RT is configured as TYPE_AXIS (we then read analog input and send to a4/a5).
    private boolean isTriggerAxisMode(boolean left) {
        int code = getTriggerConfig(left);
        if (!isSentinel(code)) return true; // no custom config => default to axis mode
        int type = (code & TYPE_MASK) >>> 24;
        return type == TYPE_AXIS;
    }

    // Get raw stored value at STORE_IDX_LT/RT; returns 0 if no custom/too short.
    private int getTriggerConfig(boolean left) {
        int[] m = getCurrentMapping();
        int idx = left ? STORE_IDX_LT : STORE_IDX_RT;
        if (m == DEFAULT_MAPPING) return 0; // default has no trigger entries; treat as axis mode
        if (m != null && idx < m.length) return m[idx];
        return 0;
    }

    // Whether code looks like a sentinel (TYPE in high byte)
    private boolean isSentinel(int code) {
        int type = (code & TYPE_MASK) >>> 24;
        return (type == TYPE_AXIS) || (type == TYPE_BUTTON);
    }

    // Read trigger axis with capability checks and short fallbacks.
    // Uses getMotionRange(axis, source) (and plain getMotionRange(axis) as a backup)
    // because getAxisValue() often returns 0.0 for unsupported axes.
    private float readTriggerAxis(MotionEvent ev, boolean left) {
        InputDevice d = ev.getDevice();
        if (d == null) return 0f;

        // Z/RZ and RX/RY are deliberately NOT in this list. handleMotionEvent already claims
        // Z/RZ as the right stick, and on most Android pads that is exactly what they are, so
        // using them as a trigger fallback made the right stick press LT/RT: pads that expose no
        // LTRIGGER/BRAKE fell through to Z and reported stick deflection as a held trigger.
        final int[] axes = left
                ? new int[]{
                MotionEvent.AXIS_LTRIGGER,
                MotionEvent.AXIS_BRAKE,
                MotionEvent.AXIS_GENERIC_1,
                MotionEvent.AXIS_GENERIC_3
        }
                : new int[]{
                MotionEvent.AXIS_RTRIGGER,
                MotionEvent.AXIS_GAS,
                MotionEvent.AXIS_GENERIC_2,
                MotionEvent.AXIS_GENERIC_4
        };

        final int src = ev.getSource();
        for (int ax : axes) {
            // Check support: with source (more strict) and without (broader)
            if (d.getMotionRange(ax, src) != null || d.getMotionRange(ax) != null) {
                float v = ev.getAxisValue(ax);
                // Clamp to [0..1]. The negative half is dropped rather than mirrored: the old
                // "v = -v" turned a trigger resting at -1 into a fully held one, which is the
                // stuck-LT symptom. Android documents LTRIGGER/RTRIGGER/BRAKE/GAS as [0..1], so
                // this only ever engages on a pad that misreports its range - and dropping the
                // low half of the travel is harmless next to a permanently pressed trigger.
                if (v < 0f) v = 0f;
                if (v > 1f) v = 1f;
                return v;
            }
        }
        return 0f;
    }

    private float clamp01(float v) {
        if (v < 0f) return 0f;
        if (v > 1f) return 1f;
        return v;
    }
    /* ======================= end of NEW helpers ======================= */
}
