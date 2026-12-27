package com.anaekran.tv;

import android.content.Context;
import android.graphics.Color;

/**
 * Ana ekran temaları. Yerleşim aynı kalır; arka plan, yüzeyler, seçim çerçevesi ve (Gündüz'de) yazı renkleri değişir.
 * Kod renkleri koyu tema için yazıldı; c() her rengi seçili temaya çevirir:
 *  - koyu temalarda neredeyse siyah yüzeyler temanın yüzey rengine kayar, beyaz kenarlık seçim rengi olur
 *  - Gündüz'de açık/koyu yer değiştirir (beyaz yazı koyu, koyu yüzey beyaz), renkliler biraz koyulaşır
 */
final class Tema {
    static final String[] NAMES = {"Gece", "Buzul", "Gün batımı", "Yayla", "Gökyüzü", "Gündüz"};
    static final int GECE = 0, BUZUL = 1, GUNBATIMI = 2, YAYLA = 3, GOKYUZU = 4, GUNDUZ = 5;

    final int id;
    /** Arka planın üst ve alt rengi (Gökyüzü'nde saate göre hesaplanır). */
    final int top, bot;
    /** Yazının okunması için soldan ve alttan karartma rengi. */
    final int shade;
    /** Yüzey rengi (paneller, kartlar): koyu renkler buna kayar. */
    final int surface;
    /** Seçim çerçevesi. */
    final int ring;
    /** Seçili uygulamanın renginden arka plana yansıyan ışığın gücü (0–1). */
    final float glow;
    /** Altta dağ silüeti. */
    final boolean hills, sky, light;

    private Tema(int id, int top, int bot, int shade, int surface, int ring, float glow, boolean hills, boolean sky, boolean light) {
        this.id = id;
        this.top = top;
        this.bot = bot;
        this.shade = shade;
        this.surface = surface;
        this.ring = ring;
        this.glow = glow;
        this.hills = hills;
        this.sky = sky;
        this.light = light;
    }

    static int selected(Context c) {
        return Math.max(0, Math.min(NAMES.length - 1, Ayar.p(c).getInt("theme", GECE)));
    }

    static Tema of(Context c) {
        return of(c, selected(c));
    }

    static Tema of(Context ctx, int id) {
        switch (id) {
            case BUZUL:
                return new Tema(id, 0xFF0B1630, 0xFF0E1F3E, 0xFF081126, 0xFF16233F, 0xFF9CC4FF, 0.55f, false, false, false);
            case GUNBATIMI:
                return new Tema(id, 0xFF2A1626, 0xFF4A2418, 0xFF1E1018, 0xFF2C1820, 0xFFFFB26B, 0.45f, false, false, false);
            case YAYLA:
                return new Tema(id, 0xFF0C1A16, 0xFF10241D, 0xFF08130F, 0xFF14241E, 0xFF7EE0B5, 0.45f, true, false, false);
            case GOKYUZU: {
                // Saate ve son hava durumuna göre (bulutluda griye kayar); ana ekran dakikada bir yeniden hesaplar
                float hr = SaverView.hourNow();
                android.content.SharedPreferences w = ctx.getSharedPreferences(SaverView.WEATHER, Context.MODE_PRIVATE);
                // 3 saatten eski hava bilgisi kullanılmaz (dünden kalma "kapalı" gök gibi)
                int code = System.currentTimeMillis() - w.getLong("time", 0) < 3 * 3600_000L ? w.getInt("code", -1) : -1;
                int t = SaverView.skyAt(true, hr, code), b = SaverView.skyAt(false, hr, code);
                return new Tema(id, t, b, MainActivity.mix(t, 0xFF05070C, 0.55f), MainActivity.mix(t, 0xFF0B1424, 0.7f),
                        0xFFFFFFFF, 0.35f, true, true, false);
            }
            case GUNDUZ:
                return new Tema(id, 0xFFF1F2F5, 0xFFE3E5EA, 0xFFE9EAEE, 0xFFFFFFFF, 0xFF15161A, 0.30f, false, false, true);
            default:
                return new Tema(GECE, MainActivity.BG, MainActivity.BG, MainActivity.BG, 0xFF141418, 0xFFFFFFFF, 1f, false, false, false);
        }
    }

    private static float lum(int c) {
        return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f;
    }

    private static float sat(int c) {
        int mx = Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c)));
        int mn = Math.min(Color.red(c), Math.min(Color.green(c), Color.blue(c)));
        return mx == 0 ? 0 : (mx - mn) / (float) mx;
    }

    /** Kodun koyu tema rengini seçili temaya çevirir (saydamlık korunur). */
    int c(int col) {
        if (id == GECE || col == 0) return col;
        int a = Color.alpha(col);
        float L = lum(col), S = sat(col);
        if (!light) {
            if (L < 0.2f && S < 0.35f) return MainActivity.withA(MainActivity.mix(col | 0xFF000000, surface, 0.85f), a); // koyu yüzey → tema yüzeyi
            return col;
        }
        // Gündüz
        if (S < 0.2f) {
            // gri tonlar: aydınlık ters çevrilir (beyaz yazı → koyu, siyah yüzey → beyaz)
            int r = 255 - Color.red(col), g = 255 - Color.green(col), b = 255 - Color.blue(col);
            if (L < 0.2f) return MainActivity.withA(0xFFFFFFFF, Math.max(a, 200)); // koyu yüzeyler beyaz kart olsun
            if (L > 0.9f && a < 0x60) return Color.argb(Math.min(255, a * 2), 0x15, 0x16, 0x1A); // hafif beyaz zemin → hafif koyu
            return Color.argb(a, Math.max(0, r - 8), Math.max(0, g - 8), Math.max(0, b - 4));
        }
        return col; // renkli zeminler (ör. turuncu "Boşalt" zemini) olduğu gibi kalır
    }

    /** Yazı ve ikon rengi: Gündüz'de renkli yazılar açık zeminde okunsun diye belirgin koyulaşır. */
    int text(int col) {
        if (light && sat(col) >= 0.2f && lum(col) > 0.25f)
            return MainActivity.withA(MainActivity.darken(col | 0xFF000000, 0.5f), Color.alpha(col));
        return c(col);
    }

    /** Kenarlık rengi: tam beyaz kenarlık (seçim) tema seçim rengine döner. */
    int stroke(int col) {
        if ((col & 0x00FFFFFF) == 0x00FFFFFF && Color.alpha(col) > 0xC0) return MainActivity.withA(ring, Color.alpha(col));
        return c(col);
    }
}
