package com.glasshome.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.media.audiofx.Virtualizer;
import android.util.Log;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Glass Home's sound engine: a 10-band equalizer like the Mac's Music app (same presets), a preamp,
 * Bass Boost, Vocal Boost and Surround. Built on Android's own audio effects, so the unit's TW sound
 * settings are never touched; switching it Off releases every effect and the sound is exactly as before.
 *
 * It first tries the whole-system output (session 0: every app at once). If the unit refuses that,
 * it falls back to the music apps that announce their audio session (Spotify, Poweramp, VLC…).
 */
final class AudioFx {
    private static final String TAG = "GlassFx";
    static final int[] FREQ = {32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    static final String[] FREQ_LABEL = {"32", "64", "125", "250", "500", "1K", "2K", "4K", "8K", "16K"};
    static final float MAX_DB = 12f;

    // the Mac Music app's presets (dB per band, 32 Hz … 16 kHz)
    static final String[] PRESET_NAMES = {"Flat", "Bass Booster", "Vocal Booster", "Treble Booster", "Bass Reducer", "Treble Reducer",
            "Acoustic", "Classical", "Dance", "Deep", "Electronic", "Hip-Hop", "Jazz", "Latin", "Loudness", "Lounge",
            "Piano", "Pop", "R&B", "Rock", "Small Speakers", "Spoken Word"};
    static final float[][] PRESETS = {
            {0, 0, 0, 0, 0, 0, 0, 0, 0, 0},
            {5.5f, 4.35f, 3.5f, 2.5f, 1.25f, 0, 0, 0, 0, 0},
            {-1.5f, -3, -3, 1.5f, 3.75f, 3.75f, 3, 1.5f, 0, -1.5f},
            {0, 0, 0, 0, 0, 1.25f, 2.5f, 3.5f, 4.25f, 5.5f},
            {-5.5f, -4.35f, -3.5f, -2.5f, -1.25f, 0, 0, 0, 0, 0},
            {0, 0, 0, 0, 0, -1.25f, -2.5f, -3.5f, -4.25f, -5.5f},
            {5, 4.9f, 3.95f, 1.05f, 2.15f, 1.75f, 3.5f, 4.1f, 3.55f, 2.15f},
            {4.75f, 3.75f, 3, 2.5f, -1.75f, -1.75f, 0, 2.25f, 3.25f, 3.75f},
            {3.57f, 6.55f, 5, 0, 1.92f, 3.65f, 5.15f, 4.54f, 3.59f, 0},
            {4.95f, 3.55f, 1.75f, 1, 2.85f, 2.5f, 1.45f, -2.15f, -3.55f, -4.6f},
            {4.25f, 3.8f, 1.2f, 0, -2.15f, 2.25f, 0.85f, 1.25f, 3.95f, 4.8f},
            {5, 4.25f, 1.5f, 3, -1, -1, 1.5f, -0.5f, 2, 3},
            {4, 3, 1.5f, 2.25f, -1.5f, -1.5f, 0, 1.5f, 3, 3.75f},
            {4.5f, 3, 0, 0, -1.5f, -1.5f, -1.5f, 0, 3, 4.5f},
            {6, 4, 0, 0, -2, 0, -1, -5, 5, 1},
            {-3, -1.5f, -0.5f, 1.5f, 4, 2.5f, 0, -1.5f, 2, 1},
            {3, 2, 0, 2.5f, 3, 1.5f, 3.5f, 4.5f, 3, 3.5f},
            {-1.5f, -1, 0, 2, 4, 4, 2, 0, -1, -1.5f},
            {2.62f, 6.92f, 5.65f, 1.33f, -2.19f, -1.5f, 2.32f, 2.65f, 3, 3.75f},
            {5, 4, 3, 1.5f, -0.5f, -1, 0.5f, 2.5f, 3.5f, 4.5f},
            {5.5f, 4.25f, 3.5f, 2.5f, 1.25f, 0, -1.25f, -2.5f, -3.5f, -4.25f},
            {-3.46f, -0.47f, 0, 0.69f, 3.46f, 4.61f, 4.84f, 4.28f, 2.54f, 0},
    };
    static final int MANUAL = -1;
    // Vocal Boost lifts the voice range (about 1–4 kHz) and trims rumble
    private static final float[] VOCAL_SHAPE = {-0.3f, -0.25f, -0.1f, 0.1f, 0.45f, 0.85f, 1f, 0.7f, 0.2f, 0};

    // ------------------------------------------------------------ settings

    static boolean on;
    static int preset;
    static final float[] bands = new float[10];
    static float preamp;              // dB, -12 … +12
    static float bass, vocal, surround;   // 0 … 1
    private static boolean loaded;
    private static Context app;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("eq", Context.MODE_PRIVATE); }

