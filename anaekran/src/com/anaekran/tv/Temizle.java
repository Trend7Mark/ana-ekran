package com.anaekran.tv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Gerçekten çalışan RAM boşaltma.
 * Android uygulamaların başka uygulamaları kapatmasına izin vermiyor (killBackgroundProcesses iki kutuda da etkisiz,
 * 25 Eki 2026). Bunun yerine erişilebilirlik servisi, Ayarlar'daki uygulama sayfasında "Zorla durdur" → "Tamam"a
 * basar; elle yapılanın aynısı. Yalnızca arka planda önbellekte bekleyen (cch/prev) ve ana ekrandan açılabilen
 * uygulamalar kapatılır: öndeki, oynatan, görünen ya da sistem uygulamalarına dokunulmaz.
 * İkinci kutuda ölçüm (11 Kas 2026): TV+ ve Play Store kapanınca kullanılabilir bellek 805 → 947 MB.
 */
final class Temizle {
    static final String TAG = "AnaEkran";
    static final String[] FORCE = {"zorla durdur", "force stop"};
    static final String[] OK = {"tamam", "ok"};
    private static final Pattern STATE = Pattern.compile("^\\s*#\\s*\\d+:\\s*(\\S+)");
    private static final Pattern PROC = Pattern.compile("\\s(\\d+):([^\\s/]+)/(\\S+)");
    private static final Set<String> NEVER = new HashSet<>(java.util.Arrays.asList(
            "com.android.tv.settings", "com.droidlogic.tv.settings", "com.android.settings",
            "com.droidlogic.googletv.settings", "com.google.android.gms", "com.google.android.inputmethod.latin"));

    interface Listener {
        void progress(String label, int i, int n);
        void done(int stopped, long freedMb);
    }

    private Temizle() {}

