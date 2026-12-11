package com.zomdroid.fragments;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.ScrollingMovementMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.zomdroid.R;
import com.zomdroid.steam.SteamDownloadState;
import com.zomdroid.steam.SteamGameDownloader;
import com.zomdroid.steam.SteamModDownloader;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "Download from Steam" screen. The actual download runs on a background thread tracked by
 * {@link SteamDownloadState}, so leaving and returning keeps the log and "still downloading" state.
 */
public class SteamDownloadFragment extends Fragment implements SteamDownloadState.View {
    public static final String ARG_MACOS_INSTANCE = "macos_instance";
    public static final String ARG_MP_INSTANCE = "mp_instance";
    /** Open on the Mods tab (from the Import mods screen). */
    public static final String ARG_OPEN_MODS = "open_mods";
    /** Workshop ids to download right away, space-separated (from the Steam Workshop screen). */
    public static final String ARG_MOD_IDS = "mod_ids";
    /** With ARG_MOD_IDS: install the downloaded mods into this instance afterwards (mod updates). */
    public static final String ARG_INSTALL_INSTANCE = "install_instance";
    /** The instance the next startMods() installs into; see ARG_INSTALL_INSTANCE. */
    @Nullable private String pendingInstallInstance;
    private String macosInstanceName;
    private String mpInstanceName;

    private EditText etUser, etPass, etManifest, etModsIds;
    private android.widget.CheckBox cbKnownGood;   // Build 42: the build tested with Zomdroid
    private android.widget.CheckBox cbRemember;    // keep the Steam sign-in (SteamSessionStore)
    private View rowSaved;                         // shown instead of the fields when one is kept
    private Button btnSavedAccount;
    private Button btnStart, btnModsStart, btnCancel, btnCreateInstance;
    private ProgressBar progress;
    private TextView tvStatus;
    private android.view.View blockLogin, sectionGame, sectionMods;
    private MaterialButtonToggleGroup buildToggle;
    private Context appCtx;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_steam_download, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(v, savedInstanceState);
        appCtx = requireContext().getApplicationContext();
        macosInstanceName = getArguments() == null ? null : getArguments().getString(ARG_MACOS_INSTANCE);
        mpInstanceName = getArguments() == null ? null : getArguments().getString(ARG_MP_INSTANCE);
        etUser = v.findViewById(R.id.et_dl_user);
        etPass = v.findViewById(R.id.et_dl_pass);
        cbRemember = v.findViewById(R.id.cb_dl_remember);
        rowSaved = v.findViewById(R.id.row_dl_saved);
        btnSavedAccount = v.findViewById(R.id.btn_dl_saved_account);
        btnSavedAccount.setOnClickListener(view -> showSavedAccount());
        refreshLogin();
        etManifest = v.findViewById(R.id.et_dl_manifest);
        etModsIds = v.findViewById(R.id.et_mods_ids);
        btnStart = v.findViewById(R.id.btn_dl_start);
        btnModsStart = v.findViewById(R.id.btn_mods_start);
        btnCancel = v.findViewById(R.id.btn_dl_cancel);
        btnCreateInstance = v.findViewById(R.id.btn_dl_create_instance);
        progress = v.findViewById(R.id.progress_dl);
        tvStatus = v.findViewById(R.id.tv_dl_status);
        blockLogin = v.findViewById(R.id.block_login);
        sectionGame = v.findViewById(R.id.section_game);
        sectionMods = v.findViewById(R.id.section_mods);

        tvStatus.setMovementMethod(new ScrollingMovementMethod());
        btnStart.setOnClickListener(view -> startGame());
        btnModsStart.setOnClickListener(view -> startMods());
        btnCancel.setOnClickListener(view -> confirmCancel());
        btnCreateInstance.setOnClickListener(view -> pickDownloadedGame());

