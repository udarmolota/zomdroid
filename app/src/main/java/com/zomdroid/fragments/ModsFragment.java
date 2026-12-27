package com.zomdroid.fragments;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.Navigation;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.zomdroid.GameActivity;
import com.zomdroid.R;
import com.zomdroid.game.GameInstance;
import com.zomdroid.game.GameInstanceManager;
import com.zomdroid.mods.ModUpdates;
import com.zomdroid.mods.PzModList;
import com.zomdroid.mods.PzModSorter;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Single-player mod lists, from the drawer (ported from RimDroid's mods screen; PzModList holds PZ's
 * files). The spinner picks one list across all instances: "New worlds" (mods/default.txt) or a
 * world's own mods.txt. Below, one list: "Active" in load order, then "Inactive" by name, with a
 * search field. Each row has a switch and, for mods installed in Zomboid/mods, a delete button; a
 * tap shows the mod's details. Active mods are dragged by their handle (written when the finger
 * lifts), and a long press offers up / down / top / bottom. "Sort" orders the active mods by their
 * authors' rules (PzModSorter) and shows what changes and what is missing before writing. While the
 * game runs the screen is read-only: the game rewrites these files itself.
 *
 * Export: the archive button switches the rows to checkboxes; the picked mods are packed into one
 * ZIP in Downloads/zomdroid (each mod folder at the top, as Import mods takes several mods at once).
 * Only reads, so it works while the game runs too.
 *
 * PZ Optimization is not a mod to the game - no mod.info, not in any mod list: its classes sit next
 * to projectzomboid.jar and load before every mod, in every save. When an instance has it, a fixed
 * row above the lists says so, with its build, how to remove it (Optimization -> Restore) and an
 * export that Optimization -> Install takes back. No switch, no delete, no place in the load order.
 */
public class ModsFragment extends Fragment {

    private Spinner spTarget;
    private TextView tvRunning, tvUnreadable, tvEmpty;
    private EditText etSearch;
    private RecyclerView rv;
    private View btnSort, btnEnableAll, btnDisableAll, btnExport, llSelect;
    private TextView tvSelected, tvHint;
    /** Picking mods to export; the set holds their folders (one entry per installed copy). */
    private boolean selecting;
    private final Set<File> selected = new HashSet<>();
    /** One export at a time, across screen visits: a second tap would pack the same mods twice. */
    private static final java.util.concurrent.atomic.AtomicBoolean exporting =
            new java.util.concurrent.atomic.AtomicBoolean();
    private static final String EXPORT_CHANNEL = "zd_mods_export";
    private static final int EXPORT_NOTIFICATION = 4243;
    /** The PZ Optimization row; see the class comment. */
    private static final Object PZOPT_ROW = new Object();
    /** Game folder of the selected list's instance when PZ Optimization is installed there. */
    @Nullable private File pzoptGame;
    private boolean pzoptPicked;
    private final List<Entry> entries = new ArrayList<>();
    private final List<Object> rows = new ArrayList<>();   // String = section header, Row = a mod
    private boolean editable;
    private boolean dragged;
    private ItemTouchHelper dragHelper;
    /** Mods of the instance the selected list belongs to, and the build rules it was read with. */
    private List<PzModList.Mod> mods = new ArrayList<>();
    private Map<String, PzModList.Mod> byId = new java.util.HashMap<>();
    /** Workshop IDs of the listed mods by folder (0: unknown, no update check); see ModUpdates. */
    private final Map<File, Long> workshopIds = new java.util.HashMap<>();
    /** The update check's answers, and the folders being asked about now. */
    private final Map<File, ModUpdates.Status> updates = new java.util.HashMap<>();
    /** When each answer was asked for: a mod installed since then has none (see refresh). */
    private final Map<File, Long> askedAt = new java.util.HashMap<>();
    private final Set<File> checking = new HashSet<>();
    /** Instances whose mods were already matched with the zips in Downloads this visit. */
    private final Set<String> backfilled = new HashSet<>();
    private View btnCheckUpdates;

    /** One list the spinner offers: an instance's default.txt or one of its worlds. */
    private static final class Entry {
        final GameInstance instance;
        final PzModList.Target target;
        Entry(GameInstance instance, PzModList.Target target) { this.instance = instance; this.target = target; }
    }

