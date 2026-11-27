package svenmeier.coxswain.rower.wireless;

import android.Manifest;
import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Notification;
import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.location.Criteria;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.provider.Settings;
import android.util.Log;

import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.UUID;

import propoid.util.content.Preference;
import svenmeier.coxswain.Coxswain;
import svenmeier.coxswain.R;
import svenmeier.coxswain.bluetooth.BlueWriter;
import svenmeier.coxswain.bluetooth.BluetoothActivity;
import svenmeier.coxswain.bluetooth.Fields;
import svenmeier.coxswain.gym.Measurement;
import svenmeier.coxswain.rower.Rower;
import svenmeier.coxswain.rower.SessionMeasurement;
import svenmeier.coxswain.util.ByteUtils;
import svenmeier.coxswain.util.PermissionBlock;

public class BluetoothRower extends Rower {

	private static final int CONNECT_TIMEOUT_MILLIS = 10000;

	/**
	 * Timeout after which we re-enable notifications.
	 */
	private static final int NOTIFICATIONS_TIMEOUT = 2000;

	private static final int BATTERY_LEVEL_NOTIFICATION_THRESHOLD = 25;

	private static final byte OP_CODE_REQUEST_CONTROL = 0x00;
	private static final byte OP_CODE_RESET = 0x01;

	private final Context context;

	private final Handler handler = new Handler();

	private final Preference<String> devicePreference;
	
	private ArrayDeque<Connection> connections = new ArrayDeque<>();

	public BluetoothRower(Context context, Callback callback) {
		super(context, callback);

		this.context = context;

		devicePreference = Preference.getString(context, R.string.preference_bluetooth_rower_device);
	}

	@Override
	protected Measurement createMeasurement() {
		return new SessionMeasurement(super.createMeasurement(), new Runnable() {
			@Override
			public void run() {
				resetControlPoint();
			}
		});
	}

	/**
	 * Best effort: if the rower supports the FTMS control point, ask it to reset.
	 * Rowers without a control point simply keep their counters and are handled
	 * by {@link SessionMeasurement}'s baseline.
	 */
	private void resetControlPoint() {
		Connection last = connections.peek();
		if (last instanceof GattConnection) {
			((GattConnection) last).reset();
		}
	}

	@Override
	public void open() {
		if (connections.isEmpty()) {
			push(new Permissions());
		}
	}

	private void fireDisconnected() {
		handler.post(new Runnable() {
			@Override
			public void run() {
				callback.onDisconnected();
			}
		});
	}
	
	@Override
	public void close() {
		super.close();

		while (connections.isEmpty() == false) {
			pop();
		}
	}

	@Override
	public String getName() {
		return "Bluetooth Rower";
	}

	private void push(Connection connection) {
		this.connections.push(connection);
		
		connection.open();
	}

	private void pop() {
		this.connections.pop().close();
	}

	private boolean isCurrent(Connection connection) {
		return this.connections.peek() == connection;
	}

	private interface Connection {

		void open();

		void close();
	}

	private class Permissions extends PermissionBlock implements Connection {

		public Permissions() {
			super(context);
		}

		@Override
		public void open() {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
				acquirePermissions(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT);
			} else {
				acquirePermissions(Manifest.permission.ACCESS_FINE_LOCATION);
			}
		}

		@Override
		public void close() {
			abortPermissions();
		}

		@Override
		protected void onPermissionsApproved() {
			push(new LocationServices());
		}

