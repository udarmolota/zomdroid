package com.zomdroid.input;

import android.graphics.Color;

import androidx.annotation.NonNull;

import com.zomdroid.R;

public class ControlElementDescription {
    public enum Icon {
        NO_ICON(R.drawable.ic_void),
        GAMEPAD_BACK_ICON(R.drawable.mt_icon_stack),
        GAMEPAD_START_ICON(R.drawable.mt_icon_menu),
        EYE_ICON(R.drawable.mt_icon_eye),
        KEYBOARD_ICON(R.drawable.mt_icon_keyboard);
        public final int resId;

        Icon(int resId) {
            this.resId = resId;
        }
    }

    public enum Style {
        OUTLINE,
        FILLED,
        GLASS,
        /**
         * The look of a console gamepad drawn on glass: a pale see-through fill whatever the
         * button's colour, the contour in the button's colour (so A/B/X/Y can carry theirs), a
         * white label, rounded corners on rectangular buttons, and a D-pad of four round keys with
         * arrows. The default gamepad layout uses it. Layouts saved before it existed have other
         * styles (or none = {@link #DEFAULT_STYLE}) and look as they did.
         */
        CONSOLE
    }

    /** The pale fill and the label colour of {@link Style#CONSOLE}. */
    public static final int CONSOLE_FILL_COLOR = 0xFFCCCCCC;
    public static final int CONSOLE_LABEL_COLOR = 0xFFFFFFFF;
    /** The colour every control has unless its layout says otherwise. */
    public static final int DEFAULT_COLOR = 0xFFCCCCCC;

    /**
     * Console style only: A/B/X/Y in the gamepad's own colours, whatever the layout says; 0 for
     * any other button. Other styles draw them in the button's colour like everything else.
     */
    public static int consoleFaceColor(Iterable<GLFWBinding> bindings) {
        for (GLFWBinding b : bindings) {
            switch (b) {
                case GAMEPAD_BUTTON_A: return 0xFF60C040;
                case GAMEPAD_BUTTON_B: return 0xFFE04040;
                case GAMEPAD_BUTTON_X: return 0xFF4090F0;
                case GAMEPAD_BUTTON_Y: return 0xFFF0C830;
                default: break;
            }
        }
        return 0;
    }

    public final float centerXRelative;
    public final float centerYRelative;
    public final float scale;
    public final AbstractControlElement.Type type;
    public final GLFWBinding[] bindings;
    public final String text;
    public final int color;
    public final int alpha;
    public final AbstractControlElement.InputType inputType;
    public final Icon icon;
    public final boolean isToggle;
    public final float sensitivity;
    public final Style style;
    /** Filename of a user-supplied icon image stored in the instance's controls/icons folder; null = use built-in {@link #icon}. */
    public final String iconFile;
    /** When true a custom iconFile is drawn with its original colors (not tinted by the button color). */
    public final boolean noTint;
    /**
     * Touchpad only: when true a short tap does NOT send a left click - the pad just moves the
     * cursor and clicking is done deliberately with the on-screen mouse buttons. Asked for by
     * server admins: while dragging the cursor an accidental tap clicks whatever is underneath,
     * which on an admin account fires real admin actions. Inverted (default false = tap clicks,
     * today's behaviour) so layouts saved before this field existed deserialize unchanged - Gson
     * fills absent booleans with false.
     */
    public final boolean tapDisabled;
    /**
     * Touchpad only: draw no frame (just the translucent fill) and no "TOUCH" label - for a large
     * pad that covers half the screen. Asked for by a player; absent in older layouts = false = drawn.
     */
    public final boolean noOutline;
    public final boolean noLabel;
    /**
     * Touchpad only: in the game the pad is not drawn and catches touches anywhere on the screen
     * that no other element takes (it gets them last). The editor still shows it at its own size
     * so it can be selected. Absent in older layouts = false.
     */
    public final boolean fullScreen;
    /**
     * Size of a custom iconFile relative to its default box (1 = 100%). Absent in older layouts =
     * 0, read as 100% through {@link #iconScaleOrDefault()}.
     */
    public final float iconScale;

    public static final float DEFAULT_SENSITIVITY = 2.0f;
    public static final Style DEFAULT_STYLE = Style.OUTLINE;
    public static final float MIN_SENSITIVITY = 0.25f;
    public static final float MAX_SENSITIVITY = 8.0f;
    public static final float MIN_ICON_SCALE = 0.5f;
    public static final float MAX_ICON_SCALE = 1.5f;

