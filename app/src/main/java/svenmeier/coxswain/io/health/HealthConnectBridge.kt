package svenmeier.coxswain.io.health

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.activity.result.contract.ActivityResultContract
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.PowerRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.kilocalories
import androidx.health.connect.client.units.meters
import androidx.health.connect.client.units.metersPerSecond
import androidx.health.connect.client.units.watts
import kotlinx.coroutines.runBlocking
import propoid.db.Reference
import svenmeier.coxswain.Coxswain
import svenmeier.coxswain.Gym
import svenmeier.coxswain.gym.Snapshot
import svenmeier.coxswain.gym.Workout
import java.io.IOException
import java.time.Instant
import java.time.ZoneId

object HealthConnectBridge {

    @JvmField
    val STATUS_AVAILABLE = HealthConnectClient.SDK_AVAILABLE

    @JvmField
    val STATUS_UNAVAILABLE = HealthConnectClient.SDK_UNAVAILABLE

    @JvmField
    val STATUS_UPDATE_REQUIRED = HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED

    /**
     * An exercise session is the record that makes a workout visible in
     * Health Connect and in apps reading from it (like Google Health).
     */
    private val sessionPermission = HealthPermission.getWritePermission(ExerciseSessionRecord::class)

    private val permissions = setOf(
        sessionPermission,
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getWritePermission(SpeedRecord::class),
        HealthPermission.getWritePermission(PowerRecord::class),
    )

    /**
     * The permission that is required for a workout to show up at all.
     */
    @JvmStatic
    fun workoutPermission(): String = sessionPermission

    @JvmStatic
    fun requiredPermissions(): Set<String> = permissions

    @JvmStatic
    fun createPermissionContract(): ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()

    @JvmStatic
    fun sdkStatus(context: Context): Int = HealthConnectClient.getSdkStatus(context)

    /**
     * Writing an exercise session is enough for a workout to be visible, the
     * other data types are optional. Requiring all permissions would leave
     * users without a connection if they granted only some of them.
     */
    @JvmStatic
    fun canWriteWorkouts(context: Context): Boolean = runBlocking {
        try {
            HealthConnectClient.getOrCreate(context)
                .permissionController
                .getGrantedPermissions()
                .contains(sessionPermission)
        } catch (ex: Exception) {
            Log.w(Coxswain.TAG, "reading Health Connect permissions failed", ex)
            false
        }
    }

    @JvmStatic
    fun hasAllPermissions(context: Context): Boolean = runBlocking {
        try {
            HealthConnectClient.getOrCreate(context)
                .permissionController
                .getGrantedPermissions()
                .containsAll(permissions)
        } catch (ex: Exception) {
            Log.w(Coxswain.TAG, "reading Health Connect permissions failed", ex)
            false
        }
    }

    @JvmStatic
    fun revokeAllPermissions(context: Context) {
        runBlocking {
            HealthConnectClient.getOrCreate(context).permissionController.revokeAllPermissions()
        }
    }

    /**
     * @return data types Health Connect refused to store (may be partial)
     */
    @JvmStatic
    fun writeWorkout(context: Context, workoutId: Long): List<String> {
        val gym = Gym.instance(context)
        val workout = gym.get(Reference(Workout::class.java, workoutId))
        // The propoid list is cursor-backed and can only be iterated once.
        val snapshots = gym.getSnapshots(workout).list().toList()
        return writeWorkout(context, workoutId, workout, snapshots)
    }

    private fun writeWorkout(
        context: Context,
        workoutId: Long,
        workout: Workout,
        snapshots: List<Snapshot>,
    ): List<String> {
        val now = System.currentTimeMillis()
        val startMillis = workout.start.get().takeIf { it > 0 } ?: (now - workout.duration.get() * 1000L)
        val start = Instant.ofEpochMilli(startMillis)
        val duration = workout.duration.get().coerceAtLeast(1)
        val end = start.plusSeconds(duration.toLong())
        val zone = ZoneId.systemDefault()
        val startOffset = zone.rules.getOffset(start)
        val endOffset = zone.rules.getOffset(end)
        val version = now
        val device = Device(type = Device.TYPE_PHONE, manufacturer = "Coxswain", model = Build.MODEL)

        val client = HealthConnectClient.getOrCreate(context)
        val granted = runBlocking {
            try {
                client.permissionController.getGrantedPermissions()
            } catch (ex: Exception) {
                Log.w(Coxswain.TAG, "reading Health Connect permissions failed", ex)
                emptySet()
            }
        }

        if (sessionPermission !in granted) {
            throw SecurityException("No Health Connect permission granted")
        }

        val records = mutableListOf<Pair<String, Record>>()

        fun metadata(suffix: String) = Metadata.activelyRecorded(
            device = device,
            clientRecordId = "coxswain-workout-$workoutId-$suffix",
            clientRecordVersion = version,
        )

        if (sessionPermission in granted) {
            records += "exercise session" to ExerciseSessionRecord(
                startTime = start,
                startZoneOffset = startOffset,
                endTime = end,
                endZoneOffset = endOffset,
                exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE,
                title = workout.programName("Rowing"),
                notes = "${workout.distance.get()} m · ${workout.strokes.get()} strokes · ${workout.energy.get()} kcal",
                metadata = metadata("session"),
            )
        }

        val distance = workout.distance.get()
        if (distance > 0 && HealthPermission.getWritePermission(DistanceRecord::class) in granted) {
            records += "distance" to DistanceRecord(
                startTime = start,
                startZoneOffset = startOffset,
                endTime = end,
                endZoneOffset = endOffset,
                distance = distance.meters,
                metadata = metadata("distance"),
            )
        }

        val energy = workout.energy.get()
        if (energy > 0 && HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class) in granted) {
            records += "calories" to TotalCaloriesBurnedRecord(
                startTime = start,
                startZoneOffset = startOffset,
                endTime = end,
                endZoneOffset = endOffset,
                energy = energy.kilocalories,
                metadata = metadata("calories"),
            )
        }

