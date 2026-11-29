package svenmeier.coxswain.io.health

import android.content.Context
import android.os.Build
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
import svenmeier.coxswain.Gym
import svenmeier.coxswain.gym.Snapshot
import svenmeier.coxswain.gym.Workout
import java.time.Instant
import java.time.ZoneId

object HealthConnectBridge {

    @JvmField
    val STATUS_AVAILABLE = HealthConnectClient.SDK_AVAILABLE

    @JvmField
    val STATUS_UNAVAILABLE = HealthConnectClient.SDK_UNAVAILABLE

    @JvmField
    val STATUS_UPDATE_REQUIRED = HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED

    private val permissions = setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getWritePermission(SpeedRecord::class),
        HealthPermission.getWritePermission(PowerRecord::class),
    )

    @JvmStatic
    fun requiredPermissions(): Set<String> = permissions

    @JvmStatic
    fun createPermissionContract(): ActivityResultContract<Set<String>, Set<String>> =
        PermissionController.createRequestPermissionResultContract()

    @JvmStatic
    fun sdkStatus(context: Context): Int = HealthConnectClient.getSdkStatus(context)

    @JvmStatic
    fun hasAllPermissions(context: Context): Boolean = runBlocking {
        val client = HealthConnectClient.getOrCreate(context)
        client.permissionController.getGrantedPermissions().containsAll(permissions)
    }

    @JvmStatic
    fun revokeAllPermissions(context: Context) {
        runBlocking {
            HealthConnectClient.getOrCreate(context).permissionController.revokeAllPermissions()
        }
    }

    @JvmStatic
    fun writeWorkout(context: Context, workoutId: Long) {
        val gym = Gym.instance(context)
        val workout = gym.get(Reference(Workout::class.java, workoutId))
        // The propoid list is cursor-backed and can only be iterated once.
        val snapshots = gym.getSnapshots(workout).list().toList()
        writeWorkout(context, workoutId, workout, snapshots)
    }

    private fun writeWorkout(
        context: Context,
        workoutId: Long,
        workout: Workout,
        snapshots: List<Snapshot>,
    ) {
        val start = Instant.ofEpochMilli(workout.start.get())
        val duration = workout.duration.get().coerceAtLeast(1)
        val end = start.plusSeconds(duration.toLong())
        val zone = ZoneId.systemDefault()
        val startOffset = zone.rules.getOffset(start)
        val endOffset = zone.rules.getOffset(end)
        val version = System.currentTimeMillis()
        val device = Device(type = Device.TYPE_PHONE, manufacturer = "Coxswain", model = Build.MODEL)

        val client = HealthConnectClient.getOrCreate(context)
        val granted = runBlocking { client.permissionController.getGrantedPermissions() }
        val records = mutableListOf<Record>()

        fun metadata(suffix: String) = Metadata.activelyRecorded(
            device = device,
            clientRecordId = "coxswain-workout-$workoutId-$suffix",
            clientRecordVersion = version,
        )

        if (HealthPermission.getWritePermission(ExerciseSessionRecord::class) in granted) {
            records += ExerciseSessionRecord(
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
            records += DistanceRecord(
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
            records += TotalCaloriesBurnedRecord(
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
            addSeries(records, samples) { chunk, chunkIndex ->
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
            addSeries(records, samples) { chunk, chunkIndex ->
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
            addSeries(records, samples) { chunk, chunkIndex ->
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

        if (records.isEmpty()) {
            throw SecurityException("No Health Connect permission granted")
        }

        runBlocking { client.insertRecords(records) }
    }

    private fun <T> addSeries(records: MutableList<Record>, samples: List<T>, create: (List<T>, Int) -> Record) {
        samples.chunked(60).forEachIndexed { index, chunk ->
            if (chunk.isNotEmpty()) {
                records += create(chunk, index)
            }
        }
    }
}
