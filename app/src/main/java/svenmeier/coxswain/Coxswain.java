package svenmeier.coxswain;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.util.Log;

import androidx.annotation.RequiresApi;
import androidx.preference.PreferenceManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import propoid.db.Authority;

/**
 */
public class Coxswain extends Application {

	public static String TAG = "coxswain";

	private Gym gym;

	public static void initNotification(Context context, Notification.Builder builder, String name) {
		NotificationManager notificationManager = (NotificationManager)context.getSystemService(NOTIFICATION_SERVICE);

		builder.setSmallIcon(R.drawable.notification);
		builder.setContentTitle(context.getString(R.string.app_name));
		builder.setDefaults(Notification.DEFAULT_VIBRATE);
		builder.setPriority(Notification.PRIORITY_DEFAULT);

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			NotificationChannel channel = new NotificationChannel(name.toLowerCase(),
					name, NotificationManager.IMPORTANCE_DEFAULT);
			channel.enableVibration(true);
			channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);

			notificationManager.createNotificationChannel(channel);
			builder.setChannelId(channel.getId());
		} else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
			builder.setVisibility(Notification.VISIBILITY_PUBLIC);
		}
	}

	public static File getExternalFilesDir(Context context) {
		// App-specific external storage needs no permission on Android 11+.
		// The old public /sdcard/coxswain directory is no longer writable.
		File base = context.getExternalFilesDir(null);
		if (base == null) {
			base = context.getFilesDir();
		}
		return new File(base, Coxswain.TAG);
	}

	/**
	 * One-time migration from the original Coxswain app.
	 *
	 * <p>The old app stores its database in public storage
	 * ({@code /sdcard/coxswain/gym}). For the migration we place that file in
	 * our own external files directory as {@code import-old-gym}; on first
	 * start it is copied to the internal database and then removed.</p>
	 */
	private void importLegacyDatabase() {
		File base = Coxswain.getExternalFilesDir(this);
		if (base == null) {
			return;
		}

		File source = new File(base, "import-old-gym");
		Log.i(TAG, "legacy import source " + source + " exists=" + source.isFile());
		if (!source.isFile()) {
			return;
		}

		File target = getDatabasePath("gym");
		File parent = target.getParentFile();
		if (parent != null) {
			parent.mkdirs();
		}

		try {
			for (String suffix : new String[]{"", "-journal", "-wal", "-shm"}) {
				File file = new File(target.getPath() + suffix);
				if (file.exists() && !file.delete()) {
					Log.w(TAG, "cannot delete " + file);
				}
			}

			InputStream input = new FileInputStream(source);
			OutputStream output = new FileOutputStream(target);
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

			source.delete();
			Log.i(TAG, "legacy database imported");
		} catch (Exception ex) {
			Log.e(TAG, "legacy database import failed", ex);
		}
	}

	@Override
	public void onCreate() {
		super.onCreate();

		// Allow this fork to coexist with the original Coxswain app: the
		// provider authority must be unique per application id.
		Authority.set(getPackageName() + ".gym");

		PreferenceManager.setDefaultValues(this, R.xml.preferences, true);

		importLegacyDatabase();

		gym = Gym.instance(this);

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
			CompactService.setup(this.getApplicationContext());
		}
	}
}