    public ControlElementDescription(float centerXRelative, float centerYRelative, float scale,
                                     @NonNull AbstractControlElement.Type type, @NonNull GLFWBinding[] bindings,
                                     String text, int color, int alpha,
                                     AbstractControlElement.InputType inputType, @NonNull Icon icon, boolean isToggle) {
        this(centerXRelative, centerYRelative, scale, type, bindings, text, color, alpha,
                inputType, icon, isToggle, DEFAULT_SENSITIVITY);
    }

    public ControlElementDescription(float centerXRelative, float centerYRelative, float scale,
                                     @NonNull AbstractControlElement.Type type, @NonNull GLFWBinding[] bindings,
                                     String text, int color, int alpha,
                                     AbstractControlElement.InputType inputType, @NonNull Icon icon,
                                     boolean isToggle, float sensitivity) {
        this(centerXRelative, centerYRelative, scale, type, bindings, text, color, alpha,
                inputType, icon, isToggle, sensitivity, DEFAULT_STYLE);
    }

    public ControlElementDescription(float centerXRelative, float centerYRelative, float scale,
                                     @NonNull AbstractControlElement.Type type, @NonNull GLFWBinding[] bindings,
                                     String text, int color, int alpha,
                                     AbstractControlElement.InputType inputType, @NonNull Icon icon,
                                     boolean isToggle, float sensitivity, Style style) {
        this(centerXRelative, centerYRelative, scale, type, bindings, text, color, alpha,
                inputType, icon, isToggle, sensitivity, style, null, false, false);
    }

    public ControlElementDescription(float centerXRelative, float centerYRelative, float scale,
                                     @NonNull AbstractControlElement.Type type, @NonNull GLFWBinding[] bindings,
                                     String text, int color, int alpha,
                                     AbstractControlElement.InputType inputType, @NonNull Icon icon,
                                     boolean isToggle, float sensitivity, Style style,
                                     String iconFile, boolean noTint) {
        this(centerXRelative, centerYRelative, scale, type, bindings, text, color, alpha,
                inputType, icon, isToggle, sensitivity, style, iconFile, noTint, false);
    }

    public ControlElementDescription(float centerXRelative, float centerYRelative, float scale,
                                     @NonNull AbstractControlElement.Type type, @NonNull GLFWBinding[] bindings,
                                     String text, int color, int alpha,
                                     AbstractControlElement.InputType inputType, @NonNull Icon icon,
                                     boolean isToggle, float sensitivity, Style style,
                                     String iconFile, boolean noTint, boolean tapDisabled) {
        this(centerXRelative, centerYRelative, scale, type, bindings, text, color, alpha,
                inputType, icon, isToggle, sensitivity, style, iconFile, noTint, tapDisabled, false, false);
    }

    public ControlElementDescription(float centerXRelative, float centerYRelative, float scale,
                                     @NonNull AbstractControlElement.Type type, @NonNull GLFWBinding[] bindings,
                                     String text, int color, int alpha,
                                     AbstractControlElement.InputType inputType, @NonNull Icon icon,
                                     boolean isToggle, float sensitivity, Style style,
                                     String iconFile, boolean noTint, boolean tapDisabled,
                                     boolean noOutline, boolean noLabel) {
        this(centerXRelative, centerYRelative, scale, type, bindings, text, color, alpha,
                inputType, icon, isToggle, sensitivity, style, iconFile, noTint, tapDisabled,
                noOutline, noLabel, 1f);
    }

    public ControlElementDescription(float centerXRelative, float centerYRelative, float scale,
                                     @NonNull AbstractControlElement.Type type, @NonNull GLFWBinding[] bindings,
                                     String text, int color, int alpha,
                                     AbstractControlElement.InputType inputType, @NonNull Icon icon,
                                     boolean isToggle, float sensitivity, Style style,
                                     String iconFile, boolean noTint, boolean tapDisabled,
                                     boolean noOutline, boolean noLabel, float iconScale) {
        this(centerXRelative, centerYRelative, scale, type, bindings, text, color, alpha,
                inputType, icon, isToggle, sensitivity, style, iconFile, noTint, tapDisabled,
                noOutline, noLabel, iconScale, false);
    }