		@Override
		protected void onRejected() {
			toast(context.getString(R.string.bluetooth_rower_no_permission));
			fireDisconnected();
		}
	}

	private class LocationServices extends BroadcastReceiver implements Connection {

		private boolean registered;

		public void open() {
			if (isRequired()) {
				if (isEnabled() == false) {
					toast(context.getString(R.string.bluetooth_rower_no_location));

					Intent intent = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
					intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
					context.startActivity(intent);

					IntentFilter filter = new IntentFilter();
					filter.addAction(LocationManager.MODE_CHANGED_ACTION);
					context.registerReceiver(this, filter);
					registered = true;

					return;
				}
			}

			proceed();
		}

		/**
		 * Location services are only required for BLE scanning on Android 11 and below.
		 * With BLUETOOTH_SCAN and neverForLocation (Android 12+) they are not.
		 */
		private boolean isRequired() {
			return Build.VERSION.SDK_INT < Build.VERSION_CODES.S;
		}

		private boolean isEnabled() {
			LocationManager manager = (LocationManager)context.getSystemService(Context.LOCATION_SERVICE);

			Criteria criteria = new Criteria();
			criteria.setAccuracy(Criteria.ACCURACY_COARSE);
			criteria.setAltitudeRequired(false);
			criteria.setBearingRequired(false);
			criteria.setCostAllowed(true);
			criteria.setPowerRequirement(Criteria.NO_REQUIREMENT);

			String provider = manager.getBestProvider(criteria, true);

			return provider != null && LocationManager.PASSIVE_PROVIDER.equals(provider) == false;
		}

		@Override
		public void onReceive(Context context, Intent intent) {
			if (isCurrent(this) && isEnabled()) {
				proceed();
			}
		}

		private void proceed() {
			push(new Bluetooth());
		}

		@Override
		public void close() {
			if (registered) {
				context.unregisterReceiver(this);
				registered = false;
			}
		}
	}

	@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR2)
	private class Bluetooth extends BroadcastReceiver implements Connection {

		private BluetoothAdapter adapter;

		private boolean registered;

		@Override
		public void open() {
			BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);
			adapter = manager.getAdapter();

			if (adapter == null) {
				toast(context.getString(R.string.bluetooth_rower_no_bluetooth));
				fireDisconnected();
				return;
			}

			IntentFilter filter = new IntentFilter();
			filter.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
			filter.addAction(LocationManager.MODE_CHANGED_ACTION);
			ContextCompat.registerReceiver(context, this, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
			registered = true;

			if (adapter.isEnabled() == false) {
				// Apps targeting Android 13+ are no longer allowed to enable
				// Bluetooth silently. Ask the user to enable it instead.
				toast(context.getString(R.string.bluetooth_rower_enable));

				Intent intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
				intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
				try {
					context.startActivity(intent);
				} catch (Exception ignored) {
				}
			} else {
				proceed();
			}
		}

		@Override
		public void onReceive(Context context, Intent intent) {
			int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0);
			if (state == BluetoothAdapter.STATE_ON) {
				if (isCurrent( this)) {
					proceed();
				}
			} else if (state == BluetoothAdapter.STATE_OFF) {
				fireDisconnected();
			}
		}

		private void proceed() {
			push(new SelectionConnection());
		}

		@Override
		public void close() {
			if (registered) {
				context.unregisterReceiver(this);
				registered = false;
			}

			adapter = null;
		}
	}

	private class SelectionConnection extends BroadcastReceiver implements Connection {

		boolean registered = false;

		@Override
		public void open() {
			String address = devicePreference.get();
			if (address != null) {
				proceed(address);
				return;
			}

			String name = context.getString(R.string.bluetooth_rower);
			IntentFilter filter = BluetoothActivity.start(context, name, BlueWriter.SERVICE_FITNESS_MACHINE.toString());
			LocalBroadcastManager.getInstance(context).registerReceiver(this, filter);
			registered = true;
		}

		@Override
		public final void onReceive(Context context, Intent intent) {
			if (isCurrent( this)) {
				String address = intent.getStringExtra(BluetoothActivity.DEVICE_ADDRESS);

				if (address == null) {
					fireDisconnected();
				} else {
					boolean remember = intent.getBooleanExtra(BluetoothActivity.DEVICE_REMEMBER, false);
					if (remember) {
						devicePreference.set(address);
					} else {
						devicePreference.set(null);
					}

					proceed(address);
				}
			}
		}

		private void proceed(String address) {
			push(new GattConnection(address));
		}

		@Override
		public void close() {
			if (registered) {
				LocalBroadcastManager.getInstance(context).unregisterReceiver(this);
				registered = false;
			}

			BluetoothActivity.cancel(context);
		}
	}

	@TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR2)
	private class GattConnection extends BlueWriter implements Connection {

		private final String address;

		private ConnectionTimeout connectionTimeout = new ConnectionTimeout();

		private KeepAlive keepAlive = new KeepAlive();

		private ActivityTimeout activityTimeout = new ActivityTimeout();

		private boolean controlPointChecked = false;

		private BluetoothAdapter adapter;

		private BluetoothGatt connected;

		private BluetoothGattCharacteristic softwareRevision;
		private BluetoothGattCharacteristic manufacturerName;
		private BluetoothGattCharacteristic rowerData;
		private BluetoothGattCharacteristic controlPoint;
		private BluetoothGattCharacteristic batteryLevel;
		/**
		 * CommModules without support for battery level send proprietary notifications
		 * when on low battery level once a minute instead
		 */
		private BluetoothGattCharacteristic lowBattery;

		private String rowerManufacturer;
		private String rowerVersion;

		GattConnection(String address) {
			this.address = address;
		}

		private void select() {
			devicePreference.set(null);

			handler.removeCallbacks(connectionTimeout);

			pop(); // this
			pop(); // previous selection
			push(new SelectionConnection());
		}

		@Override
		public synchronized void open() {

			BluetoothManager manager = (BluetoothManager) context.getSystemService(Context.BLUETOOTH_SERVICE);

			adapter = manager.getAdapter();

			try {
				BluetoothDevice device = adapter.getRemoteDevice(address);

				trace.onOutput(String.format("connecting %s", address));
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
					// newer API has been reported to improve connectivity
					connected = device.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE);
				} else {
					connected = device.connectGatt(context, false, this);
				}

				handler.postDelayed(connectionTimeout, CONNECT_TIMEOUT_MILLIS);
			} catch (IllegalArgumentException invalid) {
				select();
			}
		}

		@Override
		public synchronized void onConnectionStateChange(BluetoothGatt gatt, int status, int newState) {
			if (adapter == null) {
				return;
			}

			String address = gatt.getDevice().getAddress();

			if (newState == BluetoothProfile.STATE_CONNECTED) {
				trace.onInput(String.format("rower connected %s", address));

				connected = gatt;
				trace.onInput("discovering services");
				connected.discoverServices();
			} else if (newState == BluetoothProfile.STATE_DISCONNECTED ) {
				if (connected != null && connected.getDevice().getAddress().equals(address)) {
					trace.onInput(String.format("rower disconnected %s", address));

					if (adapter.isEnabled()) {
						toast(context.getString(R.string.bluetooth_rower_disconnected, address));

						if (rowerData == null) {
							// only select when no successful connection yet
							select();
							return;
						}
					}

					fireDisconnected();
				}
			}
		}

		public synchronized void close() {
			if (connected != null) {
				connected.disconnect();
				connected.close();
				connected = null;

				rowerData = null;
			}

			adapter = null;
		}

		public void reset() {
			if (connected != null && controlPoint != null) {
				trace.onOutput("control-point resetting");
				write(connected, controlPoint, OP_CODE_RESET);
			} else {
				trace.comment("no control-point - using baseline");
			}
		}

		@Override
		public synchronized void onServicesDiscovered(final BluetoothGatt gatt, int status) {
			if (connected == null) {
				return;
			}

			trace.onInput("services discovered");

			rowerData = get(gatt, SERVICE_FITNESS_MACHINE, CHARACTERISTIC_ROWER_DATA);
			if (rowerData == null) {
				trace.comment("no rower-data");
			} else {
				trace.onOutput("rower-data enable notification");
				enableNotification(gatt, rowerData);
			}

			softwareRevision = get(gatt, SERVICE_DEVICE_INFORMATION, CHARACTERISTIC_SOFTWARE_REVISION);
			if (softwareRevision == null) {
				trace.comment("no software-revision");
			} else {
				trace.onOutput("reading software-revision");
				read(connected, softwareRevision);
			}

			manufacturerName = get(gatt, SERVICE_DEVICE_INFORMATION, CHARACTERISTIC_MANUFACTURER_NAME);
			if (manufacturerName == null) {
				trace.comment("no manufacturer-name");
				rowerManufacturer = "default"; // use default if not be available
			} else {
				trace.onOutput("reading manufacturer-name");
				read(connected, manufacturerName);
			}

			batteryLevel = get(gatt, SERVICE_BATTERY, CHARACTERISTIC_BATTERY_LEVEL);
			if (batteryLevel == null) {
				trace.comment("no battery-level");
			} else {
				trace.onOutput("reading battery-level");
				read(connected, batteryLevel);
			}

			lowBattery = get(gatt, UUID.fromString("00001001-C042-66BA-1335-90118F542C77"), UUID.fromString("8ec92002-f315-4f60-9fb8-838830daea50"));
			if (lowBattery == null) {
				trace.comment("no low-battery");
			} else {
				trace.onOutput("low-battery enable notification");
				enableNotification(gatt, lowBattery);
			}

			// Give the device-information reads a chance to finish, but do not
			// wait forever for a manufacturer that some FTMS modules do not expose.
			handler.postDelayed(new Runnable() {
				@Override
				public void run() {
					if (isCurrent(GattConnection.this)) {
						checkControlPoint(gatt);
					}
				}
			}, 1000);

			if (rowerData == null)  {
				toast(context.getString(R.string.bluetooth_rower_not_found, gatt.getDevice().getAddress()));
				select();
			} else {
				handler.post(new Runnable() {
					@Override
					public void run() {
						callback.onConnected();
					}
				});
			}
		}


		@Override
		public void onCharacteristicRead(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, int status) {
			if (softwareRevision != null && characteristic.getUuid().equals(softwareRevision.getUuid())) {
				rowerVersion = softwareRevision.getStringValue(0);
				trace.onInput(String.format("software-revision %s read", rowerVersion));

				checkControlPoint(gatt);
			} else if (manufacturerName != null && characteristic.getUuid().equals(manufacturerName.getUuid())) {
				rowerManufacturer = manufacturerName.getStringValue(0);
				trace.onInput(String.format("manufacturer-name %s read", rowerManufacturer));

				checkControlPoint(gatt);
			} else if (batteryLevel != null && characteristic.getUuid().equals(batteryLevel.getUuid())) {
				int level = batteryLevel.getIntValue(BluetoothGattCharacteristic.FORMAT_UINT8, 0);

				trace.onInput(String.format("battery level %s read", level));

				onBatteryLevel(level);
			}

			super.onCharacteristicRead(gatt, characteristic, status);
		}

		private void checkControlPoint(BluetoothGatt gatt) {
			if (controlPointChecked) {
				return;
			}
			if (rowerManufacturer == null) {
				return;
			}
			if ("WaterRower".equals(rowerManufacturer) && rowerVersion == null) {
				// wait for the software revision, a 4.x module must not be bonded
				return;
			}

			controlPointChecked = true;

			if ("WaterRower".equals(rowerManufacturer) && Arrays.asList("4.0", "4.1").contains(rowerVersion)) {
				// old 4.x firmware rejects re-bonding of a previously bonded device,
				// so do not write to the control point, as this triggers an unwanted bond
				trace.comment(String.format("skipping control-point due to version %s", rowerVersion));
			} else {
				controlPoint = get(gatt, SERVICE_FITNESS_MACHINE, CHARACTERISTIC_CONTROL_POINT);
				if (controlPoint == null) {
					trace.comment("no control-point - using baseline");
				} else {
					trace.onOutput("control-point requesting control");
					write(connected, controlPoint, OP_CODE_REQUEST_CONTROL);
				}
			}
		}

		private static final int MORE_DATA = 0;
		private static final int AVERAGE_STROKE_RATE = 1;
		private static final int TOTAL_DISTANCE = 2;
		private static final int INSTANTANEOUS_PACE = 3;
		private static final int AVERAGE_PACE = 4;
		private static final int INSTANTANEOUS_POWER = 5;
		private static final int AVERAGE_POWER = 6;
		private static final int RESISTANCE_LEVEL = 7;
		private static final int EXPANDED_ENERGY = 8;
		private static final int HEART_RATE = 9;
		private static final int METABOLIC_EQUIVALENT = 10;
		private static final int ELAPSED_TIME = 11;
		private static final int REMAINING_TIME = 12;

		@Override
		public synchronized void onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic) {
			if (rowerData == null) {
				return;
			}

			if (lowBattery != null && characteristic.getUuid().equals(lowBattery.getUuid())) {
				trace.onInput("low-battery changed");

				// level is not known
				onBatteryLevel(10);

				// prevent further notifications
				lowBattery = null;
			} else if (rowerData != null && characteristic.getUuid().equals(rowerData.getUuid())) {
				trace.onInput(String.format("rower-data changed %s", ByteUtils.toHex(characteristic.getValue())));

				keepAlive.onNotification();
				activityTimeout.onNotification();

				Fields fields = new Fields(characteristic, Fields.UINT16);
				try {
					if (fields.isNotSet(MORE_DATA)) {
						int strokeRate = fields.get(Fields.UINT8) / 2;
						trace.comment(String.format("strokeRate %d", strokeRate));
						measurement.setStrokeRate(strokeRate);

						int strokes = fields.get(Fields.UINT16);
						trace.comment(String.format("strokes %d", strokes));
						measurement.setStrokes(strokes);
					}
					if (fields.isSet(AVERAGE_STROKE_RATE)) {
						int averageStrokeRate = fields.get(Fields.UINT8) / 2;
						trace.comment(String.format("averageStrokeRate %d", averageStrokeRate));
						measurement.setAverageStrokeRate(averageStrokeRate);
					}
					if (fields.isSet(TOTAL_DISTANCE)) {
						int totalDistance = fields.get(Fields.UINT16) +
								(fields.get(Fields.UINT8) << 16);
						trace.comment(String.format("totalDistance %d", totalDistance));
						measurement.setDistance(totalDistance);
					}
					if (fields.isSet(INSTANTANEOUS_PACE)) {
						int instantaneousPace = fields.get(Fields.UINT16);
						trace.comment(String.format("instantaneousPace %d", instantaneousPace));
						if (instantaneousPace == 0) {
							measurement.setSpeed(0);
						} else {
							measurement.setSpeed(500 * 100 / instantaneousPace);
						}
					}
					if (fields.isSet(AVERAGE_PACE)) {
						int averagePace = fields.get(Fields.UINT16);
						trace.comment(String.format("averagePace %d", averagePace));
						measurement.setAveragePace(averagePace);
					}
					if (fields.isSet(INSTANTANEOUS_POWER)) {
						int instantaneousPower = fields.get(Fields.SINT16);
						trace.comment(String.format("instantaneousPower %d", instantaneousPower));
						measurement.setPower(instantaneousPower);
					}
					if (fields.isSet(AVERAGE_POWER)) {
						int averagePower = fields.get(Fields.SINT16);
						trace.comment(String.format("averagePower %d", averagePower));
						measurement.setAveragePower(averagePower);
					}
					if (fields.isSet(RESISTANCE_LEVEL)) {
						int resistance = fields.get(Fields.SINT16);
						trace.comment(String.format("resistance %d", resistance));
						measurement.setResistance(resistance);
					}
					if (fields.isSet(EXPANDED_ENERGY)) {
						int energy = fields.get(Fields.UINT16); // total
						trace.comment(String.format("energy %d", energy));
						measurement.setEnergy(energy);
						fields.skip(Fields.UINT16); // per hour
						fields.skip(Fields.UINT8); // per minute
					}
					if (fields.isSet(HEART_RATE)) {
						int heartRate = fields.get(Fields.UINT8);
						trace.comment(String.format("heartRate %d", heartRate));
						if (heartRate > 0) {
							measurement.setPulse(heartRate);
						}
					}
					if (fields.isSet(METABOLIC_EQUIVALENT)) {
						fields.skip(Fields.UINT8);
					}
					if (fields.isSet(ELAPSED_TIME)) {
						int elapsedTime = fields.get(Fields.UINT16);
						trace.comment(String.format("elapsedTime %d", elapsedTime));
						measurement.setDuration(elapsedTime);
					}
					if (fields.isSet(REMAINING_TIME)) {
						fields.get(Fields.UINT16);
					}
				} catch (Exception ex) {
					trace.comment(String.format("field mismatch at ", fields.offset()));
				}

				notifyMeasurement();
			}
		}

		/**
		 * @see BluetoothRower#CONNECT_TIMEOUT_MILLIS
		 */
		private class ConnectionTimeout implements Runnable {
			@Override
			public void run() {
				if (isCurrent( GattConnection.this) && rowerData == null) {
					trace.comment("connection timeout");

					toast(context.getString(R.string.bluetooth_rower_failed, connected.getDevice().getAddress()));

					select();
				}
			}
		}

		/**
		 * Rowers stop sending instantaneous values when idle. Without this
		 * watchdog the last speed/power/stroke rate would stay on screen forever.
		 */
		private class ActivityTimeout implements Runnable {

			public void onNotification() {
				handler.removeCallbacks(this);
				handler.postDelayed(this, 3000);
			}

			@Override
			public void run() {
				if (isCurrent(GattConnection.this) && rowerData != null) {
					trace.comment("activity timeout");

					measurement.setSpeed(0);
					measurement.setPower(0);
					measurement.setStrokeRate(0);
					measurement.setStrokeRatio(0);

					notifyMeasurement();
				}
			}
		}

		/**
		 * Notifications from the S4 comm module time out every other minute,
		 * thus we re-enabled the notification when no new notification has
		 * been received within a timeout.
		 *
		 * @see #NOTIFICATIONS_TIMEOUT
		 */
		private class KeepAlive implements Runnable {

			/**
			 * Notification was received.
			 */
			public void onNotification() {
				handler.removeCallbacks(this);
				handler.postDelayed(this, NOTIFICATIONS_TIMEOUT);
			}

			/**
			 * Notifications timed out.
			 */
			@Override
			public void run() {
				if (isCurrent(GattConnection.this) && rowerData != null) {
					// re-enable notification
					trace.comment("rower-data reenable notification");
					enableNotification(connected, rowerData);
				}
			}
		}
	}

	private void onBatteryLevel(int level) {
		if (level <= BATTERY_LEVEL_NOTIFICATION_THRESHOLD) {
			NotificationManager notificationManager = (NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);

			Notification.Builder builder = new Notification.Builder(context)
					.setContentText(context.getString(R.string.bluetooth_rower_battery_level, level));

			Coxswain.initNotification(context, builder, "Hardware");

			notificationManager.notify(R.string.bluetooth_rower_battery_level, builder.build());
		} else {
			Log.i(Coxswain.TAG, "bluetooth rower battery level " + level);
		}
	}

}