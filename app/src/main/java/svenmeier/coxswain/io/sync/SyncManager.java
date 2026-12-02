package svenmeier.coxswain.io.sync;

import android.content.Context;

import androidx.work.Constraints;

import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;

import java.util.Collections;
import java.util.List;

import propoid.db.aspect.Row;
import propoid.util.content.Preference;
import svenmeier.coxswain.Gym;
import svenmeier.coxswain.R;
import svenmeier.coxswain.gym.Workout;

/**
 * Coordinates writing completed workouts to the connected services.
 */
public class SyncManager {

    public static final String HEALTH_CONNECT = "health_connect";
    public static final String INTERVALS = "intervals";
    public static final String CONCEPT2 = "concept2";

    public static boolean isAutoSyncEnabled(Context context) {
        return Preference.getBoolean(context, R.string.preference_sync_auto).fallback(false).get();
    }

    public static void setAutoSyncEnabled(Context context, boolean enabled) {
        Preference.getBoolean(context, R.string.preference_sync_auto).set(enabled);
    }

    public static boolean isConnected(Context context, String provider) {
        if (HEALTH_CONNECT.equals(provider)) {
            return Preference.getBoolean(context, R.string.preference_sync_health_connect_connected).fallback(false).get();
        }
        if (INTERVALS.equals(provider)) {
            String key = getIntervalsApiKey(context);
            return key != null && key.length() > 0;
        }
        if (CONCEPT2.equals(provider)) {
            String token = getConcept2Token(context);
            return token != null && token.length() > 0;
        }
        return false;
    }

    /**
     * Forgets the service connection. Health Connect permissions themselves are
     * revoked from the Settings screen; here only the local state is cleared.
     */
    public static void disconnect(Context context, String provider) {
        if (HEALTH_CONNECT.equals(provider)) {
            setHealthConnectConnected(context, false);
        } else if (INTERVALS.equals(provider)) {
            setIntervalsApiKey(context, "");
        } else if (CONCEPT2.equals(provider)) {
            setConcept2Token(context, "");
            setConcept2Account(context, 0L, "");
            setConcept2CanWrite(context, true);
            clearLastError(context, CONCEPT2);
        }
    }

    public static void setHealthConnectConnected(Context context, boolean connected) {
        Preference.getBoolean(context, R.string.preference_sync_health_connect_connected).set(connected);
    }

    public static String getIntervalsApiKey(Context context) {
        return credentials(context).getString("intervals_key", "");
    }

    public static void setIntervalsApiKey(Context context, String key) {
        credentials(context).edit().putString("intervals_key", key).apply();
    }

    public static String getConcept2Token(Context context) {
        return credentials(context).getString("concept2_token", "");
    }

    public static void setConcept2Token(Context context, String token) {
        credentials(context).edit().putString("concept2_token", token).apply();
    }

    /**
     * Numeric Concept2 user id of the connected account (0 if unknown).
     * Uploads use it instead of the "me" shorthand.
     */
    public static long getConcept2UserId(Context context) {
        return credentials(context).getLong("concept2_user_id", 0L);
    }

    public static void setConcept2Account(Context context, long userId, String username) {
        credentials(context).edit()
                .putLong("concept2_user_id", userId)
                .putString("concept2_username", username == null ? "" : username)
                .apply();
    }

    public static String getConcept2Username(Context context) {
        return credentials(context).getString("concept2_username", "");
    }

    /**
     * Whether Concept2 allowed uploading results with the connected token.
     * Defaults to {@code true} until Concept2 says otherwise.
     */
    public static boolean canWriteConcept2(Context context) {
        return credentials(context).getBoolean("concept2_can_write", true);
    }

    public static void setConcept2CanWrite(Context context, boolean canWrite) {
        credentials(context).edit().putBoolean("concept2_can_write", canWrite).apply();
    }

    private static android.content.SharedPreferences credentials(Context context) {
        return context.getSharedPreferences("sync_credentials", Context.MODE_PRIVATE);
    }

    /**
     * Stores the last failure so it can be shown in Settings instead of only
     * in a notification that is easy to miss.
     */
    public static void setLastError(Context context, String provider, String message) {
        android.content.SharedPreferences preferences =
                context.getSharedPreferences("sync_diagnostics", Context.MODE_PRIVATE);
        preferences.edit()
                .putString(provider + "_error", message == null ? "" : message)
                .putLong(provider + "_error_time", System.currentTimeMillis())
                .apply();
    }

    public static String getLastError(Context context, String provider) {
        return context.getSharedPreferences("sync_diagnostics", Context.MODE_PRIVATE)
                .getString(provider + "_error", "");
    }

    public static void clearLastError(Context context, String provider) {
        context.getSharedPreferences("sync_diagnostics", Context.MODE_PRIVATE)
                .edit().remove(provider + "_error").apply();
    }

