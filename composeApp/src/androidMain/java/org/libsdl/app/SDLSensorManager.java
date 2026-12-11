package org.libsdl.app;

import android.hardware.Sensor;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

/**
 * Serializes access to Android sensor registration.
 *
 * SDL uses this helper because some Android versions can throw concurrent
 * modification errors when sensor listeners are registered and removed from
 * different input-device callbacks at the same time.
 */
final class SDLSensorManager {
    private static final SDLSensorManager INSTANCE = new SDLSensorManager();

    private SDLSensorManager() {
    }

    public static void registerListener(
            SensorManager manager,
            SensorEventListener listener,
            Sensor sensor,
            int samplingPeriodUs) {
        INSTANCE.register(manager, listener, sensor, samplingPeriodUs);
    }

    public static void unregisterListener(
            SensorManager manager,
            SensorEventListener listener,
            Sensor sensor) {
        INSTANCE.unregister(manager, listener, sensor);
    }

    private synchronized void register(
            SensorManager manager,
            SensorEventListener listener,
            Sensor sensor,
            int samplingPeriodUs) {
        if (manager != null && listener != null && sensor != null) {
            manager.registerListener(listener, sensor, samplingPeriodUs, null);
        }
    }

    private synchronized void unregister(
            SensorManager manager,
            SensorEventListener listener,
            Sensor sensor) {
        if (manager != null && listener != null && sensor != null) {
            manager.unregisterListener(listener, sensor);
        }
    }
}
