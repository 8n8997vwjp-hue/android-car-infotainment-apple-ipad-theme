package com.glasshome.launcher;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.Random;

/**
 * Wallpapers drawn in code, in ten different styles (not ten colours of one style): soft mesh, layered liquid
 * waves, misty hills, desert dunes, city bokeh, the Milky Way, low-poly, silk ribbons, paper-cut rings and an
 * ocean sunset, plus the original Glass Home look. Drawn once at the screen's size into a bitmap (software canvas,
 * so blurs and soft shadows are free of GPU limits), then shown as a plain picture: nothing animates, nothing costs
 * anything afterwards. The same file is used by Glass Home and Glass Walls.
 */
final class WallArt {
    private WallArt() {}

    static final int CLASSIC = 0, MESH = 1, WAVES = 2, HILLS = 3, DUNES = 4, BOKEH = 5, STARS = 6, POLY = 7, SILK = 8, RINGS = 9, HORIZON = 10,
            LIQUID = 11, BANDS = 12, LAKE = 13, RIBBON = 14, BLOOM = 15;

    static final class Spec {
        final String name;
        final int kind;
        final int[] c;
        final long seed;

        Spec(String name, int kind, long seed, int... c) { this.name = name; this.kind = kind; this.seed = seed; this.c = c; }
    }

    /** The whole collection. The first six are the ones offered right in Glass Home's Appearance screen. */
    static final Spec[] ALL = {
            new Spec("Classic", CLASSIC, 7, 0xFF0E6B6E, 0xFF04232E),
            new Spec("Liquid Glass", LIQUID, 71, 0xFF0A0F2E, 0xFF2F6BFF, 0xFFFF4FA3, 0xFFFFB347, 0xFF7A5CFF),
            new Spec("Twilight", MESH, 11, 0xFF1A0E24, 0xFFF2A93B, 0xFFC2185B, 0xFF7A2E7E, 0xFF3A1C6E),
            new Spec("Midnight Waves", WAVES, 3, 0xFF0B1638, 0xFF03060F, 0xFF1E3A8A, 0xFF2F5BD9, 0xFF5B4BD6, 0xFF7FA8FF),
            new Spec("Alpine Dusk", HILLS, 21, 0xFF2B1F4F, 0xFFF29A6B, 0xFFFFD9A0, 0xFF6A6FA8, 0xFF141833),
            new Spec("Milky Way", STARS, 5, 0xFF02040C, 0xFF0D1638, 0xFF3A2A5C, 0xFFB8A6FF),
            new Spec("Silk Rose", SILK, 9, 0xFF14070D, 0xFFFF6FA8, 0xFFFFC27A, 0xFFB03A7A, 0xFFFF9EC4),
            new Spec("Aurora", MESH, 31, 0xFF04161C, 0xFF30E3A0, 0xFF38B6FF, 0xFF7A5CFF, 0xFF0E6B6E),
            new Spec("Coral Waves", WAVES, 17, 0xFF3A0F1F, 0xFF12040A, 0xFFB3264A, 0xFFE8513F, 0xFFFF8A5B, 0xFFFFC07A),
            new Spec("Mint Waves", WAVES, 23, 0xFF06302E, 0xFF020F0E, 0xFF0E6B6E, 0xFF20A38F, 0xFF55D6B4, 0xFFB8F5D8),
            new Spec("Misty Pines", HILLS, 41, 0xFF8FA6B8, 0xFFD9E2E8, 0xFFFFFFFF, 0xFF7E93A0, 0xFF1F2C33),
            new Spec("Desert Dunes", DUNES, 13, 0xFF3D6FB0, 0xFFF7C99A, 0xFFF0A65E, 0xFF8A4A22),
            new Spec("City Lights", BOKEH, 19, 0xFF0B0A12, 0xFF1C1020, 0xFFFFB347, 0xFFFF6A3D, 0xFFFFE7B0, 0xFFFF3D7F),
            new Spec("Neon Night", BOKEH, 29, 0xFF050814, 0xFF120A2A, 0xFF00E0FF, 0xFFFF2BD6, 0xFF7A5CFF, 0xFF2BFFB5),
            new Spec("Low Poly Ocean", POLY, 37, 0xFF0B2A5B, 0xFF1E8FA8, 0xFF051226, 0xFF0E5A6E),
            new Spec("Low Poly Sunset", POLY, 43, 0xFFFF9A5B, 0xFFB3264A, 0xFF3A1C6E, 0xFF140A2A),
            new Spec("Silk Blue", SILK, 47, 0xFF040A18, 0xFF2F8CFF, 0xFF5AE0FF, 0xFF4B3BD6, 0xFF9AB8FF),
            new Spec("Violet Rings", RINGS, 53, 0xFF140A2A, 0xFF7A5CFF, 0xFFFF6FA8),
            new Spec("Ember Rings", RINGS, 59, 0xFF1A0804, 0xFFFF7A1A, 0xFFFFD36B),
            new Spec("Ocean Sunset", HORIZON, 61, 0xFF241A4A, 0xFFF08A5B, 0xFFFFD27A, 0xFF0E2A4A),
            new Spec("Graphite", MESH, 67, 0xFF0D0E11, 0xFF4A5060, 0xFF2A2D33, 0xFF7A8494, 0xFF1C1F26),
            new Spec("Glass Lagoon", LIQUID, 73, 0xFF031A1E, 0xFF14C8A8, 0xFF2F8CFF, 0xFFB8F5D8, 0xFF0E6B6E),
            new Spec("Glass Sunrise", LIQUID, 79, 0xFF2A0A1A, 0xFFFF7A45, 0xFFFFD36B, 0xFFFF4F7B, 0xFF8A2BE2),
            new Spec("Glass Night", LIQUID, 83, 0xFF020308, 0xFF3A5BD9, 0xFF9A4BFF, 0xFF1EC8FF, 0xFF141A40),
            // in the spirit of the dashboard, phone and Mac wallpapers of 2026 (drawn here, nothing copied)
            new Spec("Dash Bands", BANDS, 101, 0xFF07090F, 0xFF2F6BFF, 0xFF1EC8FF, 0xFF7A5CFF, 0xFFFF4FA3),
            new Spec("Dash Bands Sunset", BANDS, 103, 0xFF0F0606, 0xFFFF7A45, 0xFFFFC24B, 0xFFFF4F7B, 0xFFB03A7A),
            new Spec("Dash Bands Mint", BANDS, 107, 0xFF03100E, 0xFF20C997, 0xFF5AE0FF, 0xFFB8F5D8, 0xFF2F8CFF),
            new Spec("Lake Dusk", LAKE, 109, 0xFF1B2350, 0xFFF29A6B, 0xFFFFD9A0, 0xFF2A2E5E, 0xFF0C1030),
            new Spec("Lake Dawn", LAKE, 113, 0xFF6F9BD1, 0xFFFFC9A8, 0xFFFFF1D6, 0xFF5B78A6, 0xFF26385C),
            new Spec("Hello Ribbon", RIBBON, 127, 0xFF05060C, 0xFF2F6BFF, 0xFF9A4BFF, 0xFFFF4FA3, 0xFFFFB347),
            new Spec("Ribbon Aqua", RIBBON, 131, 0xFF020A10, 0xFF14C8A8, 0xFF2F8CFF, 0xFF5AE0FF, 0xFFB8F5D8),
            new Spec("Bloom", BLOOM, 137, 0xFF080410, 0xFFFF4FA3, 0xFF9A4BFF, 0xFF2F6BFF, 0xFFFFB347),
            new Spec("Bloom Amber", BLOOM, 139, 0xFF0C0603, 0xFFFF7A1A, 0xFFFFD36B, 0xFFFF4F7B, 0xFFB03A7A)};