    /** A row: the installed mod, or null for an active entry whose mod is not installed. */
    private static final class Row {
        final String id;
        @Nullable final PzModList.Mod mod;
        final boolean active;
        Row(String id, @Nullable PzModList.Mod mod, boolean active) { this.id = id; this.mod = mod; this.active = active; }
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_mods, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);
        spTarget = v.findViewById(R.id.sp_mods_target);
        tvRunning = v.findViewById(R.id.tv_mods_game_running);
        tvUnreadable = v.findViewById(R.id.tv_mods_unreadable);
        tvEmpty = v.findViewById(R.id.tv_mods_empty);
        etSearch = v.findViewById(R.id.et_mods_search);
        rv = v.findViewById(R.id.rv_mods);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapter);
        dragHelper = new ItemTouchHelper(dragCallback);
        dragHelper.attachToRecyclerView(rv);

        loadEntries();
        spTarget.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View view, int pos, long id) { refresh(); }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { refresh(); }
        });
        v.findViewById(R.id.tv_mods_install).setOnClickListener(x ->
                Navigation.findNavController(v).navigate(R.id.action_open_install_mod));
        btnSort = v.findViewById(R.id.btn_mods_sort);
        btnSort.setOnClickListener(x -> sort());
        btnEnableAll = v.findViewById(R.id.btn_mods_enable_all);
        btnDisableAll = v.findViewById(R.id.btn_mods_disable_all);
        btnEnableAll.setOnClickListener(x -> enableAllShown());
        btnDisableAll.setOnClickListener(x -> disableAllShown());
        btnCheckUpdates = v.findViewById(R.id.btn_mods_check_updates);
        btnCheckUpdates.setOnClickListener(x -> checkAllUpdates());
        btnExport = v.findViewById(R.id.btn_mods_export);
        llSelect = v.findViewById(R.id.ll_mods_select);
        tvHint = v.findViewById(R.id.tv_mods_hint);
        tvSelected = v.findViewById(R.id.tv_mods_selected);
        btnExport.setOnClickListener(x -> {
            if (exporting.get()) {
                Toast.makeText(requireContext(), R.string.mods_export_busy, Toast.LENGTH_SHORT).show();
                return;
            }
            setSelecting(true);
        });
        v.findViewById(R.id.btn_mods_select_cancel).setOnClickListener(x -> setSelecting(false));
        v.findViewById(R.id.btn_mods_select_all).setOnClickListener(x -> {
            for (Object o : rows) if (o instanceof Row && ((Row) o).mod != null) selected.add(((Row) o).mod.folder);
            if (rows.contains(PZOPT_ROW)) pzoptPicked = true;
            updateSelection();
        });
        v.findViewById(R.id.btn_mods_export_go).setOnClickListener(x -> exportSelected());
        v.findViewById(R.id.btn_mods_copy).setOnClickListener(x -> chooseCopyTarget());
    }

    // ---- Copy all mods to another instance ----

    /**
     * Copies every mod in this instance's Zomboid/mods into another instance. Only instances of
     * the same build are offered: a Build 41 mod does nothing in Build 42 and the other way round.
     */
    private void chooseCopyTarget() {
        Entry cur = current();
        if (cur == null) {
            Toast.makeText(requireContext(), R.string.mods_copy_choose_list, Toast.LENGTH_SHORT).show();
            return;
        }
        GameInstance from = cur.instance;
        String build = from.getBuildVersion();
        List<GameInstance> targets = new ArrayList<>();
        for (GameInstance gi : GameInstanceManager.requireSingleton().getInstances()) {
            if (gi != from && !gi.getName().equals(from.getName())
                    && build != null && build.equals(gi.getBuildVersion())) targets.add(gi);
        }
        if (targets.isEmpty()) {
            Toast.makeText(requireContext(), getString(R.string.mods_copy_no_target, build), Toast.LENGTH_LONG).show();
            return;
        }
        java.util.Collections.sort(targets, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        String[] names = new String[targets.size()];
        for (int i = 0; i < names.length; i++) names[i] = targets.get(i).getName();
        new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Zomdroid_ButtonDialog)
                .setTitle(getString(R.string.mods_copy_title, from.getName()))
                .setItems(names, (d, which) -> chooseModsToCopy(from, targets.get(which)))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * Ticks for each mod of the source: all ticked, except those the target already has (copying
     * them would change nothing, they stay as they are), which are marked as such.
     */
    private void chooseModsToCopy(GameInstance from, GameInstance to) {
        File fromMods = new File(zomboidDir(from), "mods");
        File toMods = new File(zomboidDir(to), "mods");
        List<String> mods = com.zomdroid.mods.ModCopier.listCopyable(fromMods);
        if (mods.isEmpty()) {
            Toast.makeText(requireContext(), R.string.mods_copy_nothing, Toast.LENGTH_LONG).show();
            return;
        }
        String[] labels = new String[mods.size()];
        boolean[] checked = new boolean[mods.size()];
        for (int i = 0; i < labels.length; i++) {
            boolean there = new File(toMods, mods.get(i)).exists();
            labels[i] = there ? getString(R.string.mods_copy_already_there, mods.get(i)) : mods.get(i);
            checked[i] = !there;
        }
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Zomdroid_ButtonDialog)
                .setTitle(getString(R.string.mods_copy_pick_title, to.getName()))
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> {
                    checked[which] = isChecked;
                    updateSelectAllButton((androidx.appcompat.app.AlertDialog) d, checked);
                })
                // Set up below: the default handler would close the dialog.
                .setNeutralButton(R.string.mods_copy_uncheck_all, null)
                .setPositiveButton(R.string.mods_copy_go, (d, w) -> {
                    List<String> picked = new ArrayList<>();
                    for (int i = 0; i < checked.length; i++) if (checked[i]) picked.add(mods.get(i));
                    if (picked.isEmpty()) {
                        Toast.makeText(requireContext(), R.string.mods_copy_none_picked, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    copyMods(from, to, picked);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        // One button for both ways: "Uncheck all" while everything is ticked, "Check all" otherwise,
        // so picking 3 mods out of 100 is not 97 taps.
        updateSelectAllButton(dialog, checked);
        dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v -> {
            boolean all = true;
            for (boolean c : checked) all &= c;
            for (int i = 0; i < checked.length; i++) {
                checked[i] = !all;
                dialog.getListView().setItemChecked(i, !all);
            }
            updateSelectAllButton(dialog, checked);
        });
    }

    private void updateSelectAllButton(androidx.appcompat.app.AlertDialog dialog, boolean[] checked) {
        android.widget.Button b = dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL);
        if (b == null) return;
        boolean all = true;
        for (boolean c : checked) all &= c;
        b.setText(all ? R.string.mods_copy_uncheck_all : R.string.mods_copy_check_all);
    }

    private void copyMods(GameInstance from, GameInstance to, List<String> picked) {
        if (GameActivity.hasGameJvm()) {
            Toast.makeText(requireContext(), R.string.mods_game_running, Toast.LENGTH_LONG).show();
            return;
        }
        android.content.Context app = requireContext().getApplicationContext();
        androidx.appcompat.app.AlertDialog wait = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.mods_copy_running, to.getName()))
                .setMessage("…")
                .setCancelable(false)
                .show();
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(() -> {
            File toMods = new File(zomboidDir(to), "mods");
            //noinspection ResultOfMethodCallIgnored
            toMods.mkdirs();
            com.zomdroid.mods.ModCopier.Result r = com.zomdroid.mods.ModCopier.copy(
                    new File(zomboidDir(from), "mods"), toMods, picked,
                    (name, i, total) -> main.post(() -> wait.setMessage(i + " / " + total + "\n" + name)));
            main.post(() -> {
                wait.dismiss();
                if (!isAdded()) {
                    Toast.makeText(app, app.getString(R.string.mods_copy_done_short, r.copied.size()), Toast.LENGTH_LONG).show();
                    return;
                }
                StringBuilder msg = new StringBuilder(getString(R.string.mods_copy_done,
                        r.copied.size(), r.alreadyThere.size()));
                if (!r.failed.isEmpty()) {
                    msg.append("\n\n").append(getString(R.string.mods_copy_failed)).append('\n');
                    for (String f : r.failed) msg.append("• ").append(f).append('\n');
                }
                // ZombieBuddy is never copied (ModCopier): say so unless the target has it already.
                if (r.zombieBuddySkipped
                        && !new File(toMods, com.zomdroid.mods.ModCopier.ZOMBIE_BUDDY_FOLDER).isDirectory()) {
                    msg.append("\n\n").append(getString(R.string.mods_copy_zombiebuddy, to.getName()));
                    if (!r.needZombieBuddy.isEmpty()) {
                        msg.append('\n').append(getString(R.string.mods_copy_zombiebuddy_needed)).append('\n');
                        for (String m : r.needZombieBuddy) msg.append("• ").append(m).append('\n');
                    }
                }
                new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Zomdroid_ButtonDialog)
                        .setTitle(to.getName())
                        .setMessage(msg.toString().trim())
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
                refresh();
            });
        }, "zd-copy-mods").start();
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();   // mods may have been installed in the meantime
        androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(requireContext())
                .registerReceiver(modsChanged, new android.content.IntentFilter(
                        com.zomdroid.InstallerService.ACTION_MODS_CHANGED));
    }

    @Override
    public void onPause() {
        super.onPause();
        androidx.localbroadcastmanager.content.LocalBroadcastManager.getInstance(requireContext())
                .unregisterReceiver(modsChanged);
    }

    /** Updates are installed while this screen is open: show the new copies. */
    private final android.content.BroadcastReceiver modsChanged = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, android.content.Intent i) {
            if (isAdded()) refresh();
        }
    };

    /**
     * Instances by name; each starts with its "(new)" list - the game menu's mods, for the next world
     * created - followed by its existing worlds. Labels lead with the instance and the mode so the
     * list reads alphabetically. With more than one list nothing is preselected: the spinner starts
     * on "Choose a mod list", so the player sees which list they edit instead of changing one they
     * did not notice was selected (her own slip, 2026-10-17).
     */
    private void loadEntries() {
        entries.clear();
        List<String> labels = new ArrayList<>();
        List<GameInstance> instances = new ArrayList<>(GameInstanceManager.requireSingleton().getInstances());
        java.util.Collections.sort(instances, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (GameInstance gi : instances) {
            for (PzModList.Target t : PzModList.targets(zomboidDir(gi))) {
                entries.add(new Entry(gi, t));
                if (t.newWorlds) {
                    labels.add(getString(R.string.mods_target_new_worlds, gi.getName()));
                    continue;
                }
                boolean dead = neverStarted(t.file.getParentFile());
                labels.add(getString(dead ? R.string.mods_target_world_never_started : R.string.mods_target_world,
                        gi.getName(), t.mode, t.world));
            }
        }
        if (entries.isEmpty()) {
            labels.add(getString(R.string.mods_no_instances));
        } else if (entries.size() > 1) {
            entries.add(0, null);   // the "Choose a mod list" row: no list
            labels.add(0, getString(R.string.mods_target_choose));
        }
        ArrayAdapter<String> a = new ArrayAdapter<>(requireContext(), R.layout.spinner_item, labels);
        a.setDropDownViewResource(R.layout.spinner_dropdown_item);
        spTarget.setAdapter(a);
        spTarget.setSelection(0);
    }

    /**
     * A world whose first start failed: the game shows it with a skull (getSaveInfo: no live player),
     * but no character was ever saved - players.db has no local player, or there is none, and no
     * Build 41 map_p.bin either. A character who died has a row with isDead=1 and is not counted:
     * that world can still be played with a new character.
     */
    private static boolean neverStarted(File saveDir) {
        if (saveDir == null || new File(saveDir, "map_p.bin").isFile()) return false;
        File db = new File(saveDir, "players.db");
        if (!db.isFile()) return true;
        try (android.database.sqlite.SQLiteDatabase sql = android.database.sqlite.SQLiteDatabase.openDatabase(
                db.getPath(), null, android.database.sqlite.SQLiteDatabase.OPEN_READONLY);
             android.database.Cursor c = sql.rawQuery("SELECT COUNT(*) FROM localPlayers", null)) {
            return c.moveToFirst() && c.getLong(0) == 0;
        } catch (Exception e) {
            return false;   // unreadable or another layout: do not accuse the world
        }
    }

    private static File zomboidDir(GameInstance gi) {
        return new File(gi.getHomePath(), "Zomboid");
    }

    @Nullable
    private Entry current() {
        int i = spTarget == null ? -1 : spTarget.getSelectedItemPosition();
        return (i >= 0 && i < entries.size()) ? entries.get(i) : null;
    }

    private void refresh() {
        if (rv == null) return;
        rows.clear();
        Entry e = current();
        boolean running = GameActivity.hasGameJvm();
        tvRunning.setVisibility(running ? View.VISIBLE : View.GONE);
        if (e == null) {
            tvUnreadable.setVisibility(View.GONE);
            tvEmpty.setText(entries.isEmpty() ? R.string.mods_no_instances : R.string.mods_choose_hint);
            tvEmpty.setVisibility(View.VISIBLE);
            btnSort.setEnabled(false);
            btnEnableAll.setEnabled(false);
            btnDisableAll.setEnabled(false);
            btnCheckUpdates.setEnabled(false);
            btnExport.setEnabled(false);
            if (selecting) setSelecting(false);
            adapter.notifyDataSetChanged();
            return;
        }
        File zomboid = zomboidDir(e.instance);
        mods = PzModList.installed(zomboid, PzModList.gameVersion(zomboid), !"41".equals(e.instance.getBuildVersion()));
        byId = PzModList.byId(mods);
        workshopIds.clear();
        for (PzModList.Mod m : mods) workshopIds.put(m.folder, ModUpdates.workshopId(m.folder));
        // Checked while its update was still downloading: "update" is no longer true once installed.
        updates.keySet().removeIf(f -> ModUpdates.changedSince(f, askedAt.getOrDefault(f, 0L)));
        backfillOnce(e.instance, mods);
        btnCheckUpdates.setEnabled(!mods.isEmpty());
        List<String> order = PzModList.readOrder(e.target.file);
        tvUnreadable.setVisibility(order == null ? View.VISIBLE : View.GONE);
        editable = !running && order != null;
        btnSort.setEnabled(editable);
        btnEnableAll.setEnabled(editable);
        btnDisableAll.setEnabled(editable);
        btnExport.setEnabled(!mods.isEmpty());

        String q = etSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        Set<String> activeIds = new HashSet<>();
        List<Row> active = new ArrayList<>(), inactive = new ArrayList<>();
        if (order != null) {
            for (String id : order) {
                if (!activeIds.add(id)) continue;
                Row r = new Row(id, byId.get(id), true);
                if (matches(r, q)) active.add(r);
            }
        }
        for (PzModList.Mod m : mods) {
            if (activeIds.contains(m.id) || byId.get(m.id) != m) continue;   // a second copy of one id
            Row r = new Row(m.id, m, false);
            if (matches(r, q)) inactive.add(r);
        }
        pzoptGame = pzoptInstalled(new File(e.instance.getGamePath()));
        if (pzoptGame != null && (q.isEmpty() || "pz optimization pzopt".contains(q))) rows.add(PZOPT_ROW);
        rows.add(getString(R.string.mods_active, active.size()));
        rows.addAll(active);
        rows.add(getString(R.string.mods_inactive, inactive.size()));
        rows.addAll(inactive);
        tvEmpty.setText(R.string.mods_empty);
        tvEmpty.setVisibility(mods.isEmpty() && active.isEmpty() ? View.VISIBLE : View.GONE);
        if (selecting) updateSelection();
        adapter.notifyDataSetChanged();
    }

    // ---- Workshop updates (mods.ModUpdates) ----

    /**
     * Mods installed before the update check came get their Workshop ID from the zips our Steam
     * download left in Downloads, once per instance per visit, off the UI thread.
     */
    private void backfillOnce(GameInstance gi, List<PzModList.Mod> all) {
        if (!backfilled.add(gi.getName())) return;
        List<File> dirs = new ArrayList<>();
        for (PzModList.Mod m : all) if (workshopIds.get(m.folder) == 0) dirs.add(m.folder);
        if (dirs.isEmpty()) return;
        File downloads = com.zomdroid.steam.SteamGameDownloader.getDownloadsDir();
        new Thread(() -> {
            int found = ModUpdates.backfill(dirs, downloads);
            if (found > 0) new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (isAdded()) refresh();
            });
        }, "zd-mod-ids").start();
    }

    /** The installed mods of the list with a Workshop ID. */
    private List<PzModList.Mod> workshopMods() {
        List<PzModList.Mod> out = new ArrayList<>();
        for (PzModList.Mod m : mods) {
            Long id = workshopIds.get(m.folder);
            if (id != null && id != 0) out.add(m);
        }
        return out;
    }

    private void checkAllUpdates() {
        List<PzModList.Mod> list = workshopMods();
        if (list.isEmpty()) {
            showCheckResult(0, 0, mods.size());
            return;
        }
        checkUpdates(list, true);
    }

    /** Asks Steam about these mods off the UI thread; {@code summary}: then say what was found. */
    private void checkUpdates(List<PzModList.Mod> list, boolean summary) {
        int unlinked = summary ? mods.size() - list.size() : 0;   // no Workshop ID: nothing to ask
        List<File> dirs = new ArrayList<>();
        for (PzModList.Mod m : list) dirs.add(m.folder);
        checking.addAll(dirs);
        adapter.notifyDataSetChanged();
        android.content.Context app = requireContext().getApplicationContext();
        long asked = System.currentTimeMillis();
        new Thread(() -> {
            Map<File, ModUpdates.Status> result = ModUpdates.check(dirs);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                checking.removeAll(dirs);
                for (Map.Entry<File, ModUpdates.Status> answer : result.entrySet()) {
                    if (ModUpdates.changedSince(answer.getKey(), asked)) continue;   // installed meanwhile
                    updates.put(answer.getKey(), answer.getValue());
                    askedAt.put(answer.getKey(), asked);
                }
                if (!isAdded()) return;
                adapter.notifyDataSetChanged();
                List<PzModList.Mod> outdated = new ArrayList<>();
                int noAnswer = 0;
                for (PzModList.Mod m : list) {
                    ModUpdates.Status st = result.get(m.folder);
                    if (st == ModUpdates.Status.UPDATE) outdated.add(m);
                    else if (st != ModUpdates.Status.CURRENT) noAnswer++;
                }
                if (!outdated.isEmpty()) {
                    if (summary) offerUpdates(outdated, notChecked(noAnswer, unlinked));
                    else Toast.makeText(app, R.string.mods_update_available_one, Toast.LENGTH_SHORT).show();
                } else if (summary && noAnswer < list.size() && noAnswer + unlinked > 0) {
                    showCheckResult(list.size() - noAnswer, noAnswer, unlinked);
                } else {
                    Toast.makeText(app, noAnswer > 0 ? R.string.mods_update_failed
                            : summary ? R.string.mods_update_all_current : R.string.mods_update_current_one,
                            Toast.LENGTH_SHORT).show();
                }
            });
        }, "zd-mod-updates").start();
    }

    /** Which mods the check says nothing about, and why; "" when it covered them all. */
    private String notChecked(int noAnswer, int unlinked) {
        StringBuilder sb = new StringBuilder();
        if (noAnswer > 0) sb.append(getString(R.string.mods_update_no_answer, noAnswer)).append("\n\n");
        if (unlinked > 0) sb.append(getString(R.string.mods_update_not_checked, unlinked,
                getString(R.string.mods_update_link)));
        return sb.toString().trim();
    }

    /** No updates, but not every mod could be checked: "all up to date" would be untrue. */
    private void showCheckResult(int current, int noAnswer, int unlinked) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.mods_update_current_count, current))
                .setMessage(notChecked(noAnswer, unlinked))
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    /** "Updates for N mods" with their names, then the Steam download installing into this instance. */
    private void offerUpdates(List<PzModList.Mod> outdated, String note) {
        StringBuilder names = new StringBuilder();
        for (PzModList.Mod m : outdated) names.append("\u2022 ").append(m.name).append('\n');
        new MaterialAlertDialogBuilder(requireContext(), R.style.ThemeOverlay_Zomdroid_ButtonDialog)
                .setTitle(getString(R.string.mods_update_found, outdated.size()))
                .setMessage((names + "\n" + note).trim())
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.mods_update_download, (d, w) -> downloadUpdates(outdated))
                .show();
    }

    private void downloadUpdates(List<PzModList.Mod> outdated) {
        Entry e = current();
        if (e == null) return;
        if (GameActivity.hasGameJvm()) {
            Toast.makeText(requireContext(), R.string.mods_game_running, Toast.LENGTH_LONG).show();
            return;
        }
        if (com.zomdroid.steam.SteamDownloadState.get().isDownloading()) {
            Toast.makeText(requireContext(), R.string.mods_update_busy, Toast.LENGTH_SHORT).show();
            return;
        }
        // One Workshop item can hold several mods: its ID once.
        Set<Long> ids = new java.util.LinkedHashSet<>();
        for (PzModList.Mod m : outdated) {
            Long id = workshopIds.get(m.folder);
            if (id != null && id != 0) ids.add(id);
            updates.remove(m.folder);   // asked again after the install
        }
        if (ids.isEmpty()) return;
        StringBuilder text = new StringBuilder();
        for (Long id : ids) text.append(id).append(' ');
        Bundle args = new Bundle();
        args.putString(SteamDownloadFragment.ARG_MOD_IDS, text.toString().trim());
        args.putString(SteamDownloadFragment.ARG_INSTALL_INSTANCE, e.instance.getName());
        View root = getView();
        if (root != null) Navigation.findNavController(root).navigate(R.id.action_download_steam, args);
    }

    /** Ties a mod without an ID to its Workshop item: a link or the number, typed or pasted. */
    private void linkToWorkshop(PzModList.Mod m) {
        EditText input = new EditText(requireContext());
        input.setHint(R.string.mods_update_link_hint);
        input.setSingleLine(true);
        float dp = getResources().getDisplayMetrics().density;
        android.widget.FrameLayout box = new android.widget.FrameLayout(requireContext());
        int pad = Math.round(24 * dp);
        box.setPadding(pad, Math.round(8 * dp), pad, 0);
        box.addView(input);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(m.name)
                .setView(box)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    List<Long> ids = com.zomdroid.steam.SteamModDownloader.parseWorkshopIds(input.getText().toString());
                    if (ids.isEmpty()) {
                        Toast.makeText(requireContext(), R.string.mods_update_link_bad, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    ModUpdates.writeMarker(m.folder, ids.get(0), 0, 0);
                    updates.remove(m.folder);
                    refresh();
                    checkUpdates(java.util.Collections.singletonList(m), false);
                })
                .show();
    }

    // ---- PZ Optimization ----

    /** The game folder when PZ Optimization's classes are installed in it (its own manifest is there too). */
    @Nullable
    private static File pzoptInstalled(File game) {
        return new File(game, "pzopt-files.txt").isFile() && new File(game, "pzopt/BuildInfo.class").isFile()
                ? game : null;
    }

    private static String pzoptBuild(File game) {
        java.util.Properties p = new java.util.Properties();
        try (java.io.InputStream in = new java.io.FileInputStream(new File(game, "pzopt/build-info.properties"))) {
            p.load(in);
        } catch (IOException ignored) {
        }
        List<String> parts = new ArrayList<>();
        for (String key : new String[] {"version", "tag", "release", "revision"}) {
            String v = p.getProperty(key, "").trim();
            if (!v.isEmpty() && !parts.contains(v)) parts.add(v);
        }
        return parts.isEmpty() ? "?" : String.join(" · ", parts);
    }

    private void showPzoptDetails() {
        if (pzoptGame == null) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.mods_pzopt_name)
                .setMessage(getString(R.string.mods_pzopt_details, pzoptBuild(pzoptGame)))
                .setPositiveButton(R.string.mods_pzopt_open, (d, w) ->
                        Navigation.findNavController(requireView()).navigate(R.id.action_open_optimization))
                .setNegativeButton(android.R.string.ok, null)
                .show();
    }

    // ---- export ----

    private void setSelecting(boolean on) {
        selecting = on;
        selected.clear();
        pzoptPicked = false;
        llSelect.setVisibility(on ? View.VISIBLE : View.GONE);
        tvHint.setText(on ? R.string.mods_export_hint : R.string.mods_sort_hint);
        updateSelection();
        adapter.notifyDataSetChanged();
    }

    private void updateSelection() {
        int n = selected.size() + (pzoptPicked ? 1 : 0);
        tvSelected.setText(getString(R.string.mods_selected_n, n));
        if (llSelect != null) llSelect.findViewById(R.id.btn_mods_export_go).setEnabled(n > 0);
        adapter.notifyDataSetChanged();
    }

    /**
     * Packs the picked mods into Downloads/zomdroid/mods-<instance>-<date>.zip: each mod folder at the
     * top, as Import mods unpacks several mods from one ZIP. Symbolic links are left out - our
     * lowercase path aliases would otherwise put every mod in several times.
     */
    private void exportSelected() {
        Entry e = current();
        if (e == null || (selected.isEmpty() && !pzoptPicked)) return;
        if (exporting.get()) {
            Toast.makeText(requireContext(), R.string.mods_export_busy, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!android.os.Environment.isExternalStorageManager()) {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.steam_dl_storage_title)
                    .setMessage(R.string.mods_export_storage_message)
                    .setPositiveButton(R.string.steam_dl_grant, (d, w) -> {
                        try {
                            startActivity(new android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    android.net.Uri.parse("package:" + requireContext().getPackageName())));
                        } catch (Exception ex) {
                            startActivity(new android.content.Intent(
                                    android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                        }
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }
        List<File> folders = new ArrayList<>(selected);
        final File pzopt = pzoptPicked ? pzoptGame : null;
        final int total = folders.size() + (pzopt != null ? 1 : 0);
        String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.ROOT).format(new java.util.Date());
        String instance = e.instance.getName().replaceAll("[^A-Za-z0-9._-]+", "_");
        File out = new File(com.zomdroid.steam.SteamGameDownloader.getDownloadsDir(),
                "mods-" + instance + "-" + stamp + ".zip");
        android.content.Context app = requireContext().getApplicationContext();
        if (!exporting.compareAndSet(false, true)) return;
        Toast.makeText(app, getString(R.string.mods_exporting, total), Toast.LENGTH_SHORT).show();
        setSelecting(false);
        new Thread(() -> {
            String error = null;
            try {
                writeModsZip(folders, pzopt, out, done -> notifyExport(app, done, total, null));
            } catch (Exception ex) {
                error = ex.getMessage() != null ? ex.getMessage() : ex.toString();
            } finally {
                exporting.set(false);
            }
            final String result = error == null ? app.getString(R.string.mods_exported, out.getAbsolutePath())
                    : app.getString(R.string.mods_export_failed, error);
            notifyExport(app, total, total, result);
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                    Toast.makeText(app, result, Toast.LENGTH_LONG).show());
        }, "mods-export").start();
    }

    /**
     * The progress notification: "Packing mods: 37 / 146" with a bar, then the result. A big set
     * (a hundred mods, a gigabyte) takes a minute or two, and without it the screen looks idle.
     * Without the notification permission it simply does not appear; the toasts still do.
     */
    private static void notifyExport(android.content.Context app, int done, int total, @Nullable String result) {
        android.app.NotificationManager nm = app.getSystemService(android.app.NotificationManager.class);
        if (nm == null) return;
        if (nm.getNotificationChannel(EXPORT_CHANNEL) == null) {
            nm.createNotificationChannel(new android.app.NotificationChannel(EXPORT_CHANNEL,
                    app.getString(R.string.mods_export), android.app.NotificationManager.IMPORTANCE_LOW));
        }
        androidx.core.app.NotificationCompat.Builder b = new androidx.core.app.NotificationCompat.Builder(app, EXPORT_CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher_foreground)
                .setContentTitle(app.getString(R.string.mods_export))
                .setOnlyAlertOnce(true)
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_LOW);
        if (result == null) {
            b.setContentText(app.getString(R.string.mods_export_progress, done, total))
             .setProgress(total, done, false)
             .setOngoing(true);
        } else {
            b.setContentText(result)
             .setStyle(new androidx.core.app.NotificationCompat.BigTextStyle().bigText(result))
             .setAutoCancel(true);
        }
        try {
            nm.notify(EXPORT_NOTIFICATION, b.build());
        } catch (SecurityException ignored) {
            // no notification permission (Android 13+): the toasts carry the start and the result
        }
    }

    private static void writeModsZip(List<File> folders, @Nullable File pzoptGame, File out,
                                     java.util.function.IntConsumer progress) throws IOException {
        File parent = out.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("Cannot create " + parent);
        File tmp = new File(out.getPath() + ".part");
        Set<String> tops = new HashSet<>();
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(new java.io.FileOutputStream(tmp))) {
            int done = 0;
            for (File folder : folders) {
                progress.accept(done++);
                // Two installed copies with one folder name (mods/ and the Workshop): the first wins.
                if (!tops.add(folder.getName())) continue;
                java.nio.file.Path base = folder.toPath().getParent();
                java.nio.file.Files.walkFileTree(folder.toPath(), new java.nio.file.SimpleFileVisitor<java.nio.file.Path>() {
                    @Override
                    public java.nio.file.FileVisitResult visitFile(java.nio.file.Path p, java.nio.file.attribute.BasicFileAttributes a) throws IOException {
                        if (!a.isRegularFile()) return java.nio.file.FileVisitResult.CONTINUE;   // symlinks too
                        zip.putNextEntry(new java.util.zip.ZipEntry(base.relativize(p).toString().replace('\\', '/')));
                        java.nio.file.Files.copy(p, zip);
                        zip.closeEntry();
                        return java.nio.file.FileVisitResult.CONTINUE;
                    }
                });
            }
            if (pzoptGame != null) {
                // The installed release, file by file from its own manifest, under pzopt-classes/ -
                // the layout Optimization -> Install looks for.
                progress.accept(done);
                for (String rel : java.nio.file.Files.readAllLines(new File(pzoptGame, "pzopt-files.txt").toPath())) {
                    rel = rel.trim();
                    if (rel.isEmpty() || rel.startsWith("/") || rel.contains("..")) continue;
                    File f = new File(pzoptGame, rel);
                    if (!f.isFile()) continue;
                    zip.putNextEntry(new java.util.zip.ZipEntry("pzopt-classes/" + rel));
                    java.nio.file.Files.copy(f.toPath(), zip);
                    zip.closeEntry();
                }
            }
        } catch (IOException ex) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            throw ex;
        }
        java.nio.file.Files.move(tmp.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static boolean matches(Row r, String q) {
        if (q.isEmpty()) return true;
        if (r.id.toLowerCase(Locale.ROOT).contains(q)) return true;
        return r.mod != null && (r.mod.name.toLowerCase(Locale.ROOT).contains(q)
                || r.mod.author.toLowerCase(Locale.ROOT).contains(q));
    }

    /** The active ids in load order, as the file has them now; null if unreadable. */
    @Nullable
    private List<String> order() {
        Entry e = current();
        return e == null ? null : PzModList.readOrder(e.target.file);
    }

    private void write(List<String> order) {
        Entry e = current();
        if (e == null) return;
        try {
            PzModList.writeOrder(e.target.file, order);
            // The world Continue opens: the game starts with default.txt and would copy this list
            // there on its next exit anyway, so a mod switched off here is off from the start.
            File zomboid = zomboidDir(e.instance);
            if (PzModList.isLatestWorld(zomboid, e.target))
                PzModList.writeOrder(new File(zomboid, "mods/default.txt"), order);
        } catch (IOException ex) {
            Toast.makeText(requireContext(), R.string.mods_switch_failed, Toast.LENGTH_SHORT).show();
        }
    }

    /** Whether the "(new)" list, the one the game starts with, still has this mod. */
    private boolean stillStartsWith(String id) {
        Entry e = current();
        if (e == null) return false;
        List<String> start = PzModList.readOrder(new File(zomboidDir(e.instance), "mods/default.txt"));
        return start != null && start.contains(id);
    }

    /** On: appended at the end of the load order, as the game does. Off: removed. */
    private void toggle(Row r, boolean on) {
        List<String> order = order();
        if (order == null) return;
        order.remove(r.id);
        if (on) order.add(r.id);
        write(order);
        refresh();
        // A Java mod is loaded at game start from the "(new)" list and cannot be unloaded: off in
        // one world's list only, it still ran in that world (Project Viewpoint, 2026-11-27). Only
        // said when that list still has it, i.e. not after an edit mirrored by write().
        if (!on && r.mod != null && r.mod.javaMod && stillStartsWith(r.id))
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(r.mod.name)
                    .setMessage(R.string.mods_java_off_hint)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
    }

    private String gameVersionOfList() {
        Entry e = current();
        return e == null ? "" : PzModList.gameVersion(zomboidDir(e.instance));
    }

    /** Switching on a mod not made for this build: say so, then let the player decide. */
    private void confirmWrongBuild(Row r) {
        String game = gameVersionOfList();
        Entry e = current();
        if (game.isEmpty()) game = e == null ? getString(R.string.mods_this_game) : "Build " + e.instance.getBuildVersion();
        String range = PzModList.gameRange(r.mod);
        if (range.isEmpty()) range = "…";
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(r.mod.name)
                .setMessage(getString(R.string.mods_wrong_build_confirm, range, game))
                .setNegativeButton(android.R.string.cancel, (d, w) -> refresh())
                .setOnCancelListener(d -> refresh())
                .setPositiveButton(R.string.mods_wrong_build_enable, (d, w) -> toggle(r, true))
                .show();
    }

    /** Widens the mod's version range to this game, after the player asked for it in the details. */
    private void allowOnBuild(PzModList.Mod m) {
        String game = gameVersionOfList();
        if (game.isEmpty()) return;
        try {
            PzModList.allowOnBuild(m, game);
            Toast.makeText(requireContext(), R.string.mods_allow_build_done, Toast.LENGTH_LONG).show();
        } catch (IOException e) {
            Toast.makeText(requireContext(), getString(R.string.mods_allow_build_failed, e.getMessage()), Toast.LENGTH_LONG).show();
        }
        refresh();
    }

    /** The rows on screen now (all mods, or what the search leaves) that are active or not. */
    private List<Row> shown(boolean active) {
        List<Row> out = new ArrayList<>();
        for (Object o : rows) if (o instanceof Row && ((Row) o).active == active) out.add((Row) o);
        return out;
    }

    /**
     * Every inactive mod shown goes to the end of the load order, as the game does with one - except
     * mods not made for this game build, which the game would drop again.
     */
    private void enableAllShown() {
        if (!editable) return;
        List<String> order = order();
        if (order == null) return;
        int added = 0;
        for (Row r : shown(false)) {
            if (r.mod == null || !r.mod.fitsBuild || order.contains(r.id)) continue;
            order.add(r.id);
            added++;
        }
        if (added == 0) return;
        write(order);
        Toast.makeText(requireContext(), getString(R.string.mods_enabled_n, added), Toast.LENGTH_LONG).show();
        refresh();
    }

    /** Every active mod shown is switched off; their load order is lost, so it asks first. */
    private void disableAllShown() {
        if (!editable) return;
        List<String> ids = new ArrayList<>();
        for (Row r : shown(true)) ids.add(r.id);
        if (ids.isEmpty()) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setMessage(getString(R.string.mods_disable_all_confirm, ids.size()))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.mods_disable_all, (d, w) -> {
                    List<String> order = order();
                    if (order == null) return;
                    order.removeAll(ids);
                    write(order);
                    refresh();
                })
                .show();
    }

    // ---- load order ----

    private void sort() {
        List<String> order = order();
        if (order == null) return;
        PzModSorter.Result r = PzModSorter.sort(order, byId);

        StringBuilder sb = new StringBuilder();
        sb.append(r.moved == 0 ? getString(R.string.mods_sort_nochange) : getString(R.string.mods_sort_moved, r.moved));
        if (!r.missing.isEmpty()) {
            sb.append("\n\n").append(getString(R.string.mods_sort_missing));
            for (String id : r.missing) sb.append("\n• ").append(id);
        }
        if (!r.inactive.isEmpty()) {
            sb.append("\n\n").append(getString(R.string.mods_sort_inactive));
            for (PzModList.Mod m : r.inactive) sb.append("\n• ").append(m.name);
        }
        if (!r.incompatible.isEmpty()) {
            sb.append("\n\n").append(getString(R.string.mods_sort_incompatible));
            for (String s : r.incompatible) sb.append("\n• ").append(s);
        }
        if (!r.conflicts.isEmpty()) {
            sb.append("\n\n").append(getString(R.string.mods_sort_conflicts));
            for (String id : r.conflicts) {
                PzModList.Mod m = byId.get(id);
                sb.append("\n• ").append(m != null ? m.name : id);
            }
        }
        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.mods_sort_title)
                .setMessage(sb.toString());
        if (r.moved > 0) {
            b.setNegativeButton(android.R.string.cancel, null)
             .setPositiveButton(R.string.mods_sort_apply, (d, w) -> { write(r.order); refresh(); });
        } else {
            b.setPositiveButton(android.R.string.ok, null);
        }
        b.show();
    }

    private boolean draggable(int pos) {
        if (pos < 0 || pos >= rows.size() || !(rows.get(pos) instanceof Row)) return false;
        // Only the whole list: with a search filter the rows on screen are not the whole order.
        return editable && ((Row) rows.get(pos)).active && etSearch.getText().length() == 0;
    }

    private final ItemTouchHelper.Callback dragCallback = new ItemTouchHelper.Callback() {
        @Override public boolean isLongPressDragEnabled() { return false; }   // the handle starts it
        @Override public boolean isItemViewSwipeEnabled() { return false; }

        @Override
        public int getMovementFlags(@NonNull RecyclerView r, @NonNull RecyclerView.ViewHolder h) {
            return draggable(h.getAdapterPosition()) ? makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) : 0;
        }

        @Override
        public boolean onMove(@NonNull RecyclerView r, @NonNull RecyclerView.ViewHolder from, @NonNull RecyclerView.ViewHolder to) {
            int a = from.getAdapterPosition(), b = to.getAdapterPosition();
            if (!draggable(a) || !draggable(b)) return false;   // stays inside "Active"
            rows.add(b, rows.remove(a));
            adapter.notifyItemMoved(a, b);
            dragged = true;
            return true;
        }

        @Override public void onSwiped(@NonNull RecyclerView.ViewHolder h, int direction) {}

        @Override
        public void clearView(@NonNull RecyclerView r, @NonNull RecyclerView.ViewHolder h) {
            super.clearView(r, h);
            if (!dragged) return;
            dragged = false;
            List<String> order = new ArrayList<>();
            for (Object o : rows) if (o instanceof Row && ((Row) o).active) order.add(((Row) o).id);
            write(order);
            rv.post(ModsFragment.this::refresh);   // after the drop animation
        }
    };

    /** Long press on an active mod: up / down / to the top / to the bottom of the load order. */
    private void showMoveMenu(View anchor, Row r) {
        if (!editable || !r.active) return;
        android.widget.PopupMenu pm = new android.widget.PopupMenu(requireContext(), anchor);
        pm.getMenu().add(0, 1, 0, R.string.mods_move_top);
        pm.getMenu().add(0, 2, 1, R.string.mods_move_up);
        pm.getMenu().add(0, 3, 2, R.string.mods_move_down);
        pm.getMenu().add(0, 4, 3, R.string.mods_move_bottom);
        pm.setOnMenuItemClickListener(item -> {
            List<String> order = order();
            if (order == null) return true;
            int i = order.indexOf(r.id);
            if (i < 0) return true;
            order.remove(i);
            int to;
            switch (item.getItemId()) {
                case 1: to = 0; break;
                case 2: to = Math.max(0, i - 1); break;
                case 3: to = Math.min(order.size(), i + 1); break;
                default: to = order.size(); break;
            }
            order.add(to, r.id);
            write(order);
            refresh();
            return true;
        });
        pm.show();
    }

    private void confirmDelete(PzModList.Mod m) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.mods_delete_title, m.name))
                .setMessage(R.string.mods_delete_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.mods_delete_confirm, (d, w) -> {
                    List<String> order = order();
                    if (order != null && order.remove(m.id)) write(order);
                    if (!PzModList.delete(m))
                        Toast.makeText(requireContext(), R.string.mods_switch_failed, Toast.LENGTH_SHORT).show();
                    refresh();
                })
                .show();
    }

    private void showDetails(Row r) {
        StringBuilder sb = new StringBuilder();
        Bitmap poster = null;
        if (r.mod == null) {
            sb.append(getString(R.string.mods_not_installed));
        } else {
            PzModList.Mod m = r.mod;
            if (!m.author.isEmpty()) sb.append(getString(R.string.mods_author, m.author)).append('\n');
            sb.append(getString(R.string.mods_id, m.id)).append('\n');
            sb.append(getString(R.string.mods_folder, m.folder.getName())).append('\n');
            Long wid = workshopIds.get(m.folder);
            sb.append(wid != null && wid != 0 ? getString(R.string.mods_workshop_id, String.valueOf(wid))
                    : getString(R.string.mods_update_steam_only)).append('\n');
            if (!m.versionMin.isEmpty() || !m.versionMax.isEmpty())
                sb.append(getString(R.string.mods_versions,
                        (m.versionMin.isEmpty() ? "…" : m.versionMin) + " – " + (m.versionMax.isEmpty() ? "…" : m.versionMax))).append('\n');
            if (!m.require.isEmpty()) sb.append(getString(R.string.mods_requires, String.join(", ", m.require))).append('\n');
            if (!m.fitsBuild) {
                Entry e = current();
                String version = e == null ? "" : PzModList.gameVersion(zomboidDir(e.instance));
                sb.append(getString(R.string.mods_wrong_build_detail,
                        version.isEmpty() ? getString(R.string.mods_this_game) : "Project Zomboid " + version)).append('\n');
            }
            if (!m.description.isEmpty()) {
                String d = m.description.replaceAll("\\[/?[a-zA-Z]+[^\\]]*\\]", "").replace("<br>", "\n").trim();
                if (d.length() > 600) d = d.substring(0, 600) + "…";
                sb.append('\n').append(d);
            }
            File f = m.posterFile();
            if (f != null) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 2;
                poster = BitmapFactory.decodeFile(f.getPath(), o);
            }
        }
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(24 * dp);
        box.setPadding(pad, Math.round(8 * dp), pad, 0);
        if (poster != null) {
            ImageView iv = new ImageView(requireContext());
            iv.setImageBitmap(poster);
            iv.setAdjustViewBounds(true);
            iv.setMaxHeight(Math.round(180 * dp));
            box.addView(iv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        TextView tv = new TextView(requireContext());
        tv.setText(sb.toString().trim());
        tv.setTextIsSelectable(true);
        tv.setPadding(0, Math.round(8 * dp), 0, 0);
        box.addView(tv);
        android.widget.ScrollView scroll = new android.widget.ScrollView(requireContext());
        scroll.addView(box);
        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(r.mod != null ? r.mod.name : r.id)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, null);
        // Only a range the author got wrong can be fixed this way; a missing version folder cannot.
        if (r.mod != null && r.mod.rangeOnly && editable && !gameVersionOfList().isEmpty()) {
            PzModList.Mod m = r.mod;
            b.setNeutralButton(R.string.mods_allow_build, (d, w) -> allowOnBuild(m));
        }
        // No Workshop ID yet: the player can give it (a mod installed before, or from elsewhere).
        if (r.mod != null) {
            Long wid = workshopIds.get(r.mod.folder);
            if (wid == null || wid == 0) {
                PzModList.Mod m = r.mod;
                b.setNegativeButton(R.string.mods_update_link, (d, w) -> linkToWorkshop(m));
            }
        }
        b.show();
    }

    /** The note under a mod's name: author, plus what is wrong with it in this list. */
    private CharSequence note(Row r, Set<String> activeIds) {
        if (r.mod == null) return getString(R.string.mods_not_installed);
        List<String> parts = new ArrayList<>();
        // The mod's own version, then the game versions it declares: green when this game is
        // inside them, red when not. A mod that names no versions but still does not fit (a
        // Build 41 mod on Build 42) says so on a line of its own, so the row never cuts it off.
        if (!r.mod.modVersion.isEmpty())
            parts.add(Character.isDigit(r.mod.modVersion.charAt(0)) ? "v" + r.mod.modVersion : r.mod.modVersion);
        String range = PzModList.gameRange(r.mod);
        if (!range.isEmpty()) parts.add(range);
        if (r.active) {
            for (String d : r.mod.require)
                if (!activeIds.contains(d)) { parts.add(getString(R.string.mods_needs, d)); break; }
            for (String o : r.mod.incompatible)
                if (activeIds.contains(o)) { parts.add(getString(R.string.mods_incompatible_with, o)); break; }
        } else {
            for (String id : activeIds) {
                PzModList.Mod m = byId.get(id);
                if (m != null && m.require.contains(r.id)) { parts.add(getString(R.string.mods_needed_by, m.name)); break; }
            }
        }
        if (!r.mod.author.isEmpty()) parts.add(r.mod.author);
        String line = String.join(" · ", parts);
        String wrongBuild = !r.mod.fitsBuild && range.isEmpty() ? getString(R.string.mods_wrong_build) : "";
        android.text.SpannableString text = new android.text.SpannableString(
                wrongBuild.isEmpty() ? line : line.isEmpty() ? wrongBuild : line + "\n" + wrongBuild);
        int error = com.google.android.material.color.MaterialColors.getColor(requireContext(),
                androidx.appcompat.R.attr.colorError, android.graphics.Color.RED);
        if (!range.isEmpty()) {
            int at = line.indexOf(range);
            int color = r.mod.fitsBuild
                    ? androidx.core.content.ContextCompat.getColor(requireContext(), R.color.mod_fits_build)
                    : error;
            text.setSpan(new android.text.style.ForegroundColorSpan(color),
                    at, at + range.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                    at, at + range.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (!wrongBuild.isEmpty()) {
            int at = text.length() - wrongBuild.length();
            text.setSpan(new android.text.style.ForegroundColorSpan(error),
                    at, text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }

    private final RecyclerView.Adapter<RecyclerView.ViewHolder> adapter = new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        @NonNull @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_mod, parent, false);
            return new RecyclerView.ViewHolder(v) {};
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int pos) {
            View v = h.itemView;
            Object item = rows.get(pos);
            TextView header = v.findViewById(R.id.tv_mod_header);
            View row = v.findViewById(R.id.row_mod);
            if (item instanceof String) {
                header.setVisibility(View.VISIBLE);
                header.setText((String) item);
                row.setVisibility(View.GONE);
                return;
            }
            header.setVisibility(View.GONE);
            row.setVisibility(View.VISIBLE);
            if (item == PZOPT_ROW) {
                bindPzopt(v, row);
                return;
            }
            Row r = (Row) item;
            Set<String> activeIds = new HashSet<>();
            for (Object o : rows) if (o instanceof Row && ((Row) o).active) activeIds.add(((Row) o).id);
            TextView name = v.findViewById(R.id.tv_mod_name), sub = v.findViewById(R.id.tv_mod_sub);
            name.setText(r.mod != null ? r.mod.name : r.id);
            sub.setText(note(r, activeIds));
            sub.setVisibility(sub.getText().length() == 0 ? View.GONE : View.VISIBLE);
            // A mod the game will not load is marked in red by note() - its game versions, or the
            // "not for this build" line: the game drops such a mod from the list on save.
            boolean wrongBuild = r.mod != null && !r.mod.fitsBuild;

            android.widget.CheckBox cb = v.findViewById(R.id.cb_mod);
            MaterialSwitch sw = v.findViewById(R.id.sw_mod);
            ImageButton del = v.findViewById(R.id.btn_mod_delete);
            ImageView drag = v.findViewById(R.id.iv_mod_drag);
            ImageButton upd = v.findViewById(R.id.btn_mod_update);
            Long wid = r.mod != null ? workshopIds.get(r.mod.folder) : null;
            if (selecting || wid == null || wid == 0) {
                upd.setVisibility(View.GONE);
            } else {
                upd.setVisibility(View.VISIBLE);
                ModUpdates.Status st = updates.get(r.mod.folder);
                boolean busy = checking.contains(r.mod.folder);
                upd.setImageTintList(st == ModUpdates.Status.UPDATE
                        ? android.content.res.ColorStateList.valueOf(0xFF4CAF50) : null);   // green: an update
                upd.setAlpha(busy ? 0.3f : st == ModUpdates.Status.CURRENT ? 0.45f : 1f);
                upd.setEnabled(!busy);
                PzModList.Mod mod = r.mod;
                upd.setOnClickListener(x -> {
                    if (updates.get(mod.folder) == ModUpdates.Status.UPDATE) {
                        offerUpdates(java.util.Collections.singletonList(mod), "");
                    } else {
                        checkUpdates(java.util.Collections.singletonList(mod), false);
                    }
                });
            }
            if (selecting) {
                boolean pickable = r.mod != null;
                cb.setVisibility(View.VISIBLE);
                cb.setEnabled(pickable);
                cb.setChecked(pickable && selected.contains(r.mod.folder));
                sw.setVisibility(View.GONE);
                del.setVisibility(View.GONE);
                drag.setVisibility(View.GONE);
                row.setOnClickListener(x -> {
                    if (!pickable) return;
                    if (!selected.remove(r.mod.folder)) selected.add(r.mod.folder);
                    updateSelection();
                });
                row.setOnLongClickListener(null);
                row.setAlpha(pickable ? 1f : 0.6f);
                return;
            }
            cb.setVisibility(View.GONE);
            sw.setVisibility(View.VISIBLE);
            sw.setOnCheckedChangeListener(null);
            sw.setChecked(r.active);
            // A mod for another build can be switched on too - after a warning: the game may not
            // load it, but a wrong range in mod.info is the author's slip, and the call is the
            // player's (her decision, 2026-10-24).
            sw.setEnabled(editable);
            sw.setOnCheckedChangeListener((b, on) -> {
                if (on && wrongBuild) confirmWrongBuild(r);
                else toggle(r, on);
            });

            boolean deletable = r.mod != null && r.mod.deletable;
            del.setVisibility(deletable ? View.VISIBLE : View.INVISIBLE);
            del.setEnabled(editable);
            del.setOnClickListener(x -> confirmDelete(r.mod));

            boolean canDrag = draggable(pos);
            drag.setVisibility(r.active ? View.VISIBLE : View.GONE);
            drag.setAlpha(canDrag ? 1f : 0.3f);
            drag.setOnTouchListener((x, e) -> {
                if (canDrag && e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) dragHelper.startDrag(h);
                return canDrag;
            });
            row.setOnClickListener(x -> showDetails(r));
            row.setOnLongClickListener(x -> { showMoveMenu(x, r); return true; });
            row.setAlpha(r.mod == null ? 0.6f : 1f);
        }

        @Override public int getItemCount() { return rows.size(); }

        private void bindPzopt(View v, View row) {
            TextView name = v.findViewById(R.id.tv_mod_name), sub = v.findViewById(R.id.tv_mod_sub);
            name.setText(R.string.mods_pzopt_name);
            sub.setText(R.string.mods_pzopt_sub);
            sub.setVisibility(View.VISIBLE);
            if (sub.getTag() instanceof android.content.res.ColorStateList)
                sub.setTextColor((android.content.res.ColorStateList) sub.getTag());
            android.widget.CheckBox cb = v.findViewById(R.id.cb_mod);
            v.findViewById(R.id.sw_mod).setVisibility(View.GONE);
            v.findViewById(R.id.btn_mod_delete).setVisibility(View.GONE);
            v.findViewById(R.id.btn_mod_update).setVisibility(View.GONE);
            v.findViewById(R.id.iv_mod_drag).setVisibility(View.GONE);
            row.setAlpha(1f);
            row.setOnLongClickListener(null);
            if (selecting) {
                cb.setVisibility(View.VISIBLE);
                cb.setEnabled(true);
                cb.setChecked(pzoptPicked);
                row.setOnClickListener(x -> { pzoptPicked = !pzoptPicked; updateSelection(); });
            } else {
                cb.setVisibility(View.GONE);
                row.setOnClickListener(x -> showPzoptDetails());
            }
        }
    };
}
