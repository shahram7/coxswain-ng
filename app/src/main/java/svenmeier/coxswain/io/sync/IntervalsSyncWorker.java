package svenmeier.coxswain.io.sync;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.work.WorkerParameters;

import svenmeier.coxswain.R;

/**
 * Uploads a saved workout to Intervals.icu in the background.
 */
public class IntervalsSyncWorker extends BaseSyncWorker {

    public IntervalsSyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    @Override
    protected String provider() {
        return SyncManager.INTERVALS;
    }

    @Override
    protected int providerNameRes() {
        return R.string.preference_sync_intervals_title;
    }

    @Override
    protected void sync(Context context, long workoutId) throws Exception {
        IntervalsClient.upload(context, workoutId);
    }
}
