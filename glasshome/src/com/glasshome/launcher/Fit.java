package com.glasshome.launcher;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Point;
import android.util.DisplayMetrics;
import android.view.WindowManager;

/**
 * Makes the whole theme fit any head-unit screen. Everything was designed on a 1280 x 720 screen at 160 dpi,
 * so the layout is drawn as if the screen were that size and then scaled to the real one:
 * 1024 x 600 -> 0.8, 1280 x 720 -> 1 (no change), 1920 x 720 -> 1 (more room at the sides),
 * 2000 x 1200 -> 1.56. Units that report a wrong dpi (for example 1280 x 720 at 240 dpi) look right too.
 * Text follows the same scale, times the font size picked in Android settings.
 */
final class Fit {
    private Fit() {}

    static final float BASE_W = 1280f, BASE_H = 720f;
    static float scale = 1f;

    /** Works out the scale from the real screen size and puts it into the app's resources. Call before building views. */
    static float apply(Context c) {
        int w, h;
        try {
            Point p = new Point();
            ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealSize(p);
            w = p.x; h = p.y;
        } catch (Throwable t) {
            DisplayMetrics dm = c.getResources().getDisplayMetrics();
            w = dm.widthPixels; h = dm.heightPixels;
        }
        int lw = Math.max(w, h), sh = Math.min(w, h);
        float s = Math.min(lw / BASE_W, sh / BASE_H);
        if (!(s >= 0.4f && s <= 4f)) s = c.getResources().getDisplayMetrics().density;   // a strange screen: keep Android's
        scale = s;
        set(c.getResources(), s);
        try { set(c.getApplicationContext().getResources(), s); } catch (Throwable ignored) {}
        return s;
    }

    private static void set(Resources r, float s) {
        DisplayMetrics dm = r.getDisplayMetrics();
        float font = r.getConfiguration().fontScale;
        if (!(font > 0.5f && font < 3f)) font = 1f;
        dm.density = s;
        dm.scaledDensity = s * font;
        dm.densityDpi = Math.round(160 * s);
    }
}
