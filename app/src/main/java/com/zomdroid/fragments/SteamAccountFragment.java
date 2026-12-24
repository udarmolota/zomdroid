package com.zomdroid.fragments;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.Fragment;

import com.zomdroid.R;
import com.zomdroid.steam.SteamLogin;
import com.zomdroid.steam.SteamPlaytime;

/**
 * Steam account: which sign-in is remembered (an encrypted token, never the password), Forget,
 * play time counted on Steam, and joining Steam servers. Signing in here always remembers it; the
 * game download and the game start ask for it too, each with its "Remember" box.
 */
public class SteamAccountFragment extends Fragment {
    private Context appCtx;
    private TextView tvStatus;
    private Button btnAccount;   // "Sign in", or the remembered account's name: opens Forget / Cancel
    private SwitchCompat swPlaytime;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        return inflater.inflate(R.layout.fragment_steam_account, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        appCtx = requireContext().getApplicationContext();
        tvStatus = v.findViewById(R.id.tv_steam_account_status);
        btnAccount = v.findViewById(R.id.btn_steam_account);
        swPlaytime = v.findViewById(R.id.sw_steam_playtime);
        btnAccount.setOnClickListener(view -> {
            if (SteamLogin.saved(appCtx) == null) signIn();
            else confirmForget();
        });
        swPlaytime.setChecked(SteamPlaytime.isEnabled(appCtx));
        swPlaytime.setOnCheckedChangeListener((b, on) -> SteamPlaytime.setEnabled(appCtx, on));
        SwitchCompat swJoin = v.findViewById(R.id.sw_steam_join);
        swJoin.setChecked(SteamPlaytime.isJoinEnabled(appCtx));
        swJoin.setOnCheckedChangeListener((b, on) -> SteamPlaytime.setJoinEnabled(appCtx, on));
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        SteamLogin saved = SteamLogin.saved(appCtx);
        tvStatus.setText(saved != null ? R.string.steam_account_signed_in_label
                : R.string.steam_account_signed_out);
        btnAccount.setText(saved != null ? saved.accountName() : getString(R.string.steam_account_sign_in));
    }

    private void signIn() {
        SteamPlaytimeLaunch.remember(this, () -> {
            refresh();
            if (SteamLogin.saved(appCtx) == null)
                Toast.makeText(appCtx, R.string.steam_session_save_failed, Toast.LENGTH_LONG).show();
        });
    }

    private void confirmForget() {
        SteamLogin saved = SteamLogin.saved(appCtx);
        if (saved == null) { refresh(); return; }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireActivity(),
                R.style.ThemeOverlay_Zomdroid_ButtonDialog)
                .setTitle(saved.accountName())
                .setMessage(R.string.steam_account_forget_confirm)
                .setPositiveButton(R.string.steam_session_forget, (d, w) -> {
                    if (!SteamLogin.forget(appCtx))
                        Toast.makeText(appCtx, R.string.steam_session_forget_failed, Toast.LENGTH_LONG).show();
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
