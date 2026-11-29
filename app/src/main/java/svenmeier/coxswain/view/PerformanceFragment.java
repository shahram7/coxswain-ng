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
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.github.mikephil.charting.charts.HorizontalBarChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import com.github.mikephil.charting.formatter.ValueFormatter;

import java.text.Format;
import java.text.NumberFormat;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import propoid.ui.list.GenericRecyclerAdapter;
import propoid.ui.list.MatchLookup;
import propoid.util.content.Preference;
import svenmeier.coxswain.Gym;
import svenmeier.coxswain.R;
import svenmeier.coxswain.gym.Workout;
import svenmeier.coxswain.rower.Distance;
import svenmeier.coxswain.rower.Energy;
import svenmeier.coxswain.util.ChartUtils;
import svenmeier.coxswain.view.charts.HorizontalValueBarChartRenderer;

public class PerformanceFragment extends Fragment implements Gym.Listener {

    public static final int VALUE_TEXT_SIZE = 12;

    public static final int DESCRIPTION_TEXT_SIZE = 15;

    private Gym gym;

    private Preference<TimeUnit> unitPreference;

    private static final int LOADER_PERFORMANCES = 1;

    private Performance max = new Performance(-1);

    private Map<Integer, Performance> performances = new HashMap<>();

    private RecyclerView chartsView;

    private TextView summaryView;

    private ChartsAdapter adapter;

    private TimeUnit unit = TimeUnit.DAY;

    private boolean summaryLoaded;

    private int summaryCount;

    private int summaryDuration;

    private int summaryDistance;

    private int summaryStrokes;

