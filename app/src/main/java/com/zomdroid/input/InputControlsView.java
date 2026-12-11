package com.zomdroid.input;

import static android.content.Context.MODE_PRIVATE;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.util.Log;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.zomdroid.AppStorage;
import com.zomdroid.C;
import com.zomdroid.R;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

public class InputControlsView extends View {
    private static final String LOG_TAG = InputControlsView.class.getName();
    private ArrayList<AbstractControlElement> controlElements = new ArrayList<>();
    boolean isEditMode = false;
    boolean showPressFeedback = true;
    AbstractControlElement selectedElement;
    AbstractControlElement pointerOverElement;
    public float pixelScale = 1.f;
    /**
     * Set when the game draws its own cursor ("Lock cursor to window" in its options). The
     * on-screen mouse elements then skip their arrow: the game's cursor already follows them,
     * so the player sees one cursor, as with a real mouse.
     */
    public boolean gameDrawsCursor = false;
    GestureDetector gestureDetector;
    private Gson gson = new Gson();
    private SharedPreferences sharedPreferences;
    private String instanceName = null;
    // Per-instance haptic flag, pushed in by GameActivity; see setVibrateOnTouch().
    private boolean vibrateOnTouch = false;
    private Boolean isGamepadConnected = null;
    private InputMode currentInputMode = InputMode.ALL;
    private final Context context;
    private String controlsSavePath = null;
    private boolean overlayHidden = false;
    private boolean isKeyboardConnected = false;
    private KeyboardToggleListener keyboardToggleListener;
    private float renderScale = 1f;

    private ElementSettingsController elementSettingsController;

    // Editor grid (from RimDroid, fine step only, always on in the editor): drawn behind the
    // elements, and a dragged element's centre lands on the nearest node when the finger lifts -
    // snapping on every move made it jump. In dp, so it is the same physical size on every screen.
    private static final float GRID_STEP_DP = 12f;
    private final android.graphics.Paint gridPaint = new android.graphics.Paint();
    private boolean editMoved;

    public InputControlsView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        this.context = context;
        //this.currentInputMode = InputMode.ALL;
        this.sharedPreferences = context.getSharedPreferences(C.shprefs.NAME, MODE_PRIVATE);

