package com.glasshome.launcher;

import android.content.Context;
import android.os.SystemClock;

import java.io.InputStream;

/**
 * Live traffic for the nav page's map, free: TomTom's traffic-flow pictures (free key, no card; 50,000 tiles a day
 * free, more are refused, never billed). Only roads that are slower than normal are drawn -- orange, red, dark red --
 * on top of the map and the blue route, so a jam on your way shows right on it. Key: assets/traffic-key.txt.
 */
final class Traffic {
    private static String key;
    private static boolean keyRead;
    private static volatile long downUntil;
    private static int fails;

    static boolean usable(Context c) {
        if (!keyRead) {
            keyRead = true;
            try {
                InputStream in = c.getAssets().open("traffic-key.txt");
                byte[] b = new byte[256];
                int n = in.read(b);
                in.close();
                String k = n > 0 ? new String(b, 0, n, "UTF-8").trim() : "";
                key = k.length() >= 20 ? k : null;
            } catch (Throwable t) { key = null; }
            android.util.Log.i("GlassMap", key != null ? "traffic key found: live traffic on" : "no traffic key: no traffic layer");
        }
        return key != null && SystemClock.elapsedRealtime() > downUntil;
    }

    /** relative-delay: draws only the stretches with a delay (free-flowing roads stay clear, the blue route stays blue). */
    static String url(int z, int x, int y) {
        return "https://api.tomtom.com/traffic/map/4/tile/flow/relative-delay/" + z + "/" + x + "/" + y
                + ".png?key=" + key + "&thickness=" + (z >= 15 ? 9 : 6) + "&tileSize=256";
    }

    static synchronized void failed(int code) {
        if (code == 403 || code == 401 || code == 429) {
            downUntil = SystemClock.elapsedRealtime() + 30 * 60_000L;     // key refused / today's free tiles used up
            android.util.Log.w("GlassMap", "traffic refused (" + code + "): off for 30 min");
        } else if (++fails % 5 == 0) {
            downUntil = SystemClock.elapsedRealtime() + 60_000L;          // offline: try again in a minute
        }
    }

    private Traffic() {}
}
