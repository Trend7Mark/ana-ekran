package com.anaekran.tv;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;

/**
 * Kutunun eski ana ekranına dönüş. Eski ana ekran adıyla değil, kutuda aranarak bulunur (her markada başka paket).
 * Dönülünce bizim iki ana ekran bileşeni kapanır, yalnızca bu etkinlik açık kalır: uygulama listesindeki "Ana Ekran"
 * simgesi budur; açılınca eski düzeni geri getirir ve varsayılan ana ekran olmayı ister.
 */
public class EskiEv extends Activity {
    private static final String KAYIT = "eskiEvRihtim";

    /** Kutudaki öbür ana ekran: önce açık olan, yoksa kapatılmış olan; hiç yoksa null. */
    static ApplicationInfo bul(Context c) {
        PackageManager pm = c.getPackageManager();
        ApplicationInfo kapali = null;
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DISABLED_COMPONENTS)) {
            ApplicationInfo a = r.activityInfo.applicationInfo;
            // Android'in yedek ekranı (ayarların içinde) ve kurulum sihirbazı ana ekran değildir
            if (a.packageName.equals(c.getPackageName()) || a.packageName.endsWith(".settings") || a.packageName.contains("setup")
                    || a.packageName.contains("provision")) continue;
            if (a.enabled && r.activityInfo.enabled) return a;
            // Yalnızca elle/kurulumla kapatılan: fabrikadan kapalı gelen sistem parçaları ana ekran değildir
            if (!a.enabled && pm.getApplicationEnabledSetting(a.packageName) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                    && (kapali == null || MainActivity.STOCK_HOME_PKG.equals(a.packageName))) kapali = a;
        }
        return kapali;
    }

    static void don(Activity c) {
        c.getSharedPreferences("anaekran", MODE_PRIVATE).edit().putBoolean(KAYIT, MainActivity.isRihtim(c)).commit();
        durum(c, EskiEv.class, PackageManager.COMPONENT_ENABLED_STATE_ENABLED); // önce geri dönüş yolu açılsın
        durum(c, RihtimActivity.class, PackageManager.COMPONENT_ENABLED_STATE_DISABLED);
        durum(c, MainActivity.class, PackageManager.COMPONENT_ENABLED_STATE_DISABLED);
        // Kısa bekleme: paket yöneticisi değişikliği işlesin
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            try {
                c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {}
            c.finish();
        }, 800);
    }

    static void durum(Context c, Class<?> k, int d) {
        c.getPackageManager().setComponentEnabledSetting(new ComponentName(c, k), d, PackageManager.DONT_KILL_APP);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) return; // izin penceresi açıkken yeniden kuruldu: sonuç yine gelir
        MainActivity.setRihtim(this, getSharedPreferences("anaekran", MODE_PRIVATE).getBoolean(KAYIT, true));
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            if (Build.VERSION.SDK_INT >= 29) try {
                RoleManager r = getSystemService(RoleManager.class);
                if (r.isRoleAvailable(RoleManager.ROLE_HOME) && !r.isRoleHeld(RoleManager.ROLE_HOME)) {
                    startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_HOME), 1);
                    return;
                }
            } catch (Exception e) {
                android.util.Log.w("AnaEkran", "ana ekran izni istenemedi: " + e);
            }
            ac();
        }, 800);
    }

    @Override
    protected void onActivityResult(int q, int r, Intent d) {
        ac();
    }

    private void ac() {
        startActivity(new Intent(this, MainActivity.homeClass(this)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }
}
