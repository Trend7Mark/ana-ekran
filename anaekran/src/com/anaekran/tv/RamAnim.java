package com.anaekran.tv;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * RAM boşaltma ekranı (taslak onaylandı, 11 Kas 2026): arkadaki Ayarlar sayfalarını tamamen örter.
 * Sürerken: ortada kapatılan uygulamanın kartı parçacıklara dağılarak yukarı uçar, ilerleme çubuğu dolar,
 * altta sıradaki uygulamalar (kapananlarda yeşil tik). Bitişte boşalan MB sıfırdan sayar.
 */
final class RamAnim extends View {
    final List<Drawable> arts = new ArrayList<>();
    final List<String> labels = new ArrayList<>();
    int cur = -1;
    boolean finished;
    long freedMb, availMb, finishAt, stepAt;
    int stopped;
    final float s;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Random rnd = new Random();
    final List<float[]> parts = new ArrayList<>(); // x, y, vx, vy, life, color, rot, size
    static final int[] PC = {0xFFFFD200, 0xFFFFFFFF, 0xFF6FB0FF, 0xFF2BD69B};
    long last;

    RamAnim(Context c, List<String> pkgs) {
        super(c);
        s = c.getResources().getDisplayMetrics().widthPixels / 1920f;
        PackageManager pm = c.getPackageManager();
        for (String pkg : pkgs) {
            Drawable d = null;
            try {
                d = pm.getApplicationBanner(pkg);
                if (d == null) {
                    android.content.Intent li = pm.getLeanbackLaunchIntentForPackage(pkg);
                    if (li != null) d = pm.getActivityBanner(li);
                }
                if (d == null) d = pm.getApplicationIcon(pkg);
            } catch (Exception ignored) {}
            arts.add(d != null ? d.mutate() : null);
            labels.add(Kumanda.label(c, pkg));
        }
        setLayerType(LAYER_TYPE_HARDWARE, null);
    }

    void step(int i) {
        cur = i;
        stepAt = System.currentTimeMillis();
        invalidate();
    }

    void finish(int stopped, long freed, long avail) {
        this.stopped = stopped;
        freedMb = freed;
        availMb = avail;
        finished = true;
        finishAt = System.currentTimeMillis();
        cur = arts.size();
        invalidate();
    }

    float px(float v) { return v * s; }