    private int summaryEnergy;

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);

        gym = Gym.instance(context);

        unitPreference = Preference.getEnum(context, TimeUnit.class, R.string.preference_performance_unit).fallback(TimeUnit.DAY);
        unit = unitPreference.get();

        gym.addListener(this);

        setHasOptionsMenu(true);
    }

    @Override
    public void onDetach() {
        gym.removeListener(this);

        super.onDetach();
    }


    @Override
    public void changed(Object scope) {
        if (scope == null) {
            performances.clear();
            max = new Performance(-1);
            if (adapter != null) {
                adapter.notifyDataSetChanged();
            }
            loadPerformances();
        }
    }

    private void updateSummary(int count, int duration, int distance, int strokes, int energy) {
        summaryCount = count;
        summaryDuration = duration;
        summaryDistance = distance;
        summaryStrokes = strokes;
        summaryEnergy = energy;
        summaryLoaded = true;

        renderSummary();
    }

    private void renderSummary() {
        if (!summaryLoaded || summaryView == null) {
            return;
        }

        summaryView.setText(getString(R.string.performance_summary,
                summaryCount,
                Distance.m(getContext(), summaryDistance).formatted(),
                formatSeconds(summaryDuration),
                String.format(getString(R.string.strokes_count), summaryStrokes),
                Energy.kcal(getContext(), summaryEnergy).formatted()));
    }

    @Override
    public void onResume() {
        super.onResume();

        // reformat with the current unit preferences
        renderSummary();
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {

        inflater.inflate(R.menu.menu_performance, menu);
    }

    @Override
    public void onPrepareOptionsMenu(Menu menu) {
        unit.prepare(menu.findItem(R.id.action_unit));
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_unit) {
            unit = unit.next();
            unitPreference.set(unit);

            unit.prepare(item);

            changed(null);
        }

        return super.onOptionsItemSelected(item);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.layout_performance, container, false);

        summaryView = root.findViewById(R.id.performance_summary);
        renderSummary();

        chartsView = root.findViewById(R.id.charts);
        chartsView.setLayoutManager(new LinearLayoutManager(getContext()));
        chartsView.setHasFixedSize(true);
        chartsView.setAdapter(adapter = new ChartsAdapter());

        loadPerformances();

        return root;
    }

    private void loadPerformances() {
        if (gym == null || !isAdded()) {
            return;
        }

        new PerformanceLookup().restartLoader(LOADER_PERFORMANCES, this);
    }

    private class ChartsAdapter extends GenericRecyclerAdapter<Long> {

        public ChartsAdapter() {
            super(R.layout.layout_performance_item, null);
        }

        @Override
        public int getItemCount() {
            return Integer.MAX_VALUE;
        }

        @Override
        protected Long getItem(int position) {
            return Long.valueOf(position);
        }

        @Override
        protected GenericHolder createHolder(View v) {
            return new ChartHolder(v);
        }
    }

    private class ChartHolder extends GenericRecyclerAdapter.GenericHolder<Long> {

        private final HorizontalBarChart chartView;

        public ChartHolder(View view) {
            super(view);

            chartView = view.findViewById(R.id.chart);
            chartView.getLegend().setEnabled(false);
            chartView.setTouchEnabled(false);
            chartView.setDrawValueAboveBar(false);
            chartView.setRenderer(new HorizontalValueBarChartRenderer(
                    chartView, chartView.getAnimator(), chartView.getViewPortHandler()));

            chartView.getDescription().setTextSize(DESCRIPTION_TEXT_SIZE);
            chartView.getDescription().setPosition(30, 30);
            chartView.getDescription().setTextAlign(Paint.Align.LEFT);

            final String[] strings = new String[]{
                    getString(R.string.duration_label),
                    getString(R.string.distance_label),
                    getString(R.string.energy_label),
                    getString(R.string.strokes_label)};
            chartView.getXAxis().setGranularity(1f);
            chartView.getXAxis().setValueFormatter(new IndexAxisValueFormatter(strings));
            chartView.getXAxis().setPosition(XAxis.XAxisPosition.BOTTOM);
            chartView.getXAxis().setDrawGridLines(false);
            chartView.getXAxis().setTextSize(VALUE_TEXT_SIZE);

            chartView.getAxisLeft().setAxisMinimum(0f);
            chartView.getAxisLeft().setAxisMaximum(1f);
            chartView.getAxisLeft().setDrawGridLines(false);
            chartView.getAxisLeft().setDrawLabels(false);

            chartView.getAxisRight().setEnabled(false);

            ChartUtils.setTextColor(getActivity(), chartView);
        }

        @Override
        protected void onBind() {
            Performance performance = getPerformance(getAdapterPosition());

            BarDataSet dataSet = createDataSet(R.string.performance, 0);
            dataSet.addEntry(new BarEntry(0, relative(performance.duration, max.duration), formatSeconds(performance.duration)));
            dataSet.addEntry(new BarEntry(1, relative(performance.distance, max.distance), formatNumber(performance.distance)));
            dataSet.addEntry(new BarEntry(2, relative(performance.energy,max.energy), formatNumber(performance.energy)));
            dataSet.addEntry(new BarEntry(3, relative(performance.strokes, max.strokes), formatNumber(performance.strokes)));
            dataSet.setColors(getColor(R.color.chart1),
                    getColor(R.color.chart2),
                    getColor(R.color.chart3),
                    getColor(R.color.chart4));

            BarData data = new BarData(dataSet);
            data.setBarWidth(0.8f);
            data.setValueTextSize(VALUE_TEXT_SIZE);
            data.setValueTypeface(Typeface.DEFAULT_BOLD);
            data.setValueFormatter(new DataToStringFormatter());
            data.setValueTextColor(getColor(R.color.chart_value));
            chartView.setData(data);

            long from = unit.getFrom(performance);
            long to = unit.getTo(performance);
            String description = DateUtils.formatDateRange(getActivity(), from, to, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_ALL);
            chartView.getDescription().setText(description);
        }

        private float relative(int actual, int max) {
            if (max == 0) {
                return 0;
            }

            return ((float)actual) / max;
        }

        private BarDataSet createDataSet(int label, int color) {
            BarDataSet set = new BarDataSet(new ArrayList<BarEntry>(), getString(label));

            set.setColor(color);

            return set;
        }
    }

    private Format numberFormat = NumberFormat.getNumberInstance();

    private String formatNumber(int value) {
        return numberFormat.format(value);
    }

    private String formatSeconds(int value) {

        int seconds = Math.round(value % 60);
        int minutes = Math.round((value / 60) % 60);
        int hours = Math.round((value / 60 / 60) % 60);

        if (hours == 0f) {
            return String.format("%02d:%02d", minutes, seconds);
        } else {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        }
    }

    private int getColor(int p) {
        return getContext().getResources().getColor(p);
    }

    private Performance getPerformance(int time) {
        Performance performance = this.performances.get(time);
        return performance == null ? new Performance(time) : performance;
    }

    private class Performance {

        int time;

        public int duration;
        public int distance;
        public int strokes;
        public int energy;

        public Performance(int time) {
            this.time = time;
        }
    }

    /**
     * Loads all workouts once and aggregates them into their time unit. This
     * makes the maximum (and therefore all bar lengths) stable before any chart
     * is shown, instead of growing while scrolling through older periods.
     */
    private class PerformanceLookup extends MatchLookup<Workout> {

        public PerformanceLookup() {
            super(gym.getWorkouts(0L, Long.MAX_VALUE));
        }

        @Override
        protected void onLookup(List<Workout> workouts) {
            Map<Integer, Performance> loaded = new HashMap<>();
            Performance loadedMax = new Performance(-1);

            int count = 0;
            int totalDuration = 0;
            int totalDistance = 0;
            int totalStrokes = 0;
            int totalEnergy = 0;

            try {
                for (Workout workout : workouts) {
                    int duration = workout.duration.get();
                    int distance = workout.distance.get();
                    int strokes = workout.strokes.get();
                    int energy = workout.energy.get();

                    count++;
                    totalDuration += duration;
                    totalDistance += distance;
                    totalStrokes += strokes;
                    totalEnergy += energy;

                    Long start = workout.start.get();
                    if (start == null) {
                        continue;
                    }

                    int time = unit.getTime(start);
                    if (time < 0) {
                        continue;
                    }

                    Performance performance = loaded.get(time);
                    if (performance == null) {
                        performance = new Performance(time);
                        loaded.put(time, performance);
                    }

                    performance.distance += distance;
                    performance.strokes += strokes;
                    performance.energy += energy;
                    performance.duration += duration;
                }
            } finally {
                // recover cursor
                workouts.clear();
            }

            for (Performance performance : loaded.values()) {
                loadedMax.distance = Math.max(loadedMax.distance, performance.distance);
                loadedMax.strokes = Math.max(loadedMax.strokes, performance.strokes);
                loadedMax.energy = Math.max(loadedMax.energy, performance.energy);
                loadedMax.duration = Math.max(loadedMax.duration, performance.duration);
            }

            performances = loaded;
            max = loadedMax;

            updateSummary(count, totalDuration, totalDistance, totalStrokes, totalEnergy);

            if (adapter != null) {
                adapter.notifyDataSetChanged();
            }
        }
    }

    private enum TimeUnit {

        DAY {
            @Override
            public void prepare(MenuItem item) {
                item.setTitle(R.string.action_day);
                item.setIcon(R.drawable.baseline_today_white_24);
            }

            @Override
            public long getFrom(Performance performance) {

                Calendar calendar = calendar();
                calendar.add(Calendar.DATE, -performance.time);
                return calendar.getTimeInMillis();
            }

            @Override
            public long getTo(Performance performance) {

                Calendar calendar = calendar();
                calendar.add(Calendar.DATE, -performance.time + 1);
                return calendar.getTimeInMillis();
            }

            @Override
            public int getTime(long millis) {
                return (int) ChronoUnit.DAYS.between(date(millis), today());
            }

            @Override
            public TimeUnit next() {
                return WEEK;
            }
        },

        WEEK {

            @Override
            public void prepare(MenuItem item) {
                item.setTitle(R.string.action_week);
                item.setIcon(R.drawable.baseline_week_white_24);
            }

            @Override
            public long getFrom(Performance performance) {
                Calendar calendar = calendar();

                calendar.set(Calendar.DAY_OF_WEEK, calendar.getFirstDayOfWeek());
                calendar.add(Calendar.WEEK_OF_YEAR, -performance.time);
                return calendar.getTimeInMillis();
            }

            @Override
            public long getTo(Performance performance) {
                Calendar calendar = calendar();

                calendar.set(Calendar.DAY_OF_WEEK, calendar.getFirstDayOfWeek());
                calendar.add(Calendar.WEEK_OF_YEAR, -performance.time + 1);
                return calendar.getTimeInMillis();
            }

            @Override
            public int getTime(long millis) {
                return (int) ChronoUnit.WEEKS.between(startOfWeek(date(millis)), startOfWeek(today()));
            }

            @Override
            public TimeUnit next() {
                return MONTH;
            }
        },

        MONTH {

            @Override
            public void prepare(MenuItem item) {
                item.setTitle(R.string.action_month);
                item.setIcon(R.drawable.baseline_month_white_24);
            }

            @Override
            public long getFrom(Performance performance) {
                Calendar calendar = calendar();

                calendar.set(Calendar.DAY_OF_MONTH, 1);
                calendar.add(Calendar.MONTH, -performance.time);
                return calendar.getTimeInMillis();
            }

            @Override
            public long getTo(Performance performance) {
                Calendar calendar = calendar();

                calendar.set(Calendar.DAY_OF_MONTH, 1);
                calendar.add(Calendar.MONTH, -performance.time + 1);
                return calendar.getTimeInMillis();
            }

            @Override
            public int getTime(long millis) {
                LocalDate workout = date(millis);
                LocalDate today = today();
                return (int) ChronoUnit.MONTHS.between(
                        workout.withDayOfMonth(1), today.withDayOfMonth(1));
            }

            @Override
            public TimeUnit next() {
                return DAY;
            }
        };

        private static LocalDate date(long millis) {
            return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate();
        }

        private static LocalDate today() {
            return LocalDate.now(ZoneId.systemDefault());
        }

        private static LocalDate startOfWeek(LocalDate date) {
            DayOfWeek firstDay = WeekFields.of(Locale.getDefault()).getFirstDayOfWeek();
            return date.with(TemporalAdjusters.previousOrSame(firstDay));
        }

        private Calendar calendar = Calendar.getInstance();

        protected Calendar calendar() {
            calendar.setTimeInMillis(System.currentTimeMillis());
            calendar.set(Calendar.HOUR_OF_DAY, 0);
            calendar.set(Calendar.MINUTE, 0);
            calendar.set(Calendar.SECOND, 0);
            calendar.set(Calendar.MILLISECOND, 0);
            return calendar;
        }

        public abstract void prepare(MenuItem item);

        public abstract long getFrom(Performance performance);

        public abstract long getTo(Performance performance);

        public abstract int getTime(long millis);

        public abstract TimeUnit next();
    }

    private class DataToStringFormatter extends ValueFormatter {

        @Override
        public String getBarLabel(BarEntry barEntry) {
            return barEntry.getData().toString();
        }
    }
}