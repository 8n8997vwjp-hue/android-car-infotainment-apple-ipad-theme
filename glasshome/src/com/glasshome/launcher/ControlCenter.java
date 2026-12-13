package com.glasshome.launcher;

import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.net.wifi.WifiManager;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * iOS 26-style Control Center, pulled down from the top edge of the screen (swipe down; tap the blurred
 * background or swipe up to close). The screen behind is heavily blurred and dimmed, like iOS. Landscape layout
 * on a 6 x 4 grid of 112dp cells:
 *
 *   ( Wi-Fi  iPhone   ) [ Now Playing  ] (Bright) (Vol)
 *   ( Bluetooth  On   ) [ prev play next] (ness ) (ume)
 *   ( Location  On    ) (Dark) (StandBy) (Night) (EQ)
 *   ( CarPlay         ) (Lyrics) (Settings) ( Navigation )
 *
 * Capsules for the switches with a name, circles for the one-tap buttons, capsule sliders; a switch that is on
 * turns white with a coloured symbol. Everything sinks in and springs back when touched.
 * Long-press Wi-Fi / Bluetooth for their full sheets, long-press EQ for the equalizer.
 */
final class ControlCenter {
    interface Host {
        void media(int which);
        void setVolume(float f);
        float volume();
        void volumeDone();
        void wifiSheet();
        void btSheet();
        void carPlay();
        void standBy();
        void eqSheet();
        void lyrics();
        void settings();
        void nav();
        void apps();
        void phone();
        CharSequence title();
        CharSequence artist();
        Bitmap art();
        boolean playing();
    }

    private static final int U = 112, GAP = 20;
    private static final int GLASS = 0x38FFFFFF;          // frosted pane over the blurred screen

    private final Context ctx;
    private final FrameLayout parent;
    private final Host host;
    private FrameLayout veil;
    private GridLayout grid;
    private Pill wifi, bt, gps, cp;
    private Circle dark, night, eq;
    private ImageView art;
    private TextView title, artist;
    private Ui.GlyphView play;
    private MusicUi.VolumeSlider bright, vol;
    private Bitmap blurBmp;

    ControlCenter(Context c, FrameLayout parent, Host h) { ctx = c; this.parent = parent; host = h; }

    boolean showing() { return veil != null; }

