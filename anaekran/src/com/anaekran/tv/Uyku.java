package com.anaekran.tv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import java.util.Calendar;
import java.util.List;

/**
 * Uyku zamanlayıcısı, her gece kapanma ve boştayken kendiliğinden RAM boşaltma.
 * TvKeyService (hep çalışan erişilebilirlik servisi) içinde 20 sn'de bir kontrol edilir. Kutu, servisin
 * GLOBAL_ACTION_LOCK_SCREEN'iyle bekleme moduna alınır (güç tuşu gibi; ikinci kutuda denendi, 11 Kas 2026).
 * Kapanmadan 1 dk önce izlenenin üstünde uyarı çıkar: OK 30 dk uzatır, Geri iptal eder.
 */
final class Uyku {
    static final int[] TIMER_MIN = {0, 30, 60, 90, 120};
    /** Gece kapanma saatleri (dakika, gün başından); -1 kapalı. */
    static final int[] NIGHT = {-1, 22 * 60, 23 * 60, 0, 60, 2 * 60, 3 * 60};
    static final long WARN_MS = 60_000, EXTEND_MS = 30 * 60_000L, AUTO_GAP = 3 * 3600_000L;

    private Uyku() {}

    static SharedPreferences p(Context c) { return Ayar.p(c); }

    /** Zamanlayıcının bitiş anı (duvar saati) ya da 0. */
    static long timerEnd(Context c) { return p(c).getLong("sleepEnd", 0); }
    static int night(Context c) { return p(c).getInt("nightOff", -1); }
    static boolean cleanFirst(Context c) { return p(c).getBoolean("sleepClean", true); }
    static boolean autoClean(Context c) { return p(c).getBoolean("autoClean", true); }

    static void setTimer(Context c, int min) {
        p(c).edit().putLong("sleepEnd", min <= 0 ? 0 : System.currentTimeMillis() + min * 60_000L).putInt("sleepMin", min).apply();
    }

    static String nightText(int m) {
        return m < 0 ? "Kapalı" : String.format(MainActivity.TR, "%02d:%02d", m / 60, m % 60);
    }

    static String timerText(Context c) {
        long end = timerEnd(c);
        if (end <= System.currentTimeMillis()) return "Kapalı";
        return p(c).getInt("sleepMin", 0) + " dakika sonra kapat";
    }

    static String remainText(Context c) {
        long left = timerEnd(c) - System.currentTimeMillis();
        if (left <= 0) return null;
        return "Kalan: " + Math.max(1, (left + 59_999) / 60_000) + " dk";
    }

    /** Bu geceki kapanma anı (duvar saati); ayarlı değilse 0. Gece yarısını geçen saatler ertesi güne düşer. */
    static long nightAt(Context c, long now) {
        int m = night(c);
        if (m < 0) return 0;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        cal.set(Calendar.HOUR_OF_DAY, m / 60);
        cal.set(Calendar.MINUTE, m % 60);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long t = cal.getTimeInMillis();
        // Kapanma saatinden 30 dk'dan fazla geçmişse bir sonraki güne
        if (now - t > 30 * 60_000L) t += 24 * 3600_000L;
        return t;
    }

    /** Servis içindeki zamanlayıcı. */
    static final class Ticker {
        final TvKeyService s;
        final Handler h = new Handler(Looper.getMainLooper());
        long warnedFor; // uyarı gösterilen kapanma anı
        boolean sleeping;

        Ticker(TvKeyService s) { this.s = s; }

        void start() {
            // Açılışta (yeniden başlatma sonrası) süresi geçmiş zamanlayıcı kalmasın
            if (timerEnd(s) > 0 && timerEnd(s) < System.currentTimeMillis()) setTimer(s, 0);
            h.post(tick);
        }

        void stop() { h.removeCallbacksAndMessages(null); }

