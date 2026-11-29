package svenmeier.coxswain.io.sync;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.StringWriter;
import java.util.List;

import okhttp3.Credentials;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import propoid.db.Match;
import propoid.db.Reference;
import svenmeier.coxswain.Gym;
import svenmeier.coxswain.garmin.StationaryCourse;
import svenmeier.coxswain.garmin.Workout2TCX;
import svenmeier.coxswain.gym.Snapshot;
import svenmeier.coxswain.gym.Workout;

/**
 * Uploads a completed workout to Intervals.icu.
 *
 * <p>Uses the athlete's personal API key (Basic auth with the username
 * {@code API_KEY}). This keeps the integration usable without an OAuth client
 * secret in the app.</p>
 */
public class IntervalsClient {

    private static final String BASE = "https://intervals.icu/api/v1";
    private static final String ATHLETE = "0";

    private static final MediaType TCX = MediaType.parse("application/xml; charset=utf-8");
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

    public static void validate(String apiKey) throws IOException {
        HttpUrl url = HttpUrl.parse(BASE + "/athlete/" + ATHLETE);
        Request request = new Request.Builder()
                .url(url)
                .header("Authorization", Credentials.basic("API_KEY", apiKey))
                .header("Accept", "application/json")
                .build();

        try (Response response = CLIENT.newCall(request).execute()) {
            checkAuth(response);
            if (!response.isSuccessful()) {
                throw new IOException("Intervals.icu returned HTTP " + response.code());
            }
        }
    }

    public static void upload(android.content.Context context, long workoutId) throws IOException {
        String apiKey = SyncManager.getIntervalsApiKey(context);
        if (apiKey == null || apiKey.length() == 0) {
            throw new AuthException("Intervals.icu API key missing");
        }

        Gym gym = Gym.instance(context);
        Workout workout = gym.get(new Reference<>(Workout.class, workoutId));

        byte[] tcx = writeTcx(gym, workout);
        String externalId = "coxswain-" + workoutId;

        HttpUrl url = HttpUrl.parse(BASE + "/athlete/" + ATHLETE + "/activities")
                .newBuilder()
                .addQueryParameter("name", workout.programName("Rowing"))
                .addQueryParameter("description", description(workout))
                .addQueryParameter("device_name", "Coxswain")
                .addQueryParameter("external_id", externalId)
                .build();

        RequestBody file = RequestBody.create(tcx, TCX);
        MultipartBody body = new MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", "coxswain-" + workoutId + ".tcx", file)
                .build();

        Request request = new Request.Builder()
                .url(url)
                .header("Authorization", Credentials.basic("API_KEY", apiKey))
                .header("Accept", "application/json")
                .post(body)
                .build();

        String activityId = null;
        try (Response response = CLIENT.newCall(request).execute()) {
            checkAuth(response);
            if (response.code() == 409) {
                return; // already uploaded
            }
            if (!response.isSuccessful()) {
                throw new IOException("Intervals.icu returned HTTP " + response.code()
                        + ": " + errorBody(response));
            }

            String responseBody = response.body() != null ? response.body().string() : "";
            activityId = uploadedActivityId(responseBody);
        }

        if (activityId != null) {
            // A TCX with Sport="Other" is imported as "Other". Make it rowing.
            try {
                updateType(apiKey, activityId);
            } catch (Exception ignored) {
                // The upload already succeeded; the athlete can still change the type.
            }
        }
    }

    private static byte[] writeTcx(Gym gym, Workout workout) throws IOException {
        Match<Snapshot> snapshots = gym.getSnapshots(workout);
        List<Snapshot> list = snapshots.list();
        try {
            StringWriter writer = new StringWriter();
            new Workout2TCX(writer, new StationaryCourse(workout.location.get()))
                    .document(workout, list);
            return writer.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        } finally {
            list.clear();
        }
    }

    private static String description(Workout workout) {
        int duration = workout.duration.get();
        int seconds = duration % 60;
        int minutes = (duration / 60) % 60;
        int hours = duration / 3600;
        String time = hours > 0
                ? String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
                : String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds);

        return String.format(java.util.Locale.US,
                "%d m · %s · %d strokes · %d kcal",
                workout.distance.get(), time, workout.strokes.get(), workout.energy.get());
    }

    private static String uploadedActivityId(String body) {
        if (body == null || body.trim().length() == 0) {
            return null;
        }

        try {
            String trimmed = body.trim();
            if (trimmed.startsWith("[")) {
                JSONArray array = new JSONArray(trimmed);
                if (array.length() == 0) {
                    return null;
                }
                JSONObject object = array.optJSONObject(0);
                return object != null ? object.optString("id", null) : null;
            }
            if (trimmed.startsWith("{")) {
                return new JSONObject(trimmed).optString("id", null);
            }
        } catch (Exception ignored) {
            // The upload succeeded; only the optional type update is lost.
        }
        return null;
    }

    private static void updateType(String apiKey, String activityId) throws IOException {
        HttpUrl url = HttpUrl.parse(BASE + "/activity/" + activityId);
        if (url == null) {
            return;
        }

        RequestBody body = RequestBody.create("{\"type\":\"Rowing\"}", JSON);
        Request request = new Request.Builder()
                .url(url)
                .header("Authorization", Credentials.basic("API_KEY", apiKey))
                .header("Accept", "application/json")
                .put(body)
                .build();

        try (Response response = CLIENT.newCall(request).execute()) {
            checkAuth(response);
            if (!response.isSuccessful()) {
                throw new IOException("Intervals.icu type update returned HTTP " + response.code());
            }
        }
    }

    private static void checkAuth(Response response) throws AuthException {
        if (response.code() == 401 || response.code() == 403) {
            throw new AuthException("Intervals.icu rejected the API key");
        }
    }

    private static String errorBody(Response response) {
        try {
            return response.body() != null ? response.body().string() : "";
        } catch (IOException ex) {
            return "";
        }
    }
}
