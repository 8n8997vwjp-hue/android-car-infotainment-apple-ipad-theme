package com.glasshome.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import java.util.WeakHashMap;

/**
 * Appearance (Light / Dark / Automatic) for the whole app: saved choice, sunrise / sunset maths, colour tokens,
 * and {@link #apply} which recolours an existing view tree in place, so nothing has to be rebuilt or restarted.
 *
 * The look stays iPadOS clear glass with white text in both modes; Dark smokes the glass and the wallpaper.
 */
final class Theme {
    private Theme() {}

    static final int LIGHT = 0, DARK = 1, AUTO = 2, DUSK = 3;
    static int palette = DARK;
    static final long HALF_HOUR = 30L*60000;
    static final int SRC_SUN = 0, SRC_SCHEDULE = 1;

    interface Listener { void onTheme(boolean dark); }
    static Listener listener;

    static int mode = AUTO, source = SRC_SUN;
    static int darkStart = 19 * 60, lightStart = 6 * 60;     // minutes after midnight
    /** Manual toggle while in Automatic: {@link #overrideDark} holds until this time (the next sunrise / sunset). */
    static long overrideUntil;
    static boolean overrideDark;
    static double lat = Double.NaN, lon = Double.NaN;
    static boolean dark;

    private static SharedPreferences prefs;

    static void init(Context c) {
        if (prefs != null) return;
        prefs = c.getApplicationContext().getSharedPreferences("appearance", Context.MODE_PRIVATE);
        mode = prefs.getInt("mode", AUTO);
        source = prefs.getInt("source", SRC_SUN);
        darkStart = prefs.getInt("darkStart", 19 * 60);
        lightStart = prefs.getInt("lightStart", 6 * 60);
        overrideUntil = prefs.getLong("overrideUntil", 0);
        overrideDark = prefs.getBoolean("overrideDark", false);
        if (prefs.contains("lat")) { lat = prefs.getFloat("lat", 0); lon = prefs.getFloat("lon", 0); }
        palette = resolve(System.currentTimeMillis());
        dark = palette != LIGHT;
    }

    private static void save() {
        SharedPreferences.Editor e = prefs.edit().putInt("mode", mode).putInt("source", source)
                .putInt("darkStart", darkStart).putInt("lightStart", lightStart)
                .putLong("overrideUntil", overrideUntil).putBoolean("overrideDark", overrideDark);
        if (!Double.isNaN(lat)) e.putFloat("lat", (float) lat).putFloat("lon", (float) lon);
        e.apply();
    }

    // ------------------------------------------------------------ choices

    static void setMode(int m) { mode = m; overrideUntil = 0; save(); refresh(); }
    static void setSource(int s) { source = s; save(); refresh(); }
    static void setSchedule(int darkMin, int lightMin) {
        darkStart = ((darkMin % 1440) + 1440) % 1440;
        lightStart = ((lightMin % 1440) + 1440) % 1440;
        save();
        refresh();
    }

    static void toggle() {
        setMode(mode == AUTO ? LIGHT : mode == LIGHT ? DUSK : mode == DUSK ? DARK : AUTO);
    }

    static String label(int m) {
        return m==LIGHT?"День":m==DUSK?"Сумерки":m==DARK?"Ночь":"Авто";
    }

    static boolean overriding() { return mode == AUTO && overrideUntil > System.currentTimeMillis(); }

    /** Location for sunrise / sunset; only stored again after a real move (about 50 km), so GPS jitter costs nothing. */
    static void setLocation(double la, double lo) {
        if (!Double.isNaN(lat) && Math.abs(la - lat) < 0.5 && Math.abs(lo - lon) < 0.5) return;
        lat = la;
        lon = lo;
        save();
        refresh();
    }

    /** Re-evaluates the appearance (called on resume, every minute tick, time / date / time-zone changes). */
    static void refresh() {
        if (prefs == null) return;
        long now = System.currentTimeMillis();
        if (overrideUntil != 0 && overrideUntil <= now) { overrideUntil = 0; save(); }
        int next = resolve(now);
        if(next != palette) {
            palette = next;
            dark = next != LIGHT;
            if(listener != null) listener.onTheme(dark);
        }
    }

