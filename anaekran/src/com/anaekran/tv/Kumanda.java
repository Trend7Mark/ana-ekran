package com.anaekran.tv;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;

/**
 * Kumandanın uygulama tuşları (YouTube, Netflix, Prime Video, Disney+, TV) → Ayarlar › Kumanda'da seçilen uygulama.
 * Tuşları TvKeyService (erişilebilirlik) yakalar: kutunun kendi tuş alıcısından önce gelir, iki kutuda aynı çalışır.
 * Tuş kodları kutuya göre farklı (getevent ile ölçüldü):
 *   birinci kutu (Android 14, com.sdt.globalkey): YouTube=STEM_2, Netflix=STEM_1, Prime=F8, Disney+=F4
 *   ikinci kutu  (Android 11, droidlogic):         YouTube=F4,     Netflix=STEM_1, Prime=F8, Disney+=STEM_2
 */
final class Kumanda {
    static final int YT = 0, NF = 1, PV = 2, DP = 3, TV = 4;
    static final String[] NAMES = {"YouTube tuşu", "Netflix tuşu", "Prime Video tuşu", "Disney+ tuşu", "TV tuşu"};
    static final String[] PREF = {"hk_yt", "hk_nf", "hk_pv", "hk_dp", "hk_tv"};
    /** Tuşun asıl uygulaması; yüklü değilse ikinci sıradaki (boşta kalmasın). */
    static final String[][] DEFAULTS = {
            {MainActivity.YT},
            {"com.netflix.ninja", TvKeyService.TV_PLUS},
            {MediaListener.PRIME},
            {"com.disney.disneyplus", "com.dsmart.go.android"},
            {TvKeyService.TV_PLUS},
    };
    /** Ayarda saklanan "bu tuş bir şey açmasın" değeri. */
    static final String NONE = "-";
    /** Tuşa karışma: kutu kendi işini yapsın (28 Ara onayı). */
    static final String KUTU = "";

    /** Tuş kodları yalnızca bu kutuda ölçüldü; başka markada aynı kod başka bir tuş olabilir. */
    static boolean tanidik() {
        return "4K Google TV Box".equals(android.os.Build.MODEL) && android.os.Build.MANUFACTURER.toLowerCase(java.util.Locale.ROOT).startsWith("skyworth");
    }

    /** ayar: kullanıcının seçimi ya da null. Paket, NONE (yut) ya da KUTU döner. */
    static String karar(boolean tanidik, int slot, String ayar, java.util.function.Predicate<String> yuklu) {
        if (ayar != null && (NONE.equals(ayar) || yuklu.test(ayar))) return ayar;
        if (!tanidik) return KUTU; // kullanıcı seçmedikçe dokunma
        for (String p : DEFAULTS[slot]) if (yuklu.test(p)) return p;
        // Uygulama tuşu boşta kalınca Skyworth'un kendi alıcısı çöküyordu: yutulur. TV tuşunda böyle bir sorun yok.
        return slot == TV ? KUTU : NONE;
    }

    private Kumanda() {}

    static boolean sdtBox(Context c) {
        try {
            c.getPackageManager().getApplicationInfo("com.sdt.globalkey", 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Tuş kodu → yuva (YT…TV) ya da -1. */
    static int slot(Context c, int k) {
        if (TvKeyService.isTvKey(k)) return TV;
        if (k == KeyEvent.KEYCODE_STEM_1) return NF;
        if (k == KeyEvent.KEYCODE_F8) return PV;
        boolean sdt = sdtBox(c);
        if (k == KeyEvent.KEYCODE_STEM_2) return sdt ? YT : DP;
        if (k == KeyEvent.KEYCODE_F4) return sdt ? DP : YT;
        return -1;
    }

    static boolean installed(Context c, String pkg) {
        return pkg != null && launchIntent(c, pkg) != null;
    }

    static Intent launchIntent(Context c, String pkg) {
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        return i;
    }

    static String defaultTarget(Context c, int slot) {
        return karar(tanidik(), slot, null, p -> installed(c, p));
    }

    static boolean isDefault(Context c, int slot) {
        return !Ayar.p(c).contains(PREF[slot]);
    }

    /** Tuşa basılınca açılacak paket, NONE ya da KUTU. */
    static String target(Context c, int slot) {
        return karar(tanidik(), slot, Ayar.p(c).getString(PREF[slot], null), p -> installed(c, p));
    }

    static String label(Context c, String pkg) {
        if (KUTU.equals(pkg)) return "Kutunun kendi işlevi";
        if (pkg == null || NONE.equals(pkg)) return "Hiçbiri";
        try {
            PackageManager pm = c.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return pkg;
        }
    }

    /** Tuşun asıl uygulaması yüklü değilse ayarlar satırında gösterilen açıklama. */
    static String note(Context c, int slot) {
        String own = DEFAULTS[slot][0];
        if (installed(c, own)) return null;
        String t = target(c, slot);
        if (KUTU.equals(t) || !tanidik()) return null;
        String app = new String[]{"YouTube", "Netflix", "Prime Video", "Disney+", "TV+"}[slot];
        return app + " yüklü değil" + (NONE.equals(t) ? "" : " · " + label(c, t) + " açılır");
    }

    /** Uygulamayı açar; çocuk kilidindeyse önce ana ekranda PIN sorulur. */
    static void open(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty() || NONE.equals(pkg)) return;
        try {
            if (Kilit.needs(c, pkg)) {
                c.startActivity(new Intent(c, MainActivity.homeClass(c)).putExtra(MainActivity.EXTRA_GATE, pkg)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
            Intent i = launchIntent(c, pkg);
            if (i != null) c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        } catch (Exception e) {
            Log.w("AnaEkran", "tuş uygulaması açılamadı: " + pkg + " " + e);
        }
    }

    /** Erişilebilirlik servisi açık mı (tuşlar, kilit ve RAM boşaltma buna bağlı). */
    static boolean serviceOn(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(new ComponentName(c, TvKeyService.class).flattenToString());
    }
}