        this.gestureDetector = new GestureDetector(context, new GestureDetector.OnGestureListener() {
            @Override
            public boolean onDown(@NonNull MotionEvent e) {

                return true;
            }

            @Override
            public void onShowPress(@NonNull MotionEvent e) {

            }

            @Override
            public boolean onSingleTapUp(@NonNull MotionEvent e) {
                if (pointerOverElement == null) return false;
                selectElement(pointerOverElement);
                return true;
            }

            @Override
            public boolean onScroll(@Nullable MotionEvent e1, @NonNull MotionEvent e2, float distanceX, float distanceY) {
                if (pointerOverElement == null) return false;
                pointerOverElement.moveCenterPosition(-distanceX, -distanceY);
                editMoved = true;
                return true;
            }

            @Override
            public void onLongPress(@NonNull MotionEvent e) {
                showAddElementDialog();
            }

            @Override
            public boolean onFling(@Nullable MotionEvent e1, @NonNull MotionEvent e2, float velocityX, float velocityY) {
                return false;
            }
        });
    }

    private void showAddElementDialog() {
        java.util.List<AbstractControlElement.Type> palette = new java.util.ArrayList<>();
        for (AbstractControlElement.Type t : AbstractControlElement.Type.values()) {
            if (isCreatable(t)) palette.add(t);
        }

        ArrayAdapter<AbstractControlElement.Type> adapter =
                new ArrayAdapter<AbstractControlElement.Type>(this.getContext(),
                        R.layout.spinner_item,
                        palette) {
                    @Override
                    public android.view.View getView(int position, android.view.View convertView, android.view.ViewGroup parent) {
                        android.view.View view = super.getView(position, convertView, parent);
                        ((android.widget.TextView) view).setText(ControlLabels.type(getContext(), getItem(position)));
                        view.setPadding(
                                (int)(16 * getContext().getResources().getDisplayMetrics().density),
                                view.getPaddingTop(),
                                view.getPaddingRight(),
                                view.getPaddingBottom()
                        );
                        return view;
                    }
                };

        new MaterialAlertDialogBuilder(this.getContext())
                .setTitle(this.getContext().getString(R.string.controls_editor_add_element))
                .setAdapter(adapter, (dialog, i) -> {
                    AbstractControlElement.Type type = adapter.getItem(i);
                    if (type == null) return;
                    ControlElementDescription description = ControlElementDescription.getDefaultForType(type);
                    controlElements.add(AbstractControlElement.fromDescription(this, description));
                    invalidate();
                })
                .create()
                .show();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        this.pixelScale = (float) w / 2560;

        if (this.controlElements.isEmpty()) {
            loadControlElementsFromDisk();
        } else {
            // recreate all elements
            for (int i = 0; i < this.controlElements.size(); i++) {
                AbstractControlElement controlElement = this.controlElements.get(i);
                ControlElementDescription description = controlElement.describe();
                controlElement = AbstractControlElement.fromDescription(this, description);
                this.controlElements.set(i, controlElement);
            }
        }
        if (currentInputMode != null) {
            applyInputMode(currentInputMode);
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        //System.out.println("[mixed b] onDraw called");
        if (isEditMode) drawGrid(canvas);

        for (AbstractControlElement controlElement : controlElements) {
            boolean visible = controlElement.isVisible();
            if (!controlElement.isVisible()) {
                continue; // skip invisible elements
            }
            AbstractControlElement.InputType type = controlElement.getInputType();
            if (controlElement instanceof ButtonControlElement) {
                ButtonControlElement button = (ButtonControlElement) controlElement;
                //System.out.println("[mixed b] drawing button: " + button.getText()+ ", type: " + type+", visible "+visible);
            }
            controlElement.draw(canvas);
        }
    }

    private void drawGrid(Canvas canvas) {
        float step = GRID_STEP_DP * getResources().getDisplayMetrics().density;
        gridPaint.setColor(0x26FFFFFF);
        gridPaint.setStrokeWidth(1f);
        for (float x = step; x < getWidth(); x += step) canvas.drawLine(x, 0, x, getHeight(), gridPaint);
        for (float y = step; y < getHeight(); y += step) canvas.drawLine(0, y, getWidth(), y, gridPaint);
    }

    /** The element just dragged: its centre onto the nearest grid node. */
    private void snapToGrid(AbstractControlElement element) {
        float step = GRID_STEP_DP * getResources().getDisplayMetrics().density;
        // Elements expose only their X centre; the description has both.
        ControlElementDescription d = element.describe();
        float x = Math.round(d.centerXRelative * getWidth() / step) * step;
        float y = Math.round(d.centerYRelative * getHeight() / step) * step;
        // The layout stores the centre as a fraction strictly inside 0..1.
        x = Math.max(1f, Math.min(getWidth() - 1f, x));
        y = Math.max(1f, Math.min(getHeight() - 1f, y));
        element.setCenterPosition(x, y);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (isEditMode) {
            int editAction = e.getActionMasked();
            if (editAction == MotionEvent.ACTION_DOWN) editMoved = false;
            if ((editAction == MotionEvent.ACTION_UP || editAction == MotionEvent.ACTION_CANCEL)
                    && editMoved && pointerOverElement != null) {
                editMoved = false;
                snapToGrid(pointerOverElement);
            }
            /* this is here and not in gesture detector because longpressEnabled should be set before
            detector processes motion event */
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (selectedElement != null) deselectElement();
                pointerOverElement = null;
                gestureDetector.setIsLongpressEnabled(true);

                float x = e.getX();
                float y = e.getY();
                for (AbstractControlElement element : controlElements) {
                    if (element.isPointOver(x, y)) {
                        pointerOverElement = element;
                        gestureDetector.setIsLongpressEnabled(false);
                        break;
                    }
                }
            }
            return gestureDetector.onTouchEvent(e);
        } else {
            int action = e.getActionMasked();
            boolean consumed = false;
            // Эти события несут состояние всех pointers — их лучше раздать всем
            boolean broadcast =
                    action == MotionEvent.ACTION_MOVE ||
                            action == MotionEvent.ACTION_UP ||
                            action == MotionEvent.ACTION_POINTER_UP ||
                            action == MotionEvent.ACTION_CANCEL;

            if (broadcast) {
                for (AbstractControlElement controlElement : controlElements) {
                    if (!controlElement.isVisible()) continue;
                    consumed |= controlElement.handleMotionEvent(e);
                }
                return consumed;
            }

            // DOWN/POINTER_DOWN: можно оставить “первый захватил”
            // A full-screen touchpad covers everything, so it goes last: buttons and sticks on top
            // of it keep their touches.
            for (AbstractControlElement controlElement : controlElements) {
                if (!controlElement.isVisible() || catchesWholeScreen(controlElement)) continue;
                if (controlElement.handleMotionEvent(e)) return true;
            }
            for (AbstractControlElement controlElement : controlElements) {
                if (!controlElement.isVisible() || !catchesWholeScreen(controlElement)) continue;
                if (controlElement.handleMotionEvent(e)) return true;
            }
            return false;
        }
    }

    private static boolean catchesWholeScreen(AbstractControlElement element) {
        return element instanceof TouchpadControlElement
                && ((TouchpadControlElement) element).catchesWholeScreen();
    }

    private void selectElement(@NonNull AbstractControlElement element) {
        this.selectedElement = element;
        this.selectedElement.setHighlighted(true);

        if (this.elementSettingsController != null) {
            this.elementSettingsController.fromLeft = this.selectedElement.getCenterX() > (float) this.getWidth() / 2;
            this.elementSettingsController.open();
        }
    }

    private void deselectElement() {
        if (this.selectedElement == null) return;
        if (this.elementSettingsController != null) this.elementSettingsController.close();
        this.selectedElement.setHighlighted(false);
        this.selectedElement = null;
    }

    private void moveSelectedElement(float x, float y) {
        selectedElement.setCenterPosition(x, y);
        if (this.elementSettingsController != null) {
            boolean isLeft = x > (float) this.getWidth() / 2;
            if (isLeft != this.elementSettingsController.fromLeft) {
                this.elementSettingsController.fromLeft = isLeft;
                this.elementSettingsController.open();
            }
        }
    }

    public AbstractControlElement getSelectedElement() {
        return this.selectedElement;
    }

    public void deleteSelectedElement() {
        if (this.selectedElement == null) return;
        if (this.elementSettingsController != null) this.elementSettingsController.hide();
        this.controlElements.remove(this.selectedElement);
        this.selectedElement = null;
        invalidate();
    }

    public void setEditMode(boolean value) {
        this.isEditMode = value;
    }

    public void loadControlElementsFromDisk() {
        String json = null;

        File cfgFile = getControlsConfigFileInGameDir();
        if (cfgFile != null && cfgFile.isFile()) {
            try (FileInputStream fis = new FileInputStream(cfgFile)) {
                byte[] bytes = new byte[(int) cfgFile.length()];
                int read = fis.read(bytes);
                if (read > 0) {
                    json = new String(bytes, Charset.defaultCharset());
                }
            } catch (IOException e) {
                Log.d(LOG_TAG, "Failed to read controls config from file: " + e);
            }
        }

        // If there is no per-game file yet, fall back to the layout saved in SharedPreferences.
        //if (json == null) {
        //    json = this.sharedPreferences.getString(C.shprefs.keys.INPUT_CONTROLS, null);
        //}

        // If nothing was saved yet, load the bundled default gamepad layout.
        if (json == null) {
            try (InputStream is = getContext().getAssets().open(C.assets.DEFAULT_CONTROLS)) {
                byte[] bytes = new byte[is.available()];
                is.read(bytes);
                json = new String(bytes, Charset.defaultCharset());
            } catch (IOException e) {
                Log.d(LOG_TAG, e.toString());
                return;
            }
        }

        if (json == null) return;

        // Important bug fix:
        // Loading must replace the current layout, not append to it.
        // Background ImageView changes can cause extra layout/size passes, and an append-style load
        // can stack the default gamepad layout and the VKBD layout on top of each other.
        replaceControlsFromJson(json, false);
    }

    public void saveControlElementsToDisk() {
        ArrayList<ControlElementDescription> descriptions = new ArrayList<>();
        for (AbstractControlElement element : controlElements) {
            descriptions.add(element.describe());
        }
        if (descriptions.isEmpty()) return;
        String json = this.gson.toJson(descriptions);

        this.sharedPreferences
                .edit()
                .putString(C.shprefs.keys.INPUT_CONTROLS, json)
                .apply();

        File cfgFile = getControlsConfigFileInGameDir();
        if (cfgFile != null) {
            try {
                File parent = cfgFile.getParentFile();
                if (parent != null && !parent.exists()) {
                    // mkdirs() на всякий случай, вдруг Zomboid папки не было
                    parent.mkdirs();
                }
                try (FileOutputStream fos = new FileOutputStream(cfgFile, false)) {
                    fos.write(json.getBytes(Charset.defaultCharset()));
                }
            } catch (IOException e) {
                Log.d(LOG_TAG, "Failed to write controls config to file: " + e);
            }
        }
    }

    public void setElementSettingsController(ElementSettingsController elementSettingsController) {
        this.elementSettingsController = elementSettingsController;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
    }

    public abstract static class ElementSettingsController {
        protected boolean fromLeft;
        protected abstract void open();
        protected abstract void close();
        protected abstract void hide();
    }

    public void applyInputMode(InputMode mode) {
        if (mode == null) {return;}
        //boolean changed = currentInputMode != mode;
        this.currentInputMode = mode;
        //System.out.println("[mixed b] mode "+mode+", currentInputMode "+currentInputMode);
        for (AbstractControlElement element : controlElements) {
            boolean visible;
            if (overlayHidden) {
                visible = isOverlayToggleElement(element) || isKeyboardToggleElement(element);
            } else {
                if (isOverlayToggleElement(element)|| isKeyboardToggleElement(element)) {
                    visible = true;
                } else {
                    switch (mode) {
                        case MNK:
                            visible = element.getInputType() == AbstractControlElement.InputType.MNK;
                            break;
                        case GAMEPAD:
                            visible = element.getInputType() == AbstractControlElement.InputType.GAMEPAD;
                            break;
                        case ALL:
                            visible = true;
                            break;
                        default:
                            visible = false;
                    }
                }
            }
            //System.out.println("[mixed b] applyInputType "+element.getInputType()+", visible "+visible);
            element.setVisible(visible);
        }

        //if (changed) {
        invalidate();
        //}
    }

    public void setGamepadConnected(boolean connected) {
        //if (isGamepadConnected != null && isGamepadConnected View.Visible== connected) return;
        isGamepadConnected = connected;
        if (getWindowToken() != null && isShown()) {
            applyInputMode(connected ? InputMode.MNK : InputMode.ALL);
        }
    }

    public void setKeyboardConnected(boolean connected) {
        isKeyboardConnected = connected;
    }

    public void showTextInputOverlay() {
        if (keyboardToggleListener != null) {
            keyboardToggleListener.onToggleSystemKeyboard();
        }
    }

    public enum InputMode {
        MNK,
        GAMEPAD,
        ALL
    }

    public InputMode getCurrentInputMode() {
        return currentInputMode;
    }

    private static boolean isCreatable(AbstractControlElement.Type t) {
        switch (t) {
            case DPAD_UP:
            case DPAD_RIGHT:
            case DPAD_DOWN:
            case DPAD_LEFT:
                return false;
            default:
                return true;  // BUTTON_RECT, BUTTON_CIRCLE, DPAD, STICK
        }
    }

    /**
     * <home>/instances/<instanceName>/game/controls/controls.json
     */
    @Nullable
    private File getControlsConfigFileInGameDir() {
        String homePath = AppStorage.requireSingleton().getHomePath();
        if (homePath == null || homePath.isEmpty()) return null;

        File instancesRoot = new File(homePath, "instances");
        if (!instancesRoot.isDirectory()) return null;

        File inst;
        if (instanceName != null && !instanceName.isEmpty()) {
            // Per-instance path
            inst = new File(instancesRoot, instanceName);
        } else {
            // Fallback: первый найденный инстанс (старое поведение)
            File[] dirs = instancesRoot.listFiles(File::isDirectory);
            if (dirs == null || dirs.length == 0) return null;
            inst = dirs[0];
            Log.d(LOG_TAG, "instanceName not set, falling back to: " + inst.getName());
        }

        if (!inst.isDirectory()) return null;

        File cfgFile = new File(inst, "game/controls/controls.json");
        Log.d(LOG_TAG, "Controls config path: " + cfgFile.getAbsolutePath());
        return cfgFile;
    }

    /** Folder where user-supplied control icons live: &lt;instance&gt;/game/controls/icons. */
    @Nullable
    public File getControlsIconsDir() {
        File cfg = getControlsConfigFileInGameDir();
        if (cfg == null) return null;
        File parent = cfg.getParentFile();
        if (parent == null) return null;
        return new File(parent, "icons");
    }

    public void replaceControlsFromJson(@Nullable String json, boolean persist) {
        if (json == null) return;

        // Clear editor state before replacing the layout so old UI references do not point
        // to controls that are about to be removed.
        if (this.elementSettingsController != null) {
            this.elementSettingsController.hide();
        }
        this.selectedElement = null;
        this.pointerOverElement = null;

        // Important bug fix:
        // This method is the single "replace layout" path. It always clears the previous controls
        // before creating new ones, so loading a layout cannot duplicate buttons/sticks.
        this.controlElements.clear();

        Type type = new TypeToken<ArrayList<ControlElementDescription>>() {}.getType();
        ArrayList<ControlElementDescription> savedDescriptions;
        try {
            savedDescriptions = gson.fromJson(json, type);
        } catch (RuntimeException e) {
            Log.d(LOG_TAG, "Failed to parse controls json: " + e);
            invalidate();
            return;
        }

        if (savedDescriptions != null) {
            for (ControlElementDescription d : savedDescriptions) {
                this.controlElements.add(AbstractControlElement.fromDescription(this, d));
            }
        }

        applyInputMode(currentInputMode);
        invalidate();

        if (persist) {
            saveControlElementsToDisk(); // SharedPreferences + game/controls/controls.json
        }
    }

    public void replaceControlsFromAsset(@NonNull String assetPath, boolean persist) {
        try (InputStream is = getContext().getAssets().open(assetPath)) {
            byte[] bytes = new byte[is.available()];
            is.read(bytes);
            String json = new String(bytes, Charset.defaultCharset());
            replaceControlsFromJson(json, persist);
        } catch (IOException e) {
            Log.d(LOG_TAG, "replaceControlsFromAsset failed: " + e);
        }
    }

    public void toggleOverlayVisibility() {
        overlayHidden = !overlayHidden;
        applyInputMode(currentInputMode);
        invalidate();
    }

    private boolean isOverlayToggleElement(AbstractControlElement element) {
        for (GLFWBinding binding : element.getBindings()) {
            if (binding == GLFWBinding.UI_TOGGLE_OVERLAY) return true;
        }
        return false;
    }

    private boolean isKeyboardToggleElement(AbstractControlElement element) {
        for (GLFWBinding binding : element.getBindings()) {
            if (binding == GLFWBinding.UI_TOGGLE_KEYBOARD) return true;
        }
        return false;
    }

    public interface KeyboardToggleListener {
        void onToggleSystemKeyboard();
    }

    public void setKeyboardToggleListener(KeyboardToggleListener listener) {
        this.keyboardToggleListener = listener;
    }

    public boolean isPhysicalKeyboardConnected() {
        return isKeyboardConnected;
    }

    public void setRenderScale(float rs) {
        if (rs <= 0f) rs = 1f;
        this.renderScale = rs;
    }

    /**
     * Haptic feedback is a per-instance setting, and the control elements have no instance of
     * their own — they ask this view, the same way they already ask it for the render scale.
     * GameActivity sets it once from the instance being played.
     */
    public void setVibrateOnTouch(boolean enabled) {
        this.vibrateOnTouch = enabled;
    }

    public boolean isVibrateOnTouch() {
        return vibrateOnTouch;
    }

    // Per-instance "flash on button press", pushed in by GameActivity like the haptic flag.
    private boolean pressFlash = false;

    public void setPressFlash(boolean enabled) {
        this.pressFlash = enabled;
    }

    public boolean isPressFlash() {
        return pressFlash && !isEditMode;
    }

    public float getRenderScale() {
        return renderScale;
    }

    public List<AbstractControlElement> getControlElements() {
        return controlElements;
    }

    public void setInstanceName(String instanceName) {
        this.instanceName = instanceName;
    }
}
