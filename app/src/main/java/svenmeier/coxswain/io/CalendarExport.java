package svenmeier.coxswain.io;

import android.Manifest;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.os.Handler;
import android.provider.CalendarContract;
import android.text.TextUtils;
import android.util.Log;
import android.widget.Toast;

import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

import propoid.db.mapping.LocationMapper;
import svenmeier.coxswain.Coxswain;
import svenmeier.coxswain.R;
import svenmeier.coxswain.gym.Workout;
import svenmeier.coxswain.rower.Distance;
import svenmeier.coxswain.rower.Energy;
import svenmeier.coxswain.util.PermissionBlock;

/**
 */
public class CalendarExport extends Export<Workout> {

	private Handler handler = new Handler();

	public CalendarExport(Context context) {
		super(context);
	}

	@Override
	public void start(Workout workout, boolean automatic) {
		start(Collections.singletonList(workout), automatic);
	}

	@Override
	public void start(List<Workout> workouts, boolean automatic) {
		new Writing(workouts);
	}

	private class Writing extends PermissionBlock implements Runnable {

		private final List<Workout> workouts;

		public Writing(List<Workout> workouts) {
			super(context);

			this.workouts = workouts;

			acquirePermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR);
		}

		/**
		 * Falls back to intent for a single workout.
		 */
		@Override
		protected void onRejected() {
			if (workouts.size() == 1) {
				insertViaIntent(workouts.get(0));
			} else {
				toast(context.getString(R.string.calendar_export_permission_required));
			}
		}

		private void insertViaIntent(Workout workout) {
			Intent intent = new Intent(Intent.ACTION_INSERT);
			intent.setData(CalendarContract.Events.CONTENT_URI);

			intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, workout.start.get());
			intent.putExtra(CalendarContract.EXTRA_EVENT_END_TIME, workout.start.get() + workout.duration.get() * 1000);

			if (workout.location.get() != null) {
				intent.putExtra(CalendarContract.Events.EVENT_LOCATION, LocationMapper.toString(workout.location.get(), Location.FORMAT_DEGREES, ','));
			}

			intent.putExtra(CalendarContract.Events.TITLE, getTitle(workout));

			String description = getDescription(workout);
			intent.putExtra(CalendarContract.Events.DESCRIPTION, description);

			context.startActivity(intent);
		}

		@Override
		protected void onPermissionsApproved() {
			new Thread(this).start();
		}

		@Override
		public void run() {
			Calendar calendars = new Calendar(context);

			int count = 0;
			try {
				int calendar = calendars.getDefaultId();

				for (Workout workout : workouts) {
					try {
						calendars.insert(createEvent(calendar, workout));
						count++;
					} catch (Exception ex) {
						Log.e(Coxswain.TAG, "export failed", ex);
					}
				}
			} catch (Exception ex) {
				Log.e(Coxswain.TAG, "export failed", ex);
			}

			if (count == 0) {
				toast(context.getString(R.string.calendar_export_failed));
			} else if (workouts.size() == 1) {
				toast(context.getString(R.string.calendar_export_finished));
			} else {
				toast(context.getString(R.string.calendar_export_finished_multiple, count));
			}
		}

		private ContentValues createEvent(int calendar, Workout workout) {
			ContentValues event = new ContentValues();
			event.put(CalendarContract.Events.DTSTART, workout.start.get());
			event.put(CalendarContract.Events.DTEND, workout.start.get() + (workout.duration.get() * 1000));
			event.put(CalendarContract.Events.TITLE, getTitle(workout));
			event.put(CalendarContract.Events.DESCRIPTION, getDescription(workout));
			event.put(CalendarContract.Events.CALENDAR_ID, calendar);
			event.put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().getID());
			if (workout.location.get() != null) {
				event.put(CalendarContract.Events.EVENT_LOCATION, LocationMapper.toString(workout.location.get(), Location.FORMAT_DEGREES, ','));
			}

			return event;
		}

		public String getTitle(Workout workout) {
			return context.getString(R.string.app_name) + ": " + workout.programName("-");
		}

		public String getDescription(Workout workout) {
			return TextUtils.join("\n", new String[]{
					String.format(context.getString(R.string.duration_minutes), workout.duration.get() / 60),
					Distance.m(context, workout.distance.get()).formatted(),
					Energy.kcal(context, workout.energy.get()).formatted(),
					String.format(context.getString(R.string.strokes_count), workout.strokes.get())
					// new Reference(workout).toString() // propoid URI is not recognized as link as 'http://' is :/
			});
		}
	}

	private void toast(final String text) {
		handler.post(new Runnable() {
			@Override
			public void run() {
				Toast.makeText(context, text, Toast.LENGTH_LONG).show();
			}
		});
	}

}
