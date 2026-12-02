package svenmeier.coxswain.view;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.widget.Toast;

import androidx.fragment.app.DialogFragment;

import java.util.ArrayList;
import java.util.List;

import propoid.db.LookupException;
import propoid.db.Reference;
import svenmeier.coxswain.SettingsActivity;
import svenmeier.coxswain.garmin.TcxShareExport;
import svenmeier.coxswain.io.Export;
import svenmeier.coxswain.Gym;
import svenmeier.coxswain.R;
import svenmeier.coxswain.io.CalendarExport;
import svenmeier.coxswain.garmin.TcxExport;
import svenmeier.coxswain.gym.Workout;
import svenmeier.coxswain.io.sync.SyncManager;

public class ExportWorkoutDialogFragment extends DialogFragment {

	private static final String ARG_WORKOUTS = "workouts";

	private Export<Workout> export;

	@Override
	public Dialog onCreateDialog(Bundle savedInstanceState) {
		final List<Workout> workouts = getWorkouts(Gym.instance(getActivity()));

		AlertDialog.Builder builder = new AlertDialog.Builder(getActivity());

		if (workouts.isEmpty()) {
			builder.setTitle(R.string.action_export)
					.setMessage(R.string.garmin_export_failed)
					.setPositiveButton(android.R.string.ok, null);

			return builder.create();
		}

		String[] exports = new String[]{
				getString(R.string.calendar_export),
				getString(R.string.garmin_export),
				getString(R.string.garmin_export_share),
				getString(R.string.health_connect_export),
				getString(R.string.intervals_export),
				getString(R.string.concept2_export)};

		if (workouts.size() == 1) {
			builder.setTitle(R.string.action_export);
		} else {
			builder.setTitle(getString(R.string.export_selected_title, workouts.size()));
		}

		builder.setItems(exports, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						switch (which) {
							case 0:
								export = new CalendarExport(getActivity());
								break;
							case 1:
								export = new TcxExport(getActivity());
								break;
							case 2:
								export = new TcxShareExport(getActivity());
								break;
							case 3:
								if (!SyncManager.isConnected(getActivity(), SyncManager.HEALTH_CONNECT)) {
									Toast.makeText(getActivity(),
											R.string.health_connect_not_connected_hint,
											Toast.LENGTH_LONG).show();
									startActivity(SettingsActivity.createIntent(getActivity()));
									return;
								}

								if (SyncManager.syncNow(getActivity(), SyncManager.HEALTH_CONNECT, workouts)) {
									Toast.makeText(getActivity(),
											R.string.health_connect_sync_started,
											Toast.LENGTH_SHORT).show();
								}
								return;
							case 4:
								if (!SyncManager.isConnected(getActivity(), SyncManager.INTERVALS)) {
									Toast.makeText(getActivity(),
											R.string.intervals_not_connected_hint,
											Toast.LENGTH_LONG).show();
									startActivity(SettingsActivity.createIntent(getActivity()));
									return;
								}

								if (SyncManager.syncNow(getActivity(), SyncManager.INTERVALS, workouts)) {
									Toast.makeText(getActivity(),
											R.string.intervals_sync_started,
											Toast.LENGTH_SHORT).show();
								}
								return;
							case 5:
								if (!SyncManager.isConnected(getActivity(), SyncManager.CONCEPT2)) {
									Toast.makeText(getActivity(),
											R.string.concept2_not_connected_hint,
											Toast.LENGTH_LONG).show();
									startActivity(SettingsActivity.createIntent(getActivity()));
									return;
								}

								if (!SyncManager.canWriteConcept2(getActivity())) {
									Toast.makeText(getActivity(),
											R.string.concept2_read_only_export_hint,
											Toast.LENGTH_LONG).show();
									startActivity(SettingsActivity.createIntent(getActivity()));
									return;
								}

								if (SyncManager.syncNow(getActivity(), SyncManager.CONCEPT2, workouts)) {
									Toast.makeText(getActivity(),
											R.string.concept2_sync_started,
											Toast.LENGTH_SHORT).show();
								}
								return;
							default:
								throw new IndexOutOfBoundsException();
						}

						Export.start(getActivity(), export, workouts);
					}
				});


		return builder.create();
	}

	private List<Workout> getWorkouts(Gym gym) {
		List<Workout> workouts = new ArrayList<>();

		Bundle arguments = getArguments();
		if (arguments != null && arguments.containsKey(ARG_WORKOUTS)) {
			long[] ids = arguments.getLongArray(ARG_WORKOUTS);
			if (ids != null) {
				for (long id : ids) {
					try {
						workouts.add(gym.get(new Reference<Workout>(Workout.class, id)));
					} catch (LookupException alreadyDeleted) {
						// workout was removed in the meantime
					}
				}
			}
		} else if (arguments != null) {
			try {
				workouts.add(gym.get(Reference.<Workout>from(arguments)));
			} catch (LookupException alreadyDeleted) {
				// workout was removed in the meantime
			}
		}

		return workouts;
	}

	public static ExportWorkoutDialogFragment create(Workout workout) {
		ExportWorkoutDialogFragment fragment = new ExportWorkoutDialogFragment();

		fragment.setArguments(new Reference<>(workout).to(new Bundle()));

		return fragment;
	}

	public static ExportWorkoutDialogFragment create(long[] workouts) {
		ExportWorkoutDialogFragment fragment = new ExportWorkoutDialogFragment();

		Bundle arguments = new Bundle();
		arguments.putLongArray(ARG_WORKOUTS, workouts);
		fragment.setArguments(arguments);

		return fragment;
	}
}