    public ControlElementDescription(float centerXRelative, float centerYRelative, float scale,
                                     @NonNull AbstractControlElement.Type type, @NonNull GLFWBinding[] bindings,
                                     String text, int color, int alpha,
                                     AbstractControlElement.InputType inputType, @NonNull Icon icon,
                                     boolean isToggle, float sensitivity, Style style,
                                     String iconFile, boolean noTint, boolean tapDisabled,
                                     boolean noOutline, boolean noLabel, float iconScale,
                                     boolean fullScreen) {
        this.centerXRelative = centerXRelative;
        this.centerYRelative = centerYRelative;
        this.scale = scale;
        this.type = type;
        this.bindings = bindings;
        this.text = text;
        this.color = color;
        this.alpha = alpha;
        this.inputType = inputType;
        this.icon = icon;
        this.isToggle = isToggle;
        this.sensitivity = sensitivity;
        this.style = (style != null) ? style : DEFAULT_STYLE;
        this.iconFile = iconFile;
        this.noTint = noTint;
        this.tapDisabled = tapDisabled;
        this.noOutline = noOutline;
        this.noLabel = noLabel;
        this.iconScale = iconScale;
        this.fullScreen = fullScreen;
        validate();
    }

    /** {@link #iconScale} clamped to the editor's range; 0 (an older layout) is 100%. */
    public float iconScaleOrDefault() {
        if (!(iconScale > 0f)) return 1f;
        return Math.max(MIN_ICON_SCALE, Math.min(MAX_ICON_SCALE, iconScale));
    }

    public static ControlElementDescription getDefaultForType(AbstractControlElement.Type type) {
        switch (type) {
            case BUTTON_CIRCLE:
            case BUTTON_RECT:
                return new ControlElementDescription(0.5f, 0.5f, 1.f, type,
                        new GLFWBinding[]{GLFWBinding.GAMEPAD_BUTTON_A}, "A", Color.LTGRAY, 150,
                        AbstractControlElement.InputType.GAMEPAD, Icon.NO_ICON, false);
            case DPAD:
                return new ControlElementDescription(0.5f, 0.5f, 1.f, type,
                        new GLFWBinding[]{}, null, Color.LTGRAY, 150,
                        AbstractControlElement.InputType.GAMEPAD, Icon.NO_ICON, false);

            case DPAD_UP:
                return new ControlElementDescription(
                        0.5f, 0.5f, 1.f, type,
                        new GLFWBinding[]{ GLFWBinding.GAMEPAD_DPAD_UP },
                        null, Color.LTGRAY, 150,
                        AbstractControlElement.InputType.GAMEPAD, Icon.NO_ICON, false);

            case DPAD_RIGHT:
                return new ControlElementDescription(
                        0.5f, 0.5f, 1.f, type,
                        new GLFWBinding[]{ GLFWBinding.GAMEPAD_DPAD_RIGHT },
                        null, Color.LTGRAY, 150,
                        AbstractControlElement.InputType.GAMEPAD, Icon.NO_ICON, false);

            case DPAD_DOWN:
                return new ControlElementDescription(
                        0.5f, 0.5f, 1.f, type,
                        new GLFWBinding[]{ GLFWBinding.GAMEPAD_DPAD_DOWN },
                        null, Color.LTGRAY, 150,
                        AbstractControlElement.InputType.GAMEPAD, Icon.NO_ICON, false);

            case DPAD_LEFT:
                return new ControlElementDescription(
                        0.5f, 0.5f, 1.f, type,
                        new GLFWBinding[]{ GLFWBinding.GAMEPAD_DPAD_LEFT },
                        null, Color.LTGRAY, 150,
                        AbstractControlElement.InputType.GAMEPAD, Icon.NO_ICON, false);

            case STICK:
                return new ControlElementDescription(0.5f, 0.5f, 1.f, type,
                        new GLFWBinding[]{GLFWBinding.LEFT_JOYSTICK}, null, Color.LTGRAY, 255,
                        AbstractControlElement.InputType.GAMEPAD, Icon.NO_ICON, false);
            case STICK_WASD:
                return new ControlElementDescription(
                        0.14f, 0.70f, 1.f, type,
                        new GLFWBinding[0], null, Color.LTGRAY, 255,
                        AbstractControlElement.InputType.MNK, Icon.NO_ICON, false);

            case STICK_MOUSE:
                return new ControlElementDescription(
                        0.86f, 0.70f, 1.f, type,
                        new GLFWBinding[0], null, Color.LTGRAY, 255,
                        AbstractControlElement.InputType.MNK, Icon.NO_ICON, false);
            case TOUCHPAD:
                return new ControlElementDescription(
                        0.5f, 0.75f, 1.0f, type,
                        new GLFWBinding[0],
                        null, Color.LTGRAY, 128,
                        AbstractControlElement.InputType.MNK,
                        Icon.NO_ICON, false);
            case SCROLL_BAR:
                return new ControlElementDescription(
                        0.92f, 0.5f, 1.0f, type,
                        new GLFWBinding[0],
                        null, Color.LTGRAY, 150,
                        AbstractControlElement.InputType.MNK,
                        Icon.NO_ICON, false, DEFAULT_SENSITIVITY);
            case RADIAL_MENU:
                return new ControlElementDescription(
                        0.5f, 0.5f, 1.0f, type,
                        new GLFWBinding[0],
                        "ZOOM", Color.LTGRAY, 200,
                        AbstractControlElement.InputType.GAMEPAD,
                        Icon.NO_ICON, false, DEFAULT_SENSITIVITY);
            default:
                throw new IllegalArgumentException("Unrecognized type " + type.name());
        }
    }

