package com.glasshome.launcher;

/*
 * Rain on the window: a port of Codrops' "Rain & Water Effects" (RainEffect) by Lucas Bebber
 * (https://github.com/codrops/RainEffect), used under the Codrops licence (http://tympanus.net/codrops/licensing/,
 * MIT for the demos). The simulation follows raindrops.js and the final shader follows water.frag; drop-alpha.png
 * and drop-color.png in assets/rain come from the same demo.
 *
 * Changes for the car: the liquid map is drawn on the GPU instead of a 2D canvas (same compositing), it runs on
 * its own GL thread at 30 fps (two simulation steps per frame), the wallpaper is the scene behind the glass, and
 * the water can be tinted toward white.
 */

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.SystemClock;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Random;

/**
 * A SurfaceView, not a TextureView: its frames go straight to the display's own layer, so the rain never makes
 * the launcher redraw (a TextureView redrew the whole screen 30 times a second), and the display hardware
 * scales the small 640x360 picture up to the screen for free. It sits behind the window: the wallpaper view is
 * hidden while it shows (see onFirstFrame).
 */
final class RainGL extends SurfaceView implements SurfaceHolder.Callback {

    // ------------------------------------------------------------ options (raindrops.js defaults + weather presets)

    static final class Opts {
        float minR = 20, maxR = 50;
        int maxDrops = 550;                     // (900 in the demo; the car's A7 cores and 1 GB: fewer at once)
        float rainChance = 0.35f, rainLimit = 6;
        float dropletsRate = 50, dropletsMin = 3, dropletsMax = 5.5f;
        float dropletsCleaningRadiusMultiplier = 0.28f;
        boolean raining = true;
        float trailRate = 1, trailMin = 0.25f, trailMax = 0.35f;
        float spawnTop = -0.1f, spawnBottom = 0.95f;
        float collisionRadius = 0.45f, collisionRadiusIncrease = 0.0002f;
        float dropFallMultiplier = 1, collisionBoostMultiplier = 0.05f, collisionBoost = 1;
        boolean autoShrink = true;
        float flashChance = 0;
        float deltaR() { return maxR - minR; }
    }

    /** The weather (Codrops' presets): light/moderate rain, heavy rain, drizzle, storm. */
    void intensity(float level, boolean drizzle, boolean storm) {
        Opts o = new Opts();
        if (drizzle) {                                   // "drizzle"
            o.minR = 10; o.maxR = 40; o.rainChance = 0.15f; o.rainLimit = 2; o.dropletsRate = 10;
            o.dropletsMin = 3.5f; o.dropletsMax = 6;
        } else if (storm) {                              // "storm"
            o.maxR = 55; o.rainChance = 0.4f; o.dropletsRate = 80; o.trailRate = 2.5f; o.trailMin = 0.25f; o.trailMax = 0.4f;
            o.flashChance = 0.1f;
        } else if (level < 0.5f) {                       // light rain: between drizzle and rain
            o.minR = 15; o.maxR = 45; o.rainChance = 0.22f; o.rainLimit = 3; o.dropletsRate = 30;
        }                                                // otherwise "rain"
        opts = o;
    }

    private volatile Opts opts = new Opts();
    /** For a storm: the lightning that flashes the glass. */
    volatile LiveWeather.Bolt bolt;

    // ------------------------------------------------------------ the simulation (raindrops.js)

    private static final float W = 1280;            // the window measured in screen points (dpi 1)
    private float h = 720;
    private final Random rnd = new Random();

    private float random() { return rnd.nextFloat(); }
    private float random(float to) { return rnd.nextFloat() * to; }
    private float random(float from, float to) { return from + rnd.nextFloat() * (to - from); }
    private boolean chance(float c) { return rnd.nextFloat() <= c; }

    private static final class Drop {
        float x, y, r, spreadX, spreadY, momentum, momentumX, lastSpawn, nextSpawn, shrink;
        Drop parent;
        boolean isNew = true, killed;
        boolean trail;                  // one of the few drops that wipe a trail through the mist
    }

    private ArrayList<Drop> drops = new ArrayList<>(), next = new ArrayList<>();
    private float dropletsCounter;
    private int cleaning;                          // textureCleaningIterations
    private final float areaMultiplier = (float) Math.sqrt((1280f * 720f) / (1024f * 768f));

    // what the GPU has to draw this frame (collected over the simulation steps)
    private final FloatBuffer newDroplets = floats(4 * 3000), clears = floats(4 * 3000), wipes = floats(4 * 3000);
    private int nNewDroplets, nClears, nWipes;

    private final ArrayList<Drop> pool = new ArrayList<>();   // drops that ran off are reused: no GC pauses

    private Drop createDrop() {
        if (drops.size() >= opts.maxDrops * areaMultiplier) return null;
        if (pool.isEmpty()) return new Drop();
        Drop d = pool.remove(pool.size() - 1);
        d.x = d.y = d.r = d.spreadX = d.spreadY = d.momentum = d.momentumX = d.lastSpawn = d.nextSpawn = d.shrink = 0;
        d.parent = null;
        d.isNew = true;
        d.killed = false;
        d.trail = false;
        return d;
    }

