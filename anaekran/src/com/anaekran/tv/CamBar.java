package com.anaekran.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Uygulama sırasının arkasındaki buzlu cam (26 Ara). Arka plan 1/16 boyda çizilip bulanıklaştırılır ve büyütülür:
 * her karede bulanıklaştırma yok, zayıf kutuda da akıcı.
 */
final class CamBar extends View {
    static final int DIV = 16;
    private final View[] src;
    private final float rad;
    private Bitmap cur, prev;
    private float mix = 1f;
    private ValueAnimator an;
    private final Paint img = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    /** Barın altındaki küçük parça: eski + yeni cam ve beyazlık burada karıştırılır, ekrana tek seferde çizilir (27 Ara). */
    private Bitmap parca;
    private int[] on, son, ara;
    private int px0, py0;
    private float cizilen = -1f;

    CamBar(Context c, float radius, View... sources) {
        super(c);
        rad = radius;
        src = sources;
    }

    /** Arka plan değişti: yeni cam görüntüsünü üretip yumuşakça geç. */
    void refresh() {
        View f = src[0];
        int w = f.getWidth() / DIV, h = f.getHeight() / DIV;
        if (w < 2 || h < 2) {
            post(this::refreshOnce);
            return;
        }
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF000000);
        c.scale(1f / DIV, 1f / DIV);
        for (View v : src) if (v.getVisibility() == VISIBLE) v.draw(c);
        int[] px = new int[w * h], t = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int i = 0; i < 2; i++) {
            blur(px, t, w, h, 1, w);
            blur(t, px, h, w, w, 1);
        }
        b.setPixels(px, 0, w, 0, 0, w, h);
        prev = cur;
        cur = b;
        cizilen = -1f;
        on = null;
        if (an != null) an.cancel();
        an = ValueAnimator.ofFloat(prev == null ? 1f : 0f, 1f);
        an.setDuration(320);
        an.addUpdateListener(x -> {
            mix = (float) x.getAnimatedValue();
            invalidate();
        });
        an.start();
    }

    private boolean once;

    private void refreshOnce() {
        if (once) return;
        once = true;
        refresh();
    }

    /** Tek yönlü kutu bulanıklığı: n uzunlukta m satır. */
    private static void blur(int[] a, int[] o, int n, int m, int step, int line) {
        final int R = 2;
        for (int y = 0; y < m; y++)
            for (int x = 0; x < n; x++) {
                int rr = 0, g = 0, b = 0;
                for (int k = -R; k <= R; k++) {
                    int q = a[y * line + Math.max(0, Math.min(n - 1, x + k)) * step];
                    rr += (q >> 16) & 255;
                    g += (q >> 8) & 255;
                    b += q & 255;
                }
                int d = 2 * R + 1;
                o[y * line + x * step] = 0xFF000000 | (rr / d) << 16 | (g / d) << 8 | (b / d);
            }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        parca = null;
        cizilen = -1f;
        r.set(0, 0, w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        if (cur != null) {
            karistir();
            c.drawRoundRect(r, rad, rad, img);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f);
        p.setColor(0x33FFFFFF);
        c.drawRoundRect(1, 1, r.right - 1, r.bottom - 1, rad, rad, p);
    }

    private void karistir() {
        if (cizilen == mix && parca != null) return;
        int bw = cur.getWidth(), bh = cur.getHeight();
        if (parca == null) {
            px0 = Math.max(0, getLeft() / DIV - 1);
            py0 = Math.max(0, getTop() / DIV - 1);
            int pw = Math.min(bw, getRight() / DIV + 2) - px0, ph = Math.min(bh, getBottom() / DIV + 2) - py0;
            parca = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
            ara = new int[pw * ph];
            on = null;
            // Kırpma yerine kaplama (shader): yuvarlak köşe GPU'da çok daha ucuz
            android.graphics.BitmapShader sh = new android.graphics.BitmapShader(parca, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(DIV, DIV);
            m.postTranslate(px0 * DIV - getLeft(), py0 * DIV - getTop());
            sh.setLocalMatrix(m);
            img.setShader(sh);
        }
        int pw = parca.getWidth(), ph = parca.getHeight();
        if (on == null) {
            on = new int[pw * ph];
            son = new int[pw * ph];
            cur.getPixels(son, 0, pw, px0, py0, pw, ph);
            (prev != null ? prev : cur).getPixels(on, 0, pw, px0, py0, pw, ph);
        }
        float bir = 1f - mix;
        for (int y = 0; y < ph; y++) {
            float k = Math.max(0f, Math.min(1f, ((py0 + y + 0.5f) * DIV - getTop()) / getHeight()));
            float a = (0x3D + (0x21 - 0x3D) * k) / 255f, kal = 1f - a, ek = 255f * a + 0.5f; // üstten alta azalan beyazlık
            for (int x = 0; x < pw; x++) {
                int i = y * pw + x, o = on[i], s = son[i];
                int rr = (int) ((((o >> 16) & 255) * bir + ((s >> 16) & 255) * mix) * kal + ek);
                int g = (int) ((((o >> 8) & 255) * bir + ((s >> 8) & 255) * mix) * kal + ek);
                int b = (int) (((o & 255) * bir + (s & 255) * mix) * kal + ek);
                ara[i] = 0xFF000000 | rr << 16 | g << 8 | b;
            }
        }
        parca.setPixels(ara, 0, pw, 0, 0, pw, ph);
        cizilen = mix;
    }
}
