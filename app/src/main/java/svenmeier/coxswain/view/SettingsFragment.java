/*
 * Copyright 2015 Sven Meier
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package svenmeier.coxswain.view;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.text.format.DateUtils;
import android.util.Log;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.fragment.app.FragmentTransaction;
import androidx.preference.CheckBoxPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import svenmeier.coxswain.Coxswain;
import svenmeier.coxswain.Gym;
import svenmeier.coxswain.R;
import svenmeier.coxswain.io.health.HealthConnectBridge;
import svenmeier.coxswain.io.sync.Concept2Client;
import svenmeier.coxswain.io.sync.IntervalsClient;
import svenmeier.coxswain.io.sync.SyncManager;
import svenmeier.coxswain.rower.FileTrace;
import svenmeier.coxswain.view.preference.ResultPreference;

public class SettingsFragment extends PreferenceFragmentCompat {

    private static final int REQUEST_IMPORT_DATABASE = 45;

    private static final int REQUEST_EXPORT_FILE = 1001;

    private File exportSource;

    private int exportSuccessMessage;

    private Map<ResultPreference, Integer> requestCodes = new HashMap<>();

    private Preference healthConnectPreference;

    private Preference intervalsPreference;

    private Preference concept2Preference;

    private ActivityResultLauncher<Set<String>> healthConnectLauncher;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        healthConnectLauncher = registerForActivityResult(
                HealthConnectBridge.createPermissionContract(),
                granted -> {
                    Context context = getContext();
                    if (context == null) {
                        return;
                    }

                    boolean connected = granted != null
                            && granted.contains(HealthConnectBridge.workoutPermission());

                    SyncManager.setHealthConnectConnected(context, connected);
                    if (connected) {
                        // Connecting an integration implies that workouts
                        // should be written from now on.
                        SyncManager.setAutoSyncEnabled(context, true);
                    }

                    Toast.makeText(context,
                            connected ? R.string.health_connect_connected_toast
                                    : R.string.health_connect_permissions_denied,
                            Toast.LENGTH_LONG).show();

                    if (connected) {
                        final Context appContext = context.getApplicationContext();
                        new Thread(new Runnable() {
                            @Override
                            public void run() {
                                SyncManager.syncRecent(appContext, SyncManager.HEALTH_CONNECT, 30);
                            }
                        }, "health-connect-recent").start();
                    }

                    refreshHealthConnect();
                });
    }

    @Override
    public void onResume() {
        super.onResume();

        refreshHealthConnect();
        refreshSyncProviders();
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.preferences, rootKey);

        healthConnectPreference = findPreference(getString(R.string.preference_sync_health_connect));
        healthConnectPreference.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                openHealthConnect();
                return true;
            }
        });

        intervalsPreference = findPreference(getString(R.string.preference_sync_intervals));
        intervalsPreference.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                openSyncProvider(SyncManager.INTERVALS);
                return true;
            }
        });

        concept2Preference = findPreference(getString(R.string.preference_sync_concept2));
        concept2Preference.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                openSyncProvider(SyncManager.CONCEPT2);
                return true;
            }
        });

        Preference bindings = findPreference(getString(R.string.preference_workout_bindings_reset));
        bindings.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                propoid.util.content.Preference.getEnum(getActivity(), ValueBinding.class, R.string.preference_workout_binding).setList(new ArrayList<ValueBinding>());
                propoid.util.content.Preference.getEnum(getActivity(), ValueBinding.class, R.string.preference_workout_binding_pace).setList(new ArrayList<ValueBinding>());

                return true;
            }
        });

        // App-specific external storage needs no runtime permission on modern Android.
        findPreference(getString(R.string.preference_data_external));

        Preference log = findPreference(getString(R.string.preference_hardware_log));
        log.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                startLog();
                return true;
            }
        });

        Preference shareLog = findPreference(getString(R.string.preference_hardware_log_share));
        shareLog.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                shareLog();
                return true;
            }
        });

        Preference shareTrace = findPreference(getString(R.string.preference_hardware_trace_share));
        shareTrace.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                shareTrace();
                return true;
            }
        });

        Preference devices = findPreference(getString(R.string.preference_devices));
        devices.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                FragmentTransaction transaction = getActivity().getSupportFragmentManager().beginTransaction();
                transaction.replace(R.id.settings_fragment, new DevicesFragment());
                transaction.addToBackStack(null);
                transaction.commit();
                return true;
            }
        });

        Preference privacy = findPreference(getString(R.string.preference_privacy));
        privacy.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        android.net.Uri.parse(getString(R.string.privacy_url))));
                return true;
            }
        });

        Preference importOld = findPreference(getString(R.string.preference_import_old));
        importOld.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                new AlertDialog.Builder(getActivity())
                        .setTitle(R.string.import_old_title)
                        .setMessage(R.string.import_old_message)
                        .setPositiveButton(R.string.import_old_choose, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                chooseOldDatabase();
                            }
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                return true;
            }
        });
    }

    private void chooseOldDatabase() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQUEST_IMPORT_DATABASE);
    }

    private void importOldDatabase(Uri uri) {
        if (Gym.instance(getContext()).current != null) {
            Toast.makeText(getContext(), R.string.import_old_active_workout, Toast.LENGTH_LONG).show();
            return;
        }

        File temp = new File(getContext().getCacheDir(), "import-old-gym");
        try {
            InputStream input = getContext().getContentResolver().openInputStream(uri);
            OutputStream output = new FileOutputStream(temp);
            try {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) > 0) {
                    output.write(buffer, 0, read);
                }
            } finally {
                input.close();
                output.close();
            }

            Gym.instance(getContext()).importDatabase(temp);

            Toast.makeText(getContext(), R.string.import_old_finished, Toast.LENGTH_LONG).show();
        } catch (Exception ex) {
            Log.e(Coxswain.TAG, "import old database failed", ex);
            Toast.makeText(getContext(), R.string.import_old_failed, Toast.LENGTH_LONG).show();
        } finally {
            temp.delete();
        }
    }

    public static final String LOG_FILE = "coxswain.log";

    private void startLog() {
        int toast;

        try {
            File dir = Coxswain.getExternalFilesDir(getContext());
            dir.mkdirs();
            dir.setReadable(true, false);

            File file = new File(dir, LOG_FILE);

            Runtime.getRuntime().exec(new String[]{"logcat", "-f", file.getAbsolutePath()});

            toast = R.string.preference_hardware_log_started;
        } catch (IOException e) {
            Log.e(Coxswain.TAG, "start log failed", e);
            toast = R.string.preference_hardware_log_failed;
        }

        Toast.makeText(getContext(), toast, Toast.LENGTH_LONG).show();
    }

    private void shareLog() {
        File file = new File(Coxswain.getExternalFilesDir(getContext()), LOG_FILE);

        exportFile(file, "coxswain-" + timestamp() + ".log",
                R.string.preference_hardware_log_share_missing,
                R.string.preference_hardware_log_finished);
    }

    private void shareTrace() {
        File dir = Coxswain.getExternalFilesDir(getContext());
        File file = latestTrace(dir);

        exportFile(file, "waterrower-" + timestamp() + ".trace",
                R.string.preference_hardware_trace_share_missing,
                R.string.preference_hardware_trace_share_finished);
    }

    /**
     * Find the newest trace with actual rows; a session that has just started only
     * contains the version header.
     */
    private File latestTrace(File dir) {
        File latest = null;

        File[] files = dir.listFiles();
        if (files != null) {
            for (File candidate : files) {
                if (!candidate.isFile()) {
                    continue;
                }

                String name = candidate.getName();
                if (!name.equals(FileTrace.TRACE_FILE)
                        && !(name.startsWith("waterrower-") && name.endsWith(".trace"))) {
                    continue;
                }

                // ignore header-only traces
                if (candidate.length() <= 64) {
                    continue;
                }

                if (latest == null || candidate.lastModified() > latest.lastModified()) {
                    latest = candidate;
                }
            }
        }

        return latest;
    }

    private void exportFile(File source, String suggestedName, int missingMessage, int successMessage) {
        if (source == null || !source.exists() || source.length() == 0) {
            Toast.makeText(getContext(), missingMessage, Toast.LENGTH_LONG).show();
            return;
        }

        Log.i(Coxswain.TAG, "export " + source.getAbsolutePath() + " size=" + source.length());

        // shortcut: pending source is kept in memory; process death while the save dialog is open loses it.
        exportSource = source;
        exportSuccessMessage = successMessage;

        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TITLE, suggestedName);
        startActivityForResult(intent, REQUEST_EXPORT_FILE);
    }

    private String timestamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
    }

    private void refreshHealthConnect() {
        if (healthConnectPreference == null) {
            return;
        }

        Context context = getContext();
        if (context == null) {
            return;
        }

        int status = HealthConnectBridge.sdkStatus(context);
        if (status == HealthConnectBridge.STATUS_UNAVAILABLE) {
            healthConnectPreference.setSummary(R.string.preference_sync_health_connect_unavailable);
            return;
        }
        if (status == HealthConnectBridge.STATUS_UPDATE_REQUIRED) {
            healthConnectPreference.setSummary(R.string.preference_sync_health_connect_update);
            return;
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean connected;
                try {
                    connected = HealthConnectBridge.canWriteWorkouts(context);
                } catch (Exception ex) {
                    connected = false;
                }

                SyncManager.setHealthConnectConnected(context, connected);

                final boolean result = connected;
                if (getActivity() == null) {
                    return;
                }
                getActivity().runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        updateHealthConnectSummary(result);
                    }
                });
            }
        }, "health-connect-status").start();
    }

    private void updateHealthConnectSummary(boolean connected) {
        if (healthConnectPreference == null) {
            return;
        }

        if (!connected) {
            healthConnectPreference.setSummary(R.string.preference_sync_health_connect_summary);
            return;
        }

        long last = SyncManager.getLastSync(getContext(), SyncManager.HEALTH_CONNECT);
        if (last == 0) {
            healthConnectPreference.setSummary(R.string.preference_sync_health_connect_never_synced);
        } else if (!SyncManager.wasLastSyncSuccessful(getContext(), SyncManager.HEALTH_CONNECT)) {
            String error = SyncManager.getLastError(getContext(), SyncManager.HEALTH_CONNECT);
            if (error.length() > 0) {
                healthConnectPreference.setSummary(
                        getString(R.string.preference_sync_last_failed_detail, shorten(error)));
            } else {
                healthConnectPreference.setSummary(R.string.preference_sync_health_connect_last_failed);
            }
        } else {
            CharSequence relative = DateUtils.getRelativeTimeSpanString(
                    last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
            healthConnectPreference.setSummary(
                    getString(R.string.preference_sync_health_connect_synced, relative));
        }
    }

    private void refreshSyncProviders() {
        updateSyncProviderSummary(intervalsPreference, SyncManager.INTERVALS);
        updateSyncProviderSummary(concept2Preference, SyncManager.CONCEPT2);
    }

    private void updateSyncProviderSummary(Preference preference, String provider) {
        if (preference == null) {
            return;
        }

        Context context = getContext();
        if (context == null) {
            return;
        }

        if (!SyncManager.isConnected(context, provider)) {
            preference.setSummary(R.string.preference_sync_not_connected);
            return;
        }

        long last = SyncManager.getLastSync(context, provider);
        if (last == 0) {
            if (SyncManager.CONCEPT2.equals(provider)) {
                String username = SyncManager.getConcept2Username(context);
                if (username.length() > 0) {
                    if (SyncManager.canWriteConcept2(context)) {
                        preference.setSummary(
                                getString(R.string.preference_sync_connected_as, username));
                    } else {
                        preference.setSummary(
                                getString(R.string.preference_sync_concept2_read_only, username));
                    }
                    return;
                }
            }
            preference.setSummary(R.string.preference_sync_never_synced);
        } else if (!SyncManager.wasLastSyncSuccessful(context, provider)) {
            String error = SyncManager.getLastError(context, provider);
            if (error.length() > 0) {
                preference.setSummary(
                        getString(R.string.preference_sync_last_failed_detail, shorten(error)));
            } else {
                preference.setSummary(R.string.preference_sync_last_failed);
            }
        } else {
            CharSequence relative = DateUtils.getRelativeTimeSpanString(
                    last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
            preference.setSummary(getString(R.string.preference_sync_connected, relative));
        }
    }

    private static String shorten(String text) {
        String single = text.replace('\n', ' ').replace('\r', ' ').trim();
        if (single.length() > 300) {
            single = single.substring(0, 297) + "…";
        }
        return single;
    }

    private void openSyncProvider(String provider) {        Context context = getContext();
        if (context == null) {
            return;
        }

        if (SyncManager.isConnected(context, provider)) {
            showSyncDisconnectDialog(provider);
        } else {
            showSyncConnectDialog(provider);
        }
    }

    private void showSyncConnectDialog(final String provider) {
        Context context = getContext();
        if (context == null) {
            return;
        }

        int titleRes = providerTitleRes(provider);
        int messageRes;
        int hintRes;
        final String website;
        if (SyncManager.INTERVALS.equals(provider)) {
            messageRes = R.string.intervals_connect_message;
            hintRes = R.string.intervals_key_hint;
            website = "https://intervals.icu/settings";
        } else {
            messageRes = R.string.concept2_connect_message;
            hintRes = R.string.concept2_token_hint;
            website = "https://log.concept2.com/profile";
        }

        EditText input = new EditText(getActivity());
        input.setSingleLine(true);
        input.setHint(hintRes);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);

        FrameLayout container = new FrameLayout(getActivity());
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(padding, 8, padding, 0);
        container.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(getActivity())
                .setTitle(titleRes)
                .setMessage(messageRes)
                .setView(container)
                .setPositiveButton(R.string.sync_connect, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String value = input.getText().toString().trim();
                        if (value.length() == 0) {
                            Toast.makeText(getContext(), R.string.sync_token_missing, Toast.LENGTH_LONG).show();
                            return;
                        }
                        validateAndSaveSyncProvider(provider, value);
                    }
                })
                .setNeutralButton(R.string.sync_open_website, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        openWebsite(website);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void validateAndSaveSyncProvider(final String provider, final String value) {
        final Context context = getContext();
        if (context == null) {
            return;
        }

        Toast.makeText(context, R.string.sync_connecting, Toast.LENGTH_SHORT).show();

        new Thread(new Runnable() {
            @Override
            public void run() {
                Concept2Client.User concept2User = null;
                Boolean concept2Write = null;
                try {
                    if (SyncManager.INTERVALS.equals(provider)) {
                        IntervalsClient.validate(value);
                    } else {
                        concept2User = Concept2Client.validate(value);
                        concept2Write = Concept2Client.canWrite(value, concept2User.id);
                    }
                } catch (IntervalsClient.AuthException | Concept2Client.AuthException ex) {
                    showSyncError(R.string.sync_connection_failed, ex.getMessage());
                    return;
                } catch (Exception ex) {
                    showSyncError(R.string.sync_connection_failed, ex.getMessage());
                    return;
                }

                if (SyncManager.INTERVALS.equals(provider)) {
                    SyncManager.setIntervalsApiKey(context, value);
                } else {
                    SyncManager.setConcept2Token(context, value);
                    if (concept2User != null) {
                        SyncManager.setConcept2Account(context, concept2User.id, concept2User.username);
                    }
                    if (concept2Write != null) {
                        SyncManager.setConcept2CanWrite(context, concept2Write);
                    }
                }

                // Connecting an integration implies that workouts should be
                // written from now on.
                SyncManager.setAutoSyncEnabled(context, true);

                final Concept2Client.User user = concept2User;
                final Boolean writeAllowed = concept2Write;
                final int recent = SyncManager.syncRecent(context, provider, 30);

                if (getActivity() == null) {
                    return;
                }
                getActivity().runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (user != null && user.username != null && user.username.length() > 0) {
                            Toast.makeText(context,
                                    getString(R.string.sync_connected_as,
                                            getString(providerTitleRes(provider)), user.username),
                                    Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(context,
                                    getString(R.string.sync_connected_toast, getString(providerTitleRes(provider))),
                                    Toast.LENGTH_LONG).show();
                        }
                        if (writeAllowed != null && !writeAllowed) {
                            Toast.makeText(context,
                                    getString(R.string.concept2_read_only,
                                            user != null ? user.username : ""),
                                    Toast.LENGTH_LONG).show();
                        }
                        if (recent > 0) {
                            Toast.makeText(context,
                                    getString(R.string.sync_recent_started, recent,
                                            getString(providerTitleRes(provider))),
                                    Toast.LENGTH_LONG).show();
                        }
                        refreshSyncProviders();
                    }
                });
            }
        }, "sync-validate").start();
    }

    private void showSyncDisconnectDialog(final String provider) {
        int titleRes = SyncManager.INTERVALS.equals(provider)
                ? R.string.intervals_disconnect_title
                : R.string.concept2_disconnect_title;
        int messageRes = SyncManager.INTERVALS.equals(provider)
                ? R.string.intervals_disconnect_message
                : R.string.concept2_disconnect_message;

        new AlertDialog.Builder(getActivity())
                .setTitle(titleRes)
                .setMessage(messageRes)
                .setPositiveButton(R.string.sync_disconnect, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Context context = getContext();
                        if (context == null) {
                            return;
                        }
                        SyncManager.disconnect(context, provider);
                        refreshSyncProviders();
                        Toast.makeText(context,
                                getString(R.string.sync_disconnected_toast, getString(providerTitleRes(provider))),
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showSyncError(final int messageRes, final String detail) {
        if (getActivity() == null) {
            return;
        }
        getActivity().runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (getActivity() == null) {
                    return;
                }
                String text = detail == null
                        ? getString(messageRes)
                        : getString(messageRes, detail);
                Toast.makeText(getContext(), text, Toast.LENGTH_LONG).show();
            }
        });
    }

    private int providerTitleRes(String provider) {
        return SyncManager.INTERVALS.equals(provider)
                ? R.string.preference_sync_intervals_title
                : R.string.preference_sync_concept2_title;
    }

    private void openWebsite(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ex) {
            Toast.makeText(getContext(), R.string.sync_open_website_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void openHealthConnect() {
        final Context context = getContext();
        if (context == null) {
            return;
        }

        int status = HealthConnectBridge.sdkStatus(context);
        if (status == HealthConnectBridge.STATUS_UNAVAILABLE) {
            showInstallDialog(context, R.string.health_connect_install_message);
            return;
        }
        if (status == HealthConnectBridge.STATUS_UPDATE_REQUIRED) {
            showInstallDialog(context, R.string.health_connect_update_message);
            return;
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean connected;
                try {
                    connected = HealthConnectBridge.canWriteWorkouts(context);
                } catch (Exception ex) {
                    connected = false;
                }

                final boolean result = connected;
                if (getActivity() == null) {
                    return;
                }
                getActivity().runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (result) {
                            showDisconnectDialog();
                        } else {
                            requestHealthConnectPermissions();
                        }
                    }
                });
            }
        }, "health-connect-click").start();
    }

    private void requestHealthConnectPermissions() {
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.health_connect_connect_title)
                .setMessage(R.string.health_connect_connect_message)
                .setPositiveButton(R.string.health_connect_connect, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        healthConnectLauncher.launch(HealthConnectBridge.requiredPermissions());
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showDisconnectDialog() {
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.health_connect_disconnect_title)
                .setMessage(R.string.health_connect_disconnect_message)
                .setPositiveButton(R.string.health_connect_disconnect, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        disconnectHealthConnect();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void disconnectHealthConnect() {
        final Context context = getContext();
        if (context == null) {
            return;
        }

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    HealthConnectBridge.revokeAllPermissions(context);
                } catch (Exception ex) {
                    Log.w(Coxswain.TAG, "revoking Health Connect permissions failed", ex);
                }

                SyncManager.setHealthConnectConnected(context, false);

                if (getActivity() == null) {
                    return;
                }
                getActivity().runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(context,
                                R.string.health_connect_disconnected_toast,
                                Toast.LENGTH_LONG).show();

                        updateHealthConnectSummary(false);

                        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                refreshHealthConnect();
                            }
                        }, 2000);
                    }
                });
            }
        }, "health-connect-disconnect").start();
    }

    private void showInstallDialog(final Context context, int message) {
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.health_connect_install_title)
                .setMessage(message)
                .setPositiveButton(R.string.health_connect_install, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            context.startActivity(new Intent(Intent.ACTION_VIEW,
                                    Uri.parse("market://details?id=com.google.android.apps.healthdata")));
                        } catch (Exception ex) {
                            context.startActivity(new Intent(Intent.ACTION_VIEW,
                                    Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata")));
                        }
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    public boolean onPreferenceTreeClick(Preference preference) {
        if (preference instanceof ResultPreference) {
            ResultPreference resultPreference = (ResultPreference) preference;

            Intent intent = resultPreference.getRequest();

            int requestCode = requestCode(resultPreference);
            startActivityForResult(intent, requestCode);

            return true;
        }

        return super.onPreferenceTreeClick(preference);
    }

    private int requestCode(ResultPreference preference) {
        Integer code = requestCodes.get(preference);
        if (code == null) {
            code = requestCodes.size();
            requestCodes.put(preference, code);
        }

        return code;
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent intent) {
        if (requestCode == REQUEST_EXPORT_FILE) {
            exportResult(resultCode, intent);
            return;
        }

        if (requestCode == REQUEST_IMPORT_DATABASE) {
            if (resultCode == Activity.RESULT_OK && intent != null && intent.getData() != null) {
                importOldDatabase(intent.getData());
            }
            return;
        }

        if (resultCode != 0) {
            for (Map.Entry<ResultPreference, Integer> entry : requestCodes.entrySet()) {
                if (entry.getValue() == requestCode) {
                    entry.getKey().onResult(intent);
                    return;
                }
            }
        }

        super.onActivityResult(requestCode, resultCode, intent);
    }

    private void exportResult(int resultCode, Intent intent) {
        File source = exportSource;
        int successMessage = exportSuccessMessage;

        exportSource = null;
        exportSuccessMessage = 0;

        if (resultCode != Activity.RESULT_OK || intent == null || intent.getData() == null || source == null) {
            return;
        }

        Context context = getContext();
        if (context == null) {
            return;
        }

        try (InputStream in = new FileInputStream(source);
             OutputStream out = context.getContentResolver().openOutputStream(intent.getData())) {
            if (out == null) {
                throw new IOException("no output stream");
            }

            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }

            Toast.makeText(context, successMessage, Toast.LENGTH_LONG).show();
        } catch (Exception ex) {
            Log.e(Coxswain.TAG, "export failed", ex);
            Toast.makeText(context, R.string.preference_export_failed, Toast.LENGTH_LONG).show();
        }
    }
}
