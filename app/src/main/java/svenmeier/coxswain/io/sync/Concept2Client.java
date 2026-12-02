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
import svenmeier.coxswain.BuildConfig;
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
    private static final String ACCEPT = "application/vnd.c2logbook.v1+json";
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

    /**
     * A failure that will not go away by retrying (invalid result data).
     */
    public static class SyncException extends IOException {
        public SyncException(String message) {
            super(message);
        }
    }

    /**
     * Concept2 accepted the token but could not resolve the Logbook account.
     * The connection is kept so the reason stays visible in Settings.
     */
    public static class AccountException extends SyncException {
        public AccountException(String message) {
            super(message);
        }
    }

    public static class User {
        public final long id;
        public final String username;

        User(long id, String username) {
            this.id = id;
            this.username = username;
        }
    }

    /**
     * Verifies the token and returns the authenticated Logbook account.
     *
     * <p>Concept2 answers HTTP 404 with {@code "user not found"} when the
     * request is authenticated but the token does not resolve to an account
     * (for example a token created on log-dev.concept2.com and used against
     * production).</p>
     */
    public static User validate(String token) throws IOException {
        Request request = new Request.Builder()
                .url(BASE + "/api/users/me")
                .header("Authorization", "Bearer " + token)
                .header("Accept", ACCEPT)
                .header("X-Client-Version", BuildConfig.VERSION_NAME)
                .build();

        try (Response response = CLIENT.newCall(request).execute()) {
            checkAuth(response);
            if (response.code() == 404) {
                throw new AccountException("Concept2 could not resolve the account for this token ("
                        + errorBody(response) + "). Create a new token at log.concept2.com"
                        + " (not log-dev.concept2.com) and connect again.");
            }
            if (!response.isSuccessful()) {
                throw new IOException("Concept2 Logbook returned HTTP " + response.code()
                        + ": " + errorBody(response));
            }

            String body = response.body() != null ? response.body().string() : "";
            try {
                JSONObject data = new JSONObject(body).getJSONObject("data");
                long id = data.optLong("id", 0L);
                String username = data.optString("username", "");
                if (id <= 0) {
                    throw new IOException("Concept2 Logbook did not return a user id");
                }
                return new User(id, username);
            } catch (IOException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new IOException("Cannot read Concept2 Logbook user", ex);
            }
        }
    }

    /**
     * Checks whether the token may upload results.
     *
     * <p>Deleting a result id that does not exist is a harmless probe: a token
     * with write access gets "This workout does not exist for this user", a
     * read-only token is rejected, and an unresolvable account gets
     * "user not found". Nothing is created or deleted.</p>
     *
     * @return {@code true} if writing is allowed, {@code false} if Concept2
     *         refused, {@code null} if the answer is inconclusive
     */
    public static Boolean canWrite(String token, long userId) {
        Request request = new Request.Builder()
                .url(BASE + "/api/users/" + (userId > 0 ? Long.toString(userId) : "me") + "/results/0")
                .header("Authorization", "Bearer " + token)
                .header("Accept", ACCEPT)
                .header("X-Client-Version", BuildConfig.VERSION_NAME)
                .delete()
                .build();

        try (Response response = CLIENT.newCall(request).execute()) {
            if (response.code() == 403) {
                return false;
            }
            if (response.code() == 404) {
                return !isUserNotFound(errorBody(response));
            }
            return response.isSuccessful() ? Boolean.TRUE : null;
        } catch (IOException ex) {
            return null;
        }
    }

    public static void upload(android.content.Context context, long workoutId) throws IOException {
        String token = SyncManager.getConcept2Token(context);
        if (token == null || token.length() == 0) {
            throw new AuthException("Concept2 Logbook token missing");
        }
        if (!SyncManager.canWriteConcept2(context)) {
            throw new SyncException("Concept2 does not allow uploading results with this token."
                    + " Personal tokens can be read-only; writing needs an OAuth application"
                    + " approved by Concept2.");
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
            throw new SyncException("Concept2 Logbook requires a distance");
        }

        int averageStrokeRate = strokeRateCount > 0
                ? Math.round(strokeRateSum / (float) strokeRateCount)
                : (duration > 0 ? Math.round(workout.strokes.get() * 60f / duration) : 0);

        JSONObject result = new JSONObject();
        try {
            result.put("type", "rower");
            result.put("date", endDate(workout));
            result.put("timezone", timezone());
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
            throw new SyncException("Cannot build Concept2 Logbook result: " + ex.getMessage());
        }

        long userId = userId(context, token);
        String user = userId > 0 ? Long.toString(userId) : "me";

        RequestBody body = RequestBody.create(result.toString(), JSON);
        Request request = new Request.Builder()
                .url(BASE + "/api/users/" + user + "/results")
                .header("Authorization", "Bearer " + token)
                .header("Accept", ACCEPT)
                .header("X-Client-Version", BuildConfig.VERSION_NAME)
                .post(body)
                .build();

        try (Response response = CLIENT.newCall(request).execute()) {
            checkAuth(response);
            if (response.code() == 409) {
                return; // duplicate result, already in the logbook
            }
            String error = response.isSuccessful() ? "" : errorBody(response);
            if (response.code() == 404 && isUserNotFound(error)) {
                // The account lookup failed although the token was accepted.
                // Try the "me" shorthand as a last resort, it works for most
                // tokens even when the numeric id route does not.
                if (!"me".equals(user) && post(token, result, "me")) {
                    return;
                }
                throw new AccountException("Concept2 could not find the logbook account for this token"
                        + " (" + error + "). Make sure the token was created at log.concept2.com"
                        + " (not log-dev.concept2.com) and generate a new one.");
            }
            if (response.code() == 422) {
                throw new SyncException("Concept2 rejected the workout: " + error);
            }
            if (!response.isSuccessful()) {
                throw new IOException("Concept2 Logbook returned HTTP " + response.code()
                        + ": " + error);
            }
        }
    }

    private static boolean post(String token, JSONObject result, String user) throws IOException {
        RequestBody body = RequestBody.create(result.toString(), JSON);
        Request request = new Request.Builder()
                .url(BASE + "/api/users/" + user + "/results")
                .header("Authorization", "Bearer " + token)
                .header("Accept", ACCEPT)
                .header("X-Client-Version", BuildConfig.VERSION_NAME)
                .post(body)
                .build();

        try (Response response = CLIENT.newCall(request).execute()) {
            checkAuth(response);
            if (response.code() == 409) {
                return true;
            }
            return response.isSuccessful();
        }
    }

    private static long userId(android.content.Context context, String token) {
        long id = SyncManager.getConcept2UserId(context);
        if (id > 0) {
            return id;
        }
        try {
            User user = validate(token);
            SyncManager.setConcept2Account(context, user.id, user.username);
            return user.id;
        } catch (IOException ex) {
            return 0;
        }
    }

    private static boolean isUserNotFound(String error) {
        String body = error == null ? "" : error.toLowerCase(Locale.US);
        return body.contains("user") && body.contains("not found");
    }

    /**
     * Concept2 validates the timezone against the tz database; some Android
     * builds report ids like "GMT+03:00" which are not valid names.
     */
    private static String timezone() {
        String id = TimeZone.getDefault().getID();
        if ("UTC".equals(id) || "GMT".equals(id) || id.indexOf('/') > 0) {
            return id;
        }
        return "UTC";
    }

    private static String endDate(Workout workout) {
        int duration = workout.duration.get();
        long start = workout.start.get();
        if (start <= 0) {
            // no start recorded (e.g. legacy import)
            start = System.currentTimeMillis() - duration * 1000L;
        }
        long end = start + duration * 1000L;
        // The Logbook rejects results in the future.
        end = Math.min(end, System.currentTimeMillis());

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
