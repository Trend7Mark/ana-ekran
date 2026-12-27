package com.anaekran.tv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.View;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

/**
 * Ekran koruyucunun kendisi: hem ana ekranın içinde hem de sistem ekran koruyucusunda (AnaDream) kullanılır.
 * Üç stil: Gece saati (siyah, saat yer değiştirir), Son izlenen (kapak yavaşça yaklaşır), Hava manzarası
 * (gök saate ve havaya göre değişir, yağmur/kar yağar). Yazılar yavaşça kayar: sabit görüntü TV'de iz bırakmasın.
 * Hava bilgisi ana ekranın en son çektiği değerdir ("hava" ayar dosyası).
 */
final class SaverView extends View {
    static final String WEATHER = "hava";
    private static final Locale TR = MainActivity.TR;

    private final int style;
    private final boolean showClock;
    private final float s;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), ip = new Paint();
    private final Random rnd = new Random();
    private final long t0 = SystemClock.uptimeMillis();
    private boolean running;

    // Hava (ana ekranın önbelleği)
    private String city = "", cond = "";
    private long temp = Long.MIN_VALUE;
    private int code = -1;
    private String[] fcDays;
    private int[] fcCodes;
    private long[] fcMax, fcMin;

    // Son izlenen
    private Bitmap art;
    private String wTitle, wSub;
    private Intent wIntent;

    // Gece saati: yer değiştirme
    private float nx = -1, ny, nAlpha = 1f;
    private long nMoved;

    // Manzara
    private Path[] hills;
    private int skyKey = -1;
    private LinearGradient sky;
    private float[][] drops, flakes, stars, clouds;

    SaverView(Context c, int style, boolean showClock) {
        super(c);
        this.showClock = showClock;
        s = Math.max(c.getResources().getDisplayMetrics().widthPixels, c.getResources().getDisplayMetrics().heightPixels) / 1920f;
        readWeather(c);
        int st = style;
        if (st == Ayar.STYLE_WATCHED && !readWatched(c)) st = Ayar.STYLE_SCENE; // izlenen yoksa manzara
        this.style = st;
        setBackgroundColor(0xFF000000);
    }

    /** Son izlenen stilinde OK'a basılınca açılacak içerik; yoksa null. */
    Intent okIntent() {
        return style == Ayar.STYLE_WATCHED ? wIntent : null;
    }

    void start() {
        running = true;
        postInvalidateOnAnimation();
    }

    void stop() {
        running = false;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        running = false;
        if (art != null) art.recycle();
        art = null;
    }

    // ---------------------------------------------------------------- veri

    /** Ana ekranın applyWeather'da yazdığı önbellek. */
    static void saveWeather(Context c, long t, int code, String city, String cond, String[] days, int[] codes, long[] mx, long[] mn) {
        StringBuilder d = new StringBuilder(), cc = new StringBuilder(), a = new StringBuilder(), b = new StringBuilder();
        for (int i = 0; i < days.length; i++) {
            if (i > 0) { d.append(','); cc.append(','); a.append(','); b.append(','); }
            d.append(days[i]); cc.append(codes[i]); a.append(mx[i]); b.append(mn[i]);
        }
        c.getSharedPreferences(WEATHER, Context.MODE_PRIVATE).edit()
                .putLong("t", t).putInt("code", code).putString("city", city).putString("cond", cond)
                .putString("days", d.toString()).putString("codes", cc.toString())
                .putString("mx", a.toString()).putString("mn", b.toString())
                .putLong("time", System.currentTimeMillis()).apply();
    }

    private void readWeather(Context c) {
        SharedPreferences w = c.getSharedPreferences(WEATHER, Context.MODE_PRIVATE);
        city = w.getString("city", Ayar.city(c));
        // 3 saatten eski bilgi gösterilmez (ana ekran 30 dk'da bir tazeler)
        if (System.currentTimeMillis() - w.getLong("time", 0) > 3 * 3600_000L) return;
        temp = w.getLong("t", Long.MIN_VALUE);
        code = w.getInt("code", -1);
        cond = w.getString("cond", "");
        try {
            fcDays = w.getString("days", "").split(",");
            String[] cs = w.getString("codes", "").split(","), a = w.getString("mx", "").split(","), b = w.getString("mn", "").split(",");
            int n = fcDays.length;
            fcCodes = new int[n];
            fcMax = new long[n];
            fcMin = new long[n];
            for (int i = 0; i < n; i++) {
                fcCodes[i] = Integer.parseInt(cs[i]);
                fcMax[i] = Long.parseLong(a[i]);
                fcMin[i] = Long.parseLong(b[i]);
            }
        } catch (Exception e) {
            fcDays = null;
        }
    }

    /** YouTube ve Prime Video'dan hangisi daha yeni izlendiyse onun kapağı. */
    private boolean readWatched(Context c) {
        String[] pkgs = {MainActivity.YT, MediaListener.PRIME};
        String best = null;
        long bestT = 0;
        for (String pkg : pkgs) {
            SharedPreferences w = c.getSharedPreferences(MediaListener.prefsFor(pkg), Context.MODE_PRIVATE);
            if (!w.getBoolean("hasArt", false) || w.getString("title", null) == null) continue;
            if (w.getLong("time", 0) > bestT) {
                bestT = w.getLong("time", 0);
                best = pkg;
            }
        }
        if (best == null) return false;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        art = BitmapFactory.decodeFile(new File(c.getFilesDir(), MediaListener.artFor(best)).getAbsolutePath(), o);
        if (art == null) return false;
        SharedPreferences w = c.getSharedPreferences(MediaListener.prefsFor(best), Context.MODE_PRIVATE);
        boolean yt = MainActivity.YT.equals(best);
        wTitle = w.getString("title", "");
        String ch = w.getString("channel", null);
        wSub = "Son izlenen · " + (yt ? "YouTube" : "Prime Video") + (TextUtils.isEmpty(ch) ? "" : " · " + ch) + " · " + MainActivity.ago(bestT);
        String id = w.getString("mediaId", null);
        if (yt && (id == null || !id.matches("[\\w-]{11}"))) id = w.getString("id", null);
        if (yt && id != null)
            wIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + id)).setPackage(best);
        else if (!yt && id != null)
            wIntent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://app.primevideo.com/detail?gti=" + id)).setPackage(best);
        else wIntent = c.getPackageManager().getLeanbackLaunchIntentForPackage(best);
        if (wIntent != null) wIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return true;
    }

    // ---------------------------------------------------------------- çizim

    private float px(float v) {
        return v * s;
    }

    private String timeText() {
        return fmtTime.format(new Date());
    }

    private final SimpleDateFormat fmtTime = new SimpleDateFormat("HH:mm", TR), fmtDate = new SimpleDateFormat("EEEE d MMMM", TR);

    private String dateText() {
        String d = fmtDate.format(new Date());
        return d.substring(0, 1).toUpperCase(TR) + d.substring(1);
    }

    private String weatherText() {
        if (temp == Long.MIN_VALUE) return city;
        return city + "  " + temp + "°" + (TextUtils.isEmpty(cond) ? "" : " " + cond);
    }

    /** Yağmur ya da kar (WMO kodları): sahnede damlalar/taneler düşer. */
    private boolean falling() {
        return (code >= 51 && code <= 67) || (code >= 71 && code <= 86) || code >= 95;
    }

    /** Her karede yeni yazı tipi nesnesi oluşturulmasın. */
    private static final java.util.Map<Integer, Typeface> FONTS = new java.util.HashMap<>();

    static Typeface font(int weight) {
        Typeface f = FONTS.get(weight);
        if (f == null) FONTS.put(weight, f = Typeface.create(Typeface.SANS_SERIF, weight, false));
        return f;
    }

    private void text(Canvas c, String t, float x, float y, float size, int weight, int color) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(font(weight));
        p.setTextSize(px(size));
        p.setColor(color);
        c.drawText(t, x, y, p);
    }

    /** Yazıların yavaş kayması (yaklaşık 12 dk'da bir tur, ±40 px). */
    private float driftX(long t) {
        return px(40) * (float) Math.sin(t / 115_000.0);
    }

    private float driftY(long t) {
        return px(30) * (float) Math.sin(t / 83_000.0 + 1.3);
    }

    @Override
    protected void onDraw(Canvas c) {
        long t = SystemClock.uptimeMillis() - t0;
        int w = getWidth(), h = getHeight();
        if (style == Ayar.STYLE_NIGHT) drawNight(c, w, h, t);
        else if (style == Ayar.STYLE_WATCHED) drawWatched(c, w, h, t);
        else drawScene(c, w, h, t);
        if (running) {
            // Kare sıklığı işe göre (2 GB'lık kutu saatlerce bunu çizebilir):
            //  - saatsiz gece: düz siyah, hiç yeniden çizme
            //  - gece saati neredeyse durağan: saniyede 2 kare
            //  - yağmur/kar düşerken akıcı olsun: ~30 kare; diğer her şey dakikalar süren yavaş kayma: 10 kare
            long gap;
            if (style == Ayar.STYLE_NIGHT) gap = showClock ? (nAlpha >= 1f ? 500 : 33) : -1;
            else gap = style == Ayar.STYLE_SCENE && falling() ? 33 : 100;
            if (gap > 0) postInvalidateDelayed(gap);
        }
    }

    private void drawNight(Canvas c, int w, int h, long t) {
        c.drawColor(0xFF000000);
        if (!showClock) return;
        long now = SystemClock.uptimeMillis();
        float bw = px(520), bh = px(220);
        if (nx < 0) {
            nx = (w - bw) / 2f;
            ny = (h - bh) / 2f;
            nMoved = now;
        }
        // 40 sn'de bir sön, yeni yere geç, yan
        long since = now - nMoved;
        if (since > 40_000) {
            nx = px(80) + rnd.nextFloat() * Math.max(1, w - bw - px(160));
            ny = px(60) + rnd.nextFloat() * Math.max(1, h - bh - px(120));
            nMoved = now;
            since = 0;
        }
        nAlpha = since < 700 ? since / 700f : since > 39_300 ? (40_000 - since) / 700f : 1f;
        int a = (int) (255 * Math.max(0, Math.min(1, nAlpha)));
        text(c, timeText(), nx, ny + px(160), 170, 200, Color.argb(a, 0xB8, 0xB8, 0xC0));
        text(c, dateText() + "  ·  " + weatherText(), nx + px(8), ny + px(215), 30, 400, Color.argb(a, 0x70, 0x70, 0x78));
    }

    private void drawWatched(Canvas c, int w, int h, long t) {
        c.drawColor(0xFF000000);
        // Ken Burns: 60 sn'de bir yön değiştirerek yavaş yaklaşma + kayma
        double ph = (t % 60_000) / 60_000.0;
        boolean odd = (t / 60_000) % 2 == 1;
        float k = (float) (odd ? 1 - ph : ph);
        float base = Math.max((float) w / art.getWidth(), (float) h / art.getHeight());
        float sc = base * (1.06f + 0.10f * k);
        float dw = art.getWidth() * sc, dh = art.getHeight() * sc;
        float ox = (w - dw) / 2f + (odd ? 1 : -1) * px(40) * (k - 0.5f), oy = (h - dh) / 2f + px(20) * (k - 0.5f);
        Matrix m = new Matrix();
        m.setScale(sc, sc);
        m.postTranslate(ox, oy);
        ip.setFilterBitmap(true);
        ip.setAlpha(Math.min(255, (int) (t / 4)));
        c.drawBitmap(art, m, ip);
        // Okunabilirlik için alt-sol koyulaştırma
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, h * 0.35f, 0, h, 0x00000000, 0xE6000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new LinearGradient(0, 0, w * 0.7f, 0, 0x99000000, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        float x = px(110) + driftX(t), y = h - px(120) + driftY(t);
        if (showClock) text(c, timeText(), x - px(6), y - px(250), 150, 200, 0xFFFFFFFF);
        text(c, wSub, x, y - px(140), 26, 500, 0xFFD8D8DE);
        p.setTypeface(font(700));
        p.setTextSize(px(48));
        String title = TextUtils.ellipsize(wTitle, new android.text.TextPaint(p), w * 0.62f, TextUtils.TruncateAt.END).toString();
        text(c, title, x, y - px(78), 48, 700, 0xFFFFFFFF);
        text(c, wIntent != null ? "OK ile devam et   ·   " + weatherText() : weatherText(), x, y - px(24), 24, 500, 0xFF9A9AA6);
    }

    // -------- Hava manzarası

    /** Saate göre gök renkleri: [saat, üst, alt]. */
    private static final float[] SKY_H = {0, 5, 6, 7.5f, 16.5f, 18, 19.5f, 21, 24};
    private static final int[] SKY_TOP = {0xFF04060F, 0xFF04060F, 0xFF1B2550, 0xFF3C78BF, 0xFF3C78BF, 0xFF2B2D62, 0xFF10163A, 0xFF04060F, 0xFF04060F};
    private static final int[] SKY_BOT = {0xFF101A36, 0xFF101A36, 0xFFC97A5C, 0xFFA8CDEA, 0xFFA8CDEA, 0xFFEF8450, 0xFF3B3466, 0xFF101A36, 0xFF101A36};

    /** Gökyüzü teması için: saate (ve havaya) göre gök renginin üstü ya da altı. */
    static int skyAt(boolean top, float hr, int code) {
        return skyAt(top ? SKY_TOP : SKY_BOT, hr, code);
    }

    static float hourNow() {
        Calendar k = Calendar.getInstance();
        return k.get(Calendar.HOUR_OF_DAY) + k.get(Calendar.MINUTE) / 60f;
    }

    private static int skyAt(int[] cols, float hr, int code) {
        int i = 0;
        while (i < SKY_H.length - 2 && hr >= SKY_H[i + 1]) i++;
        float f = (hr - SKY_H[i]) / (SKY_H[i + 1] - SKY_H[i]);
        int col = MainActivity.mix(cols[i], cols[i + 1], Math.max(0, Math.min(1, f)));
        // Kapalı/yağışlı havada gök griye kayar
        boolean grey = code == 3 || code == 45 || code == 48 || code >= 51;
        if (grey) col = MainActivity.mix(col, MainActivity.mix(0xFF5A6470, col, 0.3f), 0.55f);
        return col;
    }

    private void buildScene(int w, int h) {
        hills = new Path[3];
        Random r = new Random(29); // her açılışta aynı silüet
        float[] base = {0.62f, 0.72f, 0.84f}, amp = {0.20f, 0.13f, 0.07f};
        for (int l = 0; l < 3; l++) {
            // İki ekran genişliğinde, kendini tekrar eden sıradağ: zirveler ve vadiler sırayla, yavaşça kaydırılır
            int n = 2 * (8 + l * 3);
            float[] ys = new float[n];
            for (int i = 0; i < n; i++) {
                boolean peak = i % 2 == 0;
                float k = peak ? 0.55f + 0.45f * r.nextFloat() : 0.05f + 0.3f * r.nextFloat();
                ys[i] = h * (base[l] - amp[l] * k);
            }
            Path pa = new Path();
            float seg = 2f * w / n;
            pa.moveTo(0, h);
            pa.lineTo(0, ys[0]);
            for (int i = 1; i <= n; i++) {
                float x0 = (i - 1) * seg, x1 = i * seg, y0 = ys[i - 1], y1 = ys[i % n];
                // Zirveden inerken/çıkarken sivri, vadide yumuşak
                boolean fromPeak = (i - 1) % 2 == 0;
                if (fromPeak) pa.cubicTo(x0 + seg * 0.15f, y0, x1 - seg * 0.45f, y1, x1, y1);
                else pa.cubicTo(x0 + seg * 0.45f, y0, x1 - seg * 0.15f, y1, x1, y1);
            }
            pa.lineTo(2f * w, h);
            pa.close();
            hills[l] = pa;
        }
        stars = new float[140][];
        for (int i = 0; i < stars.length; i++)
            stars[i] = new float[]{r.nextFloat() * w, r.nextFloat() * h * 0.6f, 0.6f + r.nextFloat() * 1.8f, r.nextFloat() * 6.28f};
        drops = new float[160][];
        for (int i = 0; i < drops.length; i++) drops[i] = new float[]{r.nextFloat() * w, r.nextFloat() * h, 0.7f + r.nextFloat() * 0.6f};
        flakes = new float[110][];
        for (int i = 0; i < flakes.length; i++)
            flakes[i] = new float[]{r.nextFloat() * w, r.nextFloat() * h, 1.5f + r.nextFloat() * 3.5f, r.nextFloat() * 6.28f};
        clouds = new float[6][];
        for (int i = 0; i < clouds.length; i++)
            clouds[i] = new float[]{r.nextFloat() * w * 1.3f, h * (0.08f + r.nextFloat() * 0.32f), 0.7f + r.nextFloat() * 0.8f};
    }

    private void drawScene(Canvas c, int w, int h, long t) {
        if (hills == null) buildScene(w, h);
        float hr = hourNow();
        int wc = code;
        boolean night = hr < 6 || hr >= 19.5f;
        int top = skyAt(SKY_TOP, hr, wc), bot = skyAt(SKY_BOT, hr, wc);
        int key = top ^ bot;
        if (key != skyKey || sky == null) {
            sky = new LinearGradient(0, 0, 0, h * 0.85f, top, bot, Shader.TileMode.CLAMP);
            skyKey = key;
        }
        p.setStyle(Paint.Style.FILL);
        p.setShader(sky);
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);

        boolean clear = wc >= 0 && wc <= 2;
        if (night && (clear || wc < 0)) {
            for (float[] st : stars) {
                float tw = 0.55f + 0.45f * (float) Math.sin(t / 900.0 + st[3]);
                p.setColor(Color.argb((int) (200 * tw), 255, 255, 245));
                c.drawCircle(st[0], st[1], px(st[2]), p);
            }
        }
        // Güneş 06:30–18:00, ay 19:00–06:00 boyunca gökte yay çizer
        boolean grey = wc == 3 || wc == 45 || wc == 48 || wc >= 51;
        if (!grey) {
            float f;
            boolean sun = hr >= 6.5f && hr < 18f;
            if (sun) f = (hr - 6.5f) / 11.5f;
            else if (hr >= 19f || hr < 6f) f = ((hr >= 19f ? hr - 19f : hr + 5f)) / 11f;
            else f = -1;
            if (f >= 0) {
                float cx = w * (0.12f + 0.76f * f), cy = h * (0.55f - 0.42f * (float) Math.sin(Math.PI * f));
                float rad = px(sun ? 46 : 34);
                p.setShader(new RadialGradient(cx, cy, rad * 4, sun ? 0x66FFE6A8 : 0x33DDE6FF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, rad * 4, p);
                p.setShader(null);
                p.setColor(sun ? 0xFFFFF1C8 : 0xFFE8E6D6);
                c.drawCircle(cx, cy, rad, p);
                if (!sun) { // hilal
                    p.setColor(top);
                    c.drawCircle(cx + rad * 0.45f, cy - rad * 0.2f, rad * 0.85f, p);
                }
            }
        }
        // Bulutlar
        if (wc >= 1) {
            int cc = night ? 0x40A8B0C8 : grey ? 0x80C8CED6 : 0x99FFFFFF;
            for (float[] cl : clouds) {
                float x = (cl[0] + t * px(0.006f) * cl[2]) % (w * 1.3f) - w * 0.15f;
                cloud(c, x, cl[1], px(110) * cl[2], cc);
            }
        }
        // Sıradağlar (uzaktan yakına, yakın olan daha hızlı kayar)
        float[] speed = {0.0008f, 0.0016f, 0.003f};
        float[] dark = {0.35f, 0.6f, 0.82f};
        for (int l = 0; l < 3; l++) {
            p.setColor(MainActivity.mix(bot, 0xFF05070C, dark[l]));
            float off = -((t * px(speed[l])) % (2f * w)); // silüet 2 ekran genişliğinde
            c.save();
            c.translate(off, 0);
            c.drawPath(hills[l], p);
            c.translate(2f * w, 0);
            c.drawPath(hills[l], p);
            c.restore();
        }
        // Yağış
        if ((wc >= 51 && wc <= 67) || (wc >= 80 && wc <= 82) || wc >= 95) {
            p.setColor(night ? 0x66A8C0E0 : 0x88D8E6F5);
            p.setStrokeWidth(px(2));
            p.setStyle(Paint.Style.STROKE);
            for (float[] d : drops) {
                d[1] += px(26) * d[2];
                d[0] -= px(5) * d[2];
                if (d[1] > h) { d[1] = -px(30); d[0] = rnd.nextFloat() * w * 1.1f; }
                c.drawLine(d[0], d[1], d[0] + px(6), d[1] - px(30) * d[2], p);
            }
            p.setStyle(Paint.Style.FILL);
            if (wc >= 95 && (t / 100) % 97 == 0) c.drawColor(0x55FFFFFF); // ara sıra şimşek
        } else if ((wc >= 71 && wc <= 77) || wc == 85 || wc == 86) {
            p.setColor(0xDDFFFFFF);
            for (float[] f : flakes) {
                f[1] += px(1.4f) * f[2] * 0.5f;
                f[0] += px(0.8f) * (float) Math.sin(t / 1400.0 + f[3]);
                if (f[1] > h) { f[1] = -px(10); f[0] = rnd.nextFloat() * w; }
                c.drawCircle(f[0], f[1], px(f[2]), p);
            }
        } else if (wc == 45 || wc == 48) {
            p.setShader(new LinearGradient(0, h * 0.45f, 0, h, 0x00C8CED6, 0x99C8CED6, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
        }
        // Yazılar: üst-sol saat ve hava, alt-sol 3 günlük tahmin
        float x = px(110) + driftX(t), y = px(110) + driftY(t);
        int shade = 0x66000000;
        if (showClock) {
            p.setShadowLayer(px(12), 0, px(2), shade);
            text(c, timeText(), x - px(6), y + px(150), 170, 200, 0xFFFFFFFF);
            p.clearShadowLayer();
        }
        p.setShadowLayer(px(8), 0, px(1), shade);
        float ty = showClock ? y + px(210) : y + px(40);
        text(c, dateText() + "  ·  " + weatherText(), x, ty, 32, 500, 0xFFF0F2F8);
        p.clearShadowLayer();
        if (fcDays != null) {
            String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
            float fx = x, fy = h - px(90) + driftY(t) * 0.5f;
            int shown = 0;
            for (int i = 0; i < fcDays.length && shown < 3; i++) {
                if (fcDays[i].compareTo(today) <= 0) continue; // bugünü atla: yalnızca sonraki 3 gün
                String name = dayName(fcDays[i]);
                text(c, name, fx, fy, 26, 600, 0xFFE6E8EE);
                p.setTypeface(font(600));
                p.setTextSize(px(26));
                float nw = p.measureText(name);
                Icons.draw(c, MainActivity.weatherIcon(fcCodes[i], 12), fx + nw + px(14), fy - px(26), px(30), 0xFFE6E8EE, ip);
                ip.reset();
                String tt = fcMax[i] + "° / " + fcMin[i] + "°";
                text(c, tt, fx + nw + px(56), fy, 26, 500, 0xFFC0C6D2);
                p.setTextSize(px(26));
                fx += nw + px(56) + p.measureText(tt) + px(56);
                shown++;
            }
        }
    }

    private Path cloudShape;

    /** Tek parça bulut: şekiller birleştirilip bir kez çizilir, yarı saydamlıkta ek yeri görünmez. */
    private void cloud(Canvas c, float x, float y, float r, int color) {
        if (cloudShape == null) {
            Path a = new Path(), b = new Path(), d = new Path();
            a.addRoundRect(-1f, -0.22f, 1f, 0.3f, 0.26f, 0.26f, Path.Direction.CW);
            b.addCircle(-0.3f, -0.22f, 0.36f, Path.Direction.CW);
            d.addCircle(0.28f, -0.14f, 0.3f, Path.Direction.CW);
            a.op(b, Path.Op.UNION);
            a.op(d, Path.Op.UNION);
            cloudShape = a;
        }
        p.setColor(color);
        c.save();
        c.translate(x, y);
        c.scale(r, r);
        c.drawPath(cloudShape, p);
        c.restore();
    }

    private static String dayName(String ymd) {
        try {
            String tomorrow = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(System.currentTimeMillis() + 86_400_000L));
            if (ymd.equals(tomorrow)) return "Yarın";
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(ymd);
            String n = new SimpleDateFormat("EEEE", TR).format(d);
            return n.substring(0, 1).toUpperCase(TR) + n.substring(1);
        } catch (Exception e) {
            return ymd;
        }
    }
}
