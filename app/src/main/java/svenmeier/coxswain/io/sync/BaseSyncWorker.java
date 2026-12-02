package svenmeier.coxswain.io.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import svenmeier.coxswain.Coxswain;

/**
 * Base for background uploads to a sync service.
 */
public abstract class BaseSyncWorker extends Worker {

    public static final String KEY_WORKOUT = "workout";

    public BaseSyncWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
    }

    protected abstract String provider();

    protected abstract int providerNameRes();

    protected abstract void sync(Context context, long workoutId) throws Exception;

    @NonNull
    @Override
    public Result doWork() {
        long id = getInputData().getLong(KEY_WORKOUT, -1);
        if (id < 0) {
            return Result.failure();
        }

        Context context = getApplicationContext();
        try {
            sync(context, id);

            SyncManager.clearLastError(context, provider());
            SyncManager.setLastSync(context, provider(), System.currentTimeMillis(), true);
            return Result.success();
        } catch (Concept2Client.SyncException ex) {
            // Invalid workout data: retrying will not help.
            Log.w(Coxswain.TAG, provider() + " sync rejected", ex);

            SyncManager.setLastError(context, provider(), ex.getMessage());
            SyncManager.setLastSync(context, provider(), System.currentTimeMillis(), false);
            SyncNotifications.failed(context, context.getString(providerNameRes()), ex.getMessage());

            return Result.failure();
        } catch (SecurityException | IntervalsClient.AuthException | Concept2Client.AuthException ex) {
            Log.w(Coxswain.TAG, provider() + " authentication failed", ex);

            SyncManager.disconnect(context, provider());
            SyncManager.setLastError(context, provider(), ex.getMessage());
            SyncManager.setLastSync(context, provider(), System.currentTimeMillis(), false);
            SyncNotifications.failed(context, context.getString(providerNameRes()), ex.getMessage());

            return Result.failure();
        } catch (Exception ex) {
            Log.w(Coxswain.TAG, provider() + " sync failed", ex);

            SyncManager.setLastError(context, provider(), describe(ex));
            SyncManager.setLastSync(context, provider(), System.currentTimeMillis(), false);

            if (getRunAttemptCount() >= 3) {
                SyncNotifications.failed(context, context.getString(providerNameRes()), describe(ex));
                return Result.failure();
            }

            return Result.retry();
        }
    }

    private static String describe(Exception ex) {
        String message = ex.getMessage();
        if (message == null || message.length() == 0) {
            message = ex.getClass().getSimpleName();
        }
        return message;
    }
}
