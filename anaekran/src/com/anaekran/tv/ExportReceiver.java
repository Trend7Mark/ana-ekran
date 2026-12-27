package com.anaekran.tv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Tasarım taslakları için: TV uygulamalarının orijinal simgelerini ve afişlerini PNG olarak dışa yazar.
 * Ekranda hiçbir şey açmaz (izlenen yayın kesilmez).
 * adb shell am broadcast -n com.anaekran.tv/.ExportReceiver
 * Dosyalar: /sdcard/Android/data/com.anaekran.tv/files/export/
 *
 * Test komutları da buradan (ana ekran açıkken): --es net_test on|off|clear, --ei warn_test 0..3,
 * --ei settings_test <bölüm>, --ez saver_test true [--ei saver_style 0..2].
 * Manifestte DUMP izniyle korunur: bu izin yalnızca adb kabuğunda (ve sistemde) var, başka uygulama tetikleyemez.
 */
public class ExportReceiver extends BroadcastReceiver {
    /** Dışa aktarma sürerken gelen ikinci istek yeni iş parçacığı açmasın. */
    private static final java.util.concurrent.atomic.AtomicBoolean busy = new java.util.concurrent.atomic.AtomicBoolean();

    @Override
    public void onReceive(Context ctx, Intent intent) {
        android.os.Bundle x = intent.getExtras();
        if (x != null && x.getBoolean("pin_reset")) { // PIN unutulursa: çocuk kilidi kapanır, PIN silinir
            Ayar.p(ctx).edit().remove("lockPin").putBoolean("lockOn", false).remove("unlockUntil").commit();
            Log.i("AnaEkran", "çocuk kilidi sıfırlandı");
            return;
        }
        if (x != null && x.containsKey("home")) { // --es home rihtim|klasik: ana ekran düzenini seç (Android 14'te kabuk bileşen açamıyor)
            boolean on = "rihtim".equals(x.getString("home"));
            MainActivity.setRihtim(ctx, on); // ayarlardaki Tema seçimiyle aynı yol
            Log.i("AnaEkran", "ana ekran düzeni: " + (on ? "rıhtım" : "klasik"));
            return;
        }
        if (x != null && x.containsKey("saver_set")) { // --ei saver_set 0..2: ekran koruyucu stilini seçer
            int n = Math.max(0, Math.min(Ayar.STYLES.length - 1, x.getInt("saver_set")));
            Ayar.p(ctx).edit().putInt("saverStyle", n).commit();
            // Kaldırılan YouTube şöminesinin oynatıcı önbelleği (uygulamada başka WebView yok)
            sil(new File(ctx.getDataDir(), "app_webview"));
            sil(new File(ctx.getCacheDir(), "WebView"));
            Log.i("AnaEkran", "ekran koruyucu: " + Ayar.STYLES[n]);
            return;
        }
        if (x != null && x.getBoolean("devam_test")) { // test: "Devam et" kaydını dener, listeyi günlüğe yazar
            devamTest(ctx);
            return;
        }
        if (x != null && x.getString("kart_temizle") != null) { // test sonrası temizlik (değer: paket adı)
            try {
                Gecmis.denemeTemizle(ctx, x.getString("kart_temizle"));
            } catch (Exception e) {
                Log.w("AnaEkran", "deneme temizliği: " + e);
            }
            return;
        }
        if (x != null && x.getString("kart_ekle") != null) { // test: "Devam et"e deneme kartı (_ = boşluk)
            try {
                Gecmis.denemeEkle(ctx, x.getString("kart_ekle").replace('_', ' '));
            } catch (Exception e) {
                Log.w("AnaEkran", "deneme kartı: " + e);
            }
            return;
        }
        if (x != null && x.getBoolean("yt_id_sil")) { // test: son YouTube videosunun kimliği hiç bulunamamış gibi yapar
            ctx.getSharedPreferences(MediaListener.PREFS, Context.MODE_PRIVATE).edit().remove("id").remove("idFor")
                    .putLong("idTry", System.currentTimeMillis()).commit();
            return;
        }
        if (x != null && x.containsKey("sleep_in_sec")) { // test: uyku zamanlayıcısını N sn sonraya kur
            Ayar.p(ctx).edit().putLong("sleepEnd", System.currentTimeMillis() + x.getInt("sleep_in_sec") * 1000L).putInt("sleepMin", 1).commit();
            Log.i("AnaEkran", "uyku testi: " + x.getInt("sleep_in_sec") + " sn");
            return;
        }
        if (x != null && x.getBoolean("idle_reset")) { // test: boşta RAM boşaltma 3 saat beklemesin
            Temizle.home(ctx).edit().remove("autoCleanAt").commit();
            return;
        }
        if (x != null && x.getBoolean("sleep_test")) { // test: kutuyu bekleme moduna al
            Log.i("AnaEkran", "uyku: " + TvKeyService.sleepNow());
            return;
        }
        if (x != null && x.containsKey("ram_candidates")) { // test: kapatılacak uygulamaları loga yazar, dokunmaz
            new Thread(() -> Log.i("AnaEkran", "RAM adayları: " + Temizle.candidates(ctx) + " · servis="
                    + (TvKeyService.instance != null) + " · boş=" + RamGuard.availMb(ctx) + " MB")).start();
            return;
        }
        if (x != null && (x.containsKey("net_test") || x.containsKey("warn_test") || x.containsKey("ram_test")
                || x.containsKey("settings_test") || x.containsKey("saver_test"))) {
            MainActivity a = MainActivity.live.get();
            if (a == null || a.isDestroyed()) Log.w("AnaEkran", "test: ana ekran açık değil");
            else a.runOnUiThread(() -> a.runTest(x));
            return;
        }
        if (!busy.compareAndSet(false, true)) {
            Log.i("AnaEkran", "dışa aktarma zaten sürüyor");
            return;
        }
        PendingResult done = goAsync();
        new Thread(() -> {
            try {
                if (intent.hasExtra("theme")) { // --ei theme 0..6: ekranı değiştirmeden tema seçer (ana ekran açılınca uygulanır)
                    Ayar.p(ctx).edit().putInt("theme", intent.getIntExtra("theme", 0)).commit();
                    Log.i("AnaEkran", "tema: " + intent.getIntExtra("theme", 0));
                    return;
                }
                if (intent.getBooleanExtra("sys", false)) { // test: --ez sys true → alt bardaki değerleri loga yazar
                    long[] st = SysInfo.storage();
                    Log.i("AnaEkran", "sistem: cpu=" + SysInfo.cpuTemp() + " durum=" + SysInfo.thermalStatus(ctx)
                            + " depolama=" + SysInfo.gb(st[0]) + "/" + SysInfo.gb(st[1]) + " GB");
                    return;
                }
                File dir = new File(ctx.getExternalFilesDir(null), "export");
                dir.mkdirs();
                PackageManager pm = ctx.getPackageManager();
                for (ResolveInfo ri : pm.queryIntentActivities(
                        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
                    String p = ri.activityInfo.packageName;
                    save(ri.loadIcon(pm), 256, 256, new File(dir, p + "_icon.png"));
                    Drawable ban = ri.activityInfo.loadBanner(pm);
                    if (ban == null) ban = pm.getApplicationBanner(p);
                    if (ban != null) save(ban, 640, 360, new File(dir, p + "_banner.png"));
                }
                Log.i("AnaEkran", "dışa aktarıldı: " + dir);
            } catch (Exception e) {
                Log.w("AnaEkran", "dışa aktarma: " + e);
            } finally {
                busy.set(false);
                done.finish();
            }
        }, "disa-aktar").start();
    }

    /** Deneme: şu anki son izlenenleri "Devam et" kaydına alır ve listeyi günlüğe yazar (sıra aynı içeriği iki kez göstermez). */
    private static void devamTest(Context ctx) {
        for (String pkg : MediaListener.TRACKED)
            Gecmis.archive(ctx, pkg, ctx.getSharedPreferences(MediaListener.prefsFor(pkg), Context.MODE_PRIVATE), "");
        for (MainActivity.Watched w : Gecmis.list(ctx))
            Log.i("AnaEkran", "devam: " + w.pkg + " | " + w.title + " | " + w.pos / 1000 + "/" + w.dur / 1000 + " sn | kapak=" + w.hasArt);
    }

    private static void sil(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) sil(x);
        f.delete();
    }

    private static void save(Drawable d, int w, int h, File f) throws Exception {
        if (d == null) return;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        d.setBounds(0, 0, w, h);
        d.draw(c);
        try (FileOutputStream o = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
    }
}
