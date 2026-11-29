# Play Console — permission declarations

Use these texts in **App content → Permissions** (or the equivalent review question).

## Bluetooth / Nearby devices

```text
coxswain-ng connects to Bluetooth FTMS rowing machines and Bluetooth heart-rate
sensors. The app uses the Bluetooth connection only to read live workout data
(distance, time, strokes, stroke rate, pace, power, energy, resistance and heart
rate) and to show/record the workout. It does not use Bluetooth to determine the
user's location; the BLUETOOTH_SCAN permission is declared with
neverForLocation.
```

## Location (Android 11 and below)

```text
ACCESS_FINE_LOCATION is declared with maxSdkVersion=30 only because Android 11 and
below require location permission for Bluetooth LE scanning. On Android 12 and
later the app uses BLUETOOTH_SCAN and BLUETOOTH_CONNECT and does not request
location. The app does not track, store or share the user's location.
```

## Body sensors

```text
BODY_SENSORS is optional. It is used only if the user chooses to read heart rate
from the phone's own heart-rate sensor instead of the rowing machine or a Bluetooth
chest strap. The heart rate is displayed and stored locally with the workout and is
not transmitted.
```

## Calendar

```text
READ_CALENDAR/WRITE_CALENDAR are optional and used only when the user chooses to
export a completed workout to their calendar. No calendar data is read for any
other purpose.
```

## Health Connect

```text
Health Connect access is optional and requested only when the user connects it
in Settings → Sync. Coxswain writes completed rowing workouts to Health Connect:
ExerciseSessionRecord (rowing machine), DistanceRecord,
TotalCaloriesBurnedRecord, HeartRateRecord, SpeedRecord and PowerRecord. The
user can revoke access at any time in Health Connect. Coxswain does not read
health data from Health Connect.
```

Data types declared: Exercise, Distance, Total calories burned, Heart rate,
Speed, Power.

## Internet

```text
INTERNET is used only for optional sync: uploading a completed workout to
Intervals.icu or the Concept2 Logbook using the API key/token the user enters.
No data is sent to the developer's servers.
```

## Foreground service

```text
The foreground service keeps the Bluetooth rowing-machine connection and the
workout recording alive while the user is rowing with the screen off or while
using another app. A persistent notification shows the connection and workout
progress and offers a Finish action.
```

## Notifications

```text
POST_NOTIFICATIONS is used for the foreground-service notification (connection
status, workout progress and Finish action) and for low-battery warnings of the
connected rower/heart-rate sensor.
```

## Storage (Android 9 and below)

```text
WRITE_EXTERNAL_STORAGE is declared with maxSdkVersion=28 only for legacy export
support on Android 9 and below. On newer Android versions the app uses app-specific
storage and the Storage Access Framework.
```
