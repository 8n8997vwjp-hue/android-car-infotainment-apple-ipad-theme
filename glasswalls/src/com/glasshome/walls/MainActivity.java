package com.glasshome.walls;

import android.Manifest;
import android.app.Activity;
import android.app.WallpaperManager;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Glass Walls: wallpapers for Glass Home. Browse the built-in set and your own, make one from colours you pick,
 * add your photos, and from the preview set it on Glass Home, as the system wallpaper, or share it.
 *
 * Glass Home reads its picture from /sdcard/GlassHome/wallpaper.jpg; after writing it there this app tells
 * Glass Home (a broadcast to its package only), which switches to it straight away.
 */
public final class MainActivity extends Activity {
    static final String GLASS_HOME = "com.glasshome.launcher", ACTION_SET = "com.glasshome.launcher.SET_WALLPAPER";
    private static final int PICK = 2, PERM = 1;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newFixedThreadPool(2);
    private final LruCache<String, Bitmap> thumbs = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private float density;
    private FrameLayout root;
    private LinearLayout grid;
    private FrameLayout overlay;
    private Walls.Wall pendingSet;
    private Bitmap pendingBmp;
    private int screenW, screenH;

    private int dp(float v) { return Math.round(v * density); }

    /**
     * Fits any head-unit screen: the app was designed on 1280 x 720 at 160 dpi, so it is laid out at that size and
     * scaled to the real screen (1024 x 600 -> 0.8, 1920 x 720 -> 1, 2000 x 1200 -> 1.56). Text follows the same scale.
     */
    private void fit() {
        float s = Math.min(screenW / 1280f, screenH / 720f);
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        if (!(s >= 0.4f && s <= 4f)) s = dm.density;
        float font = getResources().getConfiguration().fontScale;
        if (!(font > 0.5f && font < 3f)) font = 1f;
        dm.density = s;
        dm.scaledDensity = s * font;
        dm.densityDpi = Math.round(160 * s);
        density = s;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        ((WindowManager) getSystemService(WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(m);
        screenW = Math.max(m.widthPixels, m.heightPixels);
        screenH = Math.min(m.widthPixels, m.heightPixels);
        fit();

        root = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF1B2A3A, 0xFF07090D});
        root.setBackground(bg);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(32), dp(20), dp(32), 0);
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text("Wallpapers", 32, 0xFFFFFFFF, true));
        titles.addView(text("Tap one to preview it, then set it on iPad Theme or share it", 16, 0xB3FFFFFF, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        TextView create = pill("Create", 0x33FFFFFF, 0xFFFFFFFF);
        create.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { showCreate(); } });
        head.addView(create, size(130, 52));
        TextView add = pill("Add Photo", 0xFF0A84FF, 0xFFFFFFFF);
        add.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { pickPhoto(); } });
        LinearLayout.LayoutParams al = size(150, 52);
        al.leftMargin = dp(12);
        head.addView(add, al);
        page.addView(head, new LinearLayout.LayoutParams(-1, -2));

        ScrollView sc = new ScrollView(this);
        sc.setVerticalScrollBarEnabled(false);
        sc.setClipToPadding(false);
        sc.setPadding(0, dp(10), 0, dp(30));
        grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        sc.addView(grid, new FrameLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, 0, 1);
        sl.topMargin = dp(10);
        page.addView(sc, sl);

        setContentView(root);
        fill();
    }

    @Override protected void onDestroy() { super.onDestroy(); work.shutdownNow(); }

    @Override public void onBackPressed() {
        if (overlay != null) { closeOverlay(); return; }
        super.onBackPressed();
    }

    // ------------------------------------------------------------ the grid

    private void fill() {
        grid.removeAllViews();
        List<Walls.Wall> mine = Walls.mine(this);
        if (!mine.isEmpty()) section("Yours", mine);
        List<Walls.Wall> picks = Walls.picks(this);
        if (!picks.isEmpty()) section("Featured", picks);
        section("Built-in", Walls.builtIn());
    }

    private void section(String title, List<Walls.Wall> list) {
        TextView h = text(title, 20, 0xFFFFFFFF, true);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.topMargin = dp(14);
        hl.bottomMargin = dp(10);
        grid.addView(h, hl);
        LinearLayout row = null;
        for (int i = 0; i < list.size(); i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
                rl.bottomMargin = dp(18);
                grid.addView(row, rl);
            }
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, -2, 1);
            if (i % 4 != 0) cl.leftMargin = dp(18);
            row.addView(card(list.get(i)), cl);
        }
        if (row != null) for (int k = list.size() % 4; k > 0 && k < 4; k++) {   // keep the last row's cards the same width
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, 1, 1);
            cl.leftMargin = dp(18);
            row.addView(new View(this), cl);
        }
    }

    private View card(final Walls.Wall w) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        final ImageView iv = new ImageView(this) {
            @Override protected void onMeasure(int ws, int hs) {          // always 16:9, like the screen
                int width = MeasureSpec.getSize(ws);
                setMeasuredDimension(width, width * 9 / 16);
            }
        };
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundColor(0x22FFFFFF);
        round(iv, dp(16));
        iv.setElevation(dp(10));
        c.addView(iv, new LinearLayout.LayoutParams(-1, -2));
        TextView n = text(w.name, 16, 0xE6FFFFFF, false);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(-1, -2);
        nl.topMargin = dp(8);
        c.addView(n, nl);
        press(c);
        c.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { preview(w); } });
        Bitmap cached = thumbs.get(w.id);
        if (cached != null) iv.setImageBitmap(cached);
        else work.execute(new Runnable() {
            @Override public void run() {
                final Bitmap t = Walls.render(w, 384, 216);
                if (t == null) return;
                thumbs.put(w.id, t);
                ui.post(new Runnable() { @Override public void run() { iv.setImageBitmap(t); } });
            }
        });
        return c;
    }

    // ------------------------------------------------------------ preview: set, share, delete

    private void preview(final Walls.Wall w) {
        closeOverlay();
        final FrameLayout o = new FrameLayout(this);
        o.setBackgroundColor(0xFF000000);
        o.setClickable(true);
        final ImageView big = new ImageView(this);
        big.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Bitmap t = thumbs.get(w.id);
        if (t != null) big.setImageBitmap(t);                         // the thumbnail at once, sharp picture a moment later
        o.addView(big, new FrameLayout.LayoutParams(-1, -1));
        final Bitmap[] full = new Bitmap[1];
        work.execute(new Runnable() {
            @Override public void run() {
                final Bitmap b = Walls.render(w, screenW, screenH);
                ui.post(new Runnable() { @Override public void run() { if (overlay == o && b != null) { full[0] = b; big.setImageBitmap(b); } } });
            }
        });

        TextView back = pill("‹  Back", 0x66000000, 0xFFFFFFFF);
        back.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { closeOverlay(); } });
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(120), dp(50), Gravity.TOP | Gravity.LEFT);
        bl.setMargins(dp(24), dp(20), 0, 0);
        o.addView(back, bl);
        TextView name = text(w.name, 22, 0xFFFFFFFF, true);
        name.setShadowLayer(dp(6), 0, dp(1), 0x99000000);
        FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        nl.topMargin = dp(30);
        o.addView(name, nl);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xD91E2126);
        g.setCornerRadius(dp(34));
        g.setStroke(Math.max(1, dp(1)), 0x33FFFFFF);
        bar.setBackground(g);
        bar.setElevation(dp(16));
        TextView set = pill("Set on iPad Theme", 0xFF0A84FF, 0xFFFFFFFF);
        set.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setOnGlassHome(w, full[0]); } });
        bar.addView(set, size(230, 54));
        TextView sys = pill("Set as system wallpaper", 0x33FFFFFF, 0xFFFFFFFF);
        sys.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { setSystem(w, full[0]); } });
        LinearLayout.LayoutParams l2 = size(270, 54);
        l2.leftMargin = dp(10);
        bar.addView(sys, l2);
        TextView share = pill("Share", 0x33FFFFFF, 0xFFFFFFFF);
        share.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { share(w, full[0]); } });
        LinearLayout.LayoutParams l3 = size(120, 54);
        l3.leftMargin = dp(10);
        bar.addView(share, l3);
        if (w.mine()) {
            TextView del = pill("Delete", 0x33FF453A, 0xFFFF6961);
            del.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Walls.delete(MainActivity.this, w);
                    thumbs.remove(w.id);
                    closeOverlay();
                    fill();
                    toast("Deleted");
                }
            });
            LinearLayout.LayoutParams l4 = size(120, 54);
            l4.leftMargin = dp(10);
            bar.addView(del, l4);
        }
        FrameLayout.LayoutParams barL = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        barL.bottomMargin = dp(28);
        o.addView(bar, barL);
        show(o);
    }

    private interface WithPicture { void run(Bitmap b); }

    /** The full-size picture: the one already on screen, or drawn now on a worker thread. */
    private void picture(final Walls.Wall w, Bitmap have, final WithPicture then) {
        if (have != null) { then.run(have); return; }
        work.execute(new Runnable() {
            @Override public void run() {
                final Bitmap b = Walls.render(w, screenW, screenH);
                ui.post(new Runnable() { @Override public void run() { if (b == null) toast("Couldn't open this picture"); else then.run(b); } });
            }
        });
    }

    private void setOnGlassHome(final Walls.Wall w, Bitmap have) {
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingSet = w;
            pendingBmp = have;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, PERM);
            return;
        }
        picture(w, have, new WithPicture() {
            @Override public void run(final Bitmap b) {
                work.execute(new Runnable() {
                    @Override public void run() {
                        String err = null;
                        try {
                            File dir = new File(Environment.getExternalStorageDirectory(), "GlassHome");
                            Walls.save(b, new File(dir, "wallpaper.jpg"));
                            for (String other : new String[]{"wallpaper.jpeg", "wallpaper.png", "wallpaper.webp"}) new File(dir, other).delete();
                        } catch (Exception e) { err = e.getMessage(); }
                        final String e2 = err;
                        ui.post(new Runnable() {
                            @Override public void run() {
                                if (e2 != null) { toast("Couldn't save: " + e2); return; }
                                sendBroadcast(new Intent(ACTION_SET).setPackage(GLASS_HOME));
                                toast("iPad Theme wallpaper set: " + w.name);
                            }
                        });
                    }
                });
            }
        });
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code != PERM) return;
        Walls.Wall w = pendingSet;
        Bitmap b = pendingBmp;
        pendingSet = null;
        pendingBmp = null;
        if (res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED && w != null) setOnGlassHome(w, b);
        else toast("iPad Wallpapers needs storage access to give iPad Theme the picture");
    }

    private void setSystem(final Walls.Wall w, Bitmap have) {
        picture(w, have, new WithPicture() {
            @Override public void run(final Bitmap b) {
                work.execute(new Runnable() {
                    @Override public void run() {
                        boolean ok;
                        try { WallpaperManager.getInstance(MainActivity.this).setBitmap(b); ok = true; } catch (Exception e) { ok = false; }
                        final boolean ok2 = ok;
                        ui.post(new Runnable() { @Override public void run() { toast(ok2 ? "System wallpaper set" : "This unit didn't accept a system wallpaper"); } });
                    }
                });
            }
        });
    }

    private void share(final Walls.Wall w, Bitmap have) {
        picture(w, have, new WithPicture() {
            @Override public void run(final Bitmap b) {
                work.execute(new Runnable() {
                    @Override public void run() {
                        final File f = new File(new File(getCacheDir(), "share"), w.name.replaceAll("[^A-Za-z0-9 _-]", "").trim().replace(' ', '-') + ".jpg");
                        boolean ok;
                        try { Walls.save(b, f); ok = true; } catch (Exception e) { ok = false; }
                        final boolean ok2 = ok;
                        ui.post(new Runnable() {
                            @Override public void run() {
                                if (!ok2) { toast("Couldn't prepare the picture"); return; }
                                Uri u = ShareProvider.uriFor(f);
                                Intent s = new Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, u)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                                s.setClipData(ClipData.newRawUri(w.name, u));
                                try { startActivity(Intent.createChooser(s, "Share " + w.name)); }
                                catch (Exception e) { toast("No app on this unit can share pictures"); }
                            }
                        });
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------ your own: photos and "Create"

    private void pickPhoto() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(Intent.createChooser(i, "Choose a photo"), PICK); }
        catch (Exception e) { toast("No app on this unit can pick photos"); }
    }

    @Override protected void onActivityResult(int code, int result, final Intent data) {
        if (code != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        final Uri u = data.getData();
        toast("Adding photo…");
        work.execute(new Runnable() {
            @Override public void run() {
                String err = null;
                try { Walls.importPhoto(MainActivity.this, u); } catch (Exception e) { err = e.getMessage(); }
                final String e2 = err;
                ui.post(new Runnable() { @Override public void run() { if (e2 != null) toast("Couldn't add it: " + e2); else { fill(); toast("Added to Yours"); } } });
            }
        });
    }

    private static final int[] PALETTE = {0xFF0E6B6E, 0xFF0B2A5B, 0xFF3A1C3E, 0xFF1C1433, 0xFF5A1E2B, 0xFF1E4D2B, 0xFF2A2D33, 0xFF6B3A2E,
            0xFF36C9A8, 0xFF2F8CFF, 0xFF7A5CFF, 0xFFC2185B, 0xFFFF6FA8, 0xFFFF7A45, 0xFFFFB347, 0xFF6BCB77, 0xFFC8E06B, 0xFFFFFFFF};
    private final int[] pick = {0xFF0B2A5B, 0xFF2F8CFF, 0xFFFF7A45};
    private int pickKind = WallArt.WAVES;

    /** Make your own: pick a base colour and two glows, see it live, save it to Yours. */
    private void showCreate() {
        closeOverlay();
        FrameLayout o = new FrameLayout(this);
        o.setBackgroundColor(0xCC000000);
        o.setClickable(true);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(28), dp(24), dp(28), dp(24));
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xF21E2126);
        g.setCornerRadius(dp(32));
        g.setStroke(Math.max(1, dp(1)), 0x33FFFFFF);
        panel.setBackground(g);
        panel.setElevation(dp(20));
        panel.setClickable(true);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text("Create a wallpaper", 24, 0xFFFFFFFF, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView cancel = pill("Cancel", 0x33FFFFFF, 0xFFFFFFFF);
        cancel.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { closeOverlay(); } });
        top.addView(cancel, size(110, 46));
        TextView save = pill("Save", 0xFF0A84FF, 0xFFFFFFFF);
        LinearLayout.LayoutParams svl = size(110, 46);
        svl.leftMargin = dp(10);
        top.addView(save, svl);
        panel.addView(top);

        LinearLayout body = new LinearLayout(this);
        LinearLayout.LayoutParams bdl = new LinearLayout.LayoutParams(-2, -2);
        bdl.topMargin = dp(18);
        panel.addView(body, bdl);
        final ImageView live = new ImageView(this);
        round(live, dp(18));
        live.setElevation(dp(10));
        body.addView(live, size(384, 216));
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, -2);
        rl.leftMargin = dp(24);
        body.addView(rows, rl);
        final Runnable redraw = new Runnable() {
            @Override public void run() { live.setImageBitmap(Walls.render(Walls.made("preview", "x", pickKind, pick[0], pick[1], pick[2]), 384, 216)); }
        };
        LinearLayout kinds = new LinearLayout(this);                 // the style: mesh, waves, silk, rings, low poly, bokeh
        final TextView[] kindPills = new TextView[Walls.CREATE_KINDS.length];
        for (int i = 0; i < kindPills.length; i++) {
            final int kind = Walls.CREATE_KINDS[i];
            kindPills[i] = pill(Walls.CREATE_NAMES[i], kind == pickKind ? 0xFFFFFFFF : 0x26FFFFFF, kind == pickKind ? 0xFF1C1C1E : 0xFFFFFFFF);
            kindPills[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            kindPills[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    pickKind = kind;
                    for (int j = 0; j < kindPills.length; j++) {
                        boolean on = Walls.CREATE_KINDS[j] == kind;
                        ((GradientDrawable) kindPills[j].getBackground()).setColor(on ? 0xFFFFFFFF : 0x26FFFFFF);
                        kindPills[j].setTextColor(on ? 0xFF1C1C1E : 0xFFFFFFFF);
                    }
                    redraw.run();
                }
            });
            LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(-2, dp(42));
            if (i > 0) kl.leftMargin = dp(8);
            kinds.addView(kindPills[i], kl);
        }
        LinearLayout.LayoutParams ksl = new LinearLayout.LayoutParams(-2, -2);
        ksl.topMargin = dp(16);
        panel.addView(kinds, ksl);
        String[] names = {"Base", "Glow 1", "Glow 2"};
        for (int r = 0; r < 3; r++) rows.addView(colourRow(names[r], r, redraw));
        redraw.run();
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Walls.saveMade(MainActivity.this, pickKind, pick[0], pick[1], pick[2]);
                closeOverlay();
                fill();
                toast("Saved to Yours");
            }
        });
        o.addView(panel, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        show(o);
    }

    private View colourRow(String label, final int which, final Runnable redraw) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, 0, 0, dp(10));
        row.addView(text(label, 15, 0xB3FFFFFF, false));
        LinearLayout dots = new LinearLayout(this);
        final View[] all = new View[PALETTE.length / 2];
        for (int i = 0; i < all.length; i++) {
            final int col = which == 0 ? PALETTE[i] : PALETTE[PALETTE.length / 2 + i];
            final View d = new View(this) {
                @Override protected void onDraw(Canvas c) {
                    Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                    float s = getWidth() / 2f;
                    p.setColor(col);
                    c.drawCircle(s, s, s - dp(5), p);
                    if (pick[which] == col) {
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeWidth(dp(3));
                        p.setColor(0xFFFFFFFF);
                        c.drawCircle(s, s, s - dp(2), p);
                    }
                }
            };
            all[i] = d;
            press(d);
            d.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    pick[which] = col;
                    for (View x : all) x.invalidate();
                    redraw.run();
                }
            });
            dots.addView(d, size(48, 48));
        }
        row.addView(dots);
        return row;
    }

    // ------------------------------------------------------------ small helpers

    private void show(FrameLayout o) {
        overlay = o;
        root.addView(o, new FrameLayout.LayoutParams(-1, -1));
        o.setAlpha(0f);
        o.animate().alpha(1f).setDuration(180).start();
    }

    private void closeOverlay() {
        final FrameLayout o = overlay;
        overlay = null;
        if (o == null) return;
        o.animate().alpha(0f).setDuration(150).withEndAction(new Runnable() { @Override public void run() { root.removeView(o); } }).start();
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(android.graphics.Typeface.create(bold ? "sans-serif-medium" : "sans-serif", android.graphics.Typeface.NORMAL));
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    private TextView pill(String s, int fill, int textColor) {
        TextView t = text(s, 17, textColor, true);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(26));
        t.setBackground(g);
        t.setPadding(dp(16), 0, dp(16), 0);
        press(t);
        return t;
    }

    private LinearLayout.LayoutParams size(int wdp, int hdp) { return new LinearLayout.LayoutParams(dp(wdp), dp(hdp)); }

    private static void round(View v, final float r) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View x, Outline o) { o.setRoundRect(0, 0, x.getWidth(), x.getHeight(), r); }
        });
        v.setClipToOutline(true);
    }

    /** Sinks in when touched and springs back, like Glass Home. */
    private static void press(View v) {
        v.setClickable(true);
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View x, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) x.animate().scaleX(0.93f).scaleY(0.93f).alpha(0.85f).setDuration(90).start();
                else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL)
                    x.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(280).setInterpolator(new android.view.animation.OvershootInterpolator(2.4f)).start();
                return false;
            }
        });
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
