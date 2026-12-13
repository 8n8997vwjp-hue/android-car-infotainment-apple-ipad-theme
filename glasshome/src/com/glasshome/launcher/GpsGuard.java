package com.glasshome.launcher;

import android.content.Context;
import android.location.LocationManager;
import android.provider.Settings;

/** Keeps the unit's location (GPS) switched on. Needs WRITE_SECURE_SETTINGS, granted once over adb. */
final class GpsGuard {
    private GpsGuard() {}

    /** Turns location back on if it is off. Returns true if it changed anything. */
    @SuppressWarnings("deprecation")
    static boolean ensureOn(Context c) {
        try {
            LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            if (lm != null && lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) return false;
            Settings.Secure.putInt(c.getContentResolver(), Settings.Secure.LOCATION_MODE,
                    Settings.Secure.LOCATION_MODE_HIGH_ACCURACY);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
