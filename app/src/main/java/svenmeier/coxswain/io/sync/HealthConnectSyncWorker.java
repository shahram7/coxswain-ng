package svenmeier.coxswain.io.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.WorkerParameters;

import java.util.List;

import svenmeier.coxswain.Coxswain;
import svenmeier.coxswain.R;
import svenmeier.coxswain.io.health.HealthConnectBridge;

/**
 * Writes a saved workout to Health Connect in the background.
 */
public class HealthConnectSyncWorker extends BaseSyncWorker {

    public HealthConnectSyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @Override
    protected String provider() {
        return SyncManager.HEALTH_CONNECT;
    }

    @Override
    protected int providerNameRes() {
        return R.string.preference_sync_health_connect_title;
    }

    @Override
    protected void sync(Context context, long workoutId) throws Exception {
        List<String> rejected = HealthConnectBridge.writeWorkout(context, workoutId);
        if (!rejected.isEmpty()) {
            // The exercise session was stored, only optional data was refused.
            Log.w(Coxswain.TAG, "Health Connect rejected parts of workout " + workoutId
                    + ": " + rejected);
        }
    }
}
