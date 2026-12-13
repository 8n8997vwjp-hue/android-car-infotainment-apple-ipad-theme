package com.glasshome.walls;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Every wallpaper the app knows: the built-in colour themes, the ones you made with "Create" (kept as colours,
 * drawn at any size), and your own photos (kept as JPEGs in the app's folder). Pictures are drawn on demand,
 * in the size asked for: a small thumbnail for the grid, the full screen for preview / set / share.
 */
final class Walls {
    private Walls() {}

    static final class Wall {
        final String id, name;
        final int top, bottom;
        final float[][] glows;      // x, y, radius (fractions of the width / height)
        final int[] colors;
        final boolean ripples;
        final File photo;           // your own picture, or null
        WallArt.Spec spec;          // drawn by WallArt (the collection, and the ones you create)

        Wall(String id, String name, int top, int bottom, float[][] glows, int[] colors, boolean ripples, File photo) {
            this.id = id; this.name = name; this.top = top; this.bottom = bottom;
            this.glows = glows; this.colors = colors; this.ripples = ripples; this.photo = photo;
        }

        Wall(String id, WallArt.Spec spec) { this(id, spec.name, 0, 0, null, null, false, null); this.spec = spec; }

        boolean mine() { return id.startsWith("mine:") || id.startsWith("photo:"); }
    }

    private static Wall w(String name, int top, int bottom, float[][] g, int... c) {
        return new Wall("builtin:" + name, name, top, bottom, g, c, true, null);
    }

    /** The collection: ten different styles (mesh, waves, hills, dunes, bokeh, stars, low-poly, silk, rings, sunset). */
    static List<Wall> builtIn() {
        List<Wall> l = new ArrayList<>();
        for (WallArt.Spec sp : WallArt.ALL) l.add(new Wall("builtin:" + sp.name, sp));
        return l;
    }

    /** Pictures that come with the app (assets/picks), copied out once so they draw like your own photos. */
    static List<Wall> picks(Context c) {
        List<Wall> l = new ArrayList<>();
        try {
            String[] names = c.getAssets().list("picks");
            if (names == null) return l;
            java.util.Arrays.sort(names);
            File dir = new File(c.getFilesDir(), "picks");
            dir.mkdirs();
            for (String n : names) {
                if (!n.endsWith(".jpg")) continue;
                File f = new File(dir, n);
                if (!f.exists()) {
                    try (InputStream in = c.getAssets().open("picks/" + n); OutputStream out = new FileOutputStream(f)) {
                        byte[] buf = new byte[64 * 1024];
                        int k;
                        while ((k = in.read(buf)) > 0) out.write(buf, 0, k);
                    }
                }
                StringBuilder name = new StringBuilder();
                for (String part : n.substring(0, n.length() - 4).split("-")) {
                    if (part.isEmpty()) continue;
                    if (name.length() > 0) name.append(' ');
                    name.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
                }
                l.add(new Wall("pick:" + n, name.toString(), 0, 0, null, null, false, f));
            }
        } catch (Exception e) {
            android.util.Log.w("GlassWalls", "picks", e);
        }
        return l;
    }

    // ------------------------------------------------------------ yours: made with "Create", or your photos

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("walls", 0); }

    static File photoDir(Context c) { File d = new File(c.getFilesDir(), "photos"); d.mkdirs(); return d; }

    /** "mine" entries are stored as id|name|base|glow1|glow2[|style], one per line. */
    static List<Wall> mine(Context c) {
        List<Wall> l = new ArrayList<>();
        for (String line : prefs(c).getString("made", "").split("\n")) {
            String[] f = line.split("\\|");
            if (f.length < 5) continue;
            try {
                int kind = f.length > 5 ? Integer.parseInt(f[5]) : WallArt.MESH;
                l.add(made(f[0], f[1], kind, (int) Long.parseLong(f[2], 16), (int) Long.parseLong(f[3], 16), (int) Long.parseLong(f[4], 16)));
            }
            catch (Exception ignored) {}
        }
        // pictures you copied into GlassHome/Wallpapers (pen drive, phone, file manager)
        File[] put = new File(android.os.Environment.getExternalStorageDirectory(), "GlassHome/Wallpapers").listFiles();
        if (put != null) {
            java.util.Arrays.sort(put);
            for (File f : put) {
                String n = f.getName().toLowerCase(java.util.Locale.ROOT);
                if (f.isFile() && !n.startsWith(".") && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp")))
                    l.add(new Wall("folder:" + f.getName(), f.getName().replaceAll("\\.[^.]+$", ""), 0, 0, null, null, false, f));
            }
        }
        File[] photos = photoDir(c).listFiles();
        if (photos != null) {
            java.util.Arrays.sort(photos, new java.util.Comparator<File>() {
                @Override public int compare(File a, File b) { return Long.compare(b.lastModified(), a.lastModified()); }
            });
            int n = 1;
            for (File f : photos) if (f.getName().endsWith(".jpg"))
                l.add(new Wall("photo:" + f.getName(), "Photo " + (n++), 0, 0, null, null, false, f));
        }
        return l;
    }

    /** Styles offered in "Create", with your three colours. */
    static final int[] CREATE_KINDS = {WallArt.MESH, WallArt.WAVES, WallArt.SILK, WallArt.RINGS, WallArt.POLY, WallArt.BOKEH};
    static final String[] CREATE_NAMES = {"Mesh", "Waves", "Silk", "Rings", "Low Poly", "Bokeh"};

    /** A wallpaper in one of the styles, from the three colours you pick: a base and two highlights. */
    static Wall made(String id, String name, int kind, int base, int g1, int g2) {
        int dark = mix(base, 0xFF000000, 0.75f), deep = mix(base, 0xFF000000, 0.45f), mid = mix(g1, g2, 0.5f);
        int[] c;
        switch (kind) {
            case WallArt.WAVES: c = new int[]{deep, dark, mix(base, g1, 0.35f), g1, mid, g2}; break;
            case WallArt.SILK: c = new int[]{dark, g1, g2, mix(g1, base, 0.4f), mid}; break;
            case WallArt.RINGS: c = new int[]{dark, g1, g2}; break;
            case WallArt.POLY: c = new int[]{g1, g2, base, dark}; break;
            case WallArt.BOKEH: c = new int[]{dark, deep, g1, g2, mid, 0xFFFFF1D6}; break;
            default: kind = WallArt.MESH; c = new int[]{dark, g1, g2, mid, base};
        }
        return new Wall(id, new WallArt.Spec(name, kind, id.hashCode(), c));
    }

    static String saveMade(Context c, int kind, int base, int glow1, int glow2) {
        String id = "mine:" + System.currentTimeMillis();
        int n = 1;
        for (Wall x : mine(c)) if (x.id.startsWith("mine:")) n++;
        String line = id + "|My Wallpaper " + n + "|" + Integer.toHexString(base) + "|" + Integer.toHexString(glow1) + "|" + Integer.toHexString(glow2) + "|" + kind;
        String old = prefs(c).getString("made", "");
        prefs(c).edit().putString("made", old.isEmpty() ? line : old + "\n" + line).apply();
        return id;
    }

    static void delete(Context c, Wall w) {
        if (w.photo != null) { w.photo.delete(); return; }
        StringBuilder b = new StringBuilder();
        for (String line : prefs(c).getString("made", "").split("\n")) {
            if (line.isEmpty() || line.startsWith(w.id + "|")) continue;
            if (b.length() > 0) b.append('\n');
            b.append(line);
        }
        prefs(c).edit().putString("made", b.toString()).apply();
    }

    /** Copies a picture you chose into the app (at most ~1920 px wide), so it stays even if the original is moved. */
    static File importPhoto(Context c, android.net.Uri uri) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, o); }
        if (o.outWidth <= 0) throw new IllegalArgumentException("not a picture");
        int sample = 1;
        while (o.outWidth / (sample * 2) >= 1920) sample *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        Bitmap b;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) { b = BitmapFactory.decodeStream(in, null, d); }
        if (b == null) throw new IllegalArgumentException("not a picture");
        File f = new File(photoDir(c), System.currentTimeMillis() + ".jpg");
        save(b, f);
        b.recycle();
        return f;
    }

    static void save(Bitmap b, File f) throws Exception {
        File dir = f.getParentFile();
        if (dir != null) dir.mkdirs();
        File tmp = new File(f.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) { b.compress(Bitmap.CompressFormat.JPEG, 92, out); }
        if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) throw new java.io.IOException("can't write " + f); }
    }

    // ------------------------------------------------------------ drawing

    /** The wallpaper at w x h. Photos are cropped to fill (centre), like a phone wallpaper. */
    static Bitmap render(Wall wall, int w, int h) {
        if (wall.photo != null) return photo(wall.photo, w, h);
        if (wall.spec != null) return WallArt.render(wall.spec, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, h, wall.top, wall.bottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        for (int i = 0; i < wall.glows.length && i < wall.colors.length; i++) {
            float x = w * wall.glows[i][0], y = h * wall.glows[i][1], r = Math.max(1, w * wall.glows[i][2]);
            p.setShader(new RadialGradient(x, y, r, wall.colors[i], wall.colors[i] & 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, p);
        }
        p.setShader(null);
        if (wall.ripples) {                                          // soft ripples of light, as on Glass Home
            p.setStyle(Paint.Style.STROKE);
            Random r = new Random(7);
            float k = w / 1280f;
            for (int i = 0; i < 14; i++) {
                float y0 = h * (0.05f + 0.06f * i) + r.nextFloat() * 20 * k;
                Path wave = new Path();
                wave.moveTo(-20, y0);
                for (float x = 0; x <= w + 40; x += w / 6f)
                    wave.quadTo(x + w / 12f, y0 + (r.nextFloat() - 0.5f) * h * 0.08f, x + w / 6f, y0 + (r.nextFloat() - 0.5f) * h * 0.04f);
                p.setStrokeWidth(Math.max(1, (1 + r.nextFloat() * 2) * k * 1.5f));
                p.setColor(0x0FFFFFFF + ((int) (r.nextFloat() * 12) << 24));
                c.drawPath(wave, p);
            }
            p.setStyle(Paint.Style.FILL);
        }
        p.setShader(new LinearGradient(0, 0, 0, h, 0x00000000, 0x66000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        return b;
    }

    private static Bitmap photo(File f, int w, int h) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) return null;
        int sample = 1;
        while (o.outWidth / (sample * 2) >= w && o.outHeight / (sample * 2) >= h) sample *= 2;
        BitmapFactory.Options d = new BitmapFactory.Options();
        d.inSampleSize = sample;
        Bitmap src = BitmapFactory.decodeFile(f.getPath(), d);
        if (src == null) return null;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        float scale = Math.max(w / (float) src.getWidth(), h / (float) src.getHeight());
        float sw = w / scale, sh = h / scale, sx = (src.getWidth() - sw) / 2f, sy = (src.getHeight() - sh) / 2f;
        new Canvas(out).drawBitmap(src, new Rect(Math.round(sx), Math.round(sy), Math.round(sx + sw), Math.round(sy + sh)),
                new RectF(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
        src.recycle();
        return out;
    }

    static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }
}
