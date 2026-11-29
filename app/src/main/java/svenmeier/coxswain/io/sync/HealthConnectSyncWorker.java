package svenmeier.coxswain.io.sync;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.WorkerParameters;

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
        HealthConnectBridge.writeWorkout(context, workoutId);
    }
}