    static Bitmap render(Spec s, int w, int h) {
        Bitmap b = Bitmap.createBitmap(Math.max(8, w), Math.max(8, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Random r = new Random(s.seed);
        int[] k = s.c;
        switch (s.kind) {
            case MESH: mesh(c, w, h, r, k); break;
            case WAVES: waves(c, w, h, r, k); break;
            case HILLS: hills(c, w, h, r, k); break;
            case DUNES: dunes(c, w, h, r, k); break;
            case BOKEH: bokeh(c, w, h, r, k); break;
            case STARS: stars(c, w, h, r, k); break;
            case POLY: poly(c, w, h, r, k); break;
            case SILK: silk(c, w, h, r, k); break;
            case RINGS: rings(c, w, h, r, k); break;
            case HORIZON: horizon(c, w, h, r, k); break;
            case LIQUID: liquid(c, w, h, r, k); break;
            case BANDS: bands(c, w, h, r, k); break;
            case LAKE: lake(c, w, h, r, k); break;
            case RIBBON: ribbon(c, w, h, r, k); break;
            case BLOOM: bloom(c, w, h, r, k); break;
            default: classic(c, w, h, r, k);
        }
        return b;
    }

    // ------------------------------------------------------------ the styles

    /** The original Glass Home wallpaper: sea green, warm glows, soft light ripples. */
    private static void classic(Canvas c, int w, int h, Random r, int[] k) {
        Paint p = paint();
        p.setShader(new LinearGradient(0, 0, 0, h, k[0], k[1], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        glow(c, p, w * 0.20f, h * 0.05f, w * 0.55f, 0x8836C9A8);
        glow(c, p, w * 0.85f, h * 0.20f, w * 0.40f, 0x5530B0C7);
        glow(c, p, w * 0.72f, h * 0.78f, w * 0.30f, 0x88FF8A3D);
        glow(c, p, w * 0.58f, h * 0.70f, w * 0.14f, 0x66FFB347);
        glow(c, p, w * 0.10f, h * 0.95f, w * 0.35f, 0x55104B6B);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        float u = w / 1280f;
        for (int i = 0; i < 14; i++) {
            float y0 = h * (0.05f + 0.06f * i) + r.nextFloat() * 20 * u;
            Path wave = new Path();
            wave.moveTo(-20, y0);
            for (float x = 0; x <= w + 40; x += w / 6f)
                wave.quadTo(x + w / 12f, y0 + (r.nextFloat() - 0.5f) * h * 0.08f, x + w / 6f, y0 + (r.nextFloat() - 0.5f) * h * 0.04f);
            p.setStrokeWidth(Math.max(1, (1 + r.nextFloat() * 2) * u));
            p.setColor(0x0FFFFFFF + ((int) (r.nextFloat() * 12) << 24));
            c.drawPath(wave, p);
        }
        p.setStyle(Paint.Style.FILL);
        shade(c, p, w, h, 0x66);
    }

    /** Big soft colour fields melting into each other, no lines at all. */
    private static void mesh(Canvas c, int w, int h, Random r, int[] k) {
        Paint p = paint();
        c.drawColor(k[0]);
        float m = Math.max(w, h);
        for (int pass = 0; pass < 2; pass++)                        // two layers of colour fields: rich, still soft
            for (int i = 1; i < k.length; i++) {
                float x = w * (0.05f + r.nextFloat() * 0.9f), y = h * (0.0f + r.nextFloat() * 1.0f), rad = m * (pass == 0 ? 0.42f + r.nextFloat() * 0.2f : 0.22f + r.nextFloat() * 0.16f);
                int col = k[i] & 0xFFFFFF;
                p.setShader(new RadialGradient(x, y, rad, new int[]{0xF0000000 | col, 0x8C000000 | col, col}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, rad, p);
            }
        p.setShader(new RadialGradient(w / 2f, h / 2f, m * 0.75f, 0x00000000, 0x73000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
    }

    /** Layered liquid waves, each casting a soft shadow on the one behind and catching light on its crest. */
    private static void waves(Canvas c, int w, int h, Random r, int[] k) {
        Paint p = paint();
        p.setShader(new LinearGradient(0, 0, 0, h, k[0], k[1], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        glow(c, p, w * 0.75f, h * 0.15f, w * 0.45f, (0x66 << 24) | (k[k.length - 1] & 0xFFFFFF));
        int layers = k.length - 2;
        Paint sh = paint();
        sh.setMaskFilter(new BlurMaskFilter(Math.max(4, h * 0.03f), BlurMaskFilter.Blur.NORMAL));
        sh.setColor(0x80000000);
        Paint crest = paint();
        crest.setStyle(Paint.Style.STROKE);
        crest.setStrokeWidth(Math.max(1.5f, h * 0.003f));
        crest.setMaskFilter(new BlurMaskFilter(Math.max(1, h * 0.002f), BlurMaskFilter.Blur.NORMAL));
        for (int i = 0; i < layers; i++) {
            float base = h * (0.38f + 0.15f * i), amp = h * (0.05f + 0.012f * i), f = 0.9f + 0.4f * i, ph = r.nextFloat() * 6.28f;
            Path fill = new Path(), top = new Path();
            fill.moveTo(0, h);
            for (int s = 0; s <= 64; s++) {
                float x = w * s / 64f;
                float y = base + amp * (float) Math.sin(6.283f * f * s / 64f + ph) + amp * 0.35f * (float) Math.sin(6.283f * f * 2.3f * s / 64f + ph * 1.7f);
                fill.lineTo(x, y);
                if (s == 0) top.moveTo(x, y); else top.lineTo(x, y);
            }
            fill.lineTo(w, h);
            fill.close();
            c.save();
            c.translate(0, -h * 0.012f);                              // the shadow falls back onto the layer behind
            c.drawPath(fill, sh);
            c.restore();
            int col = k[2 + i];
            p.setShader(new LinearGradient(0, base - amp, 0, h, col, mix(col, 0xFF000000, 0.6f), Shader.TileMode.CLAMP));
            c.drawPath(fill, p);
            crest.setColor(0x59FFFFFF);
            c.drawPath(top, crest);
        }
        p.setShader(null);
    }

    /** Sun low in a warm sky, ridges of mountains fading into mist, darker as they come closer. */
    private static void hills(Canvas c, int w, int h, Random r, int[] k) {
        Paint p = paint();
        p.setShader(new LinearGradient(0, 0, 0, h * 0.7f, k[0], k[1], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        float sx = w * 0.68f, sy = h * 0.42f;
        glow(c, p, sx, sy, w * 0.38f, (0x88 << 24) | (k[2] & 0xFFFFFF));
        p.setShader(null);
        p.setColor(k[2]);
        c.drawCircle(sx, sy, w * 0.045f, p);
        int n = 5;
        for (int i = 0; i < n; i++) {
            float t = i / (float) (n - 1);
            float base = h * (0.50f + 0.11f * i);
            Path ridge = ridge(r, w, h, base, h * (0.26f - 0.035f * i), 7 - i / 2);
            p.setShader(null);
            p.setColor(mix(k[3], k[4], (float) Math.pow(t, 0.8)));
            c.drawPath(ridge, p);
            p.setShader(new LinearGradient(0, base - h * 0.06f, 0, base + h * 0.05f,
                    (0x3A << 24) | (k[1] & 0xFFFFFF), k[1] & 0xFFFFFF, Shader.TileMode.CLAMP));
            c.drawPath(ridge, p);                                      // a little mist in the valley
        }
        p.setShader(null);
    }

    /** Smooth dunes, each lit on one side and in shadow on the other, under a pale sky. */
    private static void dunes(Canvas c, int w, int h, Random r, int[] k) {
        Paint p = paint();
        p.setShader(new LinearGradient(0, 0, 0, h * 0.55f, k[0], k[1], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        for (int i = 0; i < 5; i++) {
            float base = h * (0.45f + 0.12f * i), peakX = w * (0.15f + r.nextFloat() * 0.7f), peakY = base - h * (0.10f + r.nextFloat() * 0.08f);
            Path d = new Path();
            d.moveTo(-w * 0.1f, base + h * 0.05f);
            d.cubicTo(peakX - w * 0.35f, base, peakX - w * 0.12f, peakY, peakX, peakY);
            d.cubicTo(peakX + w * 0.15f, peakY + h * 0.02f, peakX + w * 0.35f, base + h * 0.04f, w * 1.1f, base);
            d.lineTo(w * 1.1f, h);
            d.lineTo(-w * 0.1f, h);
            d.close();
            float t = i / 4f;
            int light = mix(k[2], k[3], t * 0.5f), dark = mix(k[3], 0xFF000000, 0.2f + t * 0.3f);
            p.setShader(new LinearGradient(peakX - w * 0.08f, 0, peakX + w * 0.04f, 0, light, dark, Shader.TileMode.CLAMP));
            c.drawPath(d, p);
        }
        p.setShader(null);
        shade(c, p, w, h, 0x40);
    }

    /** Out-of-focus city lights: big soft discs behind, smaller sharper ones in front. */
    private static void bokeh(Canvas c, int w, int h, Random r, int[] k) {
        Paint p = paint();
        p.setShader(new LinearGradient(0, 0, w, h, k[0], k[1], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        float u = w / 1280f;
        for (int layer = 0; layer < 3; layer++) {
            int count = layer == 0 ? 14 : layer == 1 ? 24 : 30;
            for (int i = 0; i < count; i++) {
                float rad = u * (layer == 0 ? 90 + r.nextFloat() * 90 : layer == 1 ? 35 + r.nextFloat() * 45 : 10 + r.nextFloat() * 20);
                float x = r.nextFloat() * w, y = h * (0.2f + r.nextFloat() * 0.8f);
                int col = k[2 + r.nextInt(k.length - 2)];
                p.setMaskFilter(new BlurMaskFilter(Math.max(1, rad * (layer == 0 ? 0.5f : layer == 1 ? 0.18f : 0.06f)), BlurMaskFilter.Blur.NORMAL));
                p.setColor(((layer == 0 ? 0x40 : layer == 1 ? 0x66 : 0x99) << 24) | (col & 0xFFFFFF));
                c.drawCircle(x, y, rad, p);
            }
        }
        p.setMaskFilter(null);
        shade(c, p, w, h, 0x55);
    }

    /** The Milky Way: a dense, glowing band of stars over a dark ridge, a faint glow on the horizon. */
    private static void stars(Canvas c, int w, int h, Random r, int[] k) {
        Paint p = paint();
        p.setShader(new LinearGradient(0, 0, 0, h, new int[]{k[0], k[1], k[2]}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        c.save();                                                       // the band, from lower left to upper right
        c.rotate(-28, w / 2f, h / 2f);
        Paint band = paint();
        band.setMaskFilter(new BlurMaskFilter(Math.max(6, h * 0.09f), BlurMaskFilter.Blur.NORMAL));
        band.setColor((0x38 << 24) | (k[3] & 0xFFFFFF));
        c.drawOval(new RectF(-w * 0.2f, h * 0.38f, w * 1.2f, h * 0.62f), band);
        band.setColor(0x26FFFFFF);
        c.drawOval(new RectF(-w * 0.1f, h * 0.46f, w * 1.1f, h * 0.54f), band);
        c.restore();
        double ang = Math.toRadians(-28), cs = Math.cos(ang), sn = Math.sin(ang);
        float u = w / 1280f;
        for (int i = 0; i < 1400; i++) {
            float x = r.nextFloat() * w, y = r.nextFloat() * h * 0.85f;
            double ry = -(x - w / 2.0) * sn + (y - h / 2.0) * cs;                 // distance from the band's middle line
            double near = Math.exp(-(ry * ry) / (2 * (h * 0.12) * (h * 0.12)));
            if (r.nextFloat() > 0.18 + 0.82 * near) continue;
            float size = u * (0.5f + r.nextFloat() * (r.nextFloat() < 0.04f ? 2.2f : 1.0f));
            p.setColor(((int) (90 + r.nextFloat() * 165) << 24) | 0xFFFFFF);
            c.drawCircle(x, y, size, p);
        }
        glow(c, p, w * 0.5f, h * 1.05f, w * 0.6f, (0x55 << 24) | (k[3] & 0xFFFFFF));
        p.setShader(null);
        p.setColor(0xFF020306);
        c.drawPath(ridge(r, w, h, h * 0.86f, h * 0.06f, 6), p);           // a dark ridge on the horizon
    }

    /** Low-poly: jittered triangles, each filled with the colour of the gradient where it sits, lightly shaded. */
    private static void poly(Canvas c, int w, int h, Random r, int[] k) {
        int cols = 16, rows = 9;
        float[][] px = new float[rows + 1][cols + 1], py = new float[rows + 1][cols + 1];
        float cw = w / (float) cols, ch = h / (float) rows;
        for (int y = 0; y <= rows; y++) for (int x = 0; x <= cols; x++) {
            boolean edge = x == 0 || y == 0 || x == cols || y == rows;
            px[y][x] = x * cw + (edge ? 0 : (r.nextFloat() - 0.5f) * cw * 0.7f);
            py[y][x] = y * ch + (edge ? 0 : (r.nextFloat() - 0.5f) * ch * 0.7f);
        }
        Paint p = paint();
        p.setStyle(Paint.Style.FILL_AND_STROKE);
        p.setStrokeWidth(1f);
        Path t = new Path();
        for (int y = 0; y < rows; y++) for (int x = 0; x < cols; x++) {
            for (int half = 0; half < 2; half++) {
                float ax = px[y][x], ay = py[y][x], bx, by, cx2, cy2;
                if (half == 0) { bx = px[y][x + 1]; by = py[y][x + 1]; cx2 = px[y + 1][x]; cy2 = py[y + 1][x]; }
                else { bx = px[y][x + 1]; by = py[y][x + 1]; cx2 = px[y + 1][x + 1]; cy2 = py[y + 1][x + 1]; ax = px[y + 1][x]; ay = py[y + 1][x]; }
                float mx = (ax + bx + cx2) / 3f / w, my = (ay + by + cy2) / 3f / h;
                int col = mix(mix(k[0], k[1], mx), mix(k[2], k[3], mx), my);
                col = mix(col, r.nextBoolean() ? 0xFFFFFFFF : 0xFF000000, r.nextFloat() * 0.09f);
                t.reset();
                t.moveTo(ax, ay); t.lineTo(bx, by); t.lineTo(cx2, cy2); t.close();
                p.setColor(col);
                c.drawPath(t, p);
            }
        }
    }

    /** Silk: two ribbons, each a fan of fine curves that fold and catch the light. */
    private static void silk(Canvas c, int w, int h, Random r, int[] k) {
        Paint p = paint();
        p.setShader(new LinearGradient(0, 0, w, h, k[0], mix(k[0], 0xFF000000, 0.5f), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        Paint s = paint();
        s.setStyle(Paint.Style.STROKE);
        s.setStrokeWidth(Math.max(1.2f, w / 600f));
        for (int ribbon = 0; ribbon < 2; ribbon++) {
            int ca = k[1 + ribbon * 2], cb = k[2 + ribbon * 2];
            float y0 = h * (ribbon == 0 ? 0.25f : 0.62f), ph = r.nextFloat() * 6.28f, amp = h * (0.18f + r.nextFloat() * 0.08f);
            int lines = 120;
            for (int i = 0; i < lines; i++) {
                float t = i / (float) lines, off = (t - 0.5f) * h * 0.22f;
                float twist = (float) Math.sin(t * 3.14f) * amp;
                Path q = new Path();
                q.moveTo(-w * 0.1f, y0 + off);
                q.cubicTo(w * 0.25f, y0 + off - twist * (float) Math.sin(ph), w * 0.55f, y0 - off + twist, w * 1.1f, y0 + off * 0.4f + amp * 0.3f * (float) Math.cos(ph));
                s.setColor(((int) (34 + 80 * Math.sin(t * 3.14)) << 24) | (mix(ca, cb, t) & 0xFFFFFF));
                c.drawPath(q, s);
            }
            glow(c, p, w * (ribbon == 0 ? 0.35f : 0.7f), y0, w * 0.3f, (0x33 << 24) | (cb & 0xFFFFFF));
            p.setShader(null);
        }
        shade(c, p, w, h, 0x4D);
    }

    /** Paper-cut rings: big circles stacked from one corner, each casting a soft shadow on the next. */
    private static void rings(Canvas c, int w, int h, Random r, int[] k) {
        c.drawColor(k[0]);
        float cx = w * 0.12f, cy = h * 1.08f, step = Math.max(w, h) * 0.11f;
        Paint p = paint(), sh = paint();
        sh.setMaskFilter(new BlurMaskFilter(Math.max(4, step * 0.18f), BlurMaskFilter.Blur.NORMAL));
        sh.setColor(0x99000000);
        int n = 12;
        for (int i = n; i >= 1; i--) {
            float rad = step * i, t = 1f - i / (float) n;
            int col = mix(mix(k[0], k[1], 0.35f + 0.65f * t), k[2], t * t * 0.8f);
            c.drawCircle(cx + step * 0.06f, cy - step * 0.06f, rad, sh);
            p.setShader(new RadialGradient(cx, cy, rad, mix(col, 0xFF000000, 0.12f), col, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, rad, p);
        }
        p.setShader(null);
    }

    /** Sun sinking into the sea: a warm sky, the sun's path shimmering across the water. */
    private static void horizon(Canvas c, int w, int h, Random r, int[] k) {
        float hz = h * 0.6f, sx = w * 0.62f;
        Paint p = paint();
        p.setShader(new LinearGradient(0, 0, 0, hz, k[0], k[1], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, hz, p);
        glow(c, p, sx, hz, w * 0.45f, (0x99 << 24) | (k[2] & 0xFFFFFF));
        p.setShader(null);
        p.setColor(k[2]);
        c.drawCircle(sx, hz, w * 0.055f, p);
        p.setShader(new LinearGradient(0, hz, 0, h, mix(k[3], k[1], 0.35f), mix(k[3], 0xFF000000, 0.5f), Shader.TileMode.CLAMP));
        c.drawRect(0, hz, w, h, p);
        p.setShader(null);
        for (float y = hz + 2; y < h; y += Math.max(2, h / 180f)) {        // the sun's path on the water
            float t = (y - hz) / (h - hz), half = w * (0.05f + 0.12f * t) * (0.4f + r.nextFloat() * 0.6f);
            p.setColor(((int) (200 * (1 - t) * (0.4f + r.nextFloat() * 0.6f)) << 24) | (k[2] & 0xFFFFFF));
            c.drawRect(sx - half + (r.nextFloat() - 0.5f) * w * 0.03f, y, sx + half, y + Math.max(1, h / 400f), p);
        }
        p.setColor(0x33FFFFFF);
        c.drawRect(0, hz - 1, w, hz + 1, p);
    }

    /**
     * Liquid Glass (the iOS 26 / 27 look, our own picture): vivid colour fields, and floating panes of glass over
     * them. Inside each pane the colours behind are magnified and blurred (the glass bends the light), with a
     * bright rim along the top-left edge, a darker lower edge and a soft shadow under it.
     */
    private static void liquid(Canvas c, int w, int h, Random r, int[] k) {
        Bitmap bg = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas bc = new Canvas(bg);
        mesh(bc, w, h, new Random(r.nextLong()), k);
        c.drawBitmap(bg, 0, 0, null);
        Bitmap tiny = Bitmap.createScaledBitmap(bg, Math.max(4, w / 24), Math.max(3, h / 24), true);   // a heavy blur of the
        Bitmap soft = Bitmap.createScaledBitmap(tiny, w, h, true);                                     // colours, for inside
        tiny.recycle();
        bg.recycle();
        Paint p = paint(), bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Paint sh = paint();
        sh.setMaskFilter(new BlurMaskFilter(Math.max(6, h * 0.035f), BlurMaskFilter.Blur.NORMAL));
        sh.setColor(0x66000000);
        Paint rim = paint();
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(2f, h * 0.004f));
        float m = Math.min(w, h);
        // three panes: a big disc, a long capsule at an angle, a rounded square
        float[][] panes = {{0.27f, 0.42f, 0.30f, 0.30f, 0.5f, 0}, {0.66f, 0.30f, 0.36f, 0.13f, 0.5f, -18}, {0.74f, 0.74f, 0.17f, 0.17f, 0.28f, 12}};
        for (float[] q : panes) {
            float cx = w * q[0] + (r.nextFloat() - 0.5f) * w * 0.04f, cy = h * q[1] + (r.nextFloat() - 0.5f) * h * 0.04f;
            float hw = m * q[2], hh = m * q[3], rad = Math.min(hw, hh) * 2f * q[4];
            RectF box = new RectF(cx - hw, cy - hh, cx + hw, cy + hh);
            Path shape = new Path();
            shape.addRoundRect(box, rad, rad, Path.Direction.CW);
            c.save();
            c.rotate(q[5], cx, cy);
            c.save();                                                       // the shadow, a little below
            c.translate(0, h * 0.025f);
            c.drawPath(shape, sh);
            c.restore();
            c.save();
            c.clipPath(shape);
            float mag = 1.12f;                                              // what's behind, magnified and blurred
            c.rotate(-q[5], cx, cy);
            c.drawBitmap(soft, null, new RectF(cx - (cx) * mag, cy - (cy) * mag, cx + (w - cx) * mag, cy + (h - cy) * mag), bmp);
            c.rotate(q[5], cx, cy);
            p.setShader(new LinearGradient(0, box.top, 0, box.bottom, 0x3DFFFFFF, 0x0AFFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(box, p);                                             // a milky tint, brighter at the top
            p.setShader(new LinearGradient(0, box.bottom - hh * 0.5f, 0, box.bottom, 0x00000000, 0x26000000, Shader.TileMode.CLAMP));
            c.drawRect(box, p);                                             // the lower edge, a little darker
            p.setShader(null);
            c.restore();
            rim.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom,
                    new int[]{0xCCFFFFFF, 0x26FFFFFF, 0x0DFFFFFF, 0x66FFFFFF}, new float[]{0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(shape, rim);                                         // light caught on the edge
            c.restore();
        }
        soft.recycle();
    }

    // ------------------------------------------------------------ helpers

    // ------------------------------------------------------------ the 2026 set

    /** Wide rounded bands of colour sweeping across on a dark ground, each glowing softly: the car dashboard look. */
    private static void bands(Canvas c, int w, int h, Random r, int[] k) {
        Paint p = paint();
        c.drawColor(k[0]);
        float u = w / 1280f, bw = h * 0.20f;
        Paint g = paint();
        g.setMaskFilter(new BlurMaskFilter(Math.max(6, 40 * u), BlurMaskFilter.Blur.NORMAL));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        g.setStyle(Paint.Style.STROKE);
        g.setStrokeCap(Paint.Cap.ROUND);
        int n = k.length - 1;
        for (int i = 0; i < n; i++) {
            int col = k[1 + i];
            float y0 = h * (0.95f - 0.17f * i) + bw * 0.5f, y1 = h * (0.30f - 0.17f * i);
            Path band = new Path();
            band.moveTo(-w * 0.1f, y0);
            band.cubicTo(w * 0.30f, y0 - h * (0.05f + r.nextFloat() * 0.1f), w * 0.55f, y1 + h * 0.35f, w * 1.1f, y1);
            g.setStrokeWidth(bw * 1.25f);
            g.setColor((0x99 << 24) | (col & 0xFFFFFF));
            c.drawPath(band, g);                                       // the glow around it
            p.setStrokeWidth(bw);
            p.setShader(new LinearGradient(0, y0, w, y1, darker(col, 0.55f), col, Shader.TileMode.CLAMP));
            c.drawPath(band, p);
            p.setShader(null);
            p.setStrokeWidth(Math.max(1, 2 * u));                       // light on the band's upper edge
            p.setColor(0x33FFFFFF);
            Path edge = new Path(band);
            edge.offset(0, -bw * 0.44f);
            c.drawPath(edge, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(w * 0.3f, h * 0.2f, w * 0.9f, 0x00000000, 0x80000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
    }

    /** A mountain lake at dusk: glowing sky, two ranges of ridges, and their soft reflection in still water. */
    private static void lake(Canvas c, int w, int h, Random r, int[] k) {
        Paint p = paint();
        float horizon = h * 0.62f;
        p.setShader(new LinearGradient(0, 0, 0, horizon, new int[]{k[0], k[1], k[2]}, new float[]{0f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, horizon + 2, p);
        glow(c, p, w * 0.62f, horizon, w * 0.35f, (0xAA << 24) | (k[2] & 0xFFFFFF));
        Bitmap land = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas lc = new Canvas(land);
        Paint m = paint();
        Path far = ridge(r, w, h, horizon - h * 0.16f, h * 0.20f, 7);
        far.lineTo(w, horizon); far.lineTo(0, horizon); far.close();
        m.setShader(new LinearGradient(0, horizon - h * 0.3f, 0, horizon, k[3], blend(k[3], k[4], 0.5f), Shader.TileMode.CLAMP));
        lc.drawPath(far, m);
        Path near = ridge(r, w, h, horizon - h * 0.05f, h * 0.12f, 7);
        near.lineTo(w, horizon); near.lineTo(0, horizon); near.close();
        m.setShader(new LinearGradient(0, horizon - h * 0.2f, 0, horizon, blend(k[3], k[4], 0.6f), k[4], Shader.TileMode.CLAMP));
        lc.drawPath(near, m);
        c.drawBitmap(land, 0, 0, null);
        // water: the sky and the hills, mirrored and darkened
        p.setShader(new LinearGradient(0, horizon, 0, h, blend(k[2], k[4], 0.45f), k[4], Shader.TileMode.CLAMP));
        c.drawRect(0, horizon, w, h, p);
        c.save();
        c.translate(0, horizon * 2);
        c.scale(1, -1);
        Paint ref = new Paint(Paint.FILTER_BITMAP_FLAG);
        ref.setAlpha(110);
        c.clipRect(0, 0, w, horizon);
        c.drawBitmap(land, 0, 0, ref);
        c.restore();
        land.recycle();
        p.setShader(null);
        p.setColor(0x26FFFFFF);
        float u = w / 1280f;
        for (int i = 0; i < 40; i++) {                                      // ripples of light on the water
            float y = horizon + (h - horizon) * (float) Math.pow(r.nextFloat(), 1.6);
            float x = w * (0.45f + (r.nextFloat() - 0.5f) * 0.5f), len = w * (0.02f + r.nextFloat() * 0.08f);
            c.drawRect(x, y, x + len, y + Math.max(1, 1.5f * u), p);
        }
        shade(c, p, w, h, 0x55);
    }

    /** One wide glowing ribbon looping across the dark, its colours flowing along it. */
    private static void ribbon(Canvas c, int w, int h, Random r, int[] k) {
        Paint p = paint();
        c.drawColor(k[0]);
        float u = w / 1280f;
        Path path = new Path();
        path.moveTo(-w * 0.1f, h * 0.78f);
        path.cubicTo(w * 0.22f, h * 0.10f, w * 0.40f, h * 1.02f, w * 0.58f, h * 0.48f);
        path.cubicTo(w * 0.70f, h * 0.12f, w * 0.88f, h * 0.30f, w * 1.1f, h * 0.18f);
        int[] cols = new int[k.length - 1];
        System.arraycopy(k, 1, cols, 0, cols.length);
        Shader along = new LinearGradient(0, 0, w, 0, cols, null, Shader.TileMode.CLAMP);
        Paint g = paint();
        g.setStyle(Paint.Style.STROKE);
        g.setStrokeCap(Paint.Cap.ROUND);
        g.setShader(along);
        g.setMaskFilter(new BlurMaskFilter(Math.max(8, 60 * u), BlurMaskFilter.Blur.NORMAL));
        g.setStrokeWidth(150 * u);
        g.setAlpha(150);
        c.drawPath(path, g);                                                  // wide glow
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setShader(along);
        for (int i = 0; i < 9; i++) {                                         // the ribbon: thin strands side by side
            Path s2 = new Path(path);
            s2.offset(0, (i - 4) * 7 * u);
            p.setStrokeWidth((i == 4 ? 7 : 3.5f) * u);
            p.setAlpha(i == 4 ? 255 : 120 + 15 * (4 - Math.abs(i - 4)));
            c.drawPath(s2, p);
        }
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new RadialGradient(w / 2f, h / 2f, w * 0.8f, 0x00000000, 0x8C000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
    }

    /** Glowing petals opening from a point low on the right, layered like glass: a calm flower of light. */
    private static void bloom(Canvas c, int w, int h, Random r, int[] k) {
        Paint p = paint();
        c.drawColor(k[0]);
        float cx = w * 0.70f, cy = h * 0.92f, len = h * 0.95f, u = w / 1280f;
        Paint g = paint();
        g.setMaskFilter(new BlurMaskFilter(Math.max(6, 26 * u), BlurMaskFilter.Blur.NORMAL));
        int petals = 11;
        for (int i = 0; i < petals; i++) {
            float a = (float) Math.toRadians(-170 + 160f * i / (petals - 1)), l = len * (0.7f + 0.3f * r.nextFloat());
            int col = k[1 + i % (k.length - 1)];
            c.save();
            c.translate(cx, cy);
            c.rotate((float) Math.toDegrees(a) + 90);
            Path petal = new Path();
            float pw = l * 0.16f;
            petal.moveTo(0, 0);
            petal.cubicTo(-pw, -l * 0.3f, -pw * 0.9f, -l * 0.85f, 0, -l);
            petal.cubicTo(pw * 0.9f, -l * 0.85f, pw, -l * 0.3f, 0, 0);
            g.setColor((0x66 << 24) | (col & 0xFFFFFF));
            c.drawPath(petal, g);
            p.setShader(new LinearGradient(0, 0, 0, -l, (0x00 << 24) | (col & 0xFFFFFF), (0xC8 << 24) | (col & 0xFFFFFF), Shader.TileMode.CLAMP));
            c.drawPath(petal, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, 1.5f * u));
            p.setColor(0x40FFFFFF);
            c.drawPath(petal, p);
            p.setStyle(Paint.Style.FILL);
            c.restore();
        }
        glow(c, p, cx, cy, h * 0.35f, 0x99FFFFFF & ((0xFF << 24) | (k[k.length - 1] & 0xFFFFFF)));
        p.setShader(new RadialGradient(w * 0.6f, h * 0.6f, w * 0.85f, 0x00000000, 0x80000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
    }

    private static int darker(int c, float f) {
        return 0xFF000000 | ((int) (((c >> 16) & 255) * f) << 16) | ((int) (((c >> 8) & 255) * f) << 8) | (int) ((c & 255) * f);
    }

    private static int blend(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
    }

    private static Paint paint() { return new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG); }

    private static void glow(Canvas c, Paint p, float x, float y, float r, int color) {
        p.setShader(new RadialGradient(x, y, Math.max(1, r), color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
    }

    private static void shade(Canvas c, Paint p, int w, int h, int alpha) {
        p.setShader(new LinearGradient(0, 0, 0, h, 0x00000000, alpha << 24, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }

    /** A mountain ridge across the width, smoothed: midpoint displacement, then curves through the points. */
    private static Path ridge(Random r, int w, int h, float base, float rough, int depth) {
        int n = 1 << Math.max(3, depth);
        float[] y = new float[n + 1];
        y[0] = base - r.nextFloat() * rough * 0.5f;
        y[n] = base - r.nextFloat() * rough * 0.5f;
        for (int step = n; step > 1; step /= 2) {
            float amp = rough * step / n;
            for (int i = step / 2; i < n; i += step) y[i] = (y[i - step / 2] + y[i + step / 2]) / 2f + (r.nextFloat() - 0.5f) * amp * 2f;
        }
        Path p = new Path();
        p.moveTo(0, h);
        p.lineTo(0, y[0]);
        for (int i = 0; i < n; i++) {
            float x0 = w * i / (float) n, x1 = w * (i + 1) / (float) n;
            p.quadTo(x0, y[i], (x0 + x1) / 2f, (y[i] + y[i + 1]) / 2f);
        }
        p.lineTo(w, y[n]);
        p.lineTo(w, h);
        p.close();
        return p;
    }

    static int mix(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255, br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return 0xFF000000 | (Math.round(ar + (br - ar) * t) << 16) | (Math.round(ag + (bg - ag) * t) << 8) | Math.round(ab + (bb - ab) * t);
    }
}
