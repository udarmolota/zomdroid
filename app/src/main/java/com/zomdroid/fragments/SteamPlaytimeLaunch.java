package com.zomdroid.fragments;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.zomdroid.DownloadKeepAliveService;
import com.zomdroid.R;
import com.zomdroid.steam.SteamDownloadState;
import com.zomdroid.steam.SteamJoin;
import com.zomdroid.steam.SteamLogin;
import com.zomdroid.steam.SteamPlaytime;

import java.util.concurrent.CompletableFuture;

/**
 * The Steam sign-in in front of a game start, when "Count play time on Steam" (as in ValDroid) or
 * "Join Steam servers" is on: a remembered sign-in goes straight to the waiting window, otherwise the login form.
 * Every window offers "Play without Steam", and a failed sign-in does too: the game always starts
 * if the player wants it to.
 */
final class SteamPlaytimeLaunch {
    private final Fragment fragment;
    private final Context app;
    private final Runnable launch;
    private final boolean join;
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean launched;

    private SteamPlaytimeLaunch(Fragment fragment, boolean join, Runnable launch) {
        this.fragment = fragment;
        this.join = join;
        this.app = fragment.requireContext().getApplicationContext();
        this.launch = launch;
    }

    /**
     * Runs {@code launch} right away when nothing needs Steam, otherwise after the sign-in windows.
     * {@code canJoin}: this game build can join Steam servers.
     */
    static void start(Fragment fragment, boolean canJoin, Runnable launch) {
        Context app = fragment.requireContext().getApplicationContext();
        boolean join = canJoin && SteamPlaytime.isJoinEnabled(app);
        if (!join && !SteamPlaytime.isEnabled(app)) {
            launch.run();
            return;
        }
        SteamPlaytimeLaunch flow = new SteamPlaytimeLaunch(fragment, join, launch);
        SteamLogin saved = SteamLogin.saved(app);
        if (saved != null) flow.signIn(saved);
        else flow.askLogin();
    }

    private void launchOnce() {
        if (launched || !fragment.isAdded()) return;
        launched = true;
        launch.run();
    }

    private void playWithoutSteam() {
        SteamPlaytime.stop();
        launchOnce();
    }

