package com.glasshome.launcher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;

/**
 * Apple Music's "living" Now Playing background: soft blobs in the cover's own colours, drifting slowly
 * over a deep base. Shared by the Music screen and the Music screensaver.
 */
final class Mesh {
    /** Apple Music's own red/purple when there's no cover. */
    private static final int[] DEFAULT = {0xFF5B1A2E, 0xFFB0213F, 0xFF3A1F6B, 0xFF7A2D5A};
    int[] cols = DEFAULT.clone();
    private Bitmap src;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    void setArt(Bitmap b) {
        if (b == src) return;
        src = b;
        cols = b == null ? DEFAULT.clone() : palette(b);
    }

    /** Four colours from the cover: its corners and centre, made richer and darker so white text stays readable. */
    private static int[] palette(Bitmap b) {
        try {
            Bitmap s = Bitmap.createScaledBitmap(b, 4, 4, true);
            int[] at = {s.getPixel(0, 0), s.getPixel(3, 1), s.getPixel(1, 3), s.getPixel(2, 2)};
            if (s != b) s.recycle();
            int[] out = new int[4];
            float[] hsv = new float[3];
            for (int i = 0; i < 4; i++) {
                Color.colorToHSV(at[i], hsv);
                hsv[1] = Math.min(1f, hsv[1] * 1.35f + 0.08f);
                hsv[2] = Math.max(0.22f, Math.min(0.72f, hsv[2] * 0.9f));
                out[i] = Color.HSVToColor(hsv);
            }
            return out;
        } catch (Throwable t) {
            return DEFAULT.clone();
        }
    }

    private Bitmap small;
    private Canvas smallC;
    private long smallAt;
    private float smallDim = -1;
    private int[] smallCols;
    private final Paint blit = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final android.graphics.Rect dst = new android.graphics.Rect();

    /**
     * Same picture as draw(), but painted into a 1/8-size bitmap at most 5 times a second and stretched
     * (the blobs are soft and move slowly, so it looks the same). Saves the slow GPU ~6 full-screen fills a frame.
     */
    void drawFast(Canvas c, float w, float h, float dim) {
        int sw = Math.max(16, Math.round(w / 8f)), sh = Math.max(9, Math.round(h / 8f));
        long now = SystemClock.uptimeMillis();
        if (small == null || small.getWidth() != sw || small.getHeight() != sh) {
            small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
            smallC = new Canvas(small);
            smallAt = 0;
        }
        if (now - smallAt >= 50 || dim != smallDim || smallCols != cols) {
            smallAt = now;
            smallDim = dim;
            smallCols = cols;
            draw(smallC, sw, sh, dim);
        }
        dst.set(0, 0, Math.round(w), Math.round(h));
        c.drawBitmap(small, null, dst, blit);
    }

    private final RadialGradient[] blob = new RadialGradient[4];
    private final int[] blobCol = new int[4];
    private final float[] blobR = new float[4];
    private final android.graphics.Matrix blobM = new android.graphics.Matrix();

    /** dim: 1 = full colour, 0.5 = half as bright (screensaver / night). */
    void draw(Canvas c, float w, float h, float dim) {
        double t = SystemClock.uptimeMillis() / 1000.0;
        p.setShader(null);
        p.setColor(scale(cols[0], 0.45f * dim));
        c.drawRect(0, 0, w, h, p);
        float r = Math.max(w, h) * 0.62f;
        for (int i = 0; i < 4; i++) {
            double ph = i * 1.7;
            float cx = w * (0.5f + 0.42f * (float) Math.sin(t * 0.045 + ph));
            float cy = h * (0.5f + 0.38f * (float) Math.cos(t * 0.037 + ph * 1.3));
            int col = scale(cols[i], dim);
            if (blobCol[i] != col || blobR[i] != r) {        // a new gradient only when the colour or size changes
                blobCol[i] = col;
                blobR[i] = r;
                blob[i] = new RadialGradient(0, 0, r, (0xB0 << 24) | (col & 0xFFFFFF), col & 0x00FFFFFF, Shader.TileMode.CLAMP);
            }
            blobM.setTranslate(cx, cy);
            blob[i].setLocalMatrix(blobM);
            p.setShader(blob[i]);
            c.drawRect(0, 0, w, h, p);
        }
        p.setShader(null);
        p.setColor(0x33000000);                    // keeps white text crisp on bright covers
        c.drawRect(0, 0, w, h, p);
    }

    private static int scale(int c, float f) {
        return 0xFF000000 | (Math.round(((c >> 16) & 255) * f) << 16) | (Math.round(((c >> 8) & 255) * f) << 8) | Math.round((c & 255) * f);
    }

    /** As a view background: redraws about 12 times a second while its view is on screen. */
    static final class Bg extends Drawable {
        final Mesh mesh = new Mesh();
        private final Choreographer frames = Choreographer.getInstance();
        private boolean posted;
        private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
            @Override public void doFrame(long t) {
                posted = false;
                invalidateSelf();
            }
        };
        @Override public void draw(Canvas c) {
            mesh.drawFast(c, getBounds().width(), getBounds().height(), 1f);
            Callback cb = getCallback();
            if (!posted && cb instanceof View && ((View) cb).isShown() && ((View) cb).getWindowVisibility() == View.VISIBLE) {
                posted = true;
                frames.postFrameCallbackDelayed(frame, 50);   // the small picture only changes every 50 ms: no need to redraw 60 times a second
            }
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