    private void updateRain(float ts, ArrayList<Drop> out) {
        Opts o = opts;
        if (!o.raining) return;
        float limit = o.rainLimit * ts * areaMultiplier;
        int count = 0;
        while (chance(o.rainChance * ts * areaMultiplier) && count < limit) {
            count++;
            float n = random();
            float r = o.minR + n * n * n * o.deltaR();
            Drop d = createDrop();
            if (d == null) break;
            d.x = random(W);
            d.y = random(h * o.spawnTop, h * o.spawnBottom);
            d.r = r;
            d.momentum = 1 + ((r - o.minR) * 0.1f) + random(2);
            d.spreadX = 1.5f;
            d.spreadY = 1.5f;
            out.add(d);
        }
    }

    private void updateDroplets(float ts) {
        Opts o = opts;
        if (cleaning > 0) cleaning--;
        if (o.raining) {
            dropletsCounter += o.dropletsRate * ts * areaMultiplier;
            while (dropletsCounter >= 1) {
                dropletsCounter--;
                float n = random();
                float r = o.dropletsMin + n * n * (o.dropletsMax - o.dropletsMin);
                if (nNewDroplets < 3000) { newDroplets.put(random(W)).put(random(h)).put(r).put(0); nNewDroplets++; }
            }
        }
    }

    private final Comparator<Drop> order = new Comparator<Drop>() {
        @Override public int compare(Drop a, Drop b) {
            float va = a.y * W + a.x, vb = b.y * W + b.x;
            return va > vb ? 1 : va == vb ? 0 : -1;
        }
    };

    private float k97, k4, k7;                     // per-step decay factors, worked out once (pow is slow on the A7)

    private static final int MAX_TRAILS = 4;      // only a few clear streaks through the mist at a time
    private int trails;

    private void updateDrops(float ts) {
        Opts o = opts;
        trails = 0;
        for (Drop d : drops) if (d.trail && !d.killed) trails++;
        k97 = (float) Math.pow(0.97, ts); k4 = (float) Math.pow(0.4, ts); k7 = (float) Math.pow(0.7, ts);
        next.clear();
        updateDroplets(ts);
        updateRain(ts, next);
        Collections.sort(drops, order);
        for (int i = 0; i < drops.size(); i++) {
            Drop drop = drops.get(i);
            if (drop.killed) continue;
            // gravity: a chance of the drop creeping down
            if (chance((drop.r - (o.minR * o.dropFallMultiplier)) * (0.1f / o.deltaR()) * ts))
                drop.momentum += random((drop.r / o.maxR) * 4);
            // clean small drops
            if (o.autoShrink && drop.r <= o.minR && chance(0.05f * ts)) drop.shrink += 0.01f;
            drop.r -= drop.shrink * ts;
            if (drop.r <= 0) drop.killed = true;
            // trails
            if (o.raining) {
                drop.lastSpawn += drop.momentum * ts * o.trailRate;
                if (drop.lastSpawn > drop.nextSpawn) {
                    Drop t = createDrop();
                    if (t != null) {
                        t.x = drop.x + (random(-drop.r, drop.r) * 0.1f);
                        t.y = drop.y - (drop.r * 0.01f);
                        t.r = drop.r * random(o.trailMin, o.trailMax);
                        t.spreadY = drop.momentum * 0.1f;
                        t.parent = drop;
                        next.add(t);
                        drop.r *= k97;
                        drop.lastSpawn = 0;
                        drop.nextSpawn = random(o.minR, o.maxR) - (drop.momentum * 2 * o.trailRate) + (o.maxR - drop.r);
                    }
                }
            }
            // normalise spread
            drop.spreadX *= k4;
            drop.spreadY *= k7;
            // position
            boolean moved = drop.momentum > 0;
            if (moved && !drop.killed) {
                drop.y += drop.momentum;
                drop.x += drop.momentumX;
                if (drop.y > h + drop.r) drop.killed = true;
            }
            // collision
            boolean check = (moved || drop.isNew) && !drop.killed;
            drop.isNew = false;
            if (check) {
                int end = Math.min(drops.size(), i + 45);       // (70 in the demo: the nearest neighbours are enough)
                for (int j = i + 1; j < end; j++) {
                    Drop d2 = drops.get(j);
                    if (drop != d2 && drop.r > d2.r && drop.parent != d2 && d2.parent != drop && !d2.killed) {
                        float dx = d2.x - drop.x, dy = d2.y - drop.y;
                        float d = (float) Math.sqrt(dx * dx + dy * dy);
                        if (d < (drop.r + d2.r) * (o.collisionRadius + (drop.momentum * o.collisionRadiusIncrease * ts))) {
                            float a1 = (float) Math.PI * drop.r * drop.r, a2 = (float) Math.PI * d2.r * d2.r;
                            float targetR = (float) Math.sqrt((a1 + (a2 * 0.8f)) / Math.PI);
                            if (targetR > o.maxR) targetR = o.maxR;
                            drop.r = targetR;
                            drop.momentumX += dx * 0.1f;
                            drop.spreadX = 0;
                            drop.spreadY = 0;
                            d2.killed = true;
                            drop.momentum = Math.max(d2.momentum, Math.min(40, drop.momentum + (targetR * o.collisionBoostMultiplier) + o.collisionBoost));
                        }
                    }
                }
            }
            // slow down
            drop.momentum -= Math.max(1, (o.minR * 0.5f) - drop.momentum) * 0.1f * ts;
            if (drop.momentum < 0) drop.momentum = 0;
            drop.momentumX *= k7;
            if (!drop.killed) {
                next.add(drop);
                if (moved && o.dropletsRate > 0 && nClears < 3000) {
                    clears.put(drop.x).put(drop.y).put(drop.r * o.dropletsCleaningRadiusMultiplier).put(0);
                    nClears++;
                }
                if (!drop.trail && trails < MAX_TRAILS && drop.momentum > 4 && drop.r > 14) { drop.trail = true; trails++; }
                if (drop.trail && drop.momentum > 1 && nWipes < 3000) {   // it wipes the mist off the glass
                    wipes.put(drop.x).put(drop.y).put(drop.r * 0.3f).put(0);   // a thin trail, narrower than the drop
                    nWipes++;
                }
            }
        }
        for (Drop d : drops) if (d.killed && pool.size() < 600) { d.parent = null; pool.add(d); }
        for (Drop d : next) if (d.parent != null && d.parent.killed) d.parent = null;
        ArrayList<Drop> t = drops;
        drops = next;
        next = t;
    }