    /** Steam login and password, or play without signing in. */
    private void askLogin() {
        Context ctx = fragment.requireContext();
        int pad = (int) (20 * ctx.getResources().getDisplayMetrics().density);
        LinearLayout form = new LinearLayout(ctx);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(pad, pad / 2, pad, 0);
        form.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        EditText etUser = new EditText(ctx);
        etUser.setHint(R.string.steam_dl_username);
        etUser.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        etUser.setSaveEnabled(false);
        EditText etPass = new EditText(ctx);
        etPass.setHint(R.string.steam_dl_password);
        etPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etPass.setSaveEnabled(false);
        CheckBox cbRemember = new CheckBox(ctx);
        cbRemember.setText(R.string.steam_session_remember);
        form.addView(etUser);
        form.addView(etPass);
        form.addView(cbRemember);
        AlertDialog dialog = new MaterialAlertDialogBuilder(ctx, R.style.ThemeOverlay_Zomdroid_ButtonDialog)
                .setTitle(R.string.steam_playtime_signin_title)
                .setView(form)
                .setPositiveButton(R.string.steam_account_sign_in, null)
                .setNeutralButton(R.string.steam_playtime_play_without, (d, w) -> playWithoutSteam())
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            String user = etUser.getText().toString().trim();
            String pass = etPass.getText().toString();
            if (user.isEmpty()) { etUser.setError(app.getString(R.string.steam_dl_required)); return; }
            if (pass.isEmpty()) { etPass.setError(app.getString(R.string.steam_dl_required)); return; }
            dialog.dismiss();
            signIn(SteamLogin.credentials(app, user, pass, cbRemember.isChecked()));
        }));
        dialog.show();
    }

    /** Signs in behind a waiting window, then starts the game; the session carries on into it. */
    private void signIn(SteamLogin login) {
        Context ctx = fragment.requireContext();
        AlertDialog waiting = new MaterialAlertDialogBuilder(ctx, R.style.ThemeOverlay_Zomdroid_ButtonDialog)
                .setTitle(R.string.steam_playtime_signin_title)
                .setMessage(R.string.steam_playtime_step_connect)
                .setCancelable(false)
                .setNeutralButton(R.string.steam_playtime_play_without, (d, w) -> {
                    keepAlive(false);
                    playWithoutSteam();
                })
                .setNegativeButton(android.R.string.cancel, (d, w) -> {
                    keepAlive(false);
                    SteamPlaytime.stop();
                })
                .create();
        waiting.show();
        // The player may leave for Steam Mobile to approve: keep our process alive meanwhile.
        keepAlive(true);
        SteamPlaytime.signIn(login, join ? app.getCacheDir() : null, this::joinText, new SteamPlaytime.Listener() {
            @Override
            public CompletableFuture<String> requestSteamGuardCode(boolean previousWrong, String email) {
                CompletableFuture<String> result = new CompletableFuture<>();
                main.post(() -> {
                    if (!fragment.isAdded()) { result.complete(""); return; }
                    EditText code = new EditText(fragment.requireContext());
                    code.setHint(email != null ? app.getString(R.string.steam_dl_guard_email, email)
                            : app.getString(R.string.steam_dl_guard_hint));
                    code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                    new MaterialAlertDialogBuilder(fragment.requireContext(), R.style.ThemeOverlay_Zomdroid_ButtonDialog)
                            .setTitle(previousWrong ? R.string.steam_dl_guard_retry : R.string.steam_dl_guard_title)
                            .setView(code)
                            .setCancelable(false)
                            .setPositiveButton(android.R.string.ok,
                                    (d, w) -> result.complete(code.getText().toString().trim()))
                            .show();
                });
                return result;
            }

            @Override
            public void onProgress(boolean approve) {
                main.post(() -> {
                    if (waiting.isShowing()) waiting.setMessage(app.getString(approve
                            ? R.string.steam_playtime_step_approve : R.string.steam_playtime_step_connect));
                });
            }

            @Override
            public void onReady() {
                main.post(() -> {
                    keepAlive(false);
                    if (!waiting.isShowing()) return;   // the player already chose in the window
                    waiting.dismiss();
                    launchOnce();
                });
            }

            @Override
            public void onFailed(String message) {
                main.post(() -> {
                    keepAlive(false);
                    if (!waiting.isShowing()) return;
                    waiting.dismiss();
                    if (!fragment.isAdded()) return;
                    new MaterialAlertDialogBuilder(fragment.requireContext(), R.style.ThemeOverlay_Zomdroid_ButtonDialog)
                            .setMessage(app.getString(R.string.steam_playtime_failed, message))
                            .setPositiveButton(R.string.steam_playtime_play_without, (d, w) -> playWithoutSteam())
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                });
            }
        });
    }

    /** What the game shows on its "connecting" screen when a join fails. */
    private String joinText(SteamJoin.Problem problem, String detail) {
        switch (problem) {
            case VAC: return app.getString(R.string.steam_join_vac);
            case VERSION: return app.getString(R.string.steam_join_version, detail);
            case NO_ANSWER: return app.getString(R.string.steam_join_no_answer);
            case REFUSED: return app.getString(R.string.steam_join_refused);
            default: return app.getString(R.string.steam_join_no_session);
        }
    }

    /** Not while a download owns the same keep-alive service. */
    private void keepAlive(boolean on) {
        if (SteamDownloadState.get().isDownloading()) return;
        try {
            if (on) DownloadKeepAliveService.start(app, app.getString(R.string.steam_playtime_keepalive));
            else DownloadKeepAliveService.stop(app);
        } catch (Throwable ignored) {}
    }
}
