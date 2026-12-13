package com.glasshome.launcher;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Equalizer sheet, laid out like the Mac Music app's: On switch, presets, a Preamp slider and ten
 * band sliders (32 Hz … 16 kHz) with the curve drawn through them, plus Bass Boost, Vocal Boost and
 * Surround. Changes are heard while you drag; everything is remembered.
 */
final class EqSheet {
    private static final int BLUE = 0xFF0A84FF, SUB = 0x99EBEBF5, CARD = 0xFF2C2C2E;

    private final MainActivity a;
    private final FrameLayout root;
    private FrameLayout overlay;
    private TextView status;
    private LinearLayout chips;
    private HorizontalScrollView chipScroll;
    private Graph graph;
    private View toggle;
    private float togglePos = -1f;
    private long lastPush;

    EqSheet(MainActivity a, FrameLayout root) {
        this.a = a;
        this.root = root;
        AudioFx.load(a);
    }

    boolean showing() { return overlay != null; }

    void show() {
        if (overlay != null) return;
        overlay = new FrameLayout(a);
        overlay.setBackgroundColor(0xA6000000);
        overlay.setClickable(true);
        overlay.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { close(); } });

        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(new Ui.Glass(Ui.dp(30), 0xF51C1C1E));
        panel.setPadding(Ui.dp(26), Ui.dp(18), Ui.dp(26), Ui.dp(20));
        panel.setClickable(true);
        panel.setElevation(Ui.dp(20));

        // header: icon, title + status ........ switch  Done
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        Ui.GlyphView g = new Ui.GlyphView(a, Glyphs.EQ, 0xFFFFFFFF);
        g.setBackground(new Ui.Glass(Ui.dp(24), 0xFFFF375F));
        g.scale = 0.55f;
        head.addView(g, MainActivity.sized(48, 48));
        LinearLayout tx = new LinearLayout(a);
        tx.setOrientation(LinearLayout.VERTICAL);
        tx.setPadding(Ui.dp(14), 0, 0, 0);
        TextView t = Ui.text(a, 24, Ui.WHITE, Ui.BOLD);
        t.setText("Equalizer");
        tx.addView(t);
        status = Ui.text(a, 14, SUB, Ui.MED);
        status.setPadding(0, Ui.dp(3), 0, 0);
        tx.addView(status);
        head.addView(tx, MainActivity.lp(0, -2, 1));
        TextView reset = Ui.text(a, 16, BLUE, Ui.MED);
        reset.setText("Reset");
        reset.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                AudioFx.usePreset(0);
                AudioFx.preamp = 0; AudioFx.bass = 0; AudioFx.vocal = 0; AudioFx.surround = 0;
                changed(true);
                rebuildSliders();
            }
        });
        head.addView(reset);
        toggle = bigToggle();
        head.addView(toggle);
        TextView done = Ui.text(a, 18, BLUE, Ui.SEMI);
        done.setText("Done");
        done.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(4), Ui.dp(10));
        done.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { close(); } });
        head.addView(done);
        panel.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // presets
        chipScroll = new HorizontalScrollView(a);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        chips = new LinearLayout(a);
        chips.setGravity(Gravity.CENTER_VERTICAL);
        chipScroll.addView(chips, new FrameLayout.LayoutParams(-2, -1));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, Ui.dp(46));
        cl.topMargin = Ui.dp(14);
        panel.addView(chipScroll, cl);

        // the sliders and the curve
        graph = new Graph();
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(-1, 0, 1);
        gl.topMargin = Ui.dp(12);
        panel.addView(graph, gl);

        // Bass Boost · Vocal Boost · Surround
        sliderRow = new LinearLayout(a);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = Ui.dp(14);
        panel.addView(sliderRow, sl);
        rebuildSliders();

        int sw = a.getResources().getDisplayMetrics().widthPixels;
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(Math.min(sw - Ui.dp(48), Ui.dp(1180)), -1, Gravity.CENTER_HORIZONTAL);
        pl.topMargin = Ui.dp(22);
        pl.bottomMargin = Ui.dp(22);
        overlay.addView(panel, pl);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        overlay.setAlpha(0f);
        panel.setTranslationY(Ui.dp(40));
        overlay.animate().alpha(1f).setDuration(200).start();
        panel.animate().translationY(0).setDuration(260).setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
        buildChips();
        refreshStatus();
    }

    void close() {
        final FrameLayout o = overlay;
        if (o == null) return;
        overlay = null;
        AudioFx.save();
        Dock.refreshAll();                       // the dock's EQ button shows On / Off
        o.animate().alpha(0f).setDuration(160).withEndAction(new Runnable() { @Override public void run() { root.removeView(o); } }).start();
    }

    // ------------------------------------------------------------ changes

    private void changed(boolean now) {
        long t = System.currentTimeMillis();
        if (now || t - lastPush > 33) {                 // heard while dragging, ~30 times a second at most
            lastPush = t;
            if (AudioFx.on) AudioFx.apply();
        }
        if (now) AudioFx.save();
        if (graph != null) graph.invalidate();
        refreshStatus();
    }

    private void refreshStatus() {
        if (status == null) return;
        String s = AudioFx.status(a);
        status.setText(s + (AudioFx.on ? "  ·  " + AudioFx.presetName() : ""));
        status.setTextColor(AudioFx.on ? 0xFF30D158 : SUB);
        if (graph != null) graph.setAlpha(AudioFx.on ? 1f : 0.55f);
        if (sliderRow != null) sliderRow.setAlpha(AudioFx.on ? 1f : 0.55f);
    }

    private void buildChips() {
        chips.removeAllViews();
        if (AudioFx.preset == AudioFx.MANUAL) chips.addView(chip("Manual", true, -2), chipLp());
        for (int i = 0; i < AudioFx.PRESET_NAMES.length; i++) chips.addView(chip(AudioFx.PRESET_NAMES[i], i == AudioFx.preset, i), chipLp());
    }

    private LinearLayout.LayoutParams chipLp() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, Ui.dp(42));
        l.rightMargin = Ui.dp(8);
        return l;
    }

    private TextView chip(String label, boolean sel, final int index) {
        TextView c = Ui.text(a, 16, sel ? 0xFF1C1C1E : Ui.WHITE, sel ? Ui.SEMI : Ui.MED);
        c.setText(label);
        c.setGravity(Gravity.CENTER);
        c.setPadding(Ui.dp(18), 0, Ui.dp(18), 0);
        c.setShadowLayer(0, 0, 0, 0);
        c.setBackground(new Ui.Glass(Ui.dp(21), sel ? 0xFFF2F2F7 : 0xFF3A3A3C));
        if (index >= 0) c.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                AudioFx.usePreset(index);
                if (!AudioFx.on) { AudioFx.on = true; toggle.invalidate(); }   // picking a preset means you want to hear it
                changed(true);
                buildChips();
            }
        });
        Ui.pressable(c);
        return c;
    }

    // ------------------------------------------------------------ On switch

    private View bigToggle() {
        View v = new View(a) {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float target = AudioFx.on ? 1f : 0f;
                if (togglePos < 0) togglePos = target;
                if (Math.abs(togglePos - target) > 0.01f) { togglePos += (target - togglePos) * 0.28f; postInvalidateOnAnimation(); }
                else togglePos = target;
                float l = getPaddingLeft(), t = getPaddingTop();
                float w = getWidth() - l - getPaddingRight(), h = getHeight() - t - getPaddingBottom(), r = h / 2f, k = togglePos;
                p.setColor(mix(0xFF39393D, 0xFF34C759, k));
                c.drawRoundRect(l, t, l + w, t + h, r, r, p);
                float cx = l + r + k * (w - 2 * r), cy = t + r;
                p.setColor(0x40000000);
                c.drawCircle(cx, cy + Ui.dp(1.5f), r - Ui.dp(3), p);
                p.setColor(0xFFFFFFFF);
                c.drawCircle(cx, cy, r - Ui.dp(3.5f), p);
            }
        };
        v.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(10), Ui.dp(10));   // switch 84x48, finger area 104x68
        v.setLayoutParams(MainActivity.sized(104, 68));
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) {
                AudioFx.setOn(!AudioFx.on);
                x.invalidate();
                Dock.refreshAll();
                refreshStatus();
            }
        });
        return v;
    }

    private static int mix(int c0, int c1, float t) {
        int a0 = c0 >>> 24, r0 = (c0 >> 16) & 255, g0 = (c0 >> 8) & 255, b0 = c0 & 255;
        int a1 = c1 >>> 24, r1 = (c1 >> 16) & 255, g1 = (c1 >> 8) & 255, b1 = c1 & 255;
        return ((int) (a0 + (a1 - a0) * t) << 24) | ((int) (r0 + (r1 - r0) * t) << 16)
                | ((int) (g0 + (g1 - g0) * t) << 8) | (int) (b0 + (b1 - b0) * t);
    }

    // ------------------------------------------------------------ Bass / Vocal / Surround

    private LinearLayout sliderRow;

    private void rebuildSliders() {
        if (sliderRow == null) return;
        sliderRow.removeAllViews();
        String[] names = {"Bass Boost", "Vocal Boost", "Surround"};
        for (int i = 0; i < 3; i++) {
            LinearLayout.LayoutParams l = MainActivity.lp(0, -2, 1);
            if (i > 0) l.leftMargin = Ui.dp(16);
            sliderRow.addView(new HSlider(names[i], i), l);
        }
        if (graph != null) graph.invalidate();
    }

    private final class HSlider extends View {
        private final String name;
        private final int which;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean dragging;

        HSlider(String name, int which) {
            super(a);
            this.name = name;
            this.which = which;
            setMinimumHeight(Ui.dp(84));
            tp.setTypeface(Ui.MED);
        }

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(84)); }

        private float get() { return which == 0 ? AudioFx.bass : which == 1 ? AudioFx.vocal : AudioFx.surround; }
        private void set(float v) {
            v = Math.max(0f, Math.min(1f, v));
            if (which == 0) AudioFx.bass = v; else if (which == 1) AudioFx.vocal = v; else AudioFx.surround = v;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            p.setColor(CARD);
            c.drawRoundRect(0, 0, w, h, Ui.dp(18), Ui.dp(18), p);
            tp.setTextSize(Ui.dp(16));
            tp.setColor(Ui.WHITE);
            tp.setTextAlign(Paint.Align.LEFT);
            c.drawText(name, Ui.dp(18), Ui.dp(28), tp);
            tp.setColor(get() > 0.005f ? BLUE : SUB);
            tp.setTextAlign(Paint.Align.RIGHT);
            c.drawText(get() > 0.005f ? Math.round(get() * 100) + "%" : "Off", w - Ui.dp(18), Ui.dp(28), tp);
            float l = Ui.dp(22), r = w - Ui.dp(22), y = h - Ui.dp(26), th = Ui.dp(8);
            p.setColor(0x40FFFFFF);
            c.drawRoundRect(l, y - th / 2, r, y + th / 2, th / 2, th / 2, p);
            float x = l + (r - l) * get();
            p.setColor(BLUE);
            c.drawRoundRect(l, y - th / 2, Math.max(l + th, x), y + th / 2, th / 2, th / 2, p);
            float kr = dragging ? Ui.dp(15) : Ui.dp(13);
            p.setColor(0x55000000);
            c.drawCircle(x, y + Ui.dp(1.5f), kr, p);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(x, y, kr, p);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float l = Ui.dp(22), r = getWidth() - Ui.dp(22);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    // fall through
                case MotionEvent.ACTION_MOVE:
                    float v = (e.getX() - l) / (r - l);
                    if (v < 0.03f) v = 0f;
                    set(v);
                    invalidate();
                    changed(false);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    invalidate();
                    changed(true);
                    return true;
            }
            return true;
        }
    }

    // ------------------------------------------------------------ Preamp + 10 bands, like Mac Music

    private final class Graph extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int active = -2;            // -1 = preamp, 0..9 = bands
        private long lastTap;
        private int lastTapCol = -3;
        private final float[] cx = new float[11];
        private float top, bottom;

        Graph() {
            super(a);
            tp.setTypeface(Ui.MED);
            tp.setTextAlign(Paint.Align.CENTER);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            setHapticFeedbackEnabled(true);
        }

        private float valueOf(int col) { return col < 0 ? AudioFx.preamp : AudioFx.bands[col]; }

        private float yOf(float db) { return top + (bottom - top) * (AudioFx.MAX_DB - db) / (2 * AudioFx.MAX_DB); }

        private void layoutCols() {
            float w = getWidth(), left = Ui.dp(64), pre = left + Ui.dp(40), start = pre + Ui.dp(70), end = w - Ui.dp(36);
            cx[0] = pre;                                    // preamp
            for (int i = 0; i < 10; i++) cx[i + 1] = start + (end - start) * i / 9f;
            top = Ui.dp(40);
            bottom = getHeight() - Ui.dp(44);
        }

        @Override protected void onDraw(Canvas c) {
            layoutCols();
            float w = getWidth(), h = getHeight();
            p.setStyle(Paint.Style.FILL);
            p.setColor(CARD);
            c.drawRoundRect(0, 0, w, h, Ui.dp(22), Ui.dp(22), p);

            // dB grid
            tp.setTextSize(Ui.dp(13));
            tp.setTextAlign(Paint.Align.RIGHT);
            for (int db = 12; db >= -12; db -= 6) {
                float y = yOf(db);
                p.setColor(db == 0 ? 0x4DFFFFFF : 0x1AFFFFFF);
                c.drawRect(Ui.dp(64), y - (db == 0 ? Ui.dp(0.8f) : Ui.dp(0.5f)), w - Ui.dp(20), y + Ui.dp(0.5f), p);
                tp.setColor(SUB);
                c.drawText((db > 0 ? "+" : "") + db + " dB", Ui.dp(54), y + Ui.dp(4.5f), tp);
            }
            // preamp separator
            p.setColor(0x26FFFFFF);
            float sep = (cx[0] + cx[1]) / 2f;
            c.drawRect(sep, top - Ui.dp(10), sep + Ui.dp(1), bottom + Ui.dp(10), p);

            // the curve through the ten bands (what you will actually hear, incl. Vocal Boost / Preamp)
            float[] tg = AudioFx.target();
            Path curve = new Path(), fill = new Path();
            float zero = yOf(0);
            for (int i = 0; i < 10; i++) {
                float x = cx[i + 1], y = yOf(Math.max(-AudioFx.MAX_DB, Math.min(AudioFx.MAX_DB, tg[i])));
                if (i == 0) { curve.moveTo(x, y); fill.moveTo(x, zero); fill.lineTo(x, y); }
                else {
                    float px = cx[i], py = yOf(Math.max(-AudioFx.MAX_DB, Math.min(AudioFx.MAX_DB, tg[i - 1]))), mx = (px + x) / 2f;
                    curve.cubicTo(mx, py, mx, y, x, y);
                    fill.cubicTo(mx, py, mx, y, x, y);
                }
            }
            fill.lineTo(cx[10], zero);
            fill.close();
            p.setShader(new LinearGradient(0, top, 0, bottom, 0x550A84FF, 0x100A84FF, Shader.TileMode.CLAMP));
            c.drawPath(fill, p);
            p.setShader(null);
            line.setStrokeWidth(Ui.dp(3));
            line.setColor(0xFF409CFF);
            c.drawPath(curve, line);

            // the 11 sliders
            for (int col = -1; col < 10; col++) {
                float x = cx[col + 1], v = valueOf(col), y = yOf(v);
                float tw = Ui.dp(5);
                p.setColor(0x26FFFFFF);
                c.drawRoundRect(x - tw / 2, top, x + tw / 2, bottom, tw / 2, tw / 2, p);
                p.setColor(col < 0 ? 0xFFFF9F0A : BLUE);
                c.drawRect(x - tw / 2, Math.min(y, zero), x + tw / 2, Math.max(y, zero), p);
                boolean act = col == active;
                float kr = act ? Ui.dp(16) : Ui.dp(13);
                p.setColor(0x66000000);
                c.drawCircle(x, y + Ui.dp(2), kr, p);
                p.setColor(0xFFFFFFFF);
                c.drawCircle(x, y, kr, p);
                tp.setTextAlign(Paint.Align.CENTER);
                tp.setTextSize(Ui.dp(14));
                tp.setColor(act ? Ui.WHITE : SUB);
                c.drawText(col < 0 ? "Preamp" : AudioFx.FREQ_LABEL[col], x, h - Ui.dp(16), tp);
                if (act) {                                   // value bubble while dragging
                    String s = (v > 0 ? "+" : "") + String.format(java.util.Locale.US, "%.1f", v) + " dB";
                    tp.setTextSize(Ui.dp(15));
                    float bw = tp.measureText(s) + Ui.dp(20), by = Math.max(Ui.dp(4), y - kr - Ui.dp(40));
                    float bl = Math.max(Ui.dp(4), Math.min(w - bw - Ui.dp(4), x - bw / 2));
                    p.setColor(0xF2F2F2F7);
                    c.drawRoundRect(bl, by, bl + bw, by + Ui.dp(30), Ui.dp(10), Ui.dp(10), p);
                    tp.setColor(0xFF1C1C1E);
                    c.drawText(s, bl + bw / 2, by + Ui.dp(21), tp);
                }
            }
            if (!AudioFx.on) {
                tp.setTextSize(Ui.dp(14));
                tp.setColor(SUB);
                tp.setTextAlign(Paint.Align.CENTER);
                c.drawText("Turn on the switch to hear the equalizer", w / 2f, Ui.dp(24), tp);
            }
        }

        private int colAt(float x) {
            int best = -2;
            float bd = Float.MAX_VALUE;
            for (int col = -1; col < 10; col++) {
                float d = Math.abs(x - cx[col + 1]);
                if (d < bd) { bd = d; best = col; }
            }
            return bd < Ui.dp(60) ? best : -2;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            layoutCols();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    active = colAt(e.getX());
                    if (active == -2) return false;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    long now = System.currentTimeMillis();
                    if (active == lastTapCol && now - lastTap < 320) {      // double-tap: back to 0 dB
                        setVal(active, 0f);
                        lastTap = 0;
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        invalidate();
                        changed(true);
                        return true;
                    }
                    lastTap = now;
                    lastTapCol = active;
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (active == -2) return false;
                    float db = AudioFx.MAX_DB - (e.getY() - top) / (bottom - top) * 2 * AudioFx.MAX_DB;
                    db = Math.max(-AudioFx.MAX_DB, Math.min(AudioFx.MAX_DB, Math.round(db * 2) / 2f));   // 0.5 dB steps
                    if (Math.abs(db) < 0.6f) db = 0f;                                          // easy to find 0
                    if (db != valueOf(active)) {
                        if (db == 0f) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        setVal(active, db);
                        changed(false);
                    }
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (active != -2) changed(true);
                    active = -2;
                    invalidate();
                    return true;
            }
            return true;
        }

        private void setVal(int col, float db) {
            if (col < 0) AudioFx.preamp = db;
            else {
                AudioFx.bands[col] = db;
                if (AudioFx.preset != AudioFx.MANUAL) { AudioFx.preset = AudioFx.MANUAL; buildChips(); chipScroll.scrollTo(0, 0); }
            }
        }
    }
}
