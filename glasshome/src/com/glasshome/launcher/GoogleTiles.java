package com.glasshome.launcher;

import android.content.Context;
import android.os.SystemClock;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Google's own map pictures (Map Tiles API, 2D roadmap) with live traffic drawn on the roads, for the nav page's map.
 * Needs a Google Maps Platform key in assets/maps-key.txt (one line). No key, or Google says no: the map simply
 * keeps using OpenStreetMap as before.
 *
 * The key should be restricted in Google Cloud to Android apps: package com.glasshome.launcher + this signing
 * certificate's SHA-1 (sent below with every request), and to the Map Tiles API only.
 */
final class GoogleTiles {
    private static final String PKG = "com.glasshome.launcher";
    private static final String CERT = "67600475" + "76E410A8" + "F2C1AEDE" + "D13130D4" + "32F72B59";

    private static String key;
    private static boolean keyRead;
    private static volatile long downUntil;
    private static final String[] session = new String[2];      // [0] day, [1] night
    private static final long[] expires = new long[2];
    static volatile String copyright = "Map data © Google";
    private static long copyrightAt;

    /** True when Google's map can be used now (a key is there and Google isn't refusing). */
    static boolean usable(Context c) {
        if (!keyRead) {
            keyRead = true;
            try {
                InputStream in = c.getAssets().open("maps-key.txt");
                byte[] b = new byte[256];
                int n = in.read(b);
                in.close();
                String k = n > 0 ? new String(b, 0, n, "UTF-8").trim() : "";
                key = k.length() > 20 ? k : null;
            } catch (Throwable t) { key = null; }
            android.util.Log.i("GlassMap", key != null ? "Google map key found: Google tiles + traffic" : "no Google map key: OpenStreetMap");
        }
        return key != null && SystemClock.elapsedRealtime() > downUntil;
    }

    /** The picture's address for one tile; makes (or renews) the session first. Runs on a background thread. */
    static synchronized String url(int z, int x, int y, boolean night) throws Exception {
        int i = night ? 1 : 0;
        if (session[i] == null || System.currentTimeMillis() / 1000 > expires[i] - 3600) newSession(i);
        return "https://tile.googleapis.com/v1/2dtiles/" + z + "/" + x + "/" + y + "?session=" + session[i] + "&key=" + key;
    }

    static void sign(HttpURLConnection c) {
        c.setRequestProperty("X-Android-Package", PKG);
        c.setRequestProperty("X-Android-Cert", CERT);
    }

    /** A tile request failed with this HTTP code. */
    static synchronized void failed(int code) {
        if (code == 401 || code == 403 || code == 429) {
            downUntil = SystemClock.elapsedRealtime() + 30 * 60_000L;   // key not allowed / over quota: OpenStreetMap for 30 min
            android.util.Log.w("GlassMap", "Google refused the map (" + code + "): using OpenStreetMap for 30 min");
        } else if (code == 400 || code == 404) {
            session[0] = session[1] = null;                              // the session ran out: a new one next time
        }
    }

