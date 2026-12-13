package com.glasshome.launcher;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;

/**
 * Live Wi-Fi and Bluetooth state, read from Android itself (nothing cached or made up).
 * The Wi-Fi name needs location permission and location switched on (Android 8.1+); without them it is reported as unknown.
 */
final class Connectivity {
    private Connectivity() {}

    static final int OFF = 0, ON = 1, CONNECTED = 2;

    static final class State {
        int wifi = OFF, bt = OFF;
        String ssid, btName;    // null = not known
    }

    /** Bluetooth profiles a head unit uses with a phone: A2DP sink (music), AVRCP controller, hands-free client (calls), plus the phone-side ones. */
    private static final int[] PROFILES = {11, 12, 16, 2, 1};

    @SuppressWarnings("deprecation")
    static State read(Context c) {
        State s = new State();
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null && wm.isWifiEnabled()) {
                s.wifi = ON;
                ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
                NetworkInfo ni = cm == null ? null : cm.getNetworkInfo(ConnectivityManager.TYPE_WIFI);
                if (ni != null && ni.isConnected()) {
                    s.wifi = CONNECTED;
                    WifiInfo wi = wm.getConnectionInfo();
                    String id = wi == null ? null : wi.getSSID();
                    if (id != null && id.length() > 1 && id.startsWith("\"") && id.endsWith("\"")) id = id.substring(1, id.length() - 1);
                    if (id != null && !id.isEmpty() && !"<unknown ssid>".equals(id) && !"0x".equals(id)) s.ssid = id;
                }
            }
        } catch (Exception ignored) {}
        try {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a != null && a.isEnabled()) {
                s.bt = ON;
                for (BluetoothDevice d : a.getBondedDevices()) {
                    if (isConnected(d)) {
                        s.bt = CONNECTED;
                        String n = d.getName();
                        if (n != null && !n.trim().isEmpty()) { s.btName = n.trim(); break; }
                    }
                }
                if (s.bt != CONNECTED) for (int p : PROFILES) {
                    try { if (a.getProfileConnectionState(p) == 2) { s.bt = CONNECTED; break; } } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
        return s;
    }

    /** BluetoothDevice.isConnected() is hidden on Android 8.1, so it is called by reflection. */
    private static boolean isConnected(BluetoothDevice d) {
        try {
            Object r = d.getClass().getMethod("isConnected").invoke(d);
            return r instanceof Boolean && (Boolean) r;
        } catch (Exception e) {
            return false;
        }
    }
}