    static int resolve(long now) {
        if(mode != AUTO) return mode;
        if(overrideUntil > now) return overrideDark ? DARK : LIGHT;
        int result = DARK;
        for(long[] event : events(now)) {
            long delta = now-event[0];
            if(delta >= -HALF_HOUR && delta < HALF_HOUR) return DUSK;
            if(delta>=0) result = event[1]==1 ? DARK : LIGHT;
        }
        return result;
    }

    // ------------------------------------------------------------ automatic: sunset to sunrise, or the schedule

    static boolean usingSun() { return source == SRC_SUN && !Double.isNaN(lat); }

    /** Darkness changes around {@code now}: {time, 1 = dark starts / 0 = light starts}, sorted. */
    private static List<long[]> events(long now) {
        List<long[]> ev = new ArrayList<>();
        Calendar day = Calendar.getInstance();
        day.setTimeInMillis(now);
        day.add(Calendar.DAY_OF_YEAR, -1);
        for (int i = 0; i < 3; i++) {
            long rise = -1, set = -1;
            if (usingSun()) {
                rise = sunEvent(day, true);
                set = sunEvent(day, false);
            }
            if (rise < 0 || set < 0) {      // no location, or polar day / night: use the schedule
                Calendar c = (Calendar) day.clone();
                c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
                rise = c.getTimeInMillis() + lightStart * 60000L;
                set = c.getTimeInMillis() + darkStart * 60000L;
            }
            ev.add(new long[]{rise, 0});
            ev.add(new long[]{set, 1});
            day.add(Calendar.DAY_OF_YEAR, 1);
        }
        java.util.Collections.sort(ev, new java.util.Comparator<long[]>() {
            @Override public int compare(long[] a, long[] b) { return Long.compare(a[0], b[0]); }
        });
        return ev;
    }

    static boolean autoDark(long now) {
        boolean d = false;
        for (long[] e : events(now)) if (e[0] <= now) d = e[1] == 1;
        return d;
    }

    static long nextAutoChange(long now) {
        for (long[] e : events(now)) {
            if(e[0]-HALF_HOUR>now)return e[0]-HALF_HOUR;
            if(e[0]+HALF_HOUR>now)return e[0]+HALF_HOUR;
        }
        return now + 12 * 3600000L;
    }

    /** Today's {sunrise, sunset} in millis, or null without a location. */
    static long[] todaySun() {
        if (Double.isNaN(lat)) return null;
        Calendar d = Calendar.getInstance();
        long r = sunEvent(d, true), s = sunEvent(d, false);
        return r < 0 || s < 0 ? null : new long[]{r, s};
    }