        /** Sıradaki kapanma anı: zamanlayıcı ya da gece saati (hangisi önceyse); yoksa 0. */
        long next(long now) {
            long a = timerEnd(s), b = nightAt(s, now);
            if (b > 0 && p(s).getLong("nightSkip", 0) == b) b = 0; // bu gece için iptal edildi
            if (a <= 0) return b;
            if (b <= 0) return a;
            return Math.min(a, b);
        }

        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                try {
                    check();
                } catch (Exception e) {
                    Log.w("AnaEkran", "uyku denetimi: " + e);
                }
                h.postDelayed(this, 20_000);
            }
        };

        void check() {
            long now = System.currentTimeMillis();
            boolean on = s.getSystemService(PowerManager.class).isInteractive();
            long t = next(now);
            if (!on) { // kutu zaten kapalı: zamanlayıcıya gerek yok
                if (timerEnd(s) > 0 && timerEnd(s) <= now + WARN_MS) setTimer(s, 0);
                s.hideWarning();
                return;
            }
            if (t <= 0 || sleeping) return;
            if (now >= t) {
                s.hideWarning();
                goToSleep(t);
            } else if (t - now <= WARN_MS + 20_000 && warnedFor != t) {
                warnedFor = t;
                s.showWarning(t);
            }
        }

        /** Uyarıda OK: 30 dk uzat. */
        void extend(long t) {
            long base = Math.max(System.currentTimeMillis(), t);
            p(s).edit().putLong("sleepEnd", base + EXTEND_MS).putInt("sleepMin", 30).apply();
            if (t == nightAt(s, System.currentTimeMillis())) p(s).edit().putLong("nightSkip", t).apply();
        }

        /** Uyarıda Geri: bu kapanmayı iptal et. */
        void cancel(long t) {
            if (t == timerEnd(s)) setTimer(s, 0);
            else p(s).edit().putLong("nightSkip", t).apply();
        }

        void goToSleep(long t) {
            sleeping = true;
            if (t == timerEnd(s)) setTimer(s, 0);
            else p(s).edit().putLong("nightSkip", t).apply();
            Runnable off = () -> {
                sleeping = false;
                Log.i("AnaEkran", "uyku zamanı: kutu kapatılıyor");
                TvKeyService.sleepNow();
            };
            if (!cleanFirst(s)) {
                off.run();
                return;
            }
            new Thread(() -> {
                List<String> list = Temizle.candidates(s);
                h.post(() -> {
                    if (list == null || list.isEmpty() || !TvKeyService.clean(list, new Temizle.Listener() {
                        @Override
                        public void progress(String label, int i, int n) {}

                        @Override
                        public void done(int stopped, long freedMb) { h.postDelayed(off, 500); }
                    })) off.run();
                });
            }, "uyku-ram").start();
        }
    }

    /**
     * Ekran koruyucu açıldı (kimse kumandaya dokunmuyor, bir şey oynamıyor): en fazla 3 saatte bir arka plandaki
     * uygulamaları kapat, sonra ana ekranın kendi koruyucusunu aç.
     */
    static void onIdle(Context c) {
        if (!autoClean(c) || TvKeyService.instance == null) return;
        android.content.SharedPreferences home = Temizle.home(c);
        long now = System.currentTimeMillis();
        if (now - home.getLong("autoCleanAt", 0) < AUTO_GAP) return;
        home.edit().putLong("autoCleanAt", now).apply();
        Context app = c.getApplicationContext();
        Handler h = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            List<String> list = Temizle.candidates(app);
            if (list == null || list.isEmpty()) return;
            h.postDelayed(() -> {
                if (!idle) return; // bu arada kumandaya dokunuldu: kullanıcıyı bölme
                cleanIdle(app, list);
            }, 3000); // koruyucu birkaç saniye görünsün, hemen kesilmesin
        }, "bosta-ram").start();
    }

    /** Ekran koruyucu açık mı (AnaDream ya da ana ekranın kendi koruyucusu). */
    static volatile boolean idle;

    private static void cleanIdle(Context app, List<String> list) {
        TvKeyService.clean(list, new Temizle.Listener() {
                @Override
                public void progress(String label, int i, int n) {}

                @Override
                public void done(int stopped, long freedMb) {
                    Log.i("AnaEkran", "boşta RAM boşaltma: " + stopped + " uygulama, " + freedMb + " MB");
                    try {
                        app.startActivity(new Intent(app, MainActivity.homeClass(app)).putExtra(MainActivity.EXTRA_SAVER, true)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Exception ignored) {}
                }
        });
    }
}