        if (HealthPermission.getWritePermission(HeartRateRecord::class) in granted) {
            val samples = snapshots.mapIndexedNotNull { index, snapshot ->
                val bpm = snapshot.pulse.get()
                if (bpm in 1..300) {
                    HeartRateRecord.Sample(
                        time = start.plusSeconds(index.toLong()),
                        beatsPerMinute = bpm.toLong(),
                    )
                } else {
                    null
                }
            }
            addSeries(records, "heart rate", samples) { chunk, chunkIndex ->
                HeartRateRecord(
                    startTime = chunk.first().time,
                    startZoneOffset = zone.rules.getOffset(chunk.first().time),
                    endTime = chunk.last().time.plusSeconds(1),
                    endZoneOffset = zone.rules.getOffset(chunk.last().time.plusSeconds(1)),
                    samples = chunk,
                    metadata = metadata("heart-$chunkIndex"),
                )
            }
        }

        if (HealthPermission.getWritePermission(SpeedRecord::class) in granted) {
            val samples = snapshots.mapIndexedNotNull { index, snapshot ->
                val speed = snapshot.speed.get() / 100.0
                if (speed > 0.0) {
                    SpeedRecord.Sample(
                        time = start.plusSeconds(index.toLong()),
                        speed = speed.metersPerSecond,
                    )
                } else {
                    null
                }
            }
            addSeries(records, "speed", samples) { chunk, chunkIndex ->
                SpeedRecord(
                    startTime = chunk.first().time,
                    startZoneOffset = zone.rules.getOffset(chunk.first().time),
                    endTime = chunk.last().time.plusSeconds(1),
                    endZoneOffset = zone.rules.getOffset(chunk.last().time.plusSeconds(1)),
                    samples = chunk,
                    metadata = metadata("speed-$chunkIndex"),
                )
            }
        }

        if (HealthPermission.getWritePermission(PowerRecord::class) in granted) {
            val samples = snapshots.mapIndexedNotNull { index, snapshot ->
                val power = snapshot.power.get()
                if (power > 0) {
                    PowerRecord.Sample(
                        time = start.plusSeconds(index.toLong()),
                        power = power.toDouble().watts,
                    )
                } else {
                    null
                }
            }
            addSeries(records, "power", samples) { chunk, chunkIndex ->
                PowerRecord(
                    startTime = chunk.first().time,
                    startZoneOffset = zone.rules.getOffset(chunk.first().time),
                    endTime = chunk.last().time.plusSeconds(1),
                    endZoneOffset = zone.rules.getOffset(chunk.last().time.plusSeconds(1)),
                    samples = chunk,
                    metadata = metadata("power-$chunkIndex"),
                )
            }
        }

        // Insert record by record: a single unsupported record used to make
        // the complete batch fail, which left the exercise session (and thus
        // the workout in Google Health) missing without any visible reason.
        val failures = mutableListOf<String>()
        var inserted = 0
        var sessionStored = false
        var sessionError = ""
        for ((name, record) in records) {
            try {
                val response = runBlocking { client.insertRecords(listOf(record)) }
                Log.i(Coxswain.TAG, "Health Connect stored $name for workout $workoutId"
                        + " as " + response.recordIdsList)
                inserted++
                if (name == "exercise session") {
                    sessionStored = true
                }
            } catch (ex: Exception) {
                Log.w(Coxswain.TAG, "Health Connect rejected $name for workout $workoutId", ex)
                failures += name
                val message = ex.message ?: ex.javaClass.simpleName
                if (name == "exercise session") {
                    sessionError = message
                }
            }
        }

        if (!sessionStored) {
            // Without the session the workout will not show up, retry later.
            throw IOException("Health Connect rejected the exercise session"
                    + (if (sessionError.isEmpty()) "" else ": $sessionError"))
        }
        if (inserted == 0) {
            throw IOException(
                "Health Connect rejected all records: " + failures.joinToString(", "))
        }

        return failures
    }

    private fun <T> addSeries(
        records: MutableList<Pair<String, Record>>,
        name: String,
        samples: List<T>,
        create: (List<T>, Int) -> Record,
    ) {
        samples.chunked(60).forEachIndexed { index, chunk ->
            if (chunk.isNotEmpty()) {
                records += "$name ${index + 1}" to create(chunk, index)
            }
        }
    }
}
