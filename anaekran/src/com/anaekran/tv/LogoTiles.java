package com.anaekran.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;

import java.util.HashMap;
import java.util.Map;

/**
 * Uygulama şeridindeki logolu kutucuklar (kullanıcının beğendiği tasarım, 23 Eki).
 * Her uygulamanın kendi TV afişi (banner) kullanılır; aşağıdaki uygulamalarda afişin koyu zemini ayıklanıp
 * logo marka renginde bir zemine konur. Afişi olmayan uygulama (ör. çizim simgeli Ayarlar kartı) için null:
 * kart eski görünümle (simge + ad) çizilir. Yeni yüklenen uygulamalar kendi afişleriyle otomatik gelir.
 */
final class LogoTiles {
    /** paket → {üst renk, alt renk, logo beyaz mı (1/0), logo büyütme ×100} */
    private static final Map<String, int[]> BRAND = new HashMap<>();
    static {
        BRAND.put("com.ttnet.tivibutv", new int[]{0xFF3D9BF7, 0xFF0B5BD3, 1, 112});
        BRAND.put("com.dsmart.go.android", new int[]{0xFFFF9B35, 0xFFF06300, 1, 112});
        BRAND.put("com.ottplay.ottplay", new int[]{0xFF33275F, 0xFF1A1434, 0, 112});
        BRAND.put("com.turkcell.ott", new int[]{0xFF26262A, 0xFF0D0D0F, 0, 180});
    }
    /** En çok 24 kutucuk (her biri ~230 KB); en uzun süredir kullanılmayan atılır. */
    private static final Map<String, Bitmap> cache = new java.util.LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) {
            return size() > 24;
        }
    };
    /** Kart en çok ~292×164 çizilir (seçiliyken %8 büyür); 320×180 yeterli ve 640×360'ın dörtte biri bellek. */
    private static final int W = 320, H = 180;

    private LogoTiles() {}

    /** Markanın kutucuk zemin rengi (üst renk); tanımlı değilse 0. */
    static int brandColor(String pkg) {
        int[] b = BRAND.get(pkg);
        return b == null ? 0 : b[0];
    }

    static Bitmap get(Context ctx, MainActivity.App app) {
        if (app.iconType > 0 || app.banner == null) return null;
        Bitmap b = cache.get(app.pkg);
        if (b == null) {
            b = make(app);
            cache.put(app.pkg, b);
        }
        return b;
    }

    /** Uygulama güncellenince/kaldırılınca eski görsel kalmasın. */
    static void forget(String pkg) {
        cache.remove(pkg);
    }

    /** Geniş afiş yerine kare simge veren uygulama (ör. İnat BOX): karta gerilirse logo yayılır. */
    private static boolean isSquare(android.graphics.drawable.Drawable d) {
        if (d instanceof android.graphics.drawable.AdaptiveIconDrawable) return true;
        int w = d.getIntrinsicWidth(), h = d.getIntrinsicHeight();
        return w > 0 && h > 0 && w < h * 1.4f;
    }

    /** Kare simgeyi oranını bozmadan karta çizer: zemin kartı doldurur, logo ortada. */
    private static void drawSquare(Canvas c, android.graphics.drawable.Drawable d) {
        final int S = 512;
        android.graphics.drawable.Drawable fg = d;
        int bg = 0;
        if (d instanceof android.graphics.drawable.AdaptiveIconDrawable) {
            android.graphics.drawable.AdaptiveIconDrawable ad = (android.graphics.drawable.AdaptiveIconDrawable) d;
            if (ad.getForeground() != null) fg = ad.getForeground();
            if (ad.getBackground() != null) bg = render(ad.getBackground(), S).getPixel(S / 2, S / 8);
        }
        Bitmap b = render(fg, S);
        if (bg == 0) bg = b.getPixel(4, S / 2);
        c.drawColor((bg >>> 24) < 200 ? 0xFFFFFFFF : bg);
        // Logonun çevresindeki boşluğu at
        int[] px = new int[S * S];
        b.getPixels(px, 0, S, 0, 0, S, S);
        int x0 = S, y0 = S, x1 = -1, y1 = -1;
        for (int i = 0; i < px.length; i++)
            if ((px[i] >>> 24) > 40) {
                int x = i % S, y = i / S;
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                y0 = Math.min(y0, y);
                y1 = Math.max(y1, y);
            }
        if (x1 <= x0 || y1 <= y0) return;
        float k = Math.min(W * 0.8f / (x1 - x0 + 1), H * 0.8f / (y1 - y0 + 1));
        float w = (x1 - x0 + 1) * k, h = (y1 - y0 + 1) * k;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(b, new android.graphics.Rect(x0, y0, x1 + 1, y1 + 1), new RectF((W - w) / 2, (H - h) / 2, (W + w) / 2, (H + h) / 2), p);
    }

    private static Bitmap render(android.graphics.drawable.Drawable d, int s) {
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        android.graphics.Rect old = d.copyBounds();
        d.setBounds(0, 0, s, s);
        d.draw(new Canvas(b));
        d.setBounds(old);
        return b;
    }
    private static Bitmap make(MainActivity.App app) {
        Bitmap banner = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas bc = new Canvas(banner);
        // Afiş başka yerde de çiziliyor (ör. Tümü listesi): sınırlarını değiştirip bırakmayalım
        android.graphics.Rect old = app.banner.copyBounds();
        if (isSquare(app.banner)) drawSquare(bc, app.banner);
        else {
            app.banner.setBounds(0, 0, W, H);
            app.banner.draw(bc);
        }
        app.banner.setBounds(old);
        int[] st = BRAND.get(app.pkg);
        if (st == null) return banner; // afiş olduğu gibi (YouTube, Prime Video, yeni uygulamalar)

        int[] px = new int[W * H];
        banner.getPixels(px, 0, W, 0, 0, W, H);
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            float lum = (0.3f * ((c >> 16) & 255) + 0.59f * ((c >> 8) & 255) + 0.11f * (c & 255)) / 255f;
            // Koyu zemin saydam, parlak logo kalır (kenarlar yumuşak)
            int a = Math.round(255 * Math.max(0, Math.min(1, (lum - 0.20f) / 0.22f)) * (((c >>> 24) & 255) / 255f));
            px[i] = (a << 24) | (st[2] == 1 ? 0xFFFFFF : (c & 0xFFFFFF));
        }
        banner.setPixels(px, 0, W, 0, 0, W, H);
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setShader(new LinearGradient(0, 0, W, H, st[0], st[1], Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setShader(null);
        float k = st[3] / 100f;
        c.drawBitmap(banner, null, new RectF(W * (1 - k) / 2, H * (1 - k) / 2, W * (1 + k) / 2, H * (1 + k) / 2), p);
        banner.recycle();
        return out;
    }
}
