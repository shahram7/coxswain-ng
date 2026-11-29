package svenmeier.coxswain.io.sync;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.WorkerParameters;

import svenmeier.coxswain.R;

/**
 * Uploads a saved workout to the Concept2 Logbook in the background.
 */
public class Concept2SyncWorker extends BaseSyncWorker {

    public Concept2SyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @Override
    protected String provider() {
        return SyncManager.CONCEPT2;
    }

    @Override
    protected int providerNameRes() {
        return R.string.preference_sync_concept2_title;
    }

    @Override
    protected void sync(Context context, long workoutId) throws Exception {
        Concept2Client.upload(context, workoutId);
    }
}
