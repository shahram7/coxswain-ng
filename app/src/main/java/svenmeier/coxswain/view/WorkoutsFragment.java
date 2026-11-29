/*
 * Copyright 2015 Sven Meier
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package svenmeier.coxswain.view;

import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageButton;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.snackbar.Snackbar;

import java.util.LinkedHashSet;
import java.util.Set;

import propoid.core.Property;
import propoid.db.LookupException;
import propoid.db.Order;
import propoid.db.Reference;
import propoid.db.aspect.Row;
import propoid.ui.list.GenericRecyclerAdapter;
import propoid.ui.list.MatchRecyclerAdapter;
import svenmeier.coxswain.Gym;
import svenmeier.coxswain.R;
import svenmeier.coxswain.SnapshotsActivity;
import svenmeier.coxswain.WorkoutActivity;
import svenmeier.coxswain.gym.Workout;
import svenmeier.coxswain.rower.Distance;
import svenmeier.coxswain.rower.Duration;
import svenmeier.coxswain.rower.Energy;
import svenmeier.coxswain.rower.Stroke;


public class WorkoutsFragment extends Fragment implements Gym.Listener {

    private Gym gym;

    private RecyclerView workoutsView;

    private WorkoutsAdapter adapter;

    private int sort = 0;

    private boolean selecting;

    private final Set<Long> selection = new LinkedHashSet<>();

    private CharSequence normalTitle;

    private OnBackPressedCallback backCallback;

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);

        gym = Gym.instance(context);

        gym.addListener(this);

        setHasOptionsMenu(true);
    }

    @Override
    public void onDetach() {
        gym.removeListener(this);

        super.onDetach();
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {

        inflater.inflate(R.menu.menu_workouts, menu);
        inflater.inflate(R.menu.menu_workouts_selection, menu);
    }

    @Override
    public void onPrepareOptionsMenu(Menu menu) {
        super.onPrepareOptionsMenu(menu);

        setVisible(menu, R.id.action_sort, !selecting);
        setVisible(menu, R.id.action_multi_select, !selecting);

        setVisible(menu, R.id.action_selection_cancel, selecting);
        setVisible(menu, R.id.action_selection_export, selecting);
        setVisible(menu, R.id.action_selection_delete, selecting);
        setVisible(menu, R.id.action_selection_all, selecting);
        setVisible(menu, R.id.action_selection_none, selecting && !selection.isEmpty());
        setVisible(menu, R.id.action_selection_evaluate, selecting && !selection.isEmpty());
        setVisible(menu, R.id.action_selection_unevaluate, selecting && !selection.isEmpty());

        setEnabled(menu, R.id.action_selection_export, !selection.isEmpty());
        setEnabled(menu, R.id.action_selection_delete, !selection.isEmpty());
    }

    private void setVisible(Menu menu, int id, boolean visible) {
        MenuItem item = menu.findItem(id);
        if (item != null) {
            item.setVisible(visible);
        }
    }

    private void setEnabled(Menu menu, int id, boolean enabled) {
        MenuItem item = menu.findItem(id);
        if (item != null) {
            item.setEnabled(enabled);
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_sort) {
            sort = (sort + 1) % 4;

            String text = adapter.sort(sort, false);
            adapter.restartLoader(0, this);

            if (text != null) {
                Snackbar.make(getView(), text, Snackbar.LENGTH_SHORT)
                        .setAction(R.string.action_sort_ascending, new View.OnClickListener() {
                            @Override
                            public void onClick(View view) {
                                adapter.sort(sort, true);
                                adapter.restartLoader(0, WorkoutsFragment.this);
                            }
                        })
                        .show();
            }

            return true;
        } else if (item.getItemId() == R.id.action_multi_select) {
            beginSelection();

            return true;
        } else if (item.getItemId() == R.id.action_selection_cancel) {
            endSelection();

            return true;
        } else if (item.getItemId() == R.id.action_selection_all) {
            selectAll();

            return true;
        } else if (item.getItemId() == R.id.action_selection_none) {
            clearSelection();

            return true;
        } else if (item.getItemId() == R.id.action_selection_export) {
            exportSelection();

            return true;
        } else if (item.getItemId() == R.id.action_selection_delete) {
            deleteSelection();

            return true;
        } else if (item.getItemId() == R.id.action_selection_evaluate) {
            evaluateSelection(true);

            return true;
        } else if (item.getItemId() == R.id.action_selection_unevaluate) {
            evaluateSelection(false);

            return true;
        }

        return super.onOptionsItemSelected(item);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.layout_workouts, container, false);

        workoutsView = (RecyclerView) root.findViewById(R.id.workouts);
        workoutsView.setLayoutManager(new LinearLayoutManager(getContext()));
        workoutsView.setHasFixedSize(true);
        workoutsView.setAdapter(adapter = new WorkoutsAdapter());

        return root;
    }

    @Override
    public void onViewCreated(View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        backCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                endSelection();
            }
        };
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), backCallback);
    }

    @Override
    public void onActivityCreated(@Nullable Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);

        adapter.initLoader(0, this);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void setUserVisibleHint(boolean isVisibleToUser) {
        super.setUserVisibleHint(isVisibleToUser);

        if (!isVisibleToUser && selecting) {
            endSelection();
        }
    }

    @Override
    public void onPause() {
        if (selecting) {
            endSelection();
        }

        super.onPause();
    }

    @Override
    public void changed(Object scope) {
        if (scope == null) {
            if (adapter != null) {
                adapter.destroy(0, this);
            }

            // must reset adapter to take into account current program
            workoutsView.setAdapter(adapter = new WorkoutsAdapter());
            adapter.initLoader(0, this);
        }
    }

    private void beginSelection() {
        if (selecting) {
            return;
        }

        selecting = true;
        selection.clear();

        ActionBar actionBar = actionBar();
        if (actionBar != null) {
            normalTitle = actionBar.getTitle();
        }

        if (backCallback != null) {
            backCallback.setEnabled(true);
        }

        updateSelectionUi();
    }

    private void endSelection() {
        if (!selecting) {
            return;
        }

        selecting = false;
        selection.clear();

        if (backCallback != null) {
            backCallback.setEnabled(false);
        }

        updateSelectionUi();
    }

    private void updateSelectionUi() {
        if (adapter != null) {
            adapter.notifyDataSetChanged();
        }

        if (getActivity() == null) {
            return;
        }

        ActionBar actionBar = actionBar();
        if (actionBar != null) {
            if (selecting) {
                actionBar.setTitle(getString(R.string.selection_title, selection.size()));
            } else {
                actionBar.setTitle(normalTitle != null ? normalTitle : getString(R.string.app_name));
            }
        }

        getActivity().invalidateOptionsMenu();
    }

    private ActionBar actionBar() {
        if (getActivity() instanceof AppCompatActivity) {
            return ((AppCompatActivity) getActivity()).getSupportActionBar();
        }

        return null;
    }

    private void toggleSelection(Workout workout) {
        long id = Row.getID(workout);
        if (id == Row.TRANSIENT) {
            return;
        }

        if (!selection.remove(id)) {
            selection.add(id);
        }

        updateSelectionUi();
    }

    private boolean isSelected(Workout workout) {
        long id = Row.getID(workout);

        return id != Row.TRANSIENT && selection.contains(id);
    }

    private void selectAll() {
        if (adapter == null) {
            return;
        }

        selection.clear();

        for (int i = 0; i < adapter.getItemCount(); i++) {
            long id = Row.getID(adapter.getWorkoutAt(i));
            if (id != Row.TRANSIENT) {
                selection.add(id);
            }
        }

        updateSelectionUi();
    }

    private void clearSelection() {
        selection.clear();

        updateSelectionUi();
    }

    private long[] selectedIds() {
        long[] ids = new long[selection.size()];

        int index = 0;
        for (Long id : selection) {
            ids[index++] = id;
        }

        return ids;
    }

    private void exportSelection() {
        if (selection.isEmpty()) {
            return;
        }

        long[] ids = selectedIds();
        endSelection();

        ExportWorkoutDialogFragment.create(ids)
                .show(getActivity().getSupportFragmentManager(), "export");
    }

    private void deleteSelection() {
        if (selection.isEmpty()) {
            return;
        }

        final long[] ids = selectedIds();

        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.selection_delete_title)
                .setMessage(getString(R.string.selection_delete_message, ids.length))
                .setPositiveButton(R.string.action_delete_confirm, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        for (long id : ids) {
                            try {
                                Workout workout = gym.get(new Reference<Workout>(Workout.class, id));
                                gym.delete(workout);
                            } catch (LookupException alreadyDeleted) {
                                // workout was already removed
                            }
                        }

                        endSelection();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void evaluateSelection(boolean evaluate) {
        if (selection.isEmpty()) {
            return;
        }

        int count = 0;

        for (Long id : selection) {
            try {
                Workout workout = gym.get(new Reference<Workout>(Workout.class, id));
                workout.evaluate.set(evaluate);
                gym.mergeWorkout(workout);
                count++;
            } catch (LookupException alreadyDeleted) {
                // workout was already removed
            }
        }

        Toast.makeText(getActivity(),
                getString(evaluate ? R.string.selection_evaluated : R.string.selection_unevaluated, count),
                Toast.LENGTH_SHORT).show();
    }

    private class WorkoutsAdapter extends MatchRecyclerAdapter<Workout> {

        public WorkoutsAdapter() {
            super(R.layout.layout_workouts_item, Gym.instance(getActivity()).getWorkouts());

            sort(sort, false);
        }

        public String sort(int index, boolean ascending) {
            String text = null;

            Property by;
            switch (index) {
                case 0:
                    text = getString(R.string.sort_start);
                    by = getMatch().getPrototype().start;
                    break;
                case 1:
                    text = getString(R.string.sort_duration);
                    by = getMatch().getPrototype().duration;
                    break;
                case 2:
                    text = getString(R.string.sort_distance);
                    by = getMatch().getPrototype().distance;
                    break;
                default:
                    text = getString(R.string.sort_energy);
                    by = getMatch().getPrototype().energy;
            }

            if (ascending) {
                setOrder(Order.ascending(by));
            } else {
                setOrder(Order.descending(by));
            }

            return text;
        }

        public Workout getWorkoutAt(int position) {
            return getItem(position);
        }

        @Override
        protected GenericHolder createHolder(View v) {
            return new WorkoutHolder(v);
        }
    }

    private class WorkoutHolder extends GenericRecyclerAdapter.GenericHolder<Workout> implements View.OnClickListener {


        private final TextView startView;
        private final TextView nameView;
        private final TextView countsView;
        private final ImageButton menuButton;
        private final CheckBox checkBox;

        public WorkoutHolder(View view) {
            super(view);

            view.setOnClickListener(this);
            view.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    return selectFromLongPress(v);
                }
            });

            startView = (TextView) view.findViewById(R.id.workout_start);
            nameView = (TextView) view.findViewById(R.id.workout_name);
            countsView = (TextView) view.findViewById(R.id.workout_counts);
            checkBox = (CheckBox) view.findViewById(R.id.workout_check);

            menuButton = (ImageButton) view.findViewById(R.id.workout_menu);
            menuButton.setFocusable(false);
            menuButton.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    return selectFromLongPress(v);
                }
            });
            menuButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    PopupMenu popup = new PopupMenu(getActivity(), menuButton);
                    popup.getMenuInflater().inflate(R.menu.menu_workout_item, popup.getMenu());

                    popup.getMenu().findItem(R.id.action_evaluate).setChecked(item.evaluate.get());

                    popup.getMenu().findItem(R.id.action_repeat).setEnabled(item.canRepeat());

                    popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                        public boolean onMenuItemClick(MenuItem menuItem) {
                            switch (menuItem.getItemId()) {
                                case R.id.action_delete:
                                    DeleteDialogFragment.create(item).show(getActivity().getSupportFragmentManager(), "delete");

                                    return true;
                                case R.id.action_evaluate:
                                    item.evaluate.set(!item.evaluate.get());

                                    gym.mergeWorkout(item);

                                    return true;
                                case R.id.action_export:
                                    ExportWorkoutDialogFragment.create(item).show(getActivity().getSupportFragmentManager(), "export");

                                    return true;
                                case R.id.action_repeat:
                                    gym.repeat(item);

                                    WorkoutActivity.start(getActivity());
                                    return true;
                                case R.id.action_challenge:
                                    gym.challenge(item);

                                    WorkoutActivity.start(getActivity());
                                    return true;
                                default:
                                    return false;
                            }
                        }
                    });

                    popup.show();
                }
            });
        }

        private boolean selectFromLongPress(View v) {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);

            if (!selecting) {
                beginSelection();
            }

            if (!isSelected(item)) {
                toggleSelection(item);
            }

            return true;
        }

        @Override
        protected void onBind() {
            startView.setText(DateUtils.formatDateTime(getActivity(), item.start.get(), DateUtils.FORMAT_ABBREV_ALL | DateUtils.FORMAT_NUMERIC_DATE | DateUtils.FORMAT_NO_YEAR | DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME));

            nameView.setText(item.programName("-"));

			String counts = TextUtils.join(", ", new String[]{
                    Duration.seconds(getActivity(), item.duration.get()).formatted(),
                    Distance.m(getActivity(), item.distance.get()).formatted(),
                    Stroke.count(getActivity(), item.strokes.get()).formatted(),
                    Energy.kcal(getActivity(), item.energy.get()).formatted()
            });
            countsView.setText(counts);

            boolean selected = selecting && isSelected(item);

            menuButton.setVisibility(selecting ? View.GONE : View.VISIBLE);
            checkBox.setVisibility(selecting ? View.VISIBLE : View.GONE);
            checkBox.setChecked(selected);
            itemView.setActivated(selected);
        }

        @Override
        public void onClick(View v) {
            if (selecting) {
                toggleSelection(item);
            } else {
                startActivity(SnapshotsActivity.createIntent(getActivity(), item));
            }
        }
    }
}
