package com.glasshome.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;

import java.util.ArrayList;
import java.util.List;

/**
 * iPad-style dark glass keyboard drawn by Glass Home itself, used only for Glass Home's own text boxes
 * (Wi-Fi password, app search). The unit's normal keyboard is untouched for every other app.
 * One view draws every key (cheap on this chip); a bubble pops above the key under your finger,
 * shift works once / double-tap for caps lock, delete repeats when held, 123 and #+= pages.
 */
final class GlassKeyboard extends View {
    private static final String BK = "\u0001BK", GO = "\u0001GO", SH = "\u0001SH", NUM = "\u0001123", SYM = "\u0001SYM",
            ABC = "\u0001ABC", SP = "\u0001SP", HIDE = "\u0001HIDE", GAP = "\u0001GAP";

    // each page: 4 rows of keys; a key is "label" or "label:weight"
    private static final String[][][] PAGES = {
            {   // letters
                    {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p", BK + ":1.5"},
                    {GAP + ":0.5", "a", "s", "d", "f", "g", "h", "j", "k", "l", GO + ":2"},
                    {SH + ":1.5", "z", "x", "c", "v", "b", "n", "m", ",", ".", SH + ":1"},
                    {NUM + ":1.5", SP + ":7.5", NUM + ":1.5", HIDE + ":1"}},
            {   // 123
                    {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0", BK + ":1.5"},
                    {GAP + ":0.5", "-", "/", ":", ";", "(", ")", "₹", "&", "@", GO + ":2"},
                    {SYM + ":1.5", ".", ",", "?", "!", "'", "\"", "_", "+", "=", SYM + ":1"},
                    {ABC + ":1.5", SP + ":7.5", ABC + ":1.5", HIDE + ":1"}},
            {   // #+=
                    {"[", "]", "{", "}", "#", "%", "^", "*", "<", ">", BK + ":1.5"},
                    {GAP + ":0.5", "\\", "|", "~", "$", "€", "£", "¥", "•", "`", GO + ":2"},
                    {NUM + ":1.5", ".", ",", "?", "!", "'", "\"", "_", "+", "=", NUM + ":1"},
                    {ABC + ":1.5", SP + ":7.5", ABC + ":1.5", HIDE + ":1"}},
    };

    private static final class Key {
        final String id; final float weight; final RectF r = new RectF();
        Key(String id, float weight) { this.id = id; this.weight = weight; }
        boolean special() { return id.charAt(0) == '\u0001'; }
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), tp = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<Key> keys = new ArrayList<>();
    private int page;
    private int shift;              // 0 off, 1 next letter, 2 caps lock
    private long lastShiftTap;
    private Key down;
    private EditText field;
    private String goLabel = "Done";
    private Runnable onGo;
    private boolean goEnabled = true, up;
    private final int bubble = Ui.dp(70), rowH = Ui.dp(58), padTop = Ui.dp(8), padBottom = Ui.dp(10), padSide = Ui.dp(6);

    GlassKeyboard(Context c) {
        super(c);
        tp.setTextAlign(Paint.Align.CENTER);
        tp.setTypeface(Ui.REG);
        tp.setColor(0xFFFFFFFF);
        setOutlineProvider(null);
        setElevation(Ui.dp(70));        // above sheets, dialogs and the dock
        setHapticFeedbackEnabled(true);
        build();
    }

    /** Full height incl. the transparent strip on top where key bubbles pop up. */
    int totalHeight() { return bubble + padTop + rowH * 4 + padBottom; }

    void attach(EditText f, String go, Runnable onGo) {
        field = f;
        goLabel = go;
        this.onGo = onGo;
        goEnabled = true;
        page = 0;
        shift = 0;
        try { f.setShowSoftInputOnFocus(false); } catch (Throwable ignored) {}   // never the unit's keyboard here
        invalidate();
    }

    void setGoEnabled(boolean on) { if (on != goEnabled) { goEnabled = on; invalidate(); } }

    boolean isUp() { return up; }

    void showIn(FrameLayout host) {
        if (getParent() != host) {
            if (getParent() != null) ((ViewGroup) getParent()).removeView(this);
            host.addView(this, new FrameLayout.LayoutParams(-1, totalHeight(), Gravity.BOTTOM));
        }
        if (up && getVisibility() == VISIBLE) return;
        up = true;
        setVisibility(VISIBLE);
        animate().cancel();
        setTranslationY(totalHeight());
        animate().translationY(0).setDuration(240).setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).withEndAction(null).start();
    }

    void hide() {
        if (!up) return;
        up = false;
        down = null;
        h.removeCallbacksAndMessages(null);
        animate().cancel();
        animate().translationY(totalHeight()).setDuration(200).withEndAction(new Runnable() {
            @Override public void run() { if (!up) setVisibility(GONE); }
        }).start();
    }

    // ------------------------------------------------------------ layout

    private void build() {
        keys.clear();
        for (String[] row : PAGES[page]) for (String k : row) {
            int c = k.lastIndexOf(':');
            boolean w = c > 0 && c < k.length() - 1 && Character.isDigit(k.charAt(c + 1)) && k.length() > 1;
            keys.add(w ? new Key(k.substring(0, c), Float.parseFloat(k.substring(c + 1))) : new Key(k, 1f));
        }
        place();
    }

    @Override protected void onSizeChanged(int w, int hh, int ow, int oh) { place(); }

    private void place() {
        int w = getWidth();
        if (w == 0) return;
        float gx = Ui.dp(4.5f), gy = Ui.dp(5);
        int i = 0;
        for (int r = 0; r < 4; r++) {
            String[] row = PAGES[page][r];
            float sum = 0;
            for (int k = 0; k < row.length; k++) sum += keys.get(i + k).weight;
            float unit = (w - 2 * padSide) / sum, x = padSide, y = bubble + padTop + r * rowH;
            for (int k = 0; k < row.length; k++, i++) {
                Key key = keys.get(i);
                key.r.set(x + gx, y + gy, x + key.weight * unit - gx, y + rowH - gy);
                x += key.weight * unit;
            }
        }
    }

    // ------------------------------------------------------------ drawing

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), top = bubble;
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xF51F1F21);                                  // iOS dark keyboard tray
        c.drawRect(0, top, w, getHeight(), p);
        p.setColor(0x33FFFFFF);
        c.drawRect(0, top, w, top + Math.max(1, Ui.dp(0.7f)), p);
        float rad = Ui.dp(7);
        for (Key k : keys) {
            if (GAP.equals(k.id)) continue;
            boolean special = k.special() && !SP.equals(k.id), pressed = k == down;
            int fill;
            if (GO.equals(k.id)) fill = goEnabled ? (pressed ? 0xFF409CFF : 0xFF0A84FF) : 0xFF3A3A3C;
            else if (SH.equals(k.id) && shift > 0) fill = pressed ? 0xFFD1D1D6 : 0xFFF2F2F7;
            else if (special) fill = pressed ? 0xFF6E6E73 : 0xFF3F3F42;
            else fill = pressed ? 0xFF8E8E93 : 0xFF636366;
            p.setColor(0x80000000);                              // key shadow
            c.drawRoundRect(k.r.left, k.r.top + Ui.dp(1.5f), k.r.right, k.r.bottom + Ui.dp(1.5f), rad, rad, p);
            p.setColor(fill);
            c.drawRoundRect(k.r, rad, rad, p);
            label(c, k);
        }
        if (down != null && !down.special()) pop(c, down);
    }

    private void label(Canvas c, Key k) {
        float cx = k.r.centerX(), cy = k.r.centerY(), kh = k.r.height();
        tp.setColor(0xFFFFFFFF);
        if (BK.equals(k.id)) { backspace(c, cx, cy, kh * 0.42f); return; }
        if (SH.equals(k.id)) { shiftArrow(c, cx, cy, kh * 0.44f); return; }
        if (HIDE.equals(k.id)) { hideGlyph(c, cx, cy, kh * 0.5f); return; }
        String s;
        float size = kh * 0.30f;
        if (GO.equals(k.id)) { s = goLabel; tp.setColor(goEnabled ? 0xFFFFFFFF : 0x66FFFFFF); }
        else if (NUM.equals(k.id)) s = "123";
        else if (SYM.equals(k.id)) s = "#+=";
        else if (ABC.equals(k.id)) s = "ABC";
        else if (SP.equals(k.id)) { s = "space"; tp.setColor(0x99FFFFFF); }
        else { s = shown(k.id); size = kh * 0.42f; }
        tp.setTypeface(GO.equals(k.id) ? Ui.SEMI : Ui.REG);
        tp.setTextSize(size);
        c.drawText(s, cx, cy - (tp.descent() + tp.ascent()) / 2f, tp);
    }

    private String shown(String id) { return page == 0 && shift > 0 ? id.toUpperCase() : id; }

    /** The iOS bubble that grows out of the key you're touching. */
    private void pop(Canvas c, Key k) {
        float bw = Math.max(k.r.width() * 1.35f, Ui.dp(64)), bh = k.r.height() + Ui.dp(52);
        float cx = k.r.centerX(), l = Math.max(Ui.dp(2), Math.min(getWidth() - bw - Ui.dp(2), cx - bw / 2f)), b = k.r.bottom, t = b - bh;
        Path path = new Path();
        float rr = Ui.dp(12), neck = k.r.top + Ui.dp(4);
        path.addRoundRect(new RectF(l, t, l + bw, neck), rr, rr, Path.Direction.CW);
        path.addRoundRect(new RectF(k.r.left, neck - rr, k.r.right, b), Ui.dp(7), Ui.dp(7), Path.Direction.CW);
        p.setColor(0x66000000);
        c.save(); c.translate(0, Ui.dp(2)); c.drawPath(path, p); c.restore();
        p.setColor(0xFF8E8E93);
        c.drawPath(path, p);
        tp.setColor(0xFFFFFFFF);
        tp.setTypeface(Ui.REG);
        tp.setTextSize(Ui.dp(38));
        float ty = (t + neck) / 2f;
        c.drawText(shown(k.id), l + bw / 2f, ty - (tp.descent() + tp.ascent()) / 2f, tp);
    }

    private void backspace(Canvas c, float cx, float cy, float s) {
        Path b = new Path();
        float w = s * 1.25f, hh = s * 0.8f, l = cx - w / 2f, r = cx + w / 2f;
        b.moveTo(l, cy); b.lineTo(l + s * 0.38f, cy - hh / 2f); b.lineTo(r, cy - hh / 2f); b.lineTo(r, cy + hh / 2f); b.lineTo(l + s * 0.38f, cy + hh / 2f); b.close();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(1.8f));
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(0xFFFFFFFF);
        c.drawPath(b, p);
        float xc = cx + s * 0.16f, d = hh * 0.22f;
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(xc - d, cy - d, xc + d, cy + d, p);
        c.drawLine(xc - d, cy + d, xc + d, cy - d, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void shiftArrow(Canvas c, float cx, float cy, float s) {
        Path a = new Path();
        float hw = s * 0.5f, top = cy - s * 0.5f, mid = cy + s * 0.02f, bot = cy + s * 0.42f, stem = s * 0.22f;
        a.moveTo(cx, top); a.lineTo(cx + hw, mid); a.lineTo(cx + stem, mid); a.lineTo(cx + stem, bot);
        a.lineTo(cx - stem, bot); a.lineTo(cx - stem, mid); a.lineTo(cx - hw, mid); a.close();
        int col = shift > 0 ? 0xFF1C1C1E : 0xFFFFFFFF;
        p.setColor(col);
        p.setStrokeJoin(Paint.Join.ROUND);
        if (shift > 0) { p.setStyle(Paint.Style.FILL); c.drawPath(a, p); }
        else { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Ui.dp(1.8f)); c.drawPath(a, p); }
        if (shift == 2) { p.setStyle(Paint.Style.FILL); c.drawRect(cx - stem, bot + s * 0.12f, cx + stem, bot + s * 0.24f, p); }
        p.setStyle(Paint.Style.FILL);
    }

    private void hideGlyph(Canvas c, float cx, float cy, float s) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Ui.dp(1.6f));
        p.setColor(0xFFFFFFFF);
        RectF box = new RectF(cx - s * 0.55f, cy - s * 0.42f, cx + s * 0.55f, cy + s * 0.12f);
        c.drawRoundRect(box, Ui.dp(3), Ui.dp(3), p);
        p.setStyle(Paint.Style.FILL);
        for (int r = 0; r < 2; r++) for (int i = 0; i < 4; i++)
            c.drawCircle(box.left + box.width() * (0.2f + i * 0.2f), box.top + box.height() * (0.33f + r * 0.34f), Ui.dp(1.2f), p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        float y = cy + s * 0.3f, d = s * 0.16f;
        c.drawLine(cx - d, y, cx, y + d * 0.8f, p);
        c.drawLine(cx, y + d * 0.8f, cx + d, y, p);
        p.setStyle(Paint.Style.FILL);
    }

    // ------------------------------------------------------------ touch

    private Key at(float x, float y) {
        for (Key k : keys) if (!GAP.equals(k.id) && x >= k.r.left - Ui.dp(4) && x <= k.r.right + Ui.dp(4) && y >= k.r.top - Ui.dp(5) && y <= k.r.bottom + Ui.dp(5)) return k;
        return null;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (y < bubble) return false;                    // the clear strip above the tray isn't ours
                down = at(x, y);
                if (down != null) {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    if (BK.equals(down.id)) { backspaceOnce(); h.postDelayed(repeat, 420); }
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE: {
                Key k = at(x, y);
                if (k != down && down != null && !BK.equals(down.id)) { down = k; invalidate(); }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                Key k = down;
                down = null;
                h.removeCallbacks(repeat);
                if (k != null && !BK.equals(k.id)) press(k);
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                down = null;
                h.removeCallbacks(repeat);
                invalidate();
                return true;
        }
        return true;
    }

    private final Runnable repeat = new Runnable() {
        @Override public void run() {
            if (down == null || !BK.equals(down.id)) return;
            backspaceOnce();
            h.postDelayed(this, 60);
        }
    };

    private void press(Key k) {
        String id = k.id;
        if (SH.equals(id)) {
            long now = System.currentTimeMillis();
            if (shift == 2) shift = 0;
            else if (shift == 1 && now - lastShiftTap < 350) shift = 2;
            else shift = shift == 0 ? 1 : 0;
            lastShiftTap = now;
        } else if (NUM.equals(id)) { page = 1; build(); }
        else if (SYM.equals(id)) { page = 2; build(); }
        else if (ABC.equals(id)) { page = 0; build(); }
        else if (HIDE.equals(id)) hide();
        else if (GO.equals(id)) { if (goEnabled && onGo != null) onGo.run(); }
        else if (SP.equals(id)) type(" ");
        else {
            type(shown(id));
            if (page == 0 && shift == 1) shift = 0;
        }
        invalidate();
    }

    private void type(String s) {
        if (field == null) return;
        Editable ed = field.getText();
        int a = field.getSelectionStart(), b = field.getSelectionEnd();
        if (a < 0 || b < 0) { a = b = ed.length(); }
        ed.replace(Math.min(a, b), Math.max(a, b), s);
    }

    private void backspaceOnce() {
        if (field == null) return;
        Editable ed = field.getText();
        int a = field.getSelectionStart(), b = field.getSelectionEnd();
        if (a < 0 || b < 0) { a = b = ed.length(); }
        if (a != b) ed.delete(Math.min(a, b), Math.max(a, b));
        else if (a > 0) ed.delete(a - 1, a);
    }
}