    private static void newSession(int i) throws Exception {
        JSONObject body = new JSONObject();
        body.put("mapType", "roadmap");
        body.put("language", "en-IN");
        body.put("region", "IN");
        body.put("scale", "scaleFactor2x");                              // bigger road names, readable while driving
        body.put("layerTypes", new org.json.JSONArray().put("layerTraffic"));
        if (i == 1) body.put("styles", new org.json.JSONArray(NIGHT_STYLE));
        HttpURLConnection c = (HttpURLConnection) new URL("https://tile.googleapis.com/v1/createSession?key=" + key).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(10_000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        sign(c);
        OutputStream out = c.getOutputStream();
        out.write(body.toString().getBytes("UTF-8"));
        out.close();
        int code = c.getResponseCode();
        String text = read(code < 400 ? c.getInputStream() : c.getErrorStream());
        if (code != 200) {
            android.util.Log.w("GlassMap", "Google map session refused (" + code + "): " + text);
            failed(code == 400 ? 403 : code);
            throw new java.io.IOException("session " + code);
        }
        JSONObject o = new JSONObject(text);
        session[i] = o.getString("session");
        expires[i] = Long.parseLong(o.optString("expiry", String.valueOf(System.currentTimeMillis() / 1000 + 86_400)));
        android.util.Log.i("GlassMap", "Google map session ready (" + (i == 1 ? "night" : "day") + ")");
    }

    /** Google's copyright line for what's on screen (it must be shown with its map). Every 10 min at most. */
    static void refreshCopyright(final double lat, final double lon, final int z, final boolean night) {
        if (key == null || SystemClock.elapsedRealtime() - copyrightAt < 600_000L) return;
        copyrightAt = SystemClock.elapsedRealtime();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    String s;
                    synchronized (GoogleTiles.class) {
                        int i = night ? 1 : 0;
                        if (session[i] == null) newSession(i);
                        s = session[i];
                    }
                    double d = 0.05;
                    String u = "https://tile.googleapis.com/tile/v1/viewport?session=" + s + "&key=" + key + "&zoom=" + z
                            + "&north=" + (lat + d) + "&south=" + (lat - d) + "&east=" + (lon + d) + "&west=" + (lon - d);
                    HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
                    c.setConnectTimeout(10_000);
                    c.setReadTimeout(10_000);
                    sign(c);
                    if (c.getResponseCode() == 200) {
                        String cr = new JSONObject(read(c.getInputStream())).optString("copyright", "");
                        if (!cr.isEmpty()) copyright = "Map data ©" + (cr.startsWith("©") ? cr.substring(1) : " " + cr);
                    }
                } catch (Throwable ignored) {}
            }
        }).start();
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
        in.close();
        return b.toString("UTF-8");
    }

    /** Night: charcoal like the rest of Glass Home (and the car's dash); traffic colours stay bright on top. */
    private static final String NIGHT_STYLE = "["
            + "{\"elementType\":\"geometry\",\"stylers\":[{\"color\":\"#1d2025\"}]},"
            + "{\"elementType\":\"labels.text.stroke\",\"stylers\":[{\"color\":\"#1d2025\"}]},"
            + "{\"elementType\":\"labels.text.fill\",\"stylers\":[{\"color\":\"#9aa0a8\"}]},"
            + "{\"elementType\":\"labels.icon\",\"stylers\":[{\"visibility\":\"off\"}]},"
            + "{\"featureType\":\"administrative.locality\",\"elementType\":\"labels.text.fill\",\"stylers\":[{\"color\":\"#c9ccd1\"}]},"
            + "{\"featureType\":\"poi\",\"stylers\":[{\"visibility\":\"simplified\"}]},"
            + "{\"featureType\":\"poi.park\",\"elementType\":\"geometry\",\"stylers\":[{\"color\":\"#1f2a24\"}]},"
            + "{\"featureType\":\"landscape.man_made\",\"elementType\":\"geometry\",\"stylers\":[{\"color\":\"#25292f\"}]},"
            + "{\"featureType\":\"road\",\"elementType\":\"geometry\",\"stylers\":[{\"color\":\"#3b4049\"}]},"
            + "{\"featureType\":\"road\",\"elementType\":\"geometry.stroke\",\"stylers\":[{\"color\":\"#15181c\"}]},"
            + "{\"featureType\":\"road\",\"elementType\":\"labels.text.fill\",\"stylers\":[{\"color\":\"#b4bac3\"}]},"
            + "{\"featureType\":\"road.highway\",\"elementType\":\"geometry\",\"stylers\":[{\"color\":\"#565c66\"}]},"
            + "{\"featureType\":\"road.arterial\",\"elementType\":\"geometry\",\"stylers\":[{\"color\":\"#474c55\"}]},"
            + "{\"featureType\":\"transit\",\"stylers\":[{\"visibility\":\"off\"}]},"
            + "{\"featureType\":\"water\",\"elementType\":\"geometry\",\"stylers\":[{\"color\":\"#101820\"}]}"
            + "]";

    private GoogleTiles() {}
}