    // ------------------------------------------------------------ the view and its thread

    private volatile Bitmap pendingBg, lastBg;
    private volatile float[] colorMatrix;
    private volatile boolean running, resized;
    private Thread thread;
    private Surface surface;
    /** Called on the UI thread once the rain is on screen (the wallpaper view can then hide). */
    Runnable onFirstFrame;
    private volatile boolean shown;
    /**
     * Shown in place of the rain until its first frame is drawn (the wallpaper as it looks now), so starting up,
     * or coming back to the home screen, never flashes black.
     */
    private android.graphics.drawable.Drawable cover;

    void cover(android.graphics.drawable.Drawable d) { cover = d; if (!shown) setBackground(d); }

    /** Something busy is on screen (the music page with its lyrics): the rain steps down to 24 fps to leave room. */
    void busyUi(boolean busy) { uiBusy = busy; }
    private volatile boolean uiBusy;
    private int sw, sh;
    private final Context ctx;
    /** Called on the UI thread if the GPU can't do it. */
    Runnable onFail;
    private static final String TAG = "GlassHome";
    /** Drawn at this share of the screen's size and scaled up by the view. */
    private static final float SCALE = 0.5f;      // (the car's GPU is a single-core Mali-T820: 640x360 is plenty)
    /** How white the water looks (0: just the scene through it, as in the original). */
    private static final float WHITE = 0f;     // 0 = exactly as the original

    RainGL(Context c) {
        super(c);
        ctx = c;
        getHolder().addCallback(this);
        getHolder().setFormat(PixelFormat.RGBA_8888);
    }

    void background(Bitmap b) {
        if (b == null || b.isRecycled() || b.getWidth() < 8) return;
        try {
            int w = Math.max(8, Math.round(b.getWidth() * SCALE)), hh = Math.max(8, Math.round(b.getHeight() * SCALE));
            Bitmap s = Bitmap.createScaledBitmap(b, w, hh, true);
            if (s == b) s = b.copy(Bitmap.Config.ARGB_8888, false);
            lastBg = s;
            pendingBg = s;
        } catch (Throwable ignored) {}
    }

    void tint(float[] m) { colorMatrix = m; }

    void rain(boolean on) {
        if (!on) shown = false;
        if (on && getVisibility() != VISIBLE) cleaning = 50;
        setVisibility(on ? VISIBLE : GONE);
        if (on) start(); else stop();
    }

