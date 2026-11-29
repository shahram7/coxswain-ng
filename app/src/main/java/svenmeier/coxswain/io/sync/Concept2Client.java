package svenmeier.coxswain.io.sync;

import org.json.JSONObject;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import propoid.db.Match;
import propoid.db.Reference;
import svenmeier.coxswain.Gym;
import svenmeier.coxswain.gym.Snapshot;
import svenmeier.coxswain.gym.Workout;

/**
 * Uploads a completed workout to the Concept2 Logbook.
 *
 * <p>Uses a personal long-lived token generated in the Logbook under
 * Edit Profile → Applications → Concept2 Logbook API integration.</p>
 */
public class Concept2Client {

    private static final String BASE = "https://log.concept2.com";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build();

    public static class AuthException extends IOException {
        public AuthException(String message) {
            super(message);
        }
    }

    public static void validate(String token) throws IOException {
        Request request = new Request.Builder()
                .url(BASE + "/api/users/me/results?number=1")
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/vnd.c2logbook.v1+json")
                .build();

        try (Response response = CLIENT.newCall(request).execute()) {
            checkAuth(response);
            if (!response.isSuccessful()) {
                throw new IOException("Concept2 Logbook returned HTTP " + response.code());
            }
        }
    }

    public static void upload(android.content.Context context, long workoutId) throws IOException {
        String token = SyncManager.getConcept2Token(context);
        if (token == null || token.length() == 0) {
            throw new AuthException("Concept2 Logbook token missing");
        }

        Gym gym = Gym.instance(context);
        Workout workout = gym.get(new Reference<>(Workout.class, workoutId));

        HeartRate heartRate = new HeartRate();
        int strokeRateSum = 0;
        int strokeRateCount = 0;

        Match<Snapshot> match = gym.getSnapshots(workout);
        List<Snapshot> snapshots = match.list();
        try {
            for (Snapshot snapshot : snapshots) {
                int pulse = snapshot.pulse.get();
                if (pulse > 0) {
                    heartRate.add(pulse);
                }

                int rate = snapshot.strokeRate.get();
                if (rate > 0) {
                    strokeRateSum += rate;
                    strokeRateCount++;
                }
            }
        } finally {
            snapshots.clear();
        }

        int duration = workout.duration.get();
        int distance = workout.distance.get();
        if (distance <= 0) {
            throw new IOException("Concept2 Logbook requires a distance");
        }

        int averageStrokeRate = strokeRateCount > 0
                ? Math.round(strokeRateSum / (float) strokeRateCount)
                : (duration > 0 ? Math.round(workout.strokes.get() * 60f / duration) : 0);

        JSONObject result = new JSONObject();
        try {
            result.put("type", "rower");
            result.put("date", endDate(workout));
            result.put("timezone", TimeZone.getDefault().getID());
            result.put("distance", distance);
            result.put("time", Math.max(1, duration * 10));
            result.put("weight_class", "H");
            result.put("workout_type", "unknown");
            result.put("comments", workout.programName("Rowing") + " (Coxswain)");

            if (averageStrokeRate > 0) {
                result.put("stroke_rate", averageStrokeRate);
            }
            if (workout.strokes.get() > 0) {
                result.put("stroke_count", workout.strokes.get());
            }
            if (workout.energy.get() > 0) {
                result.put("calories_total", workout.energy.get());
            }
            if (heartRate.count > 0) {
                JSONObject hr = new JSONObject();
                hr.put("average", Math.round(heartRate.sum / (float) heartRate.count));
                hr.put("min", heartRate.min);
                hr.put("max", heartRate.max);
                hr.put("ending", heartRate.ending);
                result.put("heart_rate", hr);
            }
        } catch (Exception ex) {
            throw new IOException("Cannot build Concept2 Logbook result", ex);
        }

        RequestBody body = RequestBody.create(result.toString(), JSON);
        Request request = new Request.Builder()
                .url(BASE + "/api/users/me/results")
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/vnd.c2logbook.v1+json")
                .post(body)
                .build();

        try (Response response = CLIENT.newCall(request).execute()) {
            checkAuth(response);
            if (response.code() == 409) {
                return; // duplicate result, already in the logbook
            }
            if (!response.isSuccessful()) {
                throw new IOException("Concept2 Logbook returned HTTP " + response.code()
                        + ": " + errorBody(response));
            }
        }
    }

    private static String endDate(Workout workout) {
        long end = workout.start.get() + workout.duration.get() * 1000L;
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
        format.setTimeZone(TimeZone.getDefault());
        return format.format(new Date(end));
    }

    private static void checkAuth(Response response) throws AuthException {
        if (response.code() == 401 || response.code() == 403) {
            throw new AuthException("Concept2 Logbook rejected the token");
        }
    }

    private static String errorBody(Response response) {
        try {
            return response.body() != null ? response.body().string() : "";
        } catch (IOException ex) {
            return "";
        }
    }

    private static class HeartRate {
        int count;
        int sum;
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        int ending;

        void add(int bpm) {
            count++;
            sum += bpm;
            min = Math.min(min, bpm);
            max = Math.max(max, bpm);
            ending = bpm;
        }
    }
}