    @Override
    protected void onDraw(Canvas c) {
        long now = System.currentTimeMillis();
        float dt = last == 0 ? 0.016f : Math.min(0.05f, (now - last) / 1000f);
        last = now;
        float w = getWidth(), h = getHeight(), cx = w / 2;
        c.drawColor(0xFF0D0E12);
        // arka ışık: sürerken mavi, bitince yeşil
        int glow = finished ? 0x402BD69B : 0x472F7BF6;
        p.setShader(new RadialGradient(cx, h * 0.44f, px(560), glow, 0x000D0E12, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        if (!finished) drawRunning(c, cx, dt, now);
        else drawDone(c, cx, now);
        postInvalidateOnAnimation();
    }

    void drawRunning(Canvas c, float cx, float dt, long now) {
        int n = arts.size();
        // kart: yeni uygulamada belirir, sonra yavaşça söner (dağılıyor)
        float age = (now - stepAt) / 1000f;
        float cw = px(300), ch = px(170), top = px(330);
        RectF card = new RectF(cx - cw / 2, top, cx + cw / 2, top + ch);
        if (cur >= 0 && cur < n) {
            float alpha = age < 0.25f ? age / 0.25f : Math.max(0.25f, 1f - (age - 0.25f) * 0.35f);
            float sc = 1f - Math.min(0.12f, Math.max(0, age - 0.25f) * 0.05f);
            c.save();
            c.scale(sc, sc, card.centerX(), card.centerY());
            drawArt(c, arts.get(cur), card, (int) (alpha * 255), px(26));
            c.restore();
            // parçacıklar kartın üst kenarından yukarı
            if (age > 0.2f) for (int k = 0; k < 3; k++)
                parts.add(new float[]{card.left + rnd.nextFloat() * card.width(), card.top + rnd.nextFloat() * px(30),
                        (rnd.nextFloat() - 0.5f) * px(60), -px(90) - rnd.nextFloat() * px(140), 1f,
                        PC[rnd.nextInt(PC.length)], rnd.nextFloat() * 360, px(5) + rnd.nextFloat() * px(7)});
        }
        for (int i = parts.size() - 1; i >= 0; i--) {
            float[] q = parts.get(i);
            q[0] += q[2] * dt;
            q[1] += q[3] * dt;
            q[4] -= dt * 0.9f;
            q[6] += 180 * dt;
            if (q[4] <= 0) {
                parts.remove(i);
                continue;
            }
            p.setColor((int) q[5]);
            p.setAlpha((int) (q[4] * 230));
            c.save();
            c.rotate(q[6], q[0], q[1]);
            c.drawRoundRect(q[0] - q[7] / 2, q[1] - q[7] / 2, q[0] + q[7] / 2, q[1] + q[7] / 2, px(2), px(2), p);
            c.restore();
        }
        p.setAlpha(255);
        text(c, "RAM boşaltılıyor", cx, px(600), 46, 0xFFFFFFFF, true);
        String sub = cur >= 0 && cur < n ? labels.get(cur) + " kapatılıyor · " + (cur + 1) + " / " + n : "Hazırlanıyor…";
        text(c, sub, cx, px(660), 28, 0xFFB9BBC2, false);
        // ilerleme çubuğu (adım içinde de yavaşça ilerler)
        float bw = px(600), bx = cx - bw / 2, by = px(700);
        p.setColor(0xFF24262E);
        c.drawRoundRect(bx, by, bx + bw, by + px(10), px(5), px(5), p);
        float prog = n == 0 ? 0 : (Math.max(0, cur) + Math.min(0.9f, age / 3f)) / n;
        p.setShader(new android.graphics.LinearGradient(bx, 0, bx + bw, 0, 0xFF2F7BF6, 0xFF6FB0FF, Shader.TileMode.CLAMP));
        c.drawRoundRect(bx, by, bx + bw * Math.min(1, prog), by + px(10), px(5), px(5), p);
        p.setShader(null);
        drawQueue(c, cx, px(780), false);
        text(c, "Geri: durdur", cx, getHeight() - px(60), 22, 0xFF6E7079, false);
    }

    void drawDone(Canvas c, float cx, long now) {
        float t = (now - finishAt) / 1000f;
        long shown = Math.round(freedMb * Math.min(1f, t / 0.8f));
        float a = Math.min(1f, t / 0.3f);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        p.setTextSize(px(150));
        String num = String.valueOf(shown);
        float nw = p.measureText(num);
        p.setTextSize(px(60));
        float uw = p.measureText(" MB");
        float x0 = cx - (nw + uw) / 2;
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(0xFFFFFFFF);
        p.setAlpha((int) (a * 255));
        p.setTextSize(px(150));
        c.drawText(num, x0, px(460), p);
        p.setTextSize(px(60));
        p.setColor(0xFFB9BBC2);
        p.setAlpha((int) (a * 255));
        c.drawText(" MB", x0 + nw, px(460), p);
        p.setAlpha(255);
        text(c, stopped == 0 ? "Kapatılacak uygulama yoktu" : "✓ boşaldı · " + stopped + " uygulama kapatıldı", cx, px(530), 36, 0xFF2BD69B, true);
        text(c, "Şimdi " + availMb + " MB boş", cx, px(590), 28, 0xFFB9BBC2, false);
        drawQueue(c, cx, px(660), true);
    }

    void drawQueue(Canvas c, float cx, float top, boolean allDone) {
        int n = arts.size();
        if (n == 0) return;
        int show = Math.min(n, 8);
        float qw = px(128), qh = px(72), gap = px(22);
        float x = cx - (show * qw + (show - 1) * gap) / 2;
        for (int i = 0; i < show; i++) {
            RectF r = new RectF(x, top, x + qw, top + qh);
            boolean done = allDone || i < cur;
            drawArt(c, arts.get(i), r, done ? 90 : 255, px(14));
            if (done) {
                p.setColor(0xFF2BD69B);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(px(6));
                p.setStrokeCap(Paint.Cap.ROUND);
                float mx = r.centerX(), my = r.centerY();
                android.graphics.Path ck = new android.graphics.Path();
                ck.moveTo(mx - px(16), my);
                ck.lineTo(mx - px(4), my + px(12));
                ck.lineTo(mx + px(18), my - px(12));
                c.drawPath(ck, p);
                p.setStyle(Paint.Style.FILL);
            } else if (i == cur) {
                p.setColor(0xFFFFFFFF);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(px(4));
                c.drawRoundRect(r.left - px(4), r.top - px(4), r.right + px(4), r.bottom + px(4), px(17), px(17), p);
                p.setStyle(Paint.Style.FILL);
            }
            x += qw + gap;
        }
    }

    /** Uygulama afişi yuvarlak köşeli karta; afiş yoksa ortalanmış simge. */
    void drawArt(Canvas c, Drawable d, RectF r, int alpha, float rad) {
        p.setColor(0xFF1E2028);
        p.setAlpha(alpha);
        c.drawRoundRect(r, rad, rad, p);
        p.setAlpha(255);
        if (d == null) return;
        c.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
        c.clipPath(clip);
        int iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
        Rect b;
        if (iw > 0 && ih > 0 && (float) iw / ih > 1.4f) { // afiş: kartı doldur
            b = new Rect((int) r.left, (int) r.top, (int) r.right, (int) r.bottom);
        } else { // kare simge: ortada
            int side = (int) (r.height() * 0.7f);
            b = new Rect((int) (r.centerX() - side / 2f), (int) (r.centerY() - side / 2f), (int) (r.centerX() + side / 2f), (int) (r.centerY() + side / 2f));
        }
        d.setBounds(b);
        d.setAlpha(alpha);
        d.draw(c);
        d.setAlpha(255);
        c.restore();
    }

    void text(Canvas c, String t, float x, float y, float size, int color, boolean bold) {
        p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL));
        p.setTextSize(px(size));
        p.setColor(color);
        c.drawText(t, x, y, p);
    }
}