    @Override protected void onSizeChanged(int w, int hh, int ow, int oh) {
        super.onSizeChanged(w, hh, ow, oh);
        if (w > 0 && hh > 0)                                   // drawn small; the display scales it up
            getHolder().setFixedSize(Math.max(16, Math.round(w * SCALE)), Math.max(16, Math.round(hh * SCALE)));
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {}

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int w, int hh) {
        boolean first = surface == null;
        surface = holder.getSurface();
        if (!first && (w != sw || hh != sh)) resized = true;
        sw = w; sh = hh;
        if (getVisibility() == VISIBLE) start();
    }

    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        stop();
        surface = null;
        shown = false;                                         // next time it comes back: covered until drawn
        if (cover != null) setBackground(cover);
    }

    @Override protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        if (v == VISIBLE && getVisibility() == VISIBLE) start(); else stop();
    }

    private synchronized void start() {
        if (running || surface == null || sw <= 0) return;
        if (!shown && cover != null && getBackground() == null) setBackground(cover);
        running = true;
        final Surface st = surface;
        thread = new Thread(new Runnable() { @Override public void run() { loop(st); } }, "rain-effect");
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        thread.start();
    }

    private synchronized void stop() {
        running = false;
        Thread t = thread;
        thread = null;
        if (t != null && t != Thread.currentThread()) {
            try { t.join(500); } catch (InterruptedException ignored) {}
        }
    }

    private void fail(String why, Throwable t) {
        android.util.Log.w(TAG, "rain effect: FAILED " + why, t);
        running = false;
        final Runnable r = onFail;
        if (r != null) post(r);
    }

    private int frames, checks;
    private long statAt, simNs, drawNs, swapNs;
    private boolean warm;
    private int frameMs = 33;
    private float busy;

    private void loop(Surface st) {
        try {
            if (!eglUp(st)) { fail("egl 0x" + Integer.toHexString(EGL14.eglGetError()), null); return; }
            setup();
            android.util.Log.i(TAG, "rain effect: ready " + sw + "x" + sh + " on " + GLES20.glGetString(GLES20.GL_RENDERER));
            long last = SystemClock.uptimeMillis();
            statAt = last;
            while (running) {
                long now = SystemClock.uptimeMillis();
                float dt = Math.min(0.1f, (now - last) / 1000f);
                last = now;
                if (resized) { resized = false; sizeTargets(); }
                Bitmap b = pendingBg;
                if (b != null) { pendingBg = null; loadBackground(b); }
                if (bgReady && !warm) {                                // shown already wet
                    warm = true;
                    for (int i = 0; i < 240; i++) {
                        updateDrops(1f);
                        if (i % 20 == 19) { wipes.clear(); nWipes = 0; frame(false); }   // (the mist starts whole)
                    }
                }
                if (bgReady) {
                    long t0 = System.nanoTime();
                    // Codrops steps in 60ths of a second (at most 1.1 per step); we draw 30 a second: two steps each
                    float ts = Math.min(2.2f, dt * 60f);
                    int steps = ts > 1.1f ? 2 : 1;
                    for (int i = 0; i < steps; i++) updateDrops(ts / steps);
                    lastDt = dt;
                    long t1 = System.nanoTime();
                    frame(true);
                    long t2 = System.nanoTime();
                    if (!EGL14.eglSwapBuffers(dpy, win)) { fail("swap 0x" + Integer.toHexString(EGL14.eglGetError()), null); break; }
                    long t3 = System.nanoTime();
                    simNs += t1 - t0; drawNs += t2 - t1; swapNs += t3 - t2;
                    frames++;
                    if (!shown) {                                // the rain is up: the cover can go
                        shown = true;
                        final Runnable r = onFirstFrame;
                        post(new Runnable() { @Override public void run() { setBackground(null); if (r != null) r.run(); } });
                    }
                    if (checks < 3) {
                        checks++;
                        int err = GLES20.glGetError();
                        if (err != 0) android.util.Log.w(TAG, "rain effect: gl error 0x" + Integer.toHexString(err));
                    }
                }
                if (now - statAt > 10000) {
                    int f = Math.max(1, frames);
                    android.util.Log.i(TAG, "rain effect: " + frames / 10 + " fps, " + drops.size() + " drops, ms per frame: sim "
                            + simNs / f / 100000 / 10f + " draw " + drawNs / f / 100000 / 10f + " swap " + swapNs / f / 100000 / 10f);
                    frames = 0;
                    simNs = drawNs = swapNs = 0;
                    statAt = now;
                }
                long spent = SystemClock.uptimeMillis() - now;
                busy = busy * 0.95f + spent * 0.05f;                  // if the unit can't keep 30, settle at 24
                if (busy > 30 && frameMs == 33) { frameMs = 42; android.util.Log.i(TAG, "rain effect: busy, 24 fps"); }
                else if (busy < 18 && frameMs == 42) frameMs = 33;
                long sleep = (uiBusy ? Math.max(frameMs, 42) : frameMs) - spent;
                if (sleep > 0) SystemClock.sleep(sleep);
            }
        } catch (Throwable t) {
            fail("crash", t);
        } finally {
            eglDown();
        }
    }

    // ------------------------------------------------------------ GL

    private EGLDisplay dpy;
    private EGLContext egl;
    private EGLSurface win;

    private boolean eglUp(Surface st) {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] v = new int[2];
        if (!EGL14.eglInitialize(dpy, v, 0, v, 1)) return false;
        int[] attr = {EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE};
        EGLConfig[] cfg = new EGLConfig[1];
        int[] n = new int[1];
        if (!EGL14.eglChooseConfig(dpy, attr, 0, cfg, 0, 1, n, 0) || n[0] == 0) return false;
        egl = EGL14.eglCreateContext(dpy, cfg[0], EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        win = EGL14.eglCreateWindowSurface(dpy, cfg[0], st, new int[]{EGL14.EGL_NONE}, 0);
        return win != null && win != EGL14.EGL_NO_SURFACE && EGL14.eglMakeCurrent(dpy, win, win, egl);
    }

    private void eglDown() {
        bgReady = false;
        if (dpy == null) return;
        EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        if (win != null) EGL14.eglDestroySurface(dpy, win);
        if (egl != null) EGL14.eglDestroyContext(dpy, egl);
        EGL14.eglTerminate(dpy);
        dpy = null; win = null; egl = null;
        droplets = liquid = blurA = blurB = fgT = mistT = null;
        texScene = 0;
        locs.clear();
        checks = 0;
        warm = false;
        if (lastBg != null && pendingBg == null) pendingBg = lastBg;
    }

    private static final String VS_QUAD =
            "attribute vec2 aPos; attribute vec2 aUV; varying vec2 vUV;\n" +
            "void main(){ vUV = aUV; gl_Position = vec4(aPos, 0.0, 1.0); }";
    // sprites in screen points (y down, like the canvas), carrying the drop's depth
    private static final String VS_SPRITE =
            "attribute vec2 aPos; attribute vec2 aUV; attribute float aSize; uniform vec2 uView;\n" +
            "varying vec2 vUV; varying float vSize;\n" +
            "void main(){ vUV = aUV; vSize = aSize;\n" +
            " gl_Position = vec4(aPos.x / uView.x * 2.0 - 1.0, 1.0 - aPos.y / uView.y * 2.0, 0.0, 1.0); }";
    // renderDropsGfx(): drop-color, "screen"-blended with blue = depth, cut to drop-alpha; drawn source-over
    private static final String FS_DROP =
            "precision mediump float; varying vec2 vUV; varying float vSize; uniform sampler2D uColor, uAlpha;\n" +
            "void main(){ vec3 c = texture2D(uColor, vUV).rgb; float a = texture2D(uAlpha, vUV).a;\n" +
            " c.b = 1.0 - (1.0 - c.b) * (1.0 - vSize);\n" +
            " gl_FragColor = vec4(c * a, a); }";
    // clearDroplets(): a solid circle, "destination-out"
    private static final String FS_CLEAR =
            "precision mediump float; varying vec2 vUV;\n" +
            "void main(){ float d = length(vUV - 0.5) * 2.0; gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0 - smoothstep(0.92, 1.0, d)); }";
    // wiping the mist: a soft-edged spot
    private static final String FS_WIPE =
            "precision mediump float; varying vec2 vUV;\n" +
            "void main(){ float d = length(vUV - 0.5) * 2.0; gl_FragColor = vec4(0.0, 0.0, 0.0, (1.0 - smoothstep(0.45, 1.0, d)) * 0.9); }";
    private static final String FS_FILL =
            "precision mediump float; uniform vec4 uColor; void main(){ gl_FragColor = uColor; }";
    private static final String FS_COPY =
            "precision mediump float; varying vec2 vUV; uniform sampler2D uTex;\n" +
            "void main(){ gl_FragColor = texture2D(uTex, vUV); }";
    private static final String FS_BLUR =
            "precision mediump float; varying vec2 vUV; uniform sampler2D uTex; uniform vec2 uStep;\n" +
            "void main(){\n" +
            " vec3 c = texture2D(uTex, vUV).rgb * 0.2270;\n" +
            " c += (texture2D(uTex, vUV + uStep * 1.3846).rgb + texture2D(uTex, vUV - uStep * 1.3846).rgb) * 0.3162;\n" +
            " c += (texture2D(uTex, vUV + uStep * 3.2308).rgb + texture2D(uTex, vUV - uStep * 3.2308).rgb) * 0.0703;\n" +
            " gl_FragColor = vec4(c, 1.0); }";
    // water.frag (no parallax, no shine, no shadow: as the weather demo uses it); the liquid map is stored
    // premultiplied here, so it is unpremultiplied first; the scene textures are bottom-up like the screen
    private static final String FS_WATER =
            "precision mediump float;\n" +
            "uniform sampler2D uWaterMap, uFg, uBg, uSharp, uMist; uniform vec2 uResolution;\n" +
            "uniform float uMinRefraction, uRefractionDelta, uBrightness, uAlphaMultiply, uAlphaSubtract;\n" +
            "uniform float uWhite, uFlash; uniform mat4 uCM; uniform vec3 uCO;\n" +
            "vec4 blend(vec4 bg, vec4 fg){ vec3 bgm = bg.rgb * bg.a; vec3 fgm = fg.rgb * fg.a; float ia = 1.0 - fg.a;\n" +
            " float a = fg.a + bg.a * ia; vec3 rgb = a != 0.0 ? (fgm + bgm * ia) / a : vec3(0.0); return vec4(rgb, a); }\n" +
            "void main(){\n" +
            " vec2 px = vec2(1.0) / uResolution;\n" +
            " vec2 tc = gl_FragCoord.xy / uResolution;\n" +              // bottom-up
            // the glass is misted over: the wallpaper blurred and a little milky; where drops ran, it's wiped clear
            " float mist = texture2D(uMist, tc).a;\n" +
            " vec3 fogged = mix(texture2D(uBg, tc).rgb, vec3(0.80, 0.84, 0.88), 0.2);\n" +
            " vec3 clearV = texture2D(uSharp, vec2(tc.x, 1.0 - tc.y)).rgb;\n" +
            " vec4 bg = vec4(mix(clearV, fogged, mist), 1.0);\n" +
            " vec4 cur = texture2D(uWaterMap, tc);\n" +
            " if (cur.a > 0.0) cur.rgb /= cur.a;\n" +
            " float d = cur.b; float x = cur.g; float y = cur.r;\n" +
            " float a = clamp(cur.a * uAlphaMultiply - uAlphaSubtract, 0.0, 1.0);\n" +
            " vec2 refraction = (vec2(x, y) - 0.5) * 2.0;\n" +
            " refraction.y = -refraction.y;\n" +                           // (the original's y runs down the screen)
            " vec2 pos = tc + px * refraction * (uMinRefraction + d * uRefractionDelta);\n" +
            " vec4 tex = texture2D(uFg, pos);\n" +
            " tex.rgb += (vec3(1.0) - tex.rgb) * uWhite * smoothstep(0.0, 0.5, d);\n" +   // water lit up: lighter, still clear
            " vec4 fg = vec4(tex.rgb * uBrightness, a);\n" +
            " vec3 col = blend(bg, fg).rgb + uFlash * vec3(0.55, 0.6, 0.7);\n" +
            " col = (uCM * vec4(col, 1.0)).rgb + uCO;\n" +
            " gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0); }";

    private int pDrop, pClear, pWipe, pFill, pCopy, pBlur, pWater;
    private int texColor, texAlpha, texScene;
    private int quadBuf, quadFlipBuf;
    private FloatBuffer sprites;
    private static final int FLOATS = 5, MAX_SPRITES = 3200;
    private int[] droplets, liquid, blurA, blurB, fgT, mistT;
    private boolean bgReady;

    private static FloatBuffer floats(int n) {
        return ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    private void setup() throws java.io.IOException {
        pDrop = program(VS_SPRITE, FS_DROP);
        pClear = program(VS_SPRITE, FS_CLEAR);
        pWipe = program(VS_SPRITE, FS_WIPE);
        pFill = program(VS_QUAD, FS_FILL);
        pCopy = program(VS_QUAD, FS_COPY);
        pBlur = program(VS_QUAD, FS_BLUR);
        pWater = program(VS_QUAD, FS_WATER);
        quadBuf = buffer(new float[]{-1, -1, 0, 0, 1, -1, 1, 0, -1, 1, 0, 1, 1, 1, 1, 1});
        quadFlipBuf = buffer(new float[]{-1, -1, 0, 1, 1, -1, 1, 1, -1, 1, 0, 0, 1, 1, 1, 0});
        sprites = floats(FLOATS * 6 * MAX_SPRITES);
        texColor = asset("rain/drop-color.png");
        texAlpha = asset("rain/drop-alpha.png");
        sizeTargets();
    }

    /** A picture from assets, as straight RGBA rows in file order (top row first, as a canvas draws it). */
    private int asset(String name) throws java.io.IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inPremultiplied = false;
        Bitmap b = BitmapFactory.decodeStream(ctx.getAssets().open(name), null, o);
        int w = b.getWidth(), hh = b.getHeight();
        int[] argb = new int[w * hh];
        b.getPixels(argb, 0, w, 0, 0, w, hh);
        b.recycle();
        ByteBuffer px = ByteBuffer.allocateDirect(w * hh * 4).order(ByteOrder.nativeOrder());
        for (int c : argb) px.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) (c >>> 24));
        px.position(0);
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
        params();
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, hh, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, px);
        return t[0];
    }

    private void sizeTargets() {
        free(droplets); free(liquid); free(mistT);
        h = W * sh / (float) sw;
        droplets = target(sw, sh);
        liquid = target(sw, sh);
        mistT = target(Math.max(8, sw / 2), Math.max(8, sh / 2));   // mist is soft: half size is plenty
        clear(droplets);
        bind(mistT);                                                  // the glass starts fogged
        GLES20.glClearColor(0, 0, 0, 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        if (texScene != 0) sceneTextures();
    }

    private void loadBackground(Bitmap b) {
        if (b.isRecycled()) return;
        if (texScene != 0) GLES20.glDeleteTextures(1, new int[]{texScene}, 0);
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
        params();
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
        texScene = t[0];
        sceneTextures();
        bgReady = true;
    }

    /**
     * The demo's two scene pictures: the background (behind the glass, blurred, 384 wide in the demo) and the
     * foreground seen through the drops (a small soft copy, 96 wide in the demo). Here both from the wallpaper.
     */
    private void sceneTextures() {
        free(blurA); free(blurB); free(fgT);
        int bw = Math.max(8, sw / 3), bh = Math.max(8, sh / 3);
        blurA = target(bw, bh);
        blurB = target(bw, bh);
        fgT = target(Math.max(8, sw / 6), Math.max(8, sh / 6));
        GLES20.glDisable(GLES20.GL_BLEND);
        pass(texScene, blurA, 0, 0, true);                     // (turned bottom-up)
        for (int k = 0; k < 2; k++) {
            pass(blurA[0], blurB, 1f / bw, 0, false);
            pass(blurB[0], blurA, 0, 1f / bh, false);
        }
        pass(texScene, fgT, 0, 0, true);
    }

    private void pass(int src, int[] dst, float sx, float sy, boolean flip) {
        bind(dst);
        GLES20.glUseProgram(pBlur);
        tex(pBlur, "uTex", 0, src);
        GLES20.glUniform2f(loc(pBlur, "uStep"), sx, sy);
        drawQuad(flip ? quadFlipBuf : quadBuf, true);
    }

    private final float[] cmBuf = new float[16], coBuf = new float[3];
    private float mistAcc, lastDt = 1f / 30f;
    private long flashUntil;
    private float flashV;

    private void frame(boolean show) {
        Opts o = opts;
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_BLEND);
        // the droplets canvas: new droplets (source-over), wiped where drops moved (destination-out)
        bind(droplets);
        if (cleaning > 0) {                                        // clearTexture(): fade them out
            GLES20.glBlendFunc(GLES20.GL_ZERO, GLES20.GL_ONE_MINUS_SRC_ALPHA);
            fill(0, 0, 0, 0.05f);
        }
        if (nNewDroplets > 0) {
            sprites.clear();
            newDroplets.flip();
            for (int i = 0; i < nNewDroplets; i++) {
                float x = newDroplets.get(), y = newDroplets.get(), r = newDroplets.get();
                newDroplets.get();
                dropSprite(x, y, r, 0, 0, 0);
            }
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
            drawDrops(nNewDroplets);
            newDroplets.clear();
            nNewDroplets = 0;
        }
        if (nClears > 0) {
            sprites.clear();
            clears.flip();
            for (int i = 0; i < nClears; i++) {
                float x = clears.get(), y = clears.get(), r = clears.get();
                clears.get();
                quad(x - r, y - r, x + r, y - r + r * 2 * 1.5f, 0);
            }
            GLES20.glBlendFunc(GLES20.GL_ZERO, GLES20.GL_ONE_MINUS_SRC_ALPHA);
            drawSprites(pClear, nClears);
            clears.clear();
            nClears = 0;
        }
        // the mist: fogs back up over about 3.5 s, wiped where the few trail drops ran
        bind(mistT);
        mistAcc += lastDt / 3.5f;
        if (mistAcc >= 2f / 255f) {
            float add = (float) Math.floor(mistAcc * 255f / 2f) * 2f / 255f;
            mistAcc -= add;
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE);
            fill(0, 0, 0, add);
        }
        if (nWipes > 0) {
            sprites.clear();
            wipes.flip();
            for (int i = 0; i < nWipes; i++) {
                float x = wipes.get(), y = wipes.get(), r = wipes.get();
                wipes.get();
                quad(x - r, y - r * 2f, x + r, y + r * 2f, 0);
            }
            GLES20.glBlendFunc(GLES20.GL_ZERO, GLES20.GL_ONE_MINUS_SRC_ALPHA);
            drawSprites(pWipe, nWipes);
            wipes.clear();
            nWipes = 0;
        }
        if (!show) return;
        // the liquid canvas: the droplets, then every drop on top
        bind(liquid);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glUseProgram(pCopy);
        tex(pCopy, "uTex", 0, droplets[0]);
        drawQuad(quadBuf, true);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        sprites.clear();
        int n = 0;
        for (Drop d : drops) {
            if (n >= MAX_SPRITES) break;
            float depth = Math.max(0, Math.min(1, ((d.r - o.minR) / o.deltaR()) * 0.9f));
            depth *= 1f / (((d.spreadX + d.spreadY) * 0.5f) + 1);
            depth = (float) Math.floor(depth * 254) / 255f;
            dropSprite(d.x, d.y, d.r, d.spreadX, d.spreadY, depth);
            n++;
        }
        if (n > 0) drawDrops(n);
        // the window (water.frag)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, sw, sh);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glUseProgram(pWater);
        tex(pWater, "uWaterMap", 0, liquid[0]);
        tex(pWater, "uFg", 1, fgT[0]);
        tex(pWater, "uBg", 2, blurA[0]);
        tex(pWater, "uSharp", 3, texScene);
        tex(pWater, "uMist", 4, mistT[0]);
        GLES20.glUniform2f(loc(pWater, "uResolution"), sw, sh);
        float k = sw / W;                                            // refraction is in pixels of a 1280 window
        GLES20.glUniform1f(loc(pWater, "uMinRefraction"), 256 * k);
        GLES20.glUniform1f(loc(pWater, "uRefractionDelta"), 256 * k);
        GLES20.glUniform1f(loc(pWater, "uBrightness"), 1.04f);
        GLES20.glUniform1f(loc(pWater, "uAlphaMultiply"), 6);
        GLES20.glUniform1f(loc(pWater, "uAlphaSubtract"), 3);
        GLES20.glUniform1f(loc(pWater, "uWhite"), WHITE);
        GLES20.glUniform1f(loc(pWater, "uFlash"), flash(o));
        float[] cm = colorMatrix, m4 = cmBuf, co = coBuf;
        java.util.Arrays.fill(m4, 0f);
        java.util.Arrays.fill(co, 0f);
        if (cm == null) { m4[0] = m4[5] = m4[10] = m4[15] = 1; }
        else {
            for (int r = 0; r < 4; r++) for (int c = 0; c < 4; c++) m4[c * 4 + r] = cm[r * 5 + c];
            co[0] = cm[4] / 255f; co[1] = cm[9] / 255f; co[2] = cm[14] / 255f;
        }
        GLES20.glUniformMatrix4fv(loc(pWater, "uCM"), 1, false, m4, 0);
        GLES20.glUniform3f(loc(pWater, "uCO"), co[0], co[1], co[2]);
        drawQuad(quadBuf, false);
    }

    /** Storm: the weather's own lightning if it's on screen, else the demo's flashes (a chance every half second). */
    private long flashCheck;

    private float flash(Opts o) {
        if (o.flashChance <= 0) return 0;
        LiveWeather.Bolt b = bolt;
        float lv = b == null ? 0 : b.level();
        long now = SystemClock.uptimeMillis();
        if (now - flashCheck > 500) { flashCheck = now; if (lv == 0 && chance(o.flashChance)) flashUntil = now + 1100; }
        if (now < flashUntil) flashV = (flashUntil - now) / 1100f * (0.4f + 0.6f * random());
        else flashV = 0;
        return Math.max(lv, flashV) * 0.35f;
    }

    // ---- sprites (canvas coordinates: y down; the pictures' top row at the top)

    private void quad(float l, float t, float r, float b, float depth) {
        FloatBuffer f = sprites;
        f.put(l).put(b).put(0).put(1).put(depth);
        f.put(r).put(b).put(1).put(1).put(depth);
        f.put(l).put(t).put(0).put(0).put(depth);
        f.put(r).put(b).put(1).put(1).put(depth);
        f.put(r).put(t).put(1).put(0).put(depth);
        f.put(l).put(t).put(0).put(0).put(depth);
    }

    /** drawDrop(): the drop picture, 1 x 1.5 of its radius, widened by its spread. */
    private void dropSprite(float x, float y, float r, float spreadX, float spreadY, float depth) {
        float hw = r * (spreadX + 1), hh = r * 1.5f * (spreadY + 1);
        quad(x - hw, y - hh, x + hw, y + hh, depth);
    }

    private void drawDrops(int count) {
        GLES20.glUseProgram(pDrop);
        tex(pDrop, "uColor", 0, texColor);
        tex(pDrop, "uAlpha", 1, texAlpha);
        drawSprites(pDrop, count);
    }

    private void drawSprites(int prog, int count) {
        GLES20.glUseProgram(prog);
        GLES20.glUniform2f(loc(prog, "uView"), W, h);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        int stride = FLOATS * 4;
        sprites.position(0);
        GLES20.glVertexAttribPointer(A_POS, 2, GLES20.GL_FLOAT, false, stride, sprites);
        GLES20.glEnableVertexAttribArray(A_POS);
        sprites.position(2);
        GLES20.glVertexAttribPointer(A_UV, 2, GLES20.GL_FLOAT, false, stride, sprites);
        GLES20.glEnableVertexAttribArray(A_UV);
        sprites.position(4);
        GLES20.glVertexAttribPointer(A_SIZE, 1, GLES20.GL_FLOAT, false, stride, sprites);
        GLES20.glEnableVertexAttribArray(A_SIZE);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, count * 6);
        GLES20.glDisableVertexAttribArray(A_POS);
        GLES20.glDisableVertexAttribArray(A_UV);
        GLES20.glDisableVertexAttribArray(A_SIZE);
    }

    // ---- small GL helpers

    private void fill(float r, float g, float b, float a) {
        GLES20.glUseProgram(pFill);
        GLES20.glUniform4f(loc(pFill, "uColor"), r, g, b, a);
        drawQuad(quadBuf, false);
    }

    private void drawQuad(int buf, boolean uv) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buf);
        GLES20.glVertexAttribPointer(A_POS, 2, GLES20.GL_FLOAT, false, 16, 0);
        GLES20.glEnableVertexAttribArray(A_POS);
        if (uv) {
            GLES20.glVertexAttribPointer(A_UV, 2, GLES20.GL_FLOAT, false, 16, 8);
            GLES20.glEnableVertexAttribArray(A_UV);
        }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(A_POS);
        if (uv) GLES20.glDisableVertexAttribArray(A_UV);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
    }

    private void bind(int[] t) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, t[1]);
        GLES20.glViewport(0, 0, t[2], t[3]);
    }

    private void clear(int[] t) {
        bind(t);
        GLES20.glClearColor(0, 0, 0, 0);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
    }

    private void tex(int prog, String name, int unit, int t) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t);
        GLES20.glUniform1i(loc(prog, name), unit);
    }

    private final java.util.HashMap<Integer, java.util.HashMap<String, Integer>> locs = new java.util.HashMap<>();

    private int loc(int prog, String name) {
        java.util.HashMap<String, Integer> m = locs.get(prog);
        if (m == null) locs.put(prog, m = new java.util.HashMap<>());
        Integer l = m.get(name);
        if (l == null) m.put(name, l = GLES20.glGetUniformLocation(prog, name));
        return l;
    }

    private static final int A_POS = 0, A_UV = 1, A_SIZE = 2;

    private static int[] target(int w, int hh) {
        int[] t = new int[1], f = new int[1];
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, hh, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        params();
        GLES20.glGenFramebuffers(1, f, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, f[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, t[0], 0);
        return new int[]{t[0], f[0], w, hh};
    }

    private static void free(int[] t) {
        if (t == null) return;
        GLES20.glDeleteTextures(1, new int[]{t[0]}, 0);
        GLES20.glDeleteFramebuffers(1, new int[]{t[1]}, 0);
    }

    private static void params() {
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
    }

    private static int buffer(float[] data) {
        int[] b = new int[1];
        GLES20.glGenBuffers(1, b, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, b[0]);
        FloatBuffer fb = floats(data.length);
        fb.put(data).position(0);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.length * 4, fb, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        return b[0];
    }

    private static int program(String vs, String fs) {
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, shader(GLES20.GL_VERTEX_SHADER, vs));
        GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, fs));
        GLES20.glBindAttribLocation(p, A_POS, "aPos");
        GLES20.glBindAttribLocation(p, A_UV, "aUV");
        if (vs.contains("aSize")) GLES20.glBindAttribLocation(p, A_SIZE, "aSize");
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("rain effect link: " + GLES20.glGetProgramInfoLog(p));
        return p;
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException("rain effect shader: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }
}
