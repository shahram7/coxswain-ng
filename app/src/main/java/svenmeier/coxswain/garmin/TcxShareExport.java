package svenmeier.coxswain.garmin;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.os.Build;
import android.util.Log;
import android.widget.Toast;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import propoid.util.content.Preference;
import svenmeier.coxswain.Coxswain;
import svenmeier.coxswain.R;
import svenmeier.coxswain.io.Export;

import static android.content.Intent.FLAG_ACTIVITY_NEW_TASK;

/**
 */
public class TcxShareExport extends TcxExport {

	private static final String ZIP_SUFFIX = ".zip";

	public TcxShareExport(Context context) {
		super(context);
	}

	@Override
	protected void onWritten(List<File> files) {
		if (files.isEmpty()) {
			Toast.makeText(context, context.getString(R.string.garmin_export_failed), Toast.LENGTH_LONG).show();
			return;
		}

		if (files.size() == 1) {
			share(files.get(0), "text/xml");
			return;
		}

		new Thread(new Runnable() {
			@Override
			public void run() {
				final File zip = zip(files);

				handler.post(new Runnable() {
					@Override
					public void run() {
						if (zip == null) {
							Toast.makeText(context, context.getString(R.string.garmin_export_failed), Toast.LENGTH_LONG).show();
						} else {
							share(zip, "application/zip");
						}
					}
				});
			}
		}).start();
	}

	private void share(File file, String type) {
		Intent shareIntent = new Intent(Intent.ACTION_SEND);
		shareIntent.setType(type);
		shareIntent.putExtra(Intent.EXTRA_SUBJECT,
				"application/zip".equals(type)
						? context.getString(R.string.share_workouts_subject)
						: file.getName());
		setFile(context, file, shareIntent);

		if (automatic) {
			String sharePackage = Preference.getString(context, R.string.preference_export_tcx_share_package).get();
			if (sharePackage != null) {
				shareIntent.setFlags(FLAG_ACTIVITY_NEW_TASK);
				shareIntent.setPackage(sharePackage);

				context.startActivity(shareIntent);
				return;
			}
		}

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
			int flags = PendingIntent.FLAG_UPDATE_CURRENT;
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
				// The chooser adds EXTRA_CHOSEN_COMPONENT to this explicit intent.
				flags |= PendingIntent.FLAG_MUTABLE;
			}

			IntentSender sender = PendingIntent.getBroadcast(context, 0, ShareReceiver.newIntent(context), flags).getIntentSender();

			Intent chooserIntent = Intent.createChooser(shareIntent, context.getString(R.string.garmin_export), sender);
			chooserIntent.setFlags(FLAG_ACTIVITY_NEW_TASK);
			context.startActivity(chooserIntent);
		} else {
			context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.garmin_export)));
		}
	}

	private File zip(List<File> files) {
		File dir = Coxswain.getExternalFilesDir(context);
		dir.mkdirs();

		String name = "coxswain-workouts-"
				+ new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date())
				+ ZIP_SUFFIX;
		File zip = new File(dir, name);

		ZipOutputStream output = null;
		try {
			output = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zip)));

			byte[] buffer = new byte[8192];
			Set<String> names = new HashSet<>();

			for (File file : files) {
				String entryName = file.getName();
				int suffix = 2;
				while (!names.add(entryName)) {
					entryName = file.getName().replaceFirst("\\.tcx$", "-" + suffix++ + ".tcx");
				}

				output.putNextEntry(new ZipEntry(entryName));

				FileInputStream input = new FileInputStream(file);
				try {
					int read;
					while ((read = input.read(buffer)) != -1) {
						output.write(buffer, 0, read);
					}
				} finally {
					input.close();
				}
				output.closeEntry();
			}
		} catch (IOException e) {
			Log.e(Coxswain.TAG, "export failed", e);
			return null;
		} finally {
			if (output != null) {
				try {
					output.close();
				} catch (IOException ignored) {
				}
			}
		}

		return zip;
	}
}
