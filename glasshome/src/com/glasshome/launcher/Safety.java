package com.glasshome.launcher;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Process;

/**
 * Knows when the reverse camera is on, so Glass Home never covers it.
 * The unit shows the camera as an app screen (com.tw.reverse) and keeps the system flag sys.reverse.exit at 1
 * while it is closed. Both are checked; if neither can be read, callers treat it as "maybe reversing".
 */
final class Safety {
    private Safety() {}

    static final String REVERSE = "com.tw.reverse";
    private static long seenUpTo;
    private static String foreground;

    /** true = camera on, false = camera off, null = can't tell. */
    static Boolean reversing(Context c) {
        String p = prop("sys.reverse.exit");
        if ("0".equals(p)) return true;
        String fg = foreground(c);
        if (fg != null && fg.startsWith(REVERSE)) return true;
        if ("1".equals(p) || fg != null) return false;
        return null;
    }

    /** Safe to show something on top of other apps / bring Glass Home to the front. */
    static boolean clear(Context c) {
        Boolean r = reversing(c);
        return r != null && !r;
    }

    private static String prop(String key) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Object v = sp.getMethod("get", String.class).invoke(null, key);
            return v == null ? null : v.toString().trim();
        } catch (Throwable t) {
            return null;
        }
    }

    /** The app last seen in front by clear() (no new query). */
    static String lastForeground() { return foreground; }

    /** Last app that came to the front (needs usage access, which install-test.sh grants). */
    private static String foreground(Context c) {
        try {
            AppOpsManager ops = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            if (ops == null || ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName())
                    != AppOpsManager.MODE_ALLOWED) return null;
            UsageStatsManager u = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            if (u == null) return null;
            long now = System.currentTimeMillis();
            long from = seenUpTo == 0 ? now - 6 * 3600_000L : seenUpTo - 2000;
            UsageEvents ev = u.queryEvents(from, now + 1000);
            UsageEvents.Event e = new UsageEvents.Event();
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                if (e.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) foreground = e.getPackageName();
            }
            seenUpTo = now;
            return foreground;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * The app in front now and the one before it (package, activity), from the last minute of app switches.
     * Null when usage access is missing.
     */
    static String[][] frontAndBefore(Context c) {
        try {
            UsageStatsManager u = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            if (u == null) return null;
            long now = System.currentTimeMillis();
            UsageEvents ev = u.queryEvents(now - 10 * 60_000L, now + 1000);
            UsageEvents.Event e = new UsageEvents.Event();
            String[] top = null, before = null;
            long topAt = 0;
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                if (e.getEventType() != UsageEvents.Event.MOVE_TO_FOREGROUND) continue;
                String[] x = {e.getPackageName(), e.getClassName(), String.valueOf(e.getTimeStamp())};
                if (top != null && !top[0].equals(x[0])) before = top;
                top = x;
            }
            return top == null ? null : new String[][]{top, before};
        } catch (Throwable t) {
            return null;
        }
    }
}
