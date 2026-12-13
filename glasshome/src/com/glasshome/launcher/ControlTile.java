package com.glasshome.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** iOS / macOS Control Center style connectivity button: round icon (blue when on), name, and what it is connected to. */
final class ControlTile extends LinearLayout {
    private static int colorFor(int lvl) {
        if (lvl == Connectivity.CONNECTED) return Theme.accent();
        if (lvl == Connectivity.ON) return Theme.accent() & 0x00FFFFFF | 0x8C000000;
        return Theme.fill();
    }

    private final Dot dot;
    private final TextView sub;
    private final String name;
    private int level = -1;
    private String subText;

    ControlTile(Context c, int glyph, String name) {
        super(c);
        this.name = name;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setBackground(new Ui.Glass(Ui.dp(22)));
        Ui.lift(this, Ui.dp(22), 8);
        setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(14), Ui.dp(10));
        setClickable(true);
        Ui.pressable(this);

        dot = new Dot(c, glyph);
        addView(dot, new LayoutParams(Ui.dp(44), Ui.dp(44)));

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(VERTICAL);
        LayoutParams cl = new LayoutParams(0, -2, 1);
        cl.leftMargin = Ui.dp(11);
        addView(col, cl);
        TextView title = Ui.text(c, 18, Ui.WHITE, Ui.MED);
        title.setText(name);
        col.addView(title);
        sub = Ui.text(c, 15, Ui.DIM, Ui.REG);
        LayoutParams sl = new LayoutParams(-1, -2);
        sl.topMargin = Ui.dp(3);
        col.addView(sub, sl);
        setContentDescription(name);
    }

    /** @param lvl Connectivity.OFF / ON / CONNECTED */
    void set(int lvl, final String text) {
        if (lvl != level) {
            dot.level = lvl;
            dot.animateTo(colorFor(lvl), level >= 0);
            level = lvl;
            sub.setTextColor(lvl == Connectivity.CONNECTED ? Theme.text() : Theme.text2());
        }
        if (text.equals(subText)) return;
        boolean first = subText == null;
        subText = text;
        setContentDescription(name + ", " + text);
        if (first) { sub.setText(text); return; }
        sub.animate().cancel();
        sub.animate().alpha(0f).setDuration(120).withEndAction(new Runnable() {
            @Override public void run() { sub.setText(subText); sub.animate().alpha(1f).setDuration(180).start(); }
        }).start();
    }

    /** Appearance changed: recolour right away (the whole screen cross-fades anyway). */
    void retheme() {
        if (level < 0) return;
        dot.animateTo(colorFor(level), false);
        sub.setTextColor(level == Connectivity.CONNECTED ? Theme.text() : Theme.text2());
    }

    /** Dark Mode button: tap toggles Light / Dark, long-press opens Appearance. "A" badge = following Automatic. */
    static final class Moon extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Moon(Context c) {
            super(c);
            setBackground(new Ui.Glass(Ui.dp(22)));
        Ui.lift(this, Ui.dp(22), 8);
            setClickable(true);
            setLongClickable(true);
            Ui.pressable(this);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Ui.MED);
        }

        @Override protected void onDraw(Canvas c) {
            boolean auto = Theme.mode == Theme.AUTO && !Theme.overriding();
            setContentDescription("Dark Mode " + (Theme.dark ? "on" : "off") + (auto ? ", Automatic" : ""));
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Ui.dp(22);
            p.setColor(Theme.dark ? 0xFF5E5CE6 : Theme.fill());
            c.drawCircle(cx, cy, r, p);
            float g = r * 1.05f;
            Glyphs.draw(c, Glyphs.CRESCENT, cx - g / 2f, cy - g / 2f, g, Theme.dark ? 0xFFFFFFFF : Theme.text());
            if (auto) {
                float br = Ui.dp(9), bx = cx + r * 0.78f, by = cy + r * 0.78f;
                p.setColor(Theme.accent());
                c.drawCircle(bx, by, br, p);
                p.setColor(0xFFFFFFFF);
                p.setTextSize(br * 1.3f);
                c.drawText("A", bx, by + br * 0.45f, p);
            }
        }
    }

    /** Screensaver button: tap starts the default StandBy face, long-press opens the gallery. */
    static final class StandByButton extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        StandByButton(Context c) {
            super(c);
            setBackground(new Ui.Glass(Ui.dp(22)));
        Ui.lift(this, Ui.dp(22), 8);
            setClickable(true);
            setLongClickable(true);
            Ui.pressable(this);
            setContentDescription("Screensaver");
        }

        @Override protected void onDraw(Canvas c) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f, r = Ui.dp(22);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFF9F0A);
            c.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0xFFFFFFFF);
            p.setStrokeWidth(Ui.dp(2.2f));
            c.drawCircle(cx, cy, r * 0.55f, p);
            c.drawLine(cx, cy, cx, cy - r * 0.36f, p);
            c.drawLine(cx, cy, cx + r * 0.26f, cy + r * 0.12f, p);
        }
    }

    /** The round icon; its colour fades between states. */
    private static final class Dot extends View {
        private final int glyph;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private ValueAnimator anim;
        int level;

        Dot(Context c, int glyph) { super(c); this.glyph = glyph; p.setColor(Theme.fill()); }

        void animateTo(int color, boolean smooth) {
            if (anim != null) anim.cancel();
            if (!smooth) { p.setColor(color); invalidate(); return; }
            anim = ValueAnimator.ofArgb(p.getColor(), color);
            anim.setDuration(260);
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator a) { p.setColor((Integer) a.getAnimatedValue()); invalidate(); }
            });
            anim.start();
        }

        @Override protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight());
            c.drawCircle(getWidth() / 2f, getHeight() / 2f, s / 2f, p);
            float g = s * 0.5f;
            Glyphs.draw(c, glyph, (getWidth() - g) / 2f, (getHeight() - g) / 2f, g, level == Connectivity.OFF ? Theme.text() : 0xFFFFFFFF);
        }
    }
}