    /** Sunrise / sunset (official zenith 90.833°) for the local date in {@code day}; -1 if the sun doesn't rise / set. */
    private static long sunEvent(Calendar day, boolean rising) {
        int n = day.get(Calendar.DAY_OF_YEAR);
        double lngHour = lon / 15.0;
        double t = n + ((rising ? 6 : 18) - lngHour) / 24.0;
        double m = 0.9856 * t - 3.289;
        double l = norm(m + 1.916 * sin(m) + 0.020 * sin(2 * m) + 282.634, 360);
        double ra = norm(Math.toDegrees(Math.atan(0.91764 * Math.tan(Math.toRadians(l)))), 360);
        ra = (ra + Math.floor(l / 90) * 90 - Math.floor(ra / 90) * 90) / 15.0;
        double sinDec = 0.39782 * sin(l), cosDec = Math.cos(Math.asin(sinDec));
        double cosH = (Math.cos(Math.toRadians(90.833)) - sinDec * sin(lat)) / (cosDec * Math.cos(Math.toRadians(lat)));
        if (cosH > 1 || cosH < -1) return -1;
        double h = (rising ? 360 - Math.toDegrees(Math.acos(cosH)) : Math.toDegrees(Math.acos(cosH))) / 15.0;
        double ut = norm(h + ra - 0.06571 * t - 6.622 - lngHour, 24);
        Calendar u = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        u.clear();
        u.set(day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH), 0, 0, 0);
        long midnight = u.getTimeInMillis();
        long noon = midnight + (long) ((12 - lngHour) * 3600000L);          // local solar noon of that date, in UTC
        long at = midnight + (long) (ut * 3600000L);
        while (at < noon - 12 * 3600000L) at += 24 * 3600000L;
        while (at > noon + 12 * 3600000L) at -= 24 * 3600000L;
        return at;
    }

    private static double sin(double deg) { return Math.sin(Math.toRadians(deg)); }
    private static double norm(double v, double r) { v %= r; return v < 0 ? v + r : v; }

    // ------------------------------------------------------------ design tokens (iOS system colours)

    // Light = the original iPadOS-style clear glass with white text; Dark = the same glass, smoked.
    static int text()        { return 0xFFFFFFFF; }
    static int text2()       { return 0xB3FFFFFF; }
    static int accent()      { return 0xFF0A84FF; }
    static int card()        { return dark ? 0x8C1C1C1E : 0x2EFFFFFF; }
    static int cardRaised()  { return dark ? 0x40FFFFFF : 0x4DFFFFFF; }
    static int edge()        { return dark ? 0x1FFFFFFF : 0x33FFFFFF; }
    static int edgeTop()     { return dark ? 0x33FFFFFF : 0x66FFFFFF; }
    static int fill()        { return dark ? 0x26FFFFFF : 0x33FFFFFF; }
    static int track()       { return 0x40FFFFFF; }
    /** Darkening laid over the wallpaper. */
    static int wallDim()     { return dark ? 0x8C000000 : 0x00000000; }
    /** Glyph colour on the white play button / volume fill. */
    static int onText()      { return 0xFF1C1C1E; }
    /** Full-screen page tint: the page's own original tint in Light, deeper in Dark. */
    static int page(int original) { return dark ? 0xC0000000 : original; }

    // ------------------------------------------------------------ recolouring the view tree

    private static final WeakHashMap<View, Integer> PAGES = new WeakHashMap<>();

    /** Marks a full-screen page; its tint follows the appearance (the current tint is kept as the Light one). */
    static void markPage(View v) {
        Drawable bg = v.getBackground();
        PAGES.put(v, bg instanceof ColorDrawable ? ((ColorDrawable) bg).getColor() : 0x26000000);
    }

    /**
     * Recolours {@code v} and its children to the current appearance. Cheap enough to run on every layout pass,
     * which also catches rows that lists add later. {@code force} also redraws custom-drawn views.
     */
    static void apply(View v, boolean onCard, boolean force) {
        Drawable bg = v.getBackground();
        if (PAGES.containsKey(v)) {
            onCard = true;
            int want = page(PAGES.get(v));
            if (!(bg instanceof ColorDrawable) || ((ColorDrawable) bg).getColor() != want) v.setBackgroundColor(want);
        } else if (bg instanceof Ui.Glass) {
            onCard = true;
            if (force) bg.invalidateSelf();
        }
        if (onCard && v instanceof TextView) {
            TextView t = (TextView) v;
            int c = t.getCurrentTextColor(), m = map(c);
            if (m != c) t.setTextColor(m);
            if (t instanceof EditText) t.setHintTextColor(text2());
        } else if (onCard && v instanceof Ui.GlyphView) {
            Ui.GlyphView g = (Ui.GlyphView) v;
            int m = map(g.color);
            if (m != g.color) { g.color = m; g.invalidate(); }
        }
        if (force) v.invalidate();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) apply(g.getChildAt(i), onCard, force);
        }
    }

    /** White / near-white → primary text; translucent white or either grey → secondary; real colours stay. */
    private static int map(int c) {
        return c;
    }
}
