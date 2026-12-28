package com.anaekran.tv;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.util.Log;

/**
 * Kullanıcı ayarları ("ayar" dosyası). Ana ekran, ayarlar sayfası ve ekran koruyucu buradan okur.
 * Ad ve şehir ilk açılışta sorulur (IlkAcilis); öbür varsayılanlar: Hava manzarası, 10 dk, her yerde.
 */
final class Ayar {
    static final String PREFS = "ayar";
    static final int STYLE_NIGHT = 0, STYLE_WATCHED = 1, STYLE_SCENE = 2;
    static final String[] STYLES = {"Gece saati", "Son izlenen", "Hava manzarası"};
    static final int[] MINUTES = {5, 10, 15, 30, 60, 0};
    /** Ekran koruyucu kapalıyken ekranın kapanmaması için kullanılan değer (kurulumdaki gibi). */
    static final int NEVER = Integer.MAX_VALUE;

    /** İlk açılış adımları bitti mi; ilk açılışta seçili duran şehir. */
    static final String KURULDU = "kuruldu", SEHIR = "İstanbul";
    private static boolean hazir;

    /**
     * Ad ve şehir daha önce ayarlardan seçildiyse (ilk açılış ekranından önceki sürümler) yeniden sorulmaz;
     * biri bile eksikse KURULDU=false kalır, ana ekran IlkAcilis'i açar. Öbür ayarlar ve kayıtlar korunur.
     */
    static synchronized void hazirla(Context c) {
        if (hazir) return;
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!p.contains(KURULDU)) {
            p.edit().putBoolean(KURULDU, p.contains("name") && p.contains("city")).commit();
        }
        hazir = true;
    }

    static boolean yeni(Context c) { return !p(c).getBoolean(KURULDU, true); }

    static SharedPreferences p(Context c) {
        hazirla(c);
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String name(Context c) { return p(c).getString("name", ""); }
    static String city(Context c) { return p(c).getString("city", SEHIR); }
    static int style(Context c) { return p(c).getInt("saverStyle", STYLE_SCENE); }
    static int minutes(Context c) { return p(c).getInt("saverMin", 10); }
    static boolean everywhere(Context c) { return p(c).getBoolean("saverEverywhere", true); }
    static boolean saverClock(Context c) { return p(c).getBoolean("saverClock", true); }
    static boolean on(Context c, String key) { return p(c).getBoolean(key, true); }

    // Rıhtım'ın görünüm ayarları (28 Ara onayı); varsayılanlar bugüne kadarki görünüm
    static final String DEVAM_SIRA = "siraDevam", TV_SIRA = "siraTv";
    static final String[] YAZI = {"Normal", "Büyük", "Çok büyük"}, ARKA = {"Parlak", "Karartılmış", "Kapalı"}, UST = {"Devam et", "Şu an TV'de"};
    private static final float[] YAZI_KAT = {1f, 1.18f, 1.36f};
    static final int ARKA_KARARTILMIS = 1, ARKA_KAPALI = 2;
    static int yazi(Context c) { return sec(c, "yaziBoyu", YAZI); }
    static float yaziKat(Context c) { return YAZI_KAT[yazi(c)]; }
    static int arka(Context c) { return sec(c, "arkaGorsel", ARKA); }
    /** 0: "Devam et" üstte, 1: "Şu an TV'de" üstte. */
    static int ust(Context c) { return sec(c, "siraUst", UST); }

    private static int sec(Context c, String key, String[] l) {
        return Math.max(0, Math.min(l.length - 1, p(c).getInt(key, 0)));
    }

    private static int sifirlama;

    /** Ana ekran bununla kurulur; ayarlardan dönünce değiştiyse yeniden kurulur. */
    static String gorunum(Context c) {
        return yazi(c) + "|" + arka(c) + "|" + on(c, DEVAM_SIRA) + "|" + on(c, TV_SIRA) + "|" + ust(c) + "|" + sifirlama;
    }

    /** "Tüm ayarları sıfırla": yalnızca bunlar kalır (ad, şehir, çocuk kilidi). İzleme kayıtları başka dosyalarda. */
    private static final java.util.Set<String> KALAN = new java.util.HashSet<>(java.util.Arrays.asList(KURULDU, "name", "city",
            "lockOn", "lockPin", "lockPkgs", "lockMin", "lockSettings", "unlockUntil"));

    static void sifirla(Context c) {
        SharedPreferences.Editor e = p(c).edit();
        for (String k : p(c).getAll().keySet()) if (!KALAN.contains(k)) e.remove(k);
        e.commit();
        // Aynı dosyada son açılan uygulama ve kanal kayıtları da var: onlar kalır
        c.getSharedPreferences("anaekran", Context.MODE_PRIVATE).edit().remove("order").remove("hidden").remove("kanallar").commit();
        sifirlama++;
        applySystem(c);
    }

    /** ad|son durum istasyonu|günlük tahmin|enlem|boylam; bilinmeyen şehirde İstanbul. */
    static String[] cityInfo(Context c) {
        String[] f = Cities.find(city(c));
        return f != null ? f : Cities.find(SEHIR);
    }

    static String minutesText(int m) {
        if (m == 0) return "Kapalı";
        if (m == 60) return "1 saat";
        return m + " dakika";
    }

    /** Sistem ayarlarını yazabiliyor muyuz (kurulumda adb ile bir kez verilen izin). */
    static boolean canWriteSystem(Context c) {
        return c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * "Diğer uygulamalarda da çalışsın" açıksa ekran koruyucuyu Android'in kendi ekran koruyucusu yapar:
     * ekran zaman aşımı = seçilen süre, uyku hiç (sleep_timeout -1 kurulumda ayarlı, ekran kapanmaz).
     * Kapalıysa ya da süre "Kapalı"ysa zaman aşımı yine sonsuz olur ve yalnızca ana ekrandaki koruyucu çalışır.
     * @return sistem ayarları değiştirilebildiyse true
     */
    static boolean applySystem(Context c) {
        if (!canWriteSystem(c)) return false;
        try {
            android.content.ContentResolver cr = c.getContentResolver();
            boolean sys = everywhere(c) && minutes(c) > 0;
            if (sys) {
                // Bizim koruyucu yalnızca açıkken kaydedilir (kapalıyken kullanıcının Android'de seçtiğine dokunulmaz)
                Settings.Secure.putString(cr, "screensaver_components", new ComponentName(c, AnaDream.class).flattenToString());
                // "Hep açık" kapanınca kutuyu uyutmayan tek şey bu ikisi: bir güncelleme ya da enerji menüsü
                // geri almış olabilir, her seferinde yeniden yazılır (-1 = hiç uyuma)
                Settings.Secure.putInt(cr, "sleep_timeout", -1);
                Settings.Secure.putInt(cr, "attentive_timeout", -1);
            }
            Settings.Secure.putInt(cr, "screensaver_enabled", sys ? 1 : 0);
            Settings.Secure.putInt(cr, "screensaver_activate_on_sleep", sys ? 1 : 0);
            Settings.Secure.putInt(cr, "screensaver_activate_on_dock", 0);
            Settings.System.putInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, sys ? minutes(c) * 60_000 : NEVER);
            // "Şarjdayken hep açık" bekleme sayacını tamamen durdurur, koruyucu hiç açılmaz: koruyucu açıkken kapat.
            // Uyku yine olmaz: sleep_timeout -1 (kurulumda) koruyucudan sonra ekranı kapatmaz.
            Settings.Global.putInt(cr, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, sys ? 0 : 7);
            return true;
        } catch (Exception e) {
            Log.w("AnaEkran", "sistem ekran koruyucusu ayarlanamadı: " + e);
            return false;
        }
    }

    /** Sistem ekran koruyucusu bizim koruyucuyla çalışıyorsa ana ekrandaki ayrı koruyucuya gerek yok. */
    static boolean systemSaverActive(Context c) {
        try {
            android.content.ContentResolver cr = c.getContentResolver();
            String comp = Settings.Secure.getString(cr, "screensaver_components");
            return Settings.Secure.getInt(cr, "screensaver_enabled", 0) == 1
                    && comp != null && comp.contains(AnaDream.class.getName())
                    && Settings.System.getInt(cr, Settings.System.SCREEN_OFF_TIMEOUT, NEVER) < NEVER
                    && Settings.Global.getInt(cr, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0) == 0;
        } catch (Exception e) {
            return false;
        }
    }
}