        MaterialButtonToggleGroup toggle = v.findViewById(R.id.toggle_dl_type);
        toggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            boolean game = checkedId == R.id.btn_type_game;
            sectionGame.setVisibility(game ? View.VISIBLE : View.GONE);
            updateCreateInstanceButton();
            sectionMods.setVisibility(game ? View.GONE : View.VISIBLE);
            blockLogin.setVisibility(game ? View.VISIBLE : View.GONE);
        });
        boolean openMods = getArguments() != null && getArguments().getBoolean(ARG_OPEN_MODS);
        toggle.check(openMods ? R.id.btn_type_mods : R.id.btn_type_game);
        String queued = getArguments() == null ? null : getArguments().getString(ARG_MOD_IDS);
        if (queued != null && !queued.trim().isEmpty()) {
            toggle.check(R.id.btn_type_mods);
            etModsIds.setText(queued);
            pendingInstallInstance = getArguments().getString(ARG_INSTALL_INSTANCE);
            getArguments().remove(ARG_MOD_IDS);   // once: coming back here must not start it again
            getArguments().remove(ARG_INSTALL_INSTANCE);
            if (!SteamDownloadState.get().isDownloading()) v.post(this::startMods);
        }

        buildToggle = v.findViewById(R.id.toggle_dl_build);
        buildToggle.check(R.id.btn_build_41);   // legacy41 is the default selection
        // Build 41 is frozen on legacy41, so the tested-build choice only means something for 42.
        cbKnownGood = v.findViewById(R.id.cb_dl_known_good);
        buildToggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> updateKnownGoodVisibility());
        if (macosInstanceName != null || mpInstanceName != null) {
            toggle.setVisibility(View.GONE);
            buildToggle.setVisibility(View.GONE);
            etManifest.setVisibility(View.GONE);
            cbKnownGood.setVisibility(View.GONE);
            v.findViewById(R.id.tv_slow_warning).setVisibility(View.GONE);
            ((TextView) v.findViewById(R.id.tv_login_note)).setText(getString(
                    mpInstanceName != null ? R.string.mp_libs_login : R.string.macos_libs_login,
                    mpInstanceName != null ? mpInstanceName : macosInstanceName));
            // Hide the Linux manifest instructions while retaining the shared login/progress UI.
            ViewGroup gameControls = (ViewGroup) btnStart.getParent();
            for (int i = 0; i < gameControls.getChildCount(); i++) {
                View child = gameControls.getChildAt(i);
                if (child != btnStart) child.setVisibility(View.GONE);
            }
            btnStart.setText(R.string.macos_libs_download);
        }

        // A pinned manifest fully determines what gets downloaded (see parseManifestId /
        // parseBranchOverride below), so the toggle is redundant — and potentially misleading,
        // since toggling it while a manifest is entered would not actually change anything.
        etManifest.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                boolean pinned = !s.toString().trim().isEmpty();
                buildToggle.setEnabled(!pinned);
                for (int i = 0; i < buildToggle.getChildCount(); i++) {
                    buildToggle.getChildAt(i).setEnabled(!pinned);
                }
                updateKnownGoodVisibility();
            }
        });

        // Re-attach to the running download (if any) and restore its log + progress + state.
        SteamDownloadState st = SteamDownloadState.get();
        st.setView(this);
        tvStatus.setText(st.getLog());
        scrollLogToBottom();
        boolean busy = st.isDownloading();
        setControlsEnabled(!busy);
        btnCancel.setVisibility(busy ? View.VISIBLE : View.GONE);
        if (busy) {
            progress.setVisibility(View.VISIBLE);
            if (st.isIndeterminate() || st.getPercent() < 0) {
                progress.setIndeterminate(true);
            } else {
                progress.setIndeterminate(false);
                progress.setProgress(st.getPercent());
            }
        } else {
            progress.setVisibility(View.GONE);
        }
        updateCreateInstanceButton();
    }

    // All-files access is granted in system Settings, outside this screen; check again on return so
    // the "Create instance" button shows up without leaving and re-entering the screen.
    @Override
    public void onResume() {
        super.onResume();
        updateCreateInstanceButton();
        installDownloadedUpdates();   // the update download may have ended while we were away
    }

    /**
     * Mod updates (from the mods screen): once their download is over, the zips go through Import
     * mods into the instance they were asked for, replacing the old copies. Not while the game
     * runs - it reads those folders; the zips stay in Downloads for a manual import then.
     */
    private void installDownloadedUpdates() {
        android.util.Pair<String, List<File>> job = SteamDownloadState.get().takeInstall();
        if (job == null) return;
        com.zomdroid.game.GameInstance gi =
                com.zomdroid.game.GameInstanceManager.requireSingleton().getInstanceByName(job.first);
        if (gi == null) return;
        if (com.zomdroid.GameActivity.hasGameJvm()) {
            Toast.makeText(appCtx, R.string.mods_game_running, Toast.LENGTH_LONG).show();
            return;
        }
        ArrayList<Uri> uris = new ArrayList<>();
        for (File zip : job.second) uris.add(Uri.fromFile(zip));
        Intent i = new Intent(appCtx, com.zomdroid.InstallerService.class);
        i.putExtra(com.zomdroid.InstallerService.EXTRA_COMMAND,
                com.zomdroid.InstallerService.Task.INSTALL_MOD_WITH_FIX.ordinal());
        i.putExtra(com.zomdroid.InstallerService.EXTRA_GAME_INSTANCE_NAME, gi.getName());
        i.putExtra(com.zomdroid.InstallerService.EXTRA_BUILD_VERSION, gi.getBuildVersion());
        i.putParcelableArrayListExtra(com.zomdroid.InstallerService.EXTRA_MODS_URIS, uris);
        try {
            appCtx.startForegroundService(i);
            Toast.makeText(appCtx, R.string.mods_update_installing, Toast.LENGTH_SHORT).show();
        } catch (RuntimeException e) {
            Toast.makeText(appCtx, e.toString(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onDestroyView() {
        SteamDownloadState.get().clearView(this);
        super.onDestroyView();
    }

    // SteamDB's depot "Manifests" tab offers two copy formats per row; only "DepotDownloader"
    // carries the branch, e.g.:
    //   -app 108600 -depot 108603 -manifest 769556489232787342 -beta legacy41
    // ("Steam Console" format has no branch and is not usable here.) A bare number is also
    // accepted, unchanged from before. -beta is absent when the manifest was on "public" at
    // capture time — SteamDB omits it there since that is DepotDownloader's own default branch.
    private static final Pattern MANIFEST_ARG = Pattern.compile("-manifest\\s+(\\d+)");
    private static final Pattern BETA_ARG = Pattern.compile("-beta\\s+(\\S+)");

    private static long parseManifestId(String raw) {
        if (raw.matches("\\d+")) {
            try { return Long.parseLong(raw); } catch (NumberFormatException ignored) { return 0L; }
        }
        Matcher m = MANIFEST_ARG.matcher(raw);
        if (m.find()) {
            try { return Long.parseLong(m.group(1)); } catch (NumberFormatException ignored) {}
        }
        return 0L;
    }

    private static String parseBranchOverride(String raw) {
        Matcher m = BETA_ARG.matcher(raw);
        return m.find() ? m.group(1) : null;
    }

    // Shown for a Build 42 game download with no manifest typed: a typed manifest decides the build.
    private void updateKnownGoodVisibility() {
        if (cbKnownGood == null || buildToggle == null || etManifest == null) return;
        if (macosInstanceName != null || mpInstanceName != null) return;
        boolean show = buildToggle.getCheckedButtonId() == R.id.btn_build_42
                && text(etManifest).isEmpty();
        cbKnownGood.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    // ---- start ----
    private void startGame() {
        if (SteamDownloadState.get().isDownloading()) return;
        com.zomdroid.steam.SteamLogin saved = com.zomdroid.steam.SteamLogin.saved(appCtx);
        if (saved == null) {
            if (text(etUser).isEmpty()) { etUser.setError(getString(R.string.steam_dl_required)); return; }
            if (etPass.getText().toString().isEmpty()) { etPass.setError(getString(R.string.steam_dl_required)); return; }
        }
        if (macosInstanceName == null && mpInstanceName == null && !ensureAllFilesAccess()) return;
        // A remembered sign-in, or this one - kept only if "Remember" is ticked. The password does
        // not stay in the field once it is handed over.
        final com.zomdroid.steam.SteamLogin login = saved != null ? saved
                : com.zomdroid.steam.SteamLogin.credentials(appCtx, text(etUser),
                        etPass.getText().toString(), cbRemember.isChecked());
        if (saved == null) etPass.setText("");

        String manifestText = text(etManifest);
        long manifestId = parseManifestId(manifestText);
        String branchOverride = manifestId > 0 ? parseBranchOverride(manifestText) : null;

        String branch;
        String buildLabel;
        if (manifestId > 0) {
            // A pinned manifest fully determines what gets downloaded — the Build 41/42 toggle is
            // not consulted (and is disabled while this field is non-empty, see the TextWatcher in
            // onViewCreated). "public" is a safe default authorization branch when the pasted line
            // has no -beta: that happens for manifests that were on public at the time they were
            // captured on SteamDB, since public is DepotDownloader's own default branch.
            branch = branchOverride != null ? branchOverride : "public";
            buildLabel = branchOverride != null ? branchOverride : "manifest";
        } else {
            boolean is42 = buildToggle.getCheckedButtonId() == R.id.btn_build_42;
            // As of the 2026-07-29 42.20 release: TIS renamed the old rolling beta ("unstable") to
            // "outdatedunstable" and stopped updating it, moved Build 42 onto public (so public now
            // *is* whatever the newest 42.x is, tracking it automatically as TIS ships more), and
            // designated "legacy41" as the permanent, officially-announced home for Build 41 going
            // forward. Confirmed live via the branch listing SteamGameDownloader logs at download
            // time — don't hardcode from a screenshot again, branches get reshuffled without notice.
            branch = is42 ? "public" : "legacy41";
            buildLabel = is42 ? "42" : "41";
        }

        SteamDownloadState st = SteamDownloadState.get();
        SteamGameDownloader dl = new SteamGameDownloader(login, manifestId, branch, buildLabel, st);
        if (manifestId <= 0 && "42".equals(buildLabel) && macosInstanceName == null && mpInstanceName == null
                && cbKnownGood != null && cbKnownGood.isChecked()) {
            dl.knownGoodBuild(true);
        }
        if (macosInstanceName != null) {
            com.zomdroid.game.GameInstance instance = com.zomdroid.game.GameInstanceManager.requireSingleton()
                    .getInstanceByName(macosInstanceName);
            if (instance == null || !instance.isBuild4220Plus()) {
                Toast.makeText(appCtx, R.string.macos_libs_invalid_instance, Toast.LENGTH_LONG).show();
                return;
            }
            dl = SteamGameDownloader.macos(login,
                    macosInstanceName, new java.io.File(instance.getGamePath()), st);
        }
        if (mpInstanceName != null) {
            com.zomdroid.game.GameInstance instance = com.zomdroid.game.GameInstanceManager.requireSingleton()
                    .getInstanceByName(mpInstanceName);
            if (instance == null || !"Build 41".equals(instance.getPresetName())) {
                Toast.makeText(appCtx, R.string.mp_libs_invalid_instance, Toast.LENGTH_LONG).show();
                return;
            }
            dl = SteamGameDownloader.libraries(login,
                    new java.io.File(instance.getGamePath()), com.zomdroid.steam.LibraryPack.B41_MULTIPLAYER, st);
        }
        Thread th = new Thread(dl, "zd-download");
        st.begin(appCtx);
        st.setActive(dl, th);
        beginUi();
        th.start();
    }

    private void startMods() {
        if (SteamDownloadState.get().isDownloading()) return;
        // Numbers or Workshop links, of mods or of collections: a collection is unfolded into its
        // mods by the downloader (SteamModDownloader.expandCollections).
        List<Long> ids = SteamModDownloader.parseWorkshopIds(text(etModsIds));
        if (ids.isEmpty()) {
            Toast.makeText(requireContext(), R.string.steam_dl_mods_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ensureAllFilesAccess()) return;

        SteamDownloadState st = SteamDownloadState.get();
        SteamModDownloader dl = new SteamModDownloader(ids, st);
        Thread th = new Thread(dl, "zd-anon-mod");
        st.begin(appCtx);
        if (pendingInstallInstance != null) st.setInstallInstance(pendingInstallInstance);
        pendingInstallInstance = null;   // a download started by hand afterwards only downloads
        st.setActive(dl, th);
        beginUi();
        th.start();
    }

    private void beginUi() {
        setControlsEnabled(false);
        btnCreateInstance.setVisibility(View.GONE);
        btnCancel.setVisibility(View.VISIBLE);
        tvStatus.setText("");
        progress.setVisibility(View.VISIBLE);
        progress.setIndeterminate(true);
        appendLog("Connecting to Steam…");
    }

    private void confirmCancel() {
        new AlertDialog.Builder(requireActivity())
                .setMessage(R.string.steam_dl_cancel_confirm)
                .setPositiveButton(R.string.steam_dl_cancel, (d, w) -> SteamDownloadState.get().cancel())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** The sign-in fields, or the remembered account in their place. */
    private void refreshLogin() {
        if (rowSaved == null) return;
        com.zomdroid.steam.SteamLogin saved = com.zomdroid.steam.SteamLogin.saved(appCtx);
        int fields = saved == null ? View.VISIBLE : View.GONE;
        etUser.setVisibility(fields);
        etPass.setVisibility(fields);
        cbRemember.setVisibility(fields);
        if (saved != null) cbRemember.setChecked(false);
        rowSaved.setVisibility(saved == null ? View.GONE : View.VISIBLE);
        btnSavedAccount.setText(saved == null ? "" : saved.accountName());
    }

    /** The remembered account: what is kept, and Forget (not one tap away on the screen). */
    private void showSavedAccount() {
        com.zomdroid.steam.SteamLogin saved = com.zomdroid.steam.SteamLogin.saved(appCtx);
        if (saved == null) { refreshLogin(); return; }
        new AlertDialog.Builder(requireActivity())
                .setTitle(saved.accountName())
                .setMessage(getString(R.string.steam_session_account_info, saved.accountName()))
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(R.string.steam_session_forget, (d, w) -> {
                    if (!com.zomdroid.steam.SteamLogin.forget(appCtx))
                        Toast.makeText(appCtx, R.string.steam_session_forget_failed, Toast.LENGTH_LONG).show();
                    refreshLogin();
                })
                .show();
    }

    private void setControlsEnabled(boolean enabled) {
        if (enabled) refreshLogin();   // a download that just ended may have saved or lost the sign-in
        if (etUser != null) etUser.setEnabled(enabled);
        if (etPass != null) etPass.setEnabled(enabled);
        if (cbRemember != null) cbRemember.setEnabled(enabled);
        if (btnSavedAccount != null) btnSavedAccount.setEnabled(enabled);
        if (etManifest != null) etManifest.setEnabled(enabled);
        if (cbKnownGood != null) cbKnownGood.setEnabled(enabled);
        if (btnStart != null) btnStart.setEnabled(enabled);
        if (btnModsStart != null) btnModsStart.setEnabled(enabled);
    }

    // ---- All-files access (writes into the public Downloads/zomdroid folder) ----
    private boolean ensureAllFilesAccess() {
        if (Environment.isExternalStorageManager()) return true;
        new AlertDialog.Builder(requireActivity())
                .setTitle(R.string.steam_dl_storage_title)
                .setMessage(R.string.steam_dl_storage_message)
                .setPositiveButton(R.string.steam_dl_grant, (d, w) -> requestAllFilesAccess())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        return false;
    }

    private void requestAllFilesAccess() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + requireContext().getPackageName())));
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
        }
    }

    // ---- SteamDownloadState.View (always on main thread) ----
    @Override
    public void onLog(CharSequence fullLog) {
        if (tvStatus == null) return;
        tvStatus.setText(fullLog);
        scrollLogToBottom();
    }

    @Override
    public void onPercent(int percent, boolean indeterminate) {
        if (progress == null) return;
        progress.setVisibility(View.VISIBLE);
        progress.setIndeterminate(indeterminate);
        if (!indeterminate) progress.setProgress(Math.max(0, Math.min(100, percent)));
    }

    @Override
    public void onFinished(String message) {
        setControlsEnabled(true);
        if (progress != null) progress.setVisibility(View.GONE);
        if (btnCancel != null) btnCancel.setVisibility(View.GONE);
        Toast.makeText(appCtx, message, Toast.LENGTH_LONG).show();
        updateCreateInstanceButton();
        if (isAdded() && isResumed()) installDownloadedUpdates();
        // A game download is only useful as an instance: offer that right away, so nobody has to
        // ZIP a 5 GB folder by hand to get it through the file picker.
        File dir = SteamDownloadState.get().getDownloadedGameDir();
        if (dir != null && dir.isDirectory() && isAdded() && isGameDownloadScreen()) {
            new AlertDialog.Builder(requireActivity())
                    .setTitle(R.string.steam_dl_game_ready_title)
                    .setMessage(getString(R.string.steam_dl_game_ready_message, dir.getName()))
                    .setPositiveButton(R.string.steam_dl_create_instance, (d, w) -> openNewInstance(dir))
                    .setNegativeButton(R.string.steam_dl_later, null)
                    .show();
        }
    }

    // ---- create an instance from a downloaded game folder ----

    // The macOS / multiplayer library modes reuse this screen for something else entirely.
    private boolean isGameDownloadScreen() {
        return macosInstanceName == null && mpInstanceName == null;
    }

    // Shown on the Game tab whenever a finished game download sits in Downloads/zomdroid, so it
    // also works after the app was restarted, or for a download made by an earlier version.
    private void updateCreateInstanceButton() {
        if (btnCreateInstance == null) return;
        boolean show = isGameDownloadScreen()
                && sectionGame != null && sectionGame.getVisibility() == View.VISIBLE
                && !SteamDownloadState.get().isDownloading()
                && Environment.isExternalStorageManager()
                && !SteamGameDownloader.listDownloadedGames().isEmpty();
        btnCreateInstance.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void pickDownloadedGame() {
        List<File> games = SteamGameDownloader.listDownloadedGames();
        if (games.isEmpty()) {
            updateCreateInstanceButton();
            return;
        }
        if (games.size() == 1) {
            openNewInstance(games.get(0));
            return;
        }
        String[] names = new String[games.size()];
        for (int i = 0; i < names.length; i++) names[i] = games.get(i).getName();
        new AlertDialog.Builder(requireActivity())
                .setTitle(R.string.steam_dl_pick_download)
                .setItems(names, (d, which) -> openNewInstance(games.get(which)))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Hand the folder to the new-instance screen by path, the same way the GOG downloader does. */
    private void openNewInstance(File gameDir) {
        if (!isAdded()) return;
        Bundle args = new Bundle();
        args.putString(NewGameInstanceFragment.ARG_PRESELECTED_FILE, gameDir.getAbsolutePath());
        NavHostFragment.findNavController(this).navigate(R.id.action_open_new_game_instance_fragment, args);
    }

    @Override
    public CompletableFuture<String> requestSteamGuardCode(boolean prevWrong, String email) {
        final CompletableFuture<String> fut = new CompletableFuture<>();
        if (!isAdded()) { fut.complete(""); return fut; }
        final EditText etCode = new EditText(requireActivity());
        etCode.setHint(email != null
                ? getString(R.string.steam_dl_guard_email, email)
                : getString(R.string.steam_dl_guard_hint));
        etCode.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        new AlertDialog.Builder(requireActivity())
                .setTitle(prevWrong ? R.string.steam_dl_guard_retry : R.string.steam_dl_guard_title)
                .setView(etCode)
                .setCancelable(false)
                .setPositiveButton(android.R.string.ok,
                        (d, w) -> fut.complete(etCode.getText().toString().trim()))
                .show();
        return fut;
    }

    private void appendLog(String line) {
        if (tvStatus == null) return;
        tvStatus.append(line + "\n");
        scrollLogToBottom();
    }

    private void scrollLogToBottom() {
        if (tvStatus == null) return;
        android.text.Layout layout = tvStatus.getLayout();
        if (layout != null) {
            int y = layout.getLineTop(tvStatus.getLineCount()) - tvStatus.getHeight();
            tvStatus.scrollTo(0, Math.max(0, y));
        }
    }

    private static String text(EditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }
}
