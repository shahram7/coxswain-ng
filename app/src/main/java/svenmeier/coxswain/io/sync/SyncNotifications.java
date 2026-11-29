package svenmeier.coxswain.io.sync;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import svenmeier.coxswain.MainActivity;
import svenmeier.coxswain.R;

/**
 * Low priority notifications for failed background syncs.
 */
public class SyncNotifications {

    public static final String CHANNEL = "sync";

    public static void failed(Context context, String providerName, String message) {
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return;
        }

        NotificationChannel channel = new NotificationChannel(
                CHANNEL,
                context.getString(R.string.sync_channel_name),
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(context.getString(R.string.sync_channel_description));
        manager.createNotificationChannel(channel);

        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        PendingIntent pending = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = new Notification.Builder(context, CHANNEL);

        builder.setSmallIcon(R.drawable.notification)
                .setContentTitle(context.getString(R.string.sync_failed_title, providerName))
                .setContentText(message != null ? message : context.getString(R.string.sync_failed_message))
                .setContentIntent(pending)
                .setAutoCancel(true);

        manager.notify(1001, builder.build());
    }
}
