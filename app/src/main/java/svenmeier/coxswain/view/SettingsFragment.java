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
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import androidx.fragment.app.FragmentTransaction;
import androidx.preference.CheckBoxPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import svenmeier.coxswain.Coxswain;
import svenmeier.coxswain.Gym;
import svenmeier.coxswain.R;
import svenmeier.coxswain.io.Export;
import svenmeier.coxswain.rower.FileTrace;
import svenmeier.coxswain.view.preference.ResultPreference;

public class SettingsFragment extends PreferenceFragmentCompat {

    private static final int REQUEST_IMPORT_DATABASE = 45;

    private Map<ResultPreference, Integer> requestCodes = new HashMap<>();

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.preferences, rootKey);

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
                exportLog();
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

    private void exportLog() {
        int toast;

        try {
            File dir = Coxswain.getExternalFilesDir(getContext());
            dir.mkdirs();
            dir.setReadable(true, false);

            File file = new File(dir, LOG_FILE);

            Runtime.getRuntime().exec(new String[]{"logcat", "-f", file.getAbsolutePath()});

            toast = R.string.preference_hardware_log_finished;
        } catch (IOException e) {
            Log.e(Coxswain.TAG, "expor log failed", e);
            toast = R.string.preference_hardware_log_failed;
        }

        Toast.makeText(getContext(), toast, Toast.LENGTH_LONG).show();
    }

    private void shareTrace() {
        File dir = Coxswain.getExternalFilesDir(getContext());
        File file = new File(dir, FileTrace.TRACE_FILE);

        if (!file.exists() || file.length() == 0) {
            Toast.makeText(getContext(), R.string.preference_hardware_trace_share_missing, Toast.LENGTH_LONG).show();
            return;
        }

        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        Export.setFile(getContext(), file, intent);
        intent.putExtra(Intent.EXTRA_SUBJECT, file.getName());

        startActivity(Intent.createChooser(intent, getString(R.string.preference_hardware_trace_share_title)));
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
}