    private void validate() {
        // scale
        float maxScale = AbstractControlElement.maxScale(this.type);
        if (this.scale < AbstractControlElement.MIN_SCALE || this.scale > maxScale) {
            throw new IllegalStateException("Scale must be in [" +
                    AbstractControlElement.MIN_SCALE + ", " + maxScale + "]");
        }

        // center (exclusive 0..1)
        if (this.centerXRelative <= 0.f || this.centerXRelative >= 1.f
                || this.centerYRelative <= 0.f || this.centerYRelative >= 1.f) {
            throw new IllegalStateException("Relative center must be in (0,1), got x=" +
                    this.centerXRelative + " y=" + this.centerYRelative);
        }

        // alpha
        if (this.alpha < 0 || this.alpha > 255) {
            throw new IllegalStateException("Alpha must be in [0,255], got " + this.alpha);
        }

        // bindings not null
        for (GLFWBinding b : this.bindings) {
            if (b == null) throw new IllegalStateException("Null binding is not allowed");
        }

        final boolean isMNK = (this.inputType == AbstractControlElement.InputType.MNK);
        final boolean isGAMEPAD = (this.inputType == AbstractControlElement.InputType.GAMEPAD);

        // --- hard rules for fixed MNK sticks ---
        if (this.type == AbstractControlElement.Type.STICK_WASD
                || this.type == AbstractControlElement.Type.STICK_MOUSE) {

            if (this.inputType != AbstractControlElement.InputType.MNK) {
                throw new IllegalStateException(this.type.name() + " must have MNK inputType");
            }

            int count = (this.bindings == null) ? 0 : this.bindings.length;

            if (count != 0) {
                throw new IllegalStateException(this.type.name()
                        + " must have 0 bindings, got " + count);
            }
        }

        // --- MNK rules ---
        if (isMNK) {

            // TOUCHPAD не требует биндингов — просто пропускаем проверки биндингов
            if (this.type != AbstractControlElement.Type.TOUCHPAD) {

                // Композитный DPAD и STICK в MNK используют 4 биндинга (WASD/стрелки)
                if (this.type == AbstractControlElement.Type.DPAD || this.type == AbstractControlElement.Type.STICK) {
                    if (this.bindings.length != 4) {
                        throw new IllegalStateException("DPAD/STICK with MNK input must have exactly 4 bindings, got " +
                                this.bindings.length);
                    }
                }

                // Split-DPAD (UP/RIGHT/DOWN/LEFT) в MNK — ровно 1 биндинг на элемент
                if (this.type == AbstractControlElement.Type.DPAD_UP
                        || this.type == AbstractControlElement.Type.DPAD_RIGHT
                        || this.type == AbstractControlElement.Type.DPAD_DOWN
                        || this.type == AbstractControlElement.Type.DPAD_LEFT) {
                    if (this.bindings.length != 1) {
                        throw new IllegalStateException("Split-DPAD with MNK input must have exactly 1 binding, got " +
                                this.bindings.length);
                    }
                }
            }
        }

        // --- GAMEPAD rules ---
        if (isGAMEPAD) {

            if (this.type == AbstractControlElement.Type.STICK) {
                if (this.bindings.length != 1) {
                    throw new IllegalStateException("STICK with GAMEPAD input must have exactly 1 binding, got " +
                            this.bindings.length);
                }
                if (this.bindings[0] != GLFWBinding.LEFT_JOYSTICK
                        && this.bindings[0] != GLFWBinding.RIGHT_JOYSTICK) {
                    throw new IllegalStateException("STICK with GAMEPAD input must bind to LEFT_JOYSTICK or RIGHT_JOYSTICK, got " +
                            this.bindings[0]);
                }
            }
        }
    }
}
