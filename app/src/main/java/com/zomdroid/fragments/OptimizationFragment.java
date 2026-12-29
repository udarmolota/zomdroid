package com.zomdroid.fragments;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;
import android.provider.MediaStore;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.navigation.Navigation;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import android.content.SharedPreferences;
import com.zomdroid.InstallerService;
import com.zomdroid.LauncherPreferences;
import com.zomdroid.R;
import com.zomdroid.databinding.FragmentOptimizationBinding;
import com.zomdroid.databinding.TaskProgressDialogBinding;
import com.zomdroid.game.GameInstance;
import com.zomdroid.game.GameInstanceManager;
import com.zomdroid.optimization.NativeImage;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class OptimizationFragment extends Fragment {

    private static final String LOG_TAG = OptimizationFragment.class.getName();

    private FragmentOptimizationBinding binding;
    private TaskProgressDialogBinding taskProgressDialogBinding;
    private AlertDialog taskProgressDialog;
    private boolean isInstallerServiceBound = false;
    // Kept so a finished task stops the service it ran in, not whatever is started later.
    private InstallerService installerService;

    private final String ZIP_MIME = "application/zip";
    /** Zombie-count levels shipped by RenderLessZombie (media/<level>/); 50 is the author's pick. */
    private static final String[] RLZ_LEVELS = {"1", "25", "50", "75", "100", "150"};
    private static final int RLZ_DEFAULT_INDEX = 2; // "50"
    private Uri betterFpsZipUri = null;
    private Uri rlzZipUri = null;
    private Uri etoZipUri = null;
    private Uri zombiebuddyZipUri = null;
    private Uri zbbetterfpsZipUri = null;
    private Uri pzoptZipUri = null;
    private List<GameInstance> instances;
    // BetterFPS replaces IsoChunkMap.class with a Build 41 copy, which stops Build 42 from starting.
    private final List<GameInstance> betterFpsInstances = new ArrayList<>();

    private final ServiceConnection installerServiceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName className, IBinder service) {
            InstallerService.LocalBinder binder = (InstallerService.LocalBinder) service;
            installerService = binder.getService();
            isInstallerServiceBound = true;

            handleTaskState(installerService.getTaskState().getValue());
            installerService.getTaskState().observe(OptimizationFragment.this, OptimizationFragment.this::handleTaskState);
        }

        @Override
        public void onServiceDisconnected(ComponentName arg0) {
            Log.e(LOG_TAG, "Connection to installer service has been lost");
            isInstallerServiceBound = false;
            if (taskProgressDialog != null) taskProgressDialog.dismiss();
        }
    };

    /**
     * The instance picked in the ZBBetterFPS spinner, or null when the list is still empty or the
     * "choose an instance" placeholder is showing. The placeholder occupies position 0 whenever
     * there is more than one instance, which is where the offset comes from.
     */
    private GameInstance selectedInstanceOrNull() {
        if (instances == null || instances.isEmpty() || binding == null) return null;
        int position = binding.optimizationZbbetterfpsInstanceSpinner.getSelectedItemPosition();
        int idx = instances.size() > 1 ? position - 1 : position;
        return (idx >= 0 && idx < instances.size()) ? instances.get(idx) : null;
    }

    private void handleTaskState(InstallerService.TaskState state) {
        if (state == null) return;
        if (state.isFinished) {
            taskProgressDialog.dismiss();
            unbindInstallerService();
            if (installerService != null) installerService.stopUnlessRestarted();
            Toast.makeText(requireContext(),
                    getString(R.string.mod_fix_installed),
                    Toast.LENGTH_SHORT).show();
            updatePzOptStatus();
            updateNativeImageStatus();
        } else if (state.isFinishedWithError) {
            showTaskFinishedWithErrorDialog(state.title, state.message);
            unbindInstallerService();
            if (installerService != null) installerService.stopUnlessRestarted();
        } else {
            showTaskProgressDialog(state.title, state.message, state.progress, state.progressMax);
        }
    }

    private final ActivityResultLauncher<String> betterFpsLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri == null) return;
                ContentResolver cr = requireContext().getContentResolver();
                if (Objects.equals(cr.getType(uri), ZIP_MIME)) {
                    betterFpsZipUri = uri;
                    binding.optimizationBetterfpsPathEt.setText(extractFileName(uri));
                } else {
                    Toast.makeText(requireContext(),
                            getString(R.string.game_instance_unsupported_extension),
                            Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<String> rlzLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri == null) return;
                ContentResolver cr = requireContext().getContentResolver();
                if (Objects.equals(cr.getType(uri), ZIP_MIME)) {
                    rlzZipUri = uri;
                    binding.optimizationRlzPathEt.setText(extractFileName(uri));
                } else {
                    Toast.makeText(requireContext(),
                            getString(R.string.game_instance_unsupported_extension),
                            Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<String> etoLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri == null) return;
                ContentResolver cr = requireContext().getContentResolver();
                if (Objects.equals(cr.getType(uri), ZIP_MIME)) {
                    etoZipUri = uri;
                    binding.optimizationEtoPathEt.setText(extractFileName(uri));
                } else {
                    Toast.makeText(requireContext(),
                            getString(R.string.game_instance_unsupported_extension),
                            Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<String> zombiebuddyLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri == null) return;
                ContentResolver cr = requireContext().getContentResolver();
                if (Objects.equals(cr.getType(uri), ZIP_MIME)) {
                    zombiebuddyZipUri = uri;
                    binding.optimizationZombiebuddyPathEt.setText(extractFileName(uri));
                } else {
                    Toast.makeText(requireContext(),
                            getString(R.string.game_instance_unsupported_extension),
                            Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<String> zbbetterfpsLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri == null) return;
                ContentResolver cr = requireContext().getContentResolver();
                if (Objects.equals(cr.getType(uri), ZIP_MIME)) {
                    zbbetterfpsZipUri = uri;
                    binding.optimizationZbbetterfpsPathEt.setText(extractFileName(uri));
                } else {
                    Toast.makeText(requireContext(),
                            getString(R.string.game_instance_unsupported_extension),
                            Toast.LENGTH_SHORT).show();
                }
            });

    // PZ Optimization ships as a zip of loose classes; some providers report it as a plain octet stream.
    private final ActivityResultLauncher<String> pzoptLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri == null) return;
                String type = requireContext().getContentResolver().getType(uri);
                if (Objects.equals(type, ZIP_MIME) || Objects.equals(type, "application/x-zip-compressed")
                        || Objects.equals(type, "application/octet-stream")) {
                    pzoptZipUri = uri;
                    binding.optimizationPzoptPathEt.setText(extractFileName(uri));
                } else {
                    Toast.makeText(requireContext(),
                            getString(R.string.game_instance_unsupported_extension),
                            Toast.LENGTH_SHORT).show();
                }
            });

    /** The instance picked in the PZ Optimization spinner, or null (same placeholder rule as above). */
    private GameInstance selectedPzOptInstanceOrNull() {
        if (instances == null || instances.isEmpty() || binding == null) return null;
        int position = binding.optimizationPzoptInstanceSpinner.getSelectedItemPosition();
        int idx = instances.size() > 1 ? position - 1 : position;
        return (idx >= 0 && idx < instances.size()) ? instances.get(idx) : null;
    }

    /** Installed or not, for the picked instance; Restore only makes sense when it is. */
    private void updatePzOptStatus() {
        if (binding == null) return;
        GameInstance gi = selectedPzOptInstanceOrNull();
        boolean installed = gi != null && com.zomdroid.optimization.PzOptInstaller.hasManagedInstall(
                InstallerService.pzOptStateDir(gi).toPath());
        binding.optimizationPzoptStatusTv.setText(gi == null ? ""
                : getString(installed ? R.string.optimization_pzopt_status_installed
                        : R.string.optimization_pzopt_status_none));
        binding.optimizationPzoptRestoreBtn.setEnabled(installed);
    }

    private void setUpPzOptSection() {
        binding.optimizationPzoptHelpIb.setOnClickListener(v ->
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.optimization_pzopt_help_title)
                        .setMessage(R.string.optimization_pzopt_help_message)
                        .setPositiveButton(R.string.dialog_button_ok, null)
                        .show());

        List<String> names = new ArrayList<>();
        if (instances == null || instances.isEmpty()) {
            names.add(getString(R.string.select_instance));
            binding.optimizationPzoptInstallBtn.setEnabled(false);
        } else {
            if (instances.size() > 1) names.add(getString(R.string.select_instance));
            for (GameInstance gi : instances) names.add(gi.getName());
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(), R.layout.spinner_item, names);
        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        binding.optimizationPzoptInstanceSpinner.setAdapter(adapter);
        binding.optimizationPzoptInstanceSpinner.setOnItemSelectedListener(
                new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent,
                                               android.view.View view, int position, long id) {
                        updatePzOptStatus();
                    }
                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {}
                });
        updatePzOptStatus();

        binding.optimizationPzoptBrowseIb.setOnClickListener(v -> pzoptLauncher.launch(ZIP_MIME));

        binding.optimizationPzoptInstallBtn.setOnClickListener(v -> {
            if (pzoptZipUri == null) {
                Toast.makeText(requireContext(), R.string.game_instance_no_file_selected,
                        Toast.LENGTH_SHORT).show();
                return;
            }
            GameInstance selected = selectedPzOptInstanceOrNull();
            if (selected == null) {
                Toast.makeText(requireContext(), getString(R.string.select_instance),
                        Toast.LENGTH_SHORT).show();
                return;
            }
            Intent installerIntent = new Intent(requireContext(), InstallerService.class);
            installerIntent.putExtra(InstallerService.EXTRA_COMMAND,
                    InstallerService.Task.INSTALL_PZOPT.ordinal());
            installerIntent.putExtra(InstallerService.EXTRA_GAME_INSTANCE_NAME, selected.getName());
            installerIntent.putExtra(InstallerService.EXTRA_ARCHIVE_URI, pzoptZipUri);
            pzoptZipUri = null;
            binding.optimizationPzoptPathEt.setText(getString(R.string.game_instance_no_file_selected));
            requireContext().startForegroundService(installerIntent);
            bindInstallerService();
        });

        binding.optimizationPzoptRestoreBtn.setOnClickListener(v -> {
            GameInstance selected = selectedPzOptInstanceOrNull();
            if (selected == null) return;
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.optimization_pzopt_restore_title)
                    .setMessage(R.string.optimization_pzopt_restore_message)
                    .setPositiveButton(R.string.optimization_pzopt_restore, (d, w) -> {
                        Intent installerIntent = new Intent(requireContext(), InstallerService.class);
                        installerIntent.putExtra(InstallerService.EXTRA_COMMAND,
                                InstallerService.Task.RESTORE_PZOPT.ordinal());
                        installerIntent.putExtra(InstallerService.EXTRA_GAME_INSTANCE_NAME,
                                selected.getName());
                        requireContext().startForegroundService(installerIntent);
                        bindInstallerService();
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        });
    }

    // -------------------- NATIVE IMAGE --------------------

    // What the file is, and whether it fits, is checked by its content (NativeImage).
    private final ActivityResultLauncher<String> nativeImageLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                GameInstance selected = selectedNativeImageInstanceOrNull();
                if (uri == null || selected == null) return;
                startNativeImageTask(InstallerService.Task.INSTALL_NATIVE_IMAGE, selected, uri);
            });

    private GameInstance selectedNativeImageInstanceOrNull() {
        if (instances == null || instances.isEmpty() || binding == null) return null;
        int position = binding.optimizationNativeImageInstanceSpinner.getSelectedItemPosition();
        int idx = instances.size() > 1 ? position - 1 : position;
        return (idx >= 0 && idx < instances.size()) ? instances.get(idx) : null;
    }

    private void startNativeImageTask(InstallerService.Task task, GameInstance instance, Uri archive) {
        Intent installerIntent = new Intent(requireContext(), InstallerService.class);
        installerIntent.putExtra(InstallerService.EXTRA_COMMAND, task.ordinal());
        installerIntent.putExtra(InstallerService.EXTRA_GAME_INSTANCE_NAME, instance.getName());
        if (archive != null) installerIntent.putExtra(InstallerService.EXTRA_ARCHIVE_URI, archive);
        requireContext().startForegroundService(installerIntent);
        bindInstallerService();
    }

    private void updateNativeImageStatus() {
        if (binding == null) return;
        GameInstance gi = selectedNativeImageInstanceOrNull();
        NativeImage image = gi == null ? null : NativeImage.of(gi);
        binding.optimizationNativeImageStatusTv.setText(gi == null ? ""
                : image == null ? getString(R.string.native_image_status_none) : image.name());
        binding.optimizationNativeImageRemoveBtn.setEnabled(image != null);
        binding.optimizationNativeImageSwitch.setEnabled(image != null);
        binding.optimizationNativeImageSwitch.setChecked(image != null && gi.settings().isNativeImage());
    }

    private void setUpNativeImageSection() {
        binding.optimizationNativeImageHelpIb.setOnClickListener(v ->
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.native_image_group)
                        .setMessage(R.string.native_image_help_message)
                        .setPositiveButton(R.string.dialog_button_ok, null)
                        .show());

        List<String> names = new ArrayList<>();
        if (instances == null || instances.size() != 1) names.add(getString(R.string.select_instance));
        if (instances != null) for (GameInstance gi : instances) names.add(gi.getName());
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(), R.layout.spinner_item, names);
        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        binding.optimizationNativeImageInstanceSpinner.setAdapter(adapter);
        binding.optimizationNativeImageInstanceSpinner.setOnItemSelectedListener(
                new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent,
                                               android.view.View view, int position, long id) {
                        updateNativeImageStatus();
                    }
                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {}
                });
        updateNativeImageStatus();

        // A click, not a checked-change: updateNativeImageStatus sets the switch too.
        binding.optimizationNativeImageSwitch.setOnClickListener(v -> {
            GameInstance selected = selectedNativeImageInstanceOrNull();
            if (selected != null) {
                selected.settings().setNativeImage(binding.optimizationNativeImageSwitch.isChecked());
            }
        });

        binding.optimizationNativeImageImportBtn.setOnClickListener(v -> {
            if (selectedNativeImageInstanceOrNull() == null) {
                Toast.makeText(requireContext(), getString(R.string.select_instance),
                        Toast.LENGTH_SHORT).show();
                return;
            }
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.native_image_warning_title)
                    .setMessage(R.string.native_image_warning_message)
                    .setPositiveButton(R.string.native_image_warning_accept, (d, w) ->
                            nativeImageLauncher.launch(ZIP_MIME))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        });

        binding.optimizationNativeImageRemoveBtn.setOnClickListener(v -> {
            GameInstance selected = selectedNativeImageInstanceOrNull();
            if (selected == null) return;
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.native_image_remove_title)
                    .setMessage(R.string.native_image_remove_message)
                    .setPositiveButton(R.string.native_image_remove, (d, w) ->
                            startNativeImageTask(InstallerService.Task.REMOVE_NATIVE_IMAGE, selected, null))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
        });
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        binding = FragmentOptimizationBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Setup progress dialog
        taskProgressDialogBinding = TaskProgressDialogBinding.inflate(getLayoutInflater());
        taskProgressDialog = new MaterialAlertDialogBuilder(requireContext())
                .setView(taskProgressDialogBinding.getRoot())
                .setCancelable(false)
                .create();
        taskProgressDialogBinding.progressDialogOkMb.setOnClickListener(v ->
                taskProgressDialog.dismiss());

        // Open Settings link
        // Settings are per-instance now, so hand over the instance this screen is pointed at.
        // With none selected the screen opens on the app-wide fallbacks, as it always did.
        binding.optimizationOpenSettingsTv.setOnClickListener(v -> {
            android.os.Bundle args = new android.os.Bundle();
            GameInstance selected = selectedInstanceOrNull();
            if (selected != null) {
                args.putString(SettingsFragment.ARG_INSTANCE, selected.getName());
            }
            Navigation.findNavController(v).navigate(R.id.settings_fragment, args);
        });

        // BetterFPS help
        binding.optimizationBetterfpsHelpIb.setOnClickListener(v ->
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.optimization_betterfps_help_title)
                        .setMessage(R.string.optimization_betterfps_help_message)
                        .setPositiveButton(R.string.dialog_button_ok, null)
                        .show());

        // Instance spinner
        instances = GameInstanceManager.requireSingleton().getInstances();

        if (instances == null) instances = new ArrayList<>();
        betterFpsInstances.clear();
        for (GameInstance gi : instances) {
            if ("Build 41".equals(gi.getPresetName())) betterFpsInstances.add(gi);
        }

        List<String> names = new ArrayList<>();
        if (betterFpsInstances.isEmpty()) {
            names.add(getString(R.string.select_instance));
            binding.optimizationBetterfpsInstallBtn.setEnabled(false);
        } else {
            if (betterFpsInstances.size() > 1) {
                names.add(getString(R.string.select_instance));
            }
            for (GameInstance gi : betterFpsInstances) {
                names.add(gi.getName());
            }
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                requireContext(),
                R.layout.spinner_item,
                names);
        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        binding.optimizationBetterfpsInstanceSpinner.setAdapter(adapter);
        binding.optimizationBetterfpsInstanceSpinner.setOnItemSelectedListener(
                new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent,
                                               View view, int position, long id) {
                    }
                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {
                    }
                });
        if (betterFpsInstances.size() == 1) {
            binding.optimizationBetterfpsInstanceSpinner.setSelection(0);
        }

        // Browse button
        // BetterFPS mode spinner — PotatoePC / 1080p / 4K (only meaningful for B41)
        ArrayAdapter<String> modeAdapter = new ArrayAdapter<>(
                requireContext(),
                R.layout.spinner_item,
                new String[]{
                        getString(R.string.optimization_betterfps_mode_potato),
                        getString(R.string.optimization_betterfps_mode_1080p),
                        getString(R.string.optimization_betterfps_mode_4k)
                });
        modeAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        binding.optimizationBetterfpsModeSpinner.setAdapter(modeAdapter);
        binding.optimizationBetterfpsModeSpinner.setSelection(0); // PotatoePC by default

        binding.optimizationBetterfpsBrowseIb.setOnClickListener(v ->
                betterFpsLauncher.launch(ZIP_MIME));

        // Install button
        binding.optimizationBetterfpsInstallBtn.setOnClickListener(v -> {
            if (betterFpsZipUri == null) {
                Toast.makeText(requireContext(),
                        R.string.game_instance_no_file_selected,
                        Toast.LENGTH_SHORT).show();
                return;
            }

            int position = binding.optimizationBetterfpsInstanceSpinner.getSelectedItemPosition();
            int instanceIndex = betterFpsInstances.size() > 1 ? position - 1 : position;

            if (instanceIndex < 0 || instanceIndex >= betterFpsInstances.size()) {
                Toast.makeText(requireContext(),
                        getString(R.string.select_instance),
                        Toast.LENGTH_SHORT).show();
                return;
            }

            GameInstance selectedInstance = betterFpsInstances.get(instanceIndex);

            Intent installerIntent = new Intent(requireContext(), InstallerService.class);
            String[] betterfpsModes = {"PotatoePC", "1080p", "4k"};
            int modePos = binding.optimizationBetterfpsModeSpinner.getSelectedItemPosition();
            String selectedMode = betterfpsModes[Math.max(0, Math.min(modePos, betterfpsModes.length - 1))];

            installerIntent.putExtra(
                    InstallerService.EXTRA_COMMAND,
                    InstallerService.Task.INSTALL_BETTERFPS.ordinal());
            installerIntent.putExtra(
                    InstallerService.EXTRA_GAME_INSTANCE_NAME,
                    selectedInstance.getName());
            installerIntent.putExtra(
                    InstallerService.EXTRA_BETTERFPS_MODE,
                    selectedMode);
            installerIntent.putExtra(
                    InstallerService.EXTRA_ARCHIVE_URI,
                    betterFpsZipUri);

            betterFpsZipUri = null;
            binding.optimizationBetterfpsPathEt.setText(getString(R.string.game_instance_no_file_selected));

            requireContext().startForegroundService(installerIntent);
            bindInstallerService();
        });

        // ===== Render Less Zombie (B41) section =====
        binding.optimizationRlzHelpIb.setOnClickListener(v ->
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.optimization_rlz_help_title)
                        .setMessage(R.string.optimization_rlz_help_message)
                        .setPositiveButton(R.string.dialog_button_ok, null)
                        .show());

        ArrayAdapter<String> rlzInstanceAdapter = new ArrayAdapter<>(
                requireContext(), R.layout.spinner_item, names);
        rlzInstanceAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        binding.optimizationRlzInstanceSpinner.setAdapter(rlzInstanceAdapter);
        if (instances.size() == 1) binding.optimizationRlzInstanceSpinner.setSelection(0);
        if (instances.isEmpty()) binding.optimizationRlzInstallBtn.setEnabled(false);

        // Zombie-count levels shipped by the mod. 50 is the author's recommendation.
        ArrayAdapter<String> rlzLevelAdapter = new ArrayAdapter<>(
                requireContext(), R.layout.spinner_item, RLZ_LEVELS);
        rlzLevelAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        binding.optimizationRlzLevelSpinner.setAdapter(rlzLevelAdapter);
        binding.optimizationRlzLevelSpinner.setSelection(RLZ_DEFAULT_INDEX);

        binding.optimizationRlzBrowseIb.setOnClickListener(v -> rlzLauncher.launch(ZIP_MIME));

        binding.optimizationRlzInstallBtn.setOnClickListener(v -> {
            if (rlzZipUri == null) {
                Toast.makeText(requireContext(),
                        R.string.game_instance_no_file_selected, Toast.LENGTH_SHORT).show();
                return;
            }
            int position = binding.optimizationRlzInstanceSpinner.getSelectedItemPosition();
            int instanceIndex = instances.size() > 1 ? position - 1 : position;
            if (instanceIndex < 0 || instanceIndex >= instances.size()) {
                Toast.makeText(requireContext(),
                        getString(R.string.select_instance), Toast.LENGTH_SHORT).show();
                return;
            }
            GameInstance selectedInstance = instances.get(instanceIndex);

            int levelPos = binding.optimizationRlzLevelSpinner.getSelectedItemPosition();
            String level = RLZ_LEVELS[Math.max(0, Math.min(levelPos, RLZ_LEVELS.length - 1))];

            Intent installerIntent = new Intent(requireContext(), InstallerService.class);
            installerIntent.putExtra(InstallerService.EXTRA_COMMAND,
                    InstallerService.Task.INSTALL_RENDER_LESS_ZOMBIE.ordinal());
            installerIntent.putExtra(InstallerService.EXTRA_GAME_INSTANCE_NAME,
                    selectedInstance.getName());
            installerIntent.putExtra(InstallerService.EXTRA_RLZ_LEVEL, level);
            installerIntent.putExtra(InstallerService.EXTRA_ARCHIVE_URI, rlzZipUri);

            rlzZipUri = null;
            binding.optimizationRlzPathEt.setText(getString(R.string.game_instance_no_file_selected));

            requireContext().startForegroundService(installerIntent);
            bindInstallerService();
        });

        // ===== ZombieBuddy section =====
        SharedPreferences prefs = LauncherPreferences.requireSingleton().getSharedPrefs();

        binding.optimizationZombiebuddyHelpIb.setOnClickListener(v ->
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.optimization_zombiebuddy_help_title)
                        .setMessage(R.string.optimization_zombiebuddy_help_message)
                        .setPositiveButton(R.string.dialog_button_ok, null)
                        .show());

        binding.optimizationZombiebuddySwitch.setChecked(false);
        binding.optimizationZombiebuddySwitch.setOnCheckedChangeListener((v, checked) -> {
            int pos = binding.optimizationZombiebuddyInstanceSpinner.getSelectedItemPosition();
            int idx = (instances != null && instances.size() > 1) ? pos - 1 : pos;
            if (instances != null && idx >= 0 && idx < instances.size()) {
                prefs.edit().putBoolean(
                        "zombiebuddy_enabled_" + instances.get(idx).getName(), checked).apply();
            }
        });

        // ZombieBuddy instance spinner
        List<String> zbNames = new ArrayList<>();
        if (instances == null || instances.isEmpty()) {
            zbNames.add(getString(R.string.select_instance));
            binding.optimizationZombiebuddyInstallBtn.setEnabled(false);
        } else {
            if (instances.size() > 1) zbNames.add(getString(R.string.select_instance));
            for (GameInstance gi : instances) zbNames.add(gi.getName());
        }
        ArrayAdapter<String> zbAdapter = new ArrayAdapter<>(
                requireContext(), R.layout.spinner_item, zbNames);
        zbAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        binding.optimizationZombiebuddyInstanceSpinner.setAdapter(zbAdapter);
        if (instances != null && instances.size() == 1)
            binding.optimizationZombiebuddyInstanceSpinner.setSelection(0);

        binding.optimizationZombiebuddyInstanceSpinner.setOnItemSelectedListener(
                new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent,
                                               android.view.View view, int position, long id) {
                        int idx = (instances != null && instances.size() > 1) ? position - 1 : position;
                        if (instances != null && idx >= 0 && idx < instances.size()) {
                            String key = "zombiebuddy_enabled_" + instances.get(idx).getName();
                            binding.optimizationZombiebuddySwitch.setChecked(prefs.getBoolean(key, false));
                        }
                    }
                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {}
                });

        binding.optimizationZombiebuddyBrowseIb.setOnClickListener(v ->
                zombiebuddyLauncher.launch(ZIP_MIME));

        binding.optimizationZombiebuddyInstallBtn.setOnClickListener(v -> {
            if (zombiebuddyZipUri == null) {
                Toast.makeText(requireContext(),
                        R.string.game_instance_no_file_selected,
                        Toast.LENGTH_SHORT).show();
                return;
            }
            int position = binding.optimizationZombiebuddyInstanceSpinner.getSelectedItemPosition();
            int instanceIndex = (instances != null && instances.size() > 1) ? position - 1 : position;
            if (instances == null || instanceIndex < 0 || instanceIndex >= instances.size()) {
                Toast.makeText(requireContext(),
                        getString(R.string.select_instance),
                        Toast.LENGTH_SHORT).show();
                return;
            }
            GameInstance selectedInstance = instances.get(instanceIndex);

            Intent installerIntent = new Intent(requireContext(), InstallerService.class);
            installerIntent.putExtra(
                    InstallerService.EXTRA_COMMAND,
                    InstallerService.Task.INSTALL_ZOMBIEBUDDY.ordinal());
            installerIntent.putExtra(
                    InstallerService.EXTRA_GAME_INSTANCE_NAME,
                    selectedInstance.getName());
            installerIntent.putExtra(InstallerService.EXTRA_ARCHIVE_URI, zombiebuddyZipUri);
            zombiebuddyZipUri = null;
            binding.optimizationZombiebuddyPathEt.setText(getString(R.string.game_instance_no_file_selected));
            requireContext().startForegroundService(installerIntent);
            bindInstallerService();
        });

        // ===== ZBBetterFPS section =====
        binding.optimizationZbbetterfpsHelpIb.setOnClickListener(v ->
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.optimization_zbbetterfps_help_title)
                        .setMessage(R.string.optimization_zbbetterfps_help_message)
                        .setPositiveButton(R.string.dialog_button_ok, null)
                        .show());

        // ZBBetterFPS instance spinner
        List<String> zbbNames = new ArrayList<>();
        if (instances == null || instances.isEmpty()) {
            zbbNames.add(getString(R.string.select_instance));
            binding.optimizationZbbetterfpsInstallBtn.setEnabled(false);
        } else {
            if (instances.size() > 1) zbbNames.add(getString(R.string.select_instance));
            for (GameInstance gi : instances) zbbNames.add(gi.getName());
        }
        ArrayAdapter<String> zbbAdapter = new ArrayAdapter<>(
                requireContext(), R.layout.spinner_item, zbbNames);
        zbbAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        binding.optimizationZbbetterfpsInstanceSpinner.setAdapter(zbbAdapter);
        if (instances != null && instances.size() == 1)
            binding.optimizationZbbetterfpsInstanceSpinner.setSelection(0);

        binding.optimizationZbbetterfpsInstanceSpinner.setOnItemSelectedListener(
                new android.widget.AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(android.widget.AdapterView<?> parent,
                                               android.view.View view, int position, long id) {
                        int idx = (instances != null && instances.size() > 1) ? position - 1 : position;
                        // Warn if GL4ES is selected — ZBBetterFPS only works with ZINK. The
                        // renderer belongs to the instance picked in this very spinner, so ask
                        // that instance: the warning used to read the app-wide default and could
                        // contradict the instance the user was actually configuring.
                        boolean isGl4es = false;
                        if (instances != null && idx >= 0 && idx < instances.size()) {
                            isGl4es = instances.get(idx).settings().getRenderer()
                                    == com.zomdroid.LauncherPreferences.Renderer.GL4ES;
                        }
                        binding.optimizationZbbetterfpsGl4esWarningTv.setVisibility(
                                isGl4es ? android.view.View.VISIBLE : android.view.View.GONE);
                    }
                    @Override
                    public void onNothingSelected(android.widget.AdapterView<?> parent) {}
                });

        binding.optimizationZbbetterfpsBrowseIb.setOnClickListener(v ->
                zbbetterfpsLauncher.launch(ZIP_MIME));

        binding.optimizationZbbetterfpsInstallBtn.setOnClickListener(v -> {
            if (zbbetterfpsZipUri == null) {
                Toast.makeText(requireContext(),
                        R.string.game_instance_no_file_selected,
                        Toast.LENGTH_SHORT).show();
                return;
            }

            int position = binding.optimizationZbbetterfpsInstanceSpinner.getSelectedItemPosition();
            int instanceIndex = (instances != null && instances.size() > 1) ? position - 1 : position;
            if (instances == null || instanceIndex < 0 || instanceIndex >= instances.size()) {
                Toast.makeText(requireContext(),
                        getString(R.string.select_instance),
                        Toast.LENGTH_SHORT).show();
                return;
            }
            GameInstance selectedInstance = instances.get(instanceIndex);

            Intent installerIntent = new Intent(requireContext(), InstallerService.class);
            installerIntent.putExtra(
                    InstallerService.EXTRA_COMMAND,
                    InstallerService.Task.INSTALL_ZBBETTERFPS.ordinal());
            installerIntent.putExtra(
                    InstallerService.EXTRA_GAME_INSTANCE_NAME,
                    selectedInstance.getName());
            installerIntent.putExtra(
                    InstallerService.EXTRA_BUILD_VERSION,
                    selectedInstance.getBuildVersion());
            installerIntent.putExtra(InstallerService.EXTRA_ARCHIVE_URI, zbbetterfpsZipUri);
            zbbetterfpsZipUri = null;
            binding.optimizationZbbetterfpsPathEt.setText(getString(R.string.game_instance_no_file_selected));
            requireContext().startForegroundService(installerIntent);
            bindInstallerService();
        });

        // ===== Collapsible sections =====
        setupCollapsible(
                binding.optimizationBetterfpsHeader,
                binding.optimizationBetterfpsContent,
                binding.optimizationBetterfpsExpandIv);
        setupCollapsible(
                binding.optimizationRlzHeader,
                binding.optimizationRlzContent,
                binding.optimizationRlzExpandIv);
        setupCollapsible(
                binding.optimizationEtoHeader,
                binding.optimizationEtoContent,
                binding.optimizationEtoExpandIv);
        setupCollapsible(
                binding.optimizationZombiebuddyHeader,
                binding.optimizationZombiebuddyContent,
                binding.optimizationZombiebuddyExpandIv);
        setupCollapsible(
                binding.optimizationZbbetterfpsHeader,
                binding.optimizationZbbetterfpsContent,
                binding.optimizationZbbetterfpsExpandIv);
        setUpPzOptSection();
        setupCollapsible(
                binding.optimizationPzoptHeader,
                binding.optimizationPzoptContent,
                binding.optimizationPzoptExpandIv);
        setUpNativeImageSection();
        setupCollapsible(
                binding.optimizationNativeImageHeader,
                binding.optimizationNativeImageContent,
                binding.optimizationNativeImageExpandIv);

        // ===== ETO section =====
        binding.optimizationEtoHelpIb.setOnClickListener(v ->
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.optimization_eto_help_title)
                        .setMessage(R.string.optimization_eto_help_message)
                        .setPositiveButton(R.string.dialog_button_ok, null)
                        .show());

        // ETO spinner — reuse instances already loaded
        List<String> etoNames = new ArrayList<>();
        if (instances == null || instances.isEmpty()) {
            etoNames.add(getString(R.string.select_instance));
            binding.optimizationEtoInstallBtn.setEnabled(false);
        } else {
            if (instances.size() > 1) etoNames.add(getString(R.string.select_instance));
            for (GameInstance gi : instances) etoNames.add(gi.getName());
        }
        ArrayAdapter<String> etoAdapter = new ArrayAdapter<>(
                requireContext(), R.layout.spinner_item, etoNames);
        etoAdapter.setDropDownViewResource(R.layout.spinner_dropdown_item);
        binding.optimizationEtoInstanceSpinner.setAdapter(etoAdapter);
        if (instances != null && instances.size() == 1) binding.optimizationEtoInstanceSpinner.setSelection(0);

        binding.optimizationEtoBrowseIb.setOnClickListener(v ->
                etoLauncher.launch(ZIP_MIME));

        binding.optimizationEtoInstallBtn.setOnClickListener(v -> {
            if (etoZipUri == null) {
                Toast.makeText(requireContext(),
                        R.string.game_instance_no_file_selected,
                        Toast.LENGTH_SHORT).show();
                return;
            }

            int position = binding.optimizationEtoInstanceSpinner.getSelectedItemPosition();
            int instanceIndex = instances.size() > 1 ? position - 1 : position;

            if (instanceIndex < 0 || instanceIndex >= instances.size()) {
                Toast.makeText(requireContext(),
                        getString(R.string.select_instance),
                        Toast.LENGTH_SHORT).show();
                return;
            }

            GameInstance selectedInstance = instances.get(instanceIndex);

            Intent installerIntent = new Intent(requireContext(), InstallerService.class);
            installerIntent.putExtra(
                    InstallerService.EXTRA_COMMAND,
                    InstallerService.Task.INSTALL_ETO.ordinal());
            installerIntent.putExtra(
                    InstallerService.EXTRA_GAME_INSTANCE_NAME,
                    selectedInstance.getName());
            installerIntent.putExtra(
                    InstallerService.EXTRA_BUILD_VERSION,
                    selectedInstance.getBuildVersion());
            installerIntent.putExtra(
                    InstallerService.EXTRA_ARCHIVE_URI,
                    etoZipUri);

            etoZipUri = null;
            binding.optimizationEtoPathEt.setText(getString(R.string.game_instance_no_file_selected));

            requireContext().startForegroundService(installerIntent);
            bindInstallerService();
        });
    }

    private void setupCollapsible(android.view.View header, android.view.View content,
                                  android.widget.ImageView expandIcon) {
        header.setOnClickListener(v -> {
            boolean expanded = content.getVisibility() == android.view.View.VISIBLE;
            content.setVisibility(expanded ? android.view.View.GONE : android.view.View.VISIBLE);
            expandIcon.setImageResource(expanded
                    ? R.drawable.mt_icon_expand_more
                    : R.drawable.mt_icon_expand_less);
        });
    }


    @Override
    public void onDestroyView() {
        super.onDestroyView();
        unbindInstallerService();
        binding = null;
    }

    private void bindInstallerService() {
        Intent intent = new Intent(requireContext(), InstallerService.class);
        requireContext().bindService(intent, installerServiceConnection, Context.BIND_AUTO_CREATE);
    }

    private void unbindInstallerService() {
        if (isInstallerServiceBound) {
            requireContext().unbindService(installerServiceConnection);
            isInstallerServiceBound = false;
        }
    }

    private void showTaskProgressDialog(String title, String message, int progress, int progressMax) {
        if (title != null) {
            taskProgressDialogBinding.progressDialogTitleTv.setText(title);
            taskProgressDialogBinding.progressDialogTitleTv.setVisibility(View.VISIBLE);
        } else {
            taskProgressDialogBinding.progressDialogTitleTv.setVisibility(View.GONE);
        }
        if (message != null) {
            taskProgressDialogBinding.progressDialogMessageTv.setText(message);
            taskProgressDialogBinding.progressDialogMessageTv.setVisibility(View.VISIBLE);
        } else {
            taskProgressDialogBinding.progressDialogMessageTv.setVisibility(View.GONE);
        }
        taskProgressDialogBinding.progressDialogProgressLpi.setVisibility(View.VISIBLE);
        if (progress < 0) {
            taskProgressDialogBinding.progressDialogProgressLpi.setIndeterminate(true);
        } else {
            taskProgressDialogBinding.progressDialogProgressLpi.setIndeterminate(false);
            taskProgressDialogBinding.progressDialogProgressLpi.setMax(progressMax);
            taskProgressDialogBinding.progressDialogProgressLpi.setProgress(progress);
        }
        taskProgressDialogBinding.progressDialogOkMb.setVisibility(View.GONE);
        taskProgressDialog.show();
    }

    private void showTaskFinishedWithErrorDialog(String title, String message) {
        if (title != null) {
            taskProgressDialogBinding.progressDialogTitleTv.setText(title);
            taskProgressDialogBinding.progressDialogTitleTv.setVisibility(View.VISIBLE);
        } else {
            taskProgressDialogBinding.progressDialogTitleTv.setVisibility(View.GONE);
        }
        if (message != null) {
            taskProgressDialogBinding.progressDialogMessageTv.setText(message);
            taskProgressDialogBinding.progressDialogMessageTv.setVisibility(View.VISIBLE);
        } else {
            taskProgressDialogBinding.progressDialogMessageTv.setVisibility(View.GONE);
        }
        taskProgressDialogBinding.progressDialogProgressLpi.setVisibility(View.GONE);
        taskProgressDialogBinding.progressDialogOkMb.setVisibility(View.VISIBLE);
        taskProgressDialog.show();
    }

    private String extractFileName(Uri uri) {
        String fileName = null;
        Cursor cursor = requireContext().getContentResolver().query(
                uri,
                new String[]{MediaStore.MediaColumns.DISPLAY_NAME},
                null, null, null);
        if (cursor != null && cursor.moveToFirst()) {
            int nameIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
            if (nameIndex != -1) {
                fileName = cursor.getString(nameIndex);
            }
            cursor.close();
        }
        return fileName;
    }
}