    /** Arka planda bekleyen, kapatılabilecek uygulamalar (paket adları). DUMP izni olmadan null. */
    static List<String> candidates(Context c) {
        Set<String> cached = new LinkedHashSet<>(), active = new HashSet<>();
        Process pr = null;
        try {
            pr = new ProcessBuilder("dumpsys", "-t", "3", "activity", "lru").redirectErrorStream(true).start();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(pr.getInputStream()))) {
                String ln;
                boolean any = false;
                StringBuilder head = new StringBuilder();
                while ((ln = r.readLine()) != null) {
                    if (head.length() < 300) head.append(ln).append(" | ");
                    Matcher sm = STATE.matcher(ln), pm = PROC.matcher(ln);
                    if (!sm.find() || !pm.find()) continue;
                    any = true;
                    String state = sm.group(1), pkg = pm.group(2).split(":")[0], uid = pm.group(3);
                    if (!uid.startsWith("u")) continue; // system/1000, bluetooth/1002…: sistem süreçleri
                    if (state.startsWith("cch") || state.equals("prev")) cached.add(pkg);
                    else active.add(pkg); // ön planda, görünür, oynatan ya da servis çalıştıran: dokunma
                }
                if (!any) {
                    Log.w(TAG, "süreç listesi boş: " + head);
                    return null;
                }
            }
            pr.waitFor(3, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            Log.w(TAG, "süreç listesi okunamadı: " + e);
            return null;
        } finally {
            if (pr != null) pr.destroyForcibly();
        }
        List<String> out = new ArrayList<>();
        PackageManager pm = c.getPackageManager();
        for (String pkg : cached) {
            if (active.contains(pkg) || NEVER.contains(pkg) || pkg.equals(c.getPackageName())) continue;
            if (Kumanda.launchIntent(c, pkg) == null) continue; // yalnızca kullanıcının açtığı uygulamalar
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                if ((ai.flags & ApplicationInfo.FLAG_STOPPED) != 0) continue;
                if ((ai.flags & ApplicationInfo.FLAG_PERSISTENT) != 0) continue;
            } catch (Exception e) {
                continue;
            }
            out.add(pkg);
        }
        return out;
    }

    static void saveResult(Context c, int stopped, long freedMb) {
        home(c).edit().putLong("ramTime", System.currentTimeMillis()).putInt("ramApps", stopped).putLong("ramMb", freedMb).apply();
    }

    static SharedPreferences home(Context c) {
        return c.getSharedPreferences("anaekran", Context.MODE_PRIVATE);
    }

    static String lastText(Context c) {
        SharedPreferences p = home(c);
        long t = p.getLong("ramTime", 0);
        if (t == 0) return "";
        int n = p.getInt("ramApps", 0);
        if (n == 0) return "Son: " + MainActivity.whenText(t) + " · zaten temizdi";
        return "Son: " + MainActivity.whenText(t) + " · " + n + " uygulama, " + p.getLong("ramMb", 0) + " MB";
    }

    /**
     * Ana ekran / ayarlardan: kapatılacakları bulur ve servise verir. Sonuç kısa bir bildirimle söylenir,
     * after (varsa) ana iş parçacığında çalışır.
     */
    static void run(android.app.Activity a, Runnable after) {
        Context app = a.getApplicationContext();
        if (TvKeyService.instance == null) {
            new android.app.AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("RAM boşaltma")
                    .setMessage("Bunun için Ana Ekran'ın erişilebilirlik servisi açık olmalı (kumanda tuşları da bu servisle çalışır).\n\n"
                            + "Açılan sayfada \"Ana Ekran: kumanda ve RAM\"ı seçip aç.")
                    .setPositiveButton("Sayfayı aç", (d, w) -> {
                        try {
                            a.startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
                        } catch (Exception ignored) {}
                    })
                    .setNegativeButton("Vazgeç", null)
                    .show();
            return;
        }
        toast(app, "Arka planda bekleyen uygulamalar aranıyor…");
        Handler h = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            List<String> list = candidates(app);
            h.post(() -> {
                if (list == null) {
                    toast(app, "Çalışan uygulamalar okunamadı (kurulumdaki DUMP izni gerekli)");
                } else if (list.isEmpty()) {
                    saveResult(app, 0, 0);
                    toast(app, "Arka planda kapatılacak uygulama yok · " + RamGuard.availMb(app) + " MB boş");
                    if (after != null) after.run();
                } else if (!TvKeyService.clean(list, new Listener() {
                    @Override
                    public void progress(String label, int i, int n) {}

                    @Override
                    public void done(int stopped, long freedMb) {
                        // Sonuç animasyonun bitiş ekranında gösterildi
                        if (after != null) after.run();
                    }
                })) {
                    toast(app, "RAM boşaltma zaten sürüyor");
                }
            });
        }, "ram").start();
    }

    static void toast(Context c, String s) {
        android.widget.Toast.makeText(c, s, android.widget.Toast.LENGTH_LONG).show();
    }

    // ---------------------------------------------------------------- servis içindeki iş

    /** TvKeyService içinde çalışır: sırayla uygulama sayfasını açar, Zorla durdur → Tamam. */
    static final class Job {
        final TvKeyService svc;
        final List<String> pkgs;
        final Listener l;
        final Handler h = new Handler(Looper.getMainLooper());
        final long availBefore;
        int idx = -1, stopped, step;
        long stepStart;
        boolean cancelled;

        Job(TvKeyService svc, List<String> pkgs, Listener l) {
            this.svc = svc;
            this.pkgs = pkgs;
            this.l = l;
            availBefore = RamGuard.availMb(svc);
            AccessibilityNodeInfo r = null;
            try { r = svc.getRootInActiveWindow(); } catch (Exception ignored) {}
            fromUs = r != null && svc.getPackageName().contentEquals(r.getPackageName());
        }

        /** Temizlik Ana Ekran'dan (ana ekran ya da ayarları) başlatıldı: bitince oraya dönülür. */
        final boolean fromUs;

        void start() { next(); }

        void cancel() { cancelled = true; }

        void next() {
            idx++;
            if (cancelled || idx >= pkgs.size()) {
                finish();
                return;
            }
            String pkg = pkgs.get(idx);
            l.progress(Kumanda.label(svc, pkg), idx + 1, pkgs.size());
            try {
                svc.startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + pkg))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK
                                | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
            } catch (Exception e) {
                h.post(this::next);
                return;
            }
            step = 0;
            stepStart = System.currentTimeMillis();
            h.postDelayed(this::poll, 400);
        }

        void poll() {
            if (cancelled) {
                finish();
                return;
            }
            try {
                pollStep();
            } catch (Exception e) { // takılırsa tuşlar kilitli kalmasın: sıradakine geç
                Log.w(TAG, "RAM boşaltma adımı: " + e);
                h.postDelayed(this::next, 200);
            }
        }

        void pollStep() {
            long waited = System.currentTimeMillis() - stepStart;
            AccessibilityNodeInfo root = svc.getRootInActiveWindow();
            if (step == 0) {
                AccessibilityNodeInfo n = find(root, FORCE, false);
                // Tıklanabilir satır yoksa bu, önceki uygulamanın onay sayfasının başlığı: yeni sayfayı bekle
                AccessibilityNodeInfo btn = n != null ? clickable(n) : null;
                if (btn != null) {
                    if (!btn.isEnabled()) { // zaten durmuş
                        h.postDelayed(this::next, 100);
                        return;
                    }
                    btn.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    step = 1;
                    stepStart = System.currentTimeMillis();
                    h.postDelayed(this::poll, 350);
                    return;
                }
                if (waited > 5000) { next(); return; }
            } else {
                AccessibilityNodeInfo n = find(root, OK, true);
                if (n != null) {
                    AccessibilityNodeInfo btn = clickable(n);
                    if (btn != null) btn.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    stopped++;
                    h.postDelayed(this::next, 500);
                    return;
                }
                if (waited > 4000) { next(); return; }
            }
            h.postDelayed(this::poll, 250);
        }

        void finish() {
            // Ayarlar sayfasını kapat. "Geri" son açılan uygulamaya (ör. Play Store) dönüyordu (11 Kas 2026):
            // Ana Ekran'dan başlatıldıysa onun görevi öne alınır (ayarlar açıksa ayarlar, değilse ana ekran).
            boolean back = true;
            if (fromUs) {
                try {
                    for (android.app.ActivityManager.AppTask t : svc.getSystemService(android.app.ActivityManager.class).getAppTasks()) {
                        t.moveToFront();
                        back = false;
                        break;
                    }
                } catch (Exception ignored) {}
                if (back) { // görev bulunamadı: ana ekranı aç
                    svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
                    back = false;
                }
            }
            if (back) svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            h.postDelayed(() -> {
                long freed = Math.max(0, RamGuard.availMb(svc) - availBefore);
                saveResult(svc, stopped, freed);
                l.done(stopped, freed);
            }, 1200);
        }

        /** Metni (büyük/küçük harf duyarsız) içeren düğüm. exact: tam eşleşme ("Tamam" ≠ "Tamamlandı"). */
        static AccessibilityNodeInfo find(AccessibilityNodeInfo root, String[] texts, boolean exact) {
            if (root == null) return null;
            ArrayList<AccessibilityNodeInfo> q = new ArrayList<>();
            q.add(root);
            for (int i = 0; i < q.size() && i < 600; i++) {
                AccessibilityNodeInfo n = q.get(i);
                if (n == null) continue;
                CharSequence t = n.getText();
                if (t != null) {
                    String s = t.toString().trim().toLowerCase(new java.util.Locale("tr", "TR"));
                    String s2 = t.toString().trim().toLowerCase(java.util.Locale.US);
                    for (String x : texts) if (exact ? (s.equals(x) || s2.equals(x)) : (s.contains(x) || s2.contains(x))) return n;
                }
                for (int k = 0; k < n.getChildCount(); k++) q.add(n.getChild(k));
            }
            return null;
        }

        static AccessibilityNodeInfo clickable(AccessibilityNodeInfo n) {
            for (int i = 0; n != null && i < 6; i++, n = n.getParent()) if (n.isClickable()) return n;
            return null;
        }
    }
}