    void show() {
        if (veil != null) { refresh(); return; }
        veil = new FrameLayout(ctx);
        Bitmap bg = blurredScreen();
        if (bg != null) {
            BitmapDrawable d = new BitmapDrawable(ctx.getResources(), bg);
            d.setFilterBitmap(true);
            veil.setBackground(d);
        } else veil.setBackgroundColor(0xD9101418);      // no snapshot (out of memory): a solid dark veil instead
        veil.setClickable(true);
        veil.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { hide(); } });
        veil.setOnTouchListener(new View.OnTouchListener() {   // swipe up anywhere on the blurred part: close
            float y0;
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) y0 = e.getRawY();
                else if (e.getActionMasked() == MotionEvent.ACTION_MOVE && y0 - e.getRawY() > Ui.dp(70)) { hide(); return true; }
                return false;
            }
        });

        grid = new GridLayout(ctx);
        grid.setColumnCount(6);
        grid.setRowCount(4);
        grid.setUseDefaultMargins(false);
        grid.setClickable(true);                        // taps between modules don't close it
        grid.setClipChildren(false);
        build();
        FrameLayout.LayoutParams gl = new FrameLayout.LayoutParams(6 * Ui.dp(U) + 5 * Ui.dp(GAP), 4 * Ui.dp(U) + 3 * Ui.dp(GAP),
                Gravity.CENTER);
        veil.addView(grid, gl);
        parent.addView(veil, new FrameLayout.LayoutParams(-1, -1));

        refresh();
        veil.setAlpha(0f);
        veil.animate().alpha(1f).setDuration(200).start();
        grid.setTranslationY(-Ui.dp(50));
        grid.setScaleX(0.94f);
        grid.setScaleY(0.94f);
        grid.animate().translationY(0).scaleX(1f).scaleY(1f).setDuration(340).setInterpolator(new OvershootInterpolator(1.1f)).start();
    }

    void hide() {
        final FrameLayout v = veil;
        if (v == null) return;
        veil = null;
        grid.animate().translationY(-Ui.dp(40)).scaleX(0.96f).scaleY(0.96f).alpha(0f).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
        v.animate().alpha(0f).setDuration(220).withEndAction(new Runnable() {
            @Override public void run() {
                parent.removeView(v);
                if (blurBmp != null && veil == null) { blurBmp.recycle(); blurBmp = null; }   // give the memory back at once
            }
        }).start();
    }

    // ------------------------------------------------------------ the iOS blur behind it

    /**
     * The screen as it is now, shrunk to 1/10 size, box-blurred three times and dimmed. Stretched back over the
     * screen it gives the heavy, colourful iOS blur. About 128 x 72 px: drawn once on opening, ~37 KB.
     */
    private Bitmap blurredScreen() {
        int w = parent.getWidth(), h = parent.getHeight();
        if (w <= 0 || h <= 0) return null;
        int sw = Math.max(16, w / 10), sh = Math.max(9, h / 10);
        try {
            Bitmap b = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.scale(sw / (float) w, sh / (float) h);
            parent.draw(c);
            int[] px = new int[sw * sh];
            b.getPixels(px, 0, sw, 0, 0, sw, sh);
            for (int i = 0; i < 3; i++) boxBlur(px, sw, sh, 3);
            for (int i = 0; i < px.length; i++) {          // dim 35% and lift saturation a touch, like iOS's material
                int p = px[i], r = (p >> 16) & 255, g = (p >> 8) & 255, bl = p & 255;
                int l = (r * 3 + g * 6 + bl) / 10;
                r = clamp((l + (r - l) * 13 / 10) * 65 / 100);
                g = clamp((l + (g - l) * 13 / 10) * 65 / 100);
                bl = clamp((l + (bl - l) * 13 / 10) * 65 / 100);
                px[i] = 0xFF000000 | (r << 16) | (g << 8) | bl;
            }
            b.setPixels(px, 0, sw, 0, 0, sw, sh);
            blurBmp = b;
            return b;
        } catch (Throwable t) {
            android.util.Log.w("GlassHome", "control center blur", t);
            return null;
        }
    }

    private static int clamp(int v) { return v < 0 ? 0 : v > 255 ? 255 : v; }

    /** Horizontal then vertical running-average blur of radius r, in place. */
    private static void boxBlur(int[] px, int w, int h, int r) {
        int[] tmp = new int[Math.max(w, h)];
        int div = r * 2 + 1;
        for (int pass = 0; pass < 2; pass++) {
            int lines = pass == 0 ? h : w, len = pass == 0 ? w : h;
            for (int ln = 0; ln < lines; ln++) {
                int sa = 0, sr = 0, sg = 0, sb = 0;
                for (int k = -r; k <= r; k++) {
                    int p = px[idx(pass, ln, Math.max(0, Math.min(len - 1, k)), w)];
                    sr += (p >> 16) & 255; sg += (p >> 8) & 255; sb += p & 255;
                }
                for (int i = 0; i < len; i++) {
                    tmp[i] = 0xFF000000 | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                    int out = px[idx(pass, ln, Math.max(0, i - r), w)], in = px[idx(pass, ln, Math.min(len - 1, i + r + 1), w)];
                    sr += ((in >> 16) & 255) - ((out >> 16) & 255);
                    sg += ((in >> 8) & 255) - ((out >> 8) & 255);
                    sb += (in & 255) - (out & 255);
                }
                for (int i = 0; i < len; i++) px[idx(pass, ln, i, w)] = tmp[i];
            }
        }
    }

    private static int idx(int pass, int line, int i, int w) { return pass == 0 ? line * w + i : i * w + line; }

    // ------------------------------------------------------------ state

    /** Music changed while the Control Center is open. */
    void music() {
        if (veil == null) return;
        CharSequence t = host.title(), a = host.artist();
        title.setText(t == null || t.length() == 0 ? "Not Playing" : t);
        artist.setText(a == null ? "" : a);
        Bitmap b = host.art();
        if (b != null) art.setImageBitmap(b); else art.setImageBitmap(Icons.glyphTile(Glyphs.MUSIC, 0xFFFF375F, Ui.dp(64)));
        play.set(host.playing() ? Glyphs.PAUSE : Glyphs.PLAY);
        art.animate().scaleX(host.playing() ? 1f : 0.86f).scaleY(host.playing() ? 1f : 0.86f)
                .setDuration(420).setInterpolator(new OvershootInterpolator(1.4f)).start();
    }

    private void refresh() {
        Connectivity.State s = Connectivity.read(ctx);
        wifi.set(s.wifi != Connectivity.OFF, s.wifi == Connectivity.CONNECTED ? (s.ssid != null ? s.ssid : "Connected")
                : s.wifi == Connectivity.ON ? "Not Connected" : "Off");
        bt.set(s.bt != Connectivity.OFF, s.bt == Connectivity.CONNECTED ? (s.btName != null ? s.btName : "Connected")
                : s.bt == Connectivity.ON ? "Not Connected" : "Off");
        boolean g = gpsOn();
        gps.set(g, g ? "Always On" : "Off");
        cp.set(false, "Tap to open");
        dark.on(Theme.dark);
        night.on(NightDim.get(ctx).enabled());
        eq.on(AudioFx.on);
        bright.set((NightDim.get(ctx).brightness() - 15) / 85f);
        vol.set(host.volume());
        music();
    }

    // ------------------------------------------------------------ layout

    private void build() {
        wifi = new Pill(Glyphs.WIFI, 0xFF0A84FF, "Wi-Fi");
        bt = new Pill(Glyphs.BT, 0xFF0A84FF, "Bluetooth");
        gps = new Pill(Glyphs.NAV, 0xFF30D158, "Location");
        cp = new Pill(Glyphs.PLAY, 0xFFFF9F0A, "CarPlay");
        wifi.tap(new Runnable() { @Override public void run() { setWifi(!wifiOn()); } }, new Runnable() { @Override public void run() { hide(); host.wifiSheet(); } });
        bt.tap(new Runnable() { @Override public void run() { setBt(!btOn()); } }, new Runnable() { @Override public void run() { hide(); host.btSheet(); } });
        gps.tap(new Runnable() { @Override public void run() { GpsGuard.ensureOn(ctx); boolean g = gpsOn(); gps.set(g, g ? "Always On" : "Off"); } }, null);
        cp.tap(new Runnable() { @Override public void run() { hide(); host.carPlay(); } }, null);
        place(wifi.view, 0, 0, 2, 1);
        place(bt.view, 1, 0, 2, 1);
        place(gps.view, 2, 0, 2, 1);
        place(cp.view, 3, 0, 2, 1);

        place(nowPlaying(), 0, 2, 2, 2);

        bright = slider(Glyphs.SUN, 0xFFFFC21A, new MusicUi.VolumeSlider.Listener() {
            @Override public void onLevel(float f) { NightDim.get(ctx).setBrightness(15 + Math.round(f * 85)); }
            @Override public void onRelease() {}
        });
        place(capsule(bright), 0, 4, 1, 2);
        vol = slider(Glyphs.SPEAKER, 0xFF0A84FF, new MusicUi.VolumeSlider.Listener() {
            @Override public void onLevel(float f) { host.setVolume(f); }
            @Override public void onRelease() { host.volumeDone(); }
        });
        place(capsule(vol), 0, 5, 1, 2);

        dark = new Circle(Glyphs.CRESCENT, 0xFF5E5CE6, "Dark Mode");
        dark.tap(new Runnable() { @Override public void run() { Theme.toggle(); dark.on(Theme.dark); } }, null);
        Circle standby = new Circle(Glyphs.MOON, 0xFFFF9F0A, "StandBy");
        standby.tap(new Runnable() { @Override public void run() { hide(); host.standBy(); } }, null);
        night = new Circle(Glyphs.SUN_CLOUD, 0xFFFF9F0A, "Auto Night");
        night.tap(new Runnable() { @Override public void run() { NightDim n = NightDim.get(ctx); n.setEnabled(!n.enabled()); night.on(n.enabled()); } }, null);
        eq = new Circle(Glyphs.EQ, 0xFFFF375F, "Equalizer");
        eq.tap(new Runnable() { @Override public void run() { AudioFx.setOn(!AudioFx.on); eq.on(AudioFx.on); Dock.refreshAll(); } },
                new Runnable() { @Override public void run() { hide(); host.eqSheet(); } });
        place(dark.view, 2, 2, 1, 1);
        place(standby.view, 2, 3, 1, 1);
        place(night.view, 2, 4, 1, 1);
        place(eq.view, 2, 5, 1, 1);

        Circle lyrics = new Circle(Glyphs.QUOTE, 0xFF0A84FF, "Lyrics");
        lyrics.tap(new Runnable() { @Override public void run() { hide(); host.lyrics(); } }, null);
        Circle settings = new Circle(Glyphs.GEAR, 0xFF8E8E93, "Settings");
        settings.tap(new Runnable() { @Override public void run() { hide(); host.settings(); } }, null);
        place(lyrics.view, 3, 2, 1, 1);
        place(settings.view, 3, 3, 1, 1);
        Pill nav = new Pill(Glyphs.NAV, 0xFF0A84FF, "Navigation");
        nav.set(false, "Maps");
        nav.tap(new Runnable() { @Override public void run() { hide(); host.nav(); } }, null);
        place(nav.view, 3, 4, 2, 1);
    }

    private void place(View v, int row, int col, int cols, int rows) {
        GridLayout.LayoutParams p = new GridLayout.LayoutParams(GridLayout.spec(row, rows), GridLayout.spec(col, cols));
        p.width = cols * Ui.dp(U) + (cols - 1) * Ui.dp(GAP);
        p.height = rows * Ui.dp(U) + (rows - 1) * Ui.dp(GAP);
        p.rightMargin = col + cols < 6 ? Ui.dp(GAP) : 0;
        p.bottomMargin = row + rows < 4 ? Ui.dp(GAP) : 0;
        grid.addView(v, p);
    }

    /** Frosted glass with a soft shadow; radius U/2 makes capsules and circles, like iOS 26. */
    private static void glass(View v, float radius) {
        v.setBackground(new Ui.Glass(radius, GLASS));
        Ui.lift(v, radius, 10);
    }

    private static GradientDrawable white(float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(0xF7FFFFFF);
        d.setCornerRadius(radius);
        return d;
    }

    private View nowPlaying() {
        LinearLayout m = new LinearLayout(ctx);
        m.setOrientation(LinearLayout.VERTICAL);
        m.setPadding(Ui.dp(24), Ui.dp(24), Ui.dp(24), Ui.dp(16));
        glass(m, Ui.dp(44));
        m.setClickable(true);
        m.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { hide(); host.lyrics(); } });
        LinearLayout top = new LinearLayout(ctx);
        top.setGravity(Gravity.CENTER_VERTICAL);
        art = new ImageView(ctx);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View x, Outline o) { o.setRoundRect(0, 0, x.getWidth(), x.getHeight(), Ui.dp(14)); }
        });
        art.setClipToOutline(true);
        art.setElevation(Ui.dp(6));
        top.addView(art, new LinearLayout.LayoutParams(Ui.dp(72), Ui.dp(72)));
        LinearLayout t = new LinearLayout(ctx);
        t.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1);
        tl.leftMargin = Ui.dp(14);
        top.addView(t, tl);
        title = Ui.text(ctx, 18, 0xFFFFFFFF, Ui.SEMI);
        t.addView(title);
        artist = Ui.text(ctx, 15, 0xB3FFFFFF, Ui.REG);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
        al.topMargin = Ui.dp(3);
        t.addView(artist, al);
        m.addView(top);
        m.addView(new View(ctx), new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout ctr = new LinearLayout(ctx);
        ctr.setGravity(Gravity.CENTER_VERTICAL);
        Ui.GlyphView prev = control(Glyphs.PREV), next = control(Glyphs.NEXT);
        play = control(Glyphs.PLAY);
        play.scale = 0.66f;
        ctr.addView(prev, new LinearLayout.LayoutParams(0, Ui.dp(64), 1));
        ctr.addView(play, new LinearLayout.LayoutParams(0, Ui.dp(64), 1));
        ctr.addView(next, new LinearLayout.LayoutParams(0, Ui.dp(64), 1));
        prev.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { host.media(0); } });
        play.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { host.media(1); } });
        next.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { host.media(2); } });
        m.addView(ctr, new LinearLayout.LayoutParams(-1, -2));
        return m;
    }

    private Ui.GlyphView control(int g) {
        Ui.GlyphView v = new Ui.GlyphView(ctx, g, 0xFFFFFFFF);
        v.scale = 0.52f;
        v.setClickable(true);
        Ui.pressable(v);
        return v;
    }

    /** iOS slider: white fill rising in a capsule, its coloured symbol near the foot. */
    private MusicUi.VolumeSlider slider(int glyph, int tint, MusicUi.VolumeSlider.Listener l) {
        MusicUi.VolumeSlider s = new MusicUi.VolumeSlider(ctx);
        s.glyph = glyph;
        s.tint = tint;
        s.setListener(l);
        return s;
    }

    private View capsule(MusicUi.VolumeSlider s) {
        FrameLayout f = new FrameLayout(ctx);
        glass(f, Ui.dp(U) / 2f);
        f.setClipToOutline(true);                       // the fill follows the capsule's round ends
        f.addView(s, new FrameLayout.LayoutParams(-1, -1));
        return f;
    }

    // ------------------------------------------------------------ switches

    private boolean wifiOn() {
        try { WifiManager w = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE); return w != null && w.isWifiEnabled(); }
        catch (Exception e) { return false; }
    }

    private void setWifi(boolean on) {
        try { ((WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE)).setWifiEnabled(on); } catch (Exception ignored) {}
        wifi.set(on, on ? "Turning On…" : "Off");
        wifi.view.postDelayed(new Runnable() { @Override public void run() { if (veil != null) refresh(); } }, 2500);
    }

    private boolean btOn() {
        try { BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter(); return a != null && a.isEnabled(); } catch (Exception e) { return false; }
    }

    private void setBt(boolean on) {
        try { BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter(); if (a != null) { if (on) a.enable(); else a.disable(); } } catch (Exception ignored) {}
        bt.set(on, on ? "Turning On…" : "Off");
        bt.view.postDelayed(new Runnable() { @Override public void run() { if (veil != null) refresh(); } }, 2500);
    }

    private boolean gpsOn() {
        try { LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE); return lm != null && lm.isProviderEnabled(LocationManager.GPS_PROVIDER); }
        catch (Exception e) { return false; }
    }

    /** Tap and long-press with the shared sink-and-spring feedback. */
    private static void taps(View v, final Runnable tap, final Runnable hold) {
        v.setClickable(true);
        Ui.pressable(v);
        v.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { tap.run(); } });
        if (hold != null) v.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View x) { hold.run(); return true; }
        });
    }

    /** iOS capsule switch: symbol, name and status ("Wi-Fi / iPhone"). White with a coloured symbol when on. */
    private final class Pill {
        final LinearLayout view = new LinearLayout(ctx);
        private final Ui.GlyphView icon;
        private final TextView name, status;
        private final int tint;

        Pill(int glyph, int tint, String label) {
            this.tint = tint;
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setPadding(Ui.dp(28), 0, Ui.dp(22), 0);
            view.setContentDescription(label);
            icon = new Ui.GlyphView(ctx, glyph, 0xFFFFFFFF);
            icon.scale = 0.9f;
            view.addView(icon, new LinearLayout.LayoutParams(Ui.dp(40), Ui.dp(40)));
            LinearLayout t = new LinearLayout(ctx);
            t.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1);
            tl.leftMargin = Ui.dp(18);
            view.addView(t, tl);
            name = Ui.text(ctx, 19, 0xFFFFFFFF, Ui.SEMI);
            name.setText(label);
            name.setShadowLayer(0, 0, 0, 0);
            t.addView(name);
            status = Ui.text(ctx, 16, 0xB3FFFFFF, Ui.REG);
            status.setShadowLayer(0, 0, 0, 0);
            t.addView(status);
            set(false, "");
        }

        void tap(Runnable t, Runnable hold) { taps(view, t, hold); }

        void set(boolean on, String what) {
            float r = Ui.dp(U) / 2f;
            if (on) { view.setBackground(white(r)); Ui.lift(view, r, 10); } else glass(view, r);
            icon.color = on ? tint : 0xFFFFFFFF;
            icon.invalidate();
            name.setTextColor(on ? 0xFF1C1C1E : 0xFFFFFFFF);
            status.setTextColor(on ? 0x991C1C1E : 0xB3FFFFFF);
            status.setText(what);
            status.setVisibility(what == null || what.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    /** iOS round button: frosted circle with a white symbol; white with a coloured symbol when on. */
    private final class Circle {
        final View view;
        private final int tint;
        private boolean on;

        Circle(final int glyph, int tint, String name) {
            this.tint = tint;
            view = new View(ctx) {
                @Override protected void onDraw(Canvas c) {
                    float g = getWidth() * 0.38f;
                    Glyphs.draw(c, glyph, (getWidth() - g) / 2f, (getHeight() - g) / 2f, g, on ? Circle.this.tint : 0xFFFFFFFF);
                }
            };
            view.setContentDescription(name);
            on(false);
        }

        void tap(Runnable t, Runnable hold) { taps(view, t, hold); }

        void on(boolean v) {
            on = v;
            float r = Ui.dp(U) / 2f;
            if (v) { view.setBackground(white(r)); Ui.lift(view, r, 10); } else glass(view, r);
            view.invalidate();
        }
    }
}
