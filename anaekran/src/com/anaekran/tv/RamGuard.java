package com.anaekran.tv;

import android.app.ActivityManager;
import android.content.Context;

/**
 * RAM kullanımı (Ayarlar › Bakım'da gösterilir).
 * Not: "RAM boşaltma" (killBackgroundProcesses) iki kutuda da ölçüldü ve çalışmadı, bu yüzden yok:
 *  - Android 14 (birinci kutu): sistem başka uygulamaların işlemlerini kapatmaya izin vermiyor.
 *  - Android 11 (ikinci kutu): sistem her paket için "Invalid packageName" deyip hiçbirini kapatmıyor
 *    (QUERY_ALL_PACKAGES izniyle de). Aynı komut adb kabuğundan (am kill) çalışıyor; yani engel uygulamalara özel.
 */
final class RamGuard {
    private RamGuard() {}

    static int usedPct(Context c) {
        ActivityManager.MemoryInfo mi = info(c);
        return Math.round(100f * (1f - (float) mi.availMem / mi.totalMem));
    }

    static long availMb(Context c) {
        return info(c).availMem / (1024 * 1024);
    }

    private static ActivityManager.MemoryInfo info(Context c) {
        ActivityManager am = c.getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        return mi;
    }
}