    static void load(Context c) {
        if (loaded) return;
        loaded = true;
        app = c.getApplicationContext();
        SharedPreferences p = prefs(c);
        on = p.getBoolean("on", false);
        preset = p.getInt("preset", 0);
        String[] b = p.getString("bands", "").split(",");
        for (int i = 0; i < 10; i++) {
            try { bands[i] = b.length == 10 ? Float.parseFloat(b[i]) : 0f; } catch (Exception e) { bands[i] = 0f; }
        }
        preamp = p.getFloat("preamp", 0f);
        bass = p.getFloat("bass", 0f);
        vocal = p.getFloat("vocal", 0f);
        surround = p.getFloat("surround", 0f);
    }

    static void save() {
        if (app == null) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) { if (i > 0) sb.append(','); sb.append(bands[i]); }
        prefs(app).edit().putBoolean("on", on).putInt("preset", preset).putString("bands", sb.toString())
                .putFloat("preamp", preamp).putFloat("bass", bass).putFloat("vocal", vocal).putFloat("surround", surround).apply();
    }

    static void usePreset(int i) {
        preset = i;
        System.arraycopy(PRESETS[i], 0, bands, 0, 10);
    }

    static String presetName() { return preset >= 0 && preset < PRESET_NAMES.length ? PRESET_NAMES[preset] : "Manual"; }

    // ------------------------------------------------------------ the effects

    private static final class Fx {
        Equalizer eq;
        BassBoost bb;
        Virtualizer vz;
        LoudnessEnhancer le;
        void release() {
            for (AudioEffect e : new AudioEffect[]{eq, bb, vz, le}) if (e != null) try { e.setEnabled(false); e.release(); } catch (Throwable ignored) {}
            eq = null; bb = null; vz = null; le = null;
        }
    }

    private static final Map<Integer, Fx> live = new LinkedHashMap<>();
    private static final Map<Integer, String> sessions = new LinkedHashMap<>();   // announced by music apps
    private static boolean globalOk, globalTried;

    /** Called once at start (and after the app restarts): bring the saved sound back. */
    static void init(Context c) {
        load(c);
        if (on) apply();
    }

    /** A music app opened its audio session (Spotify etc. announce this). */
    static void open(Context c, int session, String pkg) {
        load(c);
        if (session <= 0) return;
        sessions.put(session, pkg == null ? "" : pkg);
        if (on) apply();
    }

    static void close(int session) {
        sessions.remove(session);
        Fx f = live.remove(session);
        if (f != null) f.release();
    }

    static void setOn(boolean v) { on = v; apply(); save(); }

    /** Push the current settings to every live effect (cheap: safe to call while a finger drags a slider). */
    static void apply() {
        if (!on) { releaseAll(); return; }
        if (!globalTried) {
            globalTried = true;
            globalOk = make(0) != null;
        }
        if (globalOk) {
            // the whole output already gets it; per-app copies would double it
            for (Integer s : new java.util.ArrayList<>(live.keySet())) if (s != 0) { live.remove(s).release(); }
        } else {
            for (Integer s : sessions.keySet()) if (!live.containsKey(s)) make(s);
        }
        for (Fx f : live.values()) push(f);
    }

    private static void releaseAll() {
        for (Fx f : live.values()) f.release();
        live.clear();
        globalTried = false;
        globalOk = false;
    }

    private static Fx make(int session) {
        Fx f = new Fx();
        try {
            f.eq = new Equalizer(1000, session);
        } catch (Throwable t) {
            Log.w(TAG, "equalizer refused on session " + session + ": " + t);
            return null;
        }
        try { f.bb = new BassBoost(1000, session); } catch (Throwable t) { f.bb = null; }
        try { f.vz = new Virtualizer(1000, session); } catch (Throwable t) { f.vz = null; }
        try { f.le = new LoudnessEnhancer(session); } catch (Throwable t) { f.le = null; }
        live.put(session, f);
        return f;
    }

    /** Gain (dB) the user's curve asks for at frequency f, read off the 10 sliders on a log scale. */
    static float curveAt(float f) {
        float[] g = target();
        if (f <= FREQ[0]) return g[0];
        if (f >= FREQ[9]) return g[9];
        double lf = Math.log(f);
        for (int i = 0; i < 9; i++) {
            if (f <= FREQ[i + 1]) {
                double t = (lf - Math.log(FREQ[i])) / (Math.log(FREQ[i + 1]) - Math.log(FREQ[i]));
                return (float) (g[i] + (g[i + 1] - g[i]) * t);
            }
        }
        return g[9];
    }

    /** The 10 bands with Vocal Boost and a negative preamp folded in. */
    static float[] target() {
        float[] g = new float[10];
        for (int i = 0; i < 10; i++) g[i] = bands[i] + vocal * 6f * VOCAL_SHAPE[i] + Math.min(0f, preamp);
        return g;
    }

    private static void push(Fx f) {
        try {
            Equalizer eq = f.eq;
            if (eq != null) {
                short[] range = eq.getBandLevelRange();
                short n = eq.getNumberOfBands();
                for (short b = 0; b < n; b++) {
                    float hz = eq.getCenterFreq(b) / 1000f;
                    int mb = Math.round(curveAt(hz) * 100f);
                    mb = Math.max(range[0], Math.min(range[1], mb));
                    eq.setBandLevel(b, (short) mb);
                }
                if (!eq.getEnabled()) eq.setEnabled(true);
            }
        } catch (Throwable t) { Log.w(TAG, "eq", t); }
        try {
            if (f.bb != null) {
                if (f.bb.getStrengthSupported()) f.bb.setStrength((short) Math.round(bass * 1000));
                f.bb.setEnabled(bass > 0.01f);
            }
        } catch (Throwable t) { Log.w(TAG, "bass", t); }
        try {
            if (f.vz != null) {
                if (f.vz.getStrengthSupported()) f.vz.setStrength((short) Math.round(surround * 1000));
                f.vz.setEnabled(surround > 0.01f);
            }
        } catch (Throwable t) { Log.w(TAG, "surround", t); }
        try {
            if (f.le != null) {
                f.le.setTargetGain(Math.round(Math.max(0f, preamp) * 100f));
                f.le.setEnabled(preamp > 0.05f);
            }
        } catch (Throwable t) { Log.w(TAG, "loudness", t); }
    }

    /** One line for the sheet: is it really working, and where. */
    static String status(Context c) {
        if (!on) return "Off · the unit plays its normal sound";
        if (globalOk) return "On · all apps";
        if (!live.isEmpty()) {
            StringBuilder sb = new StringBuilder("On · ");
            boolean first = true;
            for (Integer s : live.keySet()) {
                String pkg = sessions.get(s);
                String name = pkg;
                try { name = String.valueOf(c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(pkg, 0))); } catch (Throwable ignored) {}
                if (!first) sb.append(", ");
                sb.append(name == null || name.isEmpty() ? "music app" : name);
                first = false;
            }
            return sb.toString();
        }
        return "On · start music in Spotify or another player to hear it";
    }

    private AudioFx() {}
}