    public static void setLastSync(Context context, String provider, long time, boolean success) {
        if (INTERVALS.equals(provider)) {
            Preference.getLong(context, R.string.preference_sync_intervals_last_sync).set(time);
            Preference.getBoolean(context, R.string.preference_sync_intervals_last_success).set(success);
        } else if (CONCEPT2.equals(provider)) {
            Preference.getLong(context, R.string.preference_sync_concept2_last_sync).set(time);
            Preference.getBoolean(context, R.string.preference_sync_concept2_last_success).set(success);
        } else {
            Preference.getLong(context, R.string.preference_sync_health_connect_last_sync).set(time);
            Preference.getBoolean(context, R.string.preference_sync_health_connect_last_success).set(success);
        }
    }

    public static long getLastSync(Context context, String provider) {
        if (INTERVALS.equals(provider)) {
            return Preference.getLong(context, R.string.preference_sync_intervals_last_sync).fallback(0L).get();
        }
        if (CONCEPT2.equals(provider)) {
            return Preference.getLong(context, R.string.preference_sync_concept2_last_sync).fallback(0L).get();
        }
        return Preference.getLong(context, R.string.preference_sync_health_connect_last_sync).fallback(0L).get();
    }

    public static boolean wasLastSyncSuccessful(Context context, String provider) {
        if (INTERVALS.equals(provider)) {
            return Preference.getBoolean(context, R.string.preference_sync_intervals_last_success).fallback(false).get();
        }
        if (CONCEPT2.equals(provider)) {
            return Preference.getBoolean(context, R.string.preference_sync_concept2_last_success).fallback(false).get();
        }
        return Preference.getBoolean(context, R.string.preference_sync_health_connect_last_success).fallback(false).get();
    }

    /**
     * Enqueue a sync after a workout has been saved (only if auto sync is enabled).
     */
    public static void syncAfterWorkout(Context context, Workout workout) {
        if (!isAutoSyncEnabled(context)) {
            return;
        }

        for (String provider : new String[]{HEALTH_CONNECT, INTERVALS, CONCEPT2}) {
            if (isConnected(context, provider)) {
                enqueue(context, provider, workout, false);
            }
        }
    }

    /**
     * Enqueue a manual sync regardless of the auto-sync setting.
     *
     * @return {@code true} if the workout could be enqueued
     */
    public static boolean syncNow(Context context, String provider, Workout workout) {
        return syncNow(context, provider, Collections.singletonList(workout));
    }

    /**
     * Enqueue a manual sync for all given workouts regardless of the auto-sync
     * setting.
     *
     * @return {@code true} if at least one workout could be enqueued
     */
    public static boolean syncNow(Context context, String provider, List<Workout> workouts) {
        if (!isConnected(context, provider)) {
            return false;
        }

        boolean enqueued = false;
        for (Workout workout : workouts) {
            enqueued |= enqueue(context, provider, workout, true);
        }
        return enqueued;
    }

    /**
     * Enqueue a manual sync for all workouts of the last days regardless of
     * the auto-sync setting.
     *
     * @return number of enqueued workouts
     */
    public static int syncRecent(Context context, String provider, int days) {
        if (!isConnected(context, provider)) {
            return 0;
        }

        long to = System.currentTimeMillis();
        long from = to - days * 24L * 60L * 60L * 1000L;

        int enqueued = 0;
        List<Workout> workouts = Gym.instance(context).getWorkouts().list();
        try {
            for (Workout workout : workouts) {
                long start = workout.start.get();
                if (start < from || start >= to) {
                    continue;
                }
                if (enqueue(context, provider, workout, false)) {
                    enqueued++;
                }
            }
        } finally {
            workouts.clear();
        }
        return enqueued;
    }

    private static boolean enqueue(Context context, String provider, Workout workout, boolean replace) {
        long id = Row.getID(workout);
        if (id == Row.TRANSIENT) {
            return false;
        }

        Class<? extends Worker> worker;
        Constraints constraints;
        if (HEALTH_CONNECT.equals(provider)) {
            worker = HealthConnectSyncWorker.class;
            constraints = new Constraints.Builder().build();
        } else if (INTERVALS.equals(provider)) {
            worker = IntervalsSyncWorker.class;
            constraints = new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        } else if (CONCEPT2.equals(provider)) {
            worker = Concept2SyncWorker.class;
            constraints = new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        } else {
            return false;
        }

        Data input = new Data.Builder()
                .putLong(BaseSyncWorker.KEY_WORKOUT, id)
                .build();

        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(worker)
                .setInputData(input)
                .setConstraints(constraints)
                .build();

        WorkManager.getInstance(context).enqueueUniqueWork(
                provider + "-" + id,
                replace ? ExistingWorkPolicy.REPLACE : ExistingWorkPolicy.KEEP,
                request);

        return true;
    }
}
