package com.anaekran.tv;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * "Yeni sürüm hazır" bildirimi (28 Ara onayı: ekran/yeni-tasarim/guncelleme-1/2.png).
 * Günde en çok bir kez küçük bir JSON okur; daha yeni sürüm varsa üst şeritte düğme çıkar. Kurulum yalnızca
 * kullanıcı "Şimdi güncelle" deyince başlar ve Android'in kendi onay penceresinden geçer.
 *
 * JSON: {"versionCode": 520000, "date": "2026-12-28", "size": 312345, "sha256": "64 onaltılık hane",
 *        "apk": "https://aynı-sunucu/AnaEkran.apk", "changes": ["Kısa madde", "Kısa madde"]}
 *
 * Sunucu kuralı: yalnızca https ve yalnızca ADRES'in sunucusu; yönlendirmeler tek tek denetlenir.
 * Tek istisna: ADRES github.com ise GitHub'ın sürüm dosyalarını dağıttığı sunuculara (GITHUB_DOSYA) yönlendirme kabul edilir.
 */
final class Guncelleme {
    /** Sürüm bilgisinin adresi. BOŞ: özellik tümüyle kapalı (ağa çıkılmaz, düğme görünmez). Yayın yeri belli olunca yazılacak. */
    static final String ADRES = "";

    static final Set<String> GITHUB_DOSYA = new HashSet<>(Arrays.asList("objects.githubusercontent.com", "release-assets.githubusercontent.com"));
    static final String PREFS = "guncelleme";
    static final long GUN = 24 * 60 * 60_000L;
    static final int JSON_EN_COK = 64 * 1024;
    static final long APK_EN_COK = 40L * 1024 * 1024;

    private Guncelleme() {}

    static final class Surum {
        long kod, boyut;
        String tarih, sha, apk; // tarih: "28 Aralık 2026" ya da ""
        final List<String> maddeler = new ArrayList<>();

        String altYazi() {
            return (tarih.isEmpty() ? "" : tarih + " · ") + String.format(MainActivity.TR, "%.1f MB", Math.max(0.1, boyut / 1048576.0));
        }
    }

    /** Kullanıcıya gösterilecek, anlaşılır hata. */
    static final class Hata extends Exception {
        Hata(String m) {
            super(m);
        }
    }

    // ---------------------------------------------------------------- sürüm bilgisi

    /** https, varsayılan kapı, kullanıcı adı yok, sunucu tam olarak ana. */
    static boolean izinli(URL u, String ana) {
        return "https".equalsIgnoreCase(u.getProtocol()) && u.getUserInfo() == null && (u.getPort() == -1 || u.getPort() == 443)
                && !ana.isEmpty() && ana.equalsIgnoreCase(u.getHost());
    }

    /** Yönlendirme hedefi: aynı sunucu ya da (yalnızca github.com için) GitHub'ın dosya sunucusu. */
    static boolean gecisIzinli(URL u, String ana) {
        if (izinli(u, ana)) return true;
        return "github.com".equalsIgnoreCase(ana) && GITHUB_DOSYA.contains(u.getHost().toLowerCase(java.util.Locale.ROOT)) && izinli(u, u.getHost());
    }

    static String sunucu(String adres) throws Exception {
        return new URL(adres).getHost();
    }

    /** Eksik ya da kurala uymayan bilgi: hata. */
    static Surum coz(String json, String ana) throws Exception {
        JSONObject o = new JSONObject(json);
        Surum y = new Surum();
        y.kod = o.getLong("versionCode");
        y.boyut = o.getLong("size");
        y.sha = o.getString("sha256").trim().toLowerCase(java.util.Locale.ROOT);
        y.apk = o.getString("apk").trim();
        if (y.kod <= 0) throw new Exception("sürüm kodu geçersiz");
        if (y.boyut <= 0 || y.boyut > APK_EN_COK) throw new Exception("boyut geçersiz");
        if (!y.sha.matches("[0-9a-f]{64}")) throw new Exception("sha256 geçersiz");
        if (!izinli(new URL(y.apk), ana)) throw new Exception("indirme adresi başka sunucuda");
        try {
            y.tarih = LocalDate.parse(o.optString("date")).format(DateTimeFormatter.ofPattern("d MMMM yyyy", MainActivity.TR));
        } catch (Exception e) {
            y.tarih = "";
        }
        JSONArray a = o.optJSONArray("changes");
        for (int i = 0; a != null && i < a.length() && y.maddeler.size() < 5; i++) {
            String m = a.optString(i).replaceAll("[\\p{Cntrl}\\p{Cf}]+", " ").trim();
            if (m.length() > 90) m = m.substring(0, 89).trim() + "…";
            if (!m.isEmpty()) y.maddeler.add(m);
        }
        return y;
    }

    /** Son denemenin üstünden bir gün geçti mi? Saat geri alınmışsa da yeniden bakılır. */
    static boolean gerek(long son, long an) {
        return an < son || an - son >= GUN;
    }

    private static Surum bellek;
    private static boolean okundu, bakiliyor;
    private static volatile boolean suruyor;

    private static long kurulu(Context c) throws Exception {
        return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode();
    }

    /** Kurulacak yeni sürüm; yoksa null. Ağa çıkmaz. Arayüz iş parçacığında çağrılır. */
    static Surum hazir(Context c) {
        if (ADRES.isEmpty()) return null;
        if (!okundu) {
            okundu = true;
            bellek = null;
            String j = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("json", null);
            if (j != null) try {
                Surum y = coz(j, sunucu(ADRES));
                if (y.kod > kurulu(c)) bellek = y;
            } catch (Exception e) {
                Log.w("AnaEkran", "kayıtlı sürüm bilgisi okunamadı: " + e.getMessage());
            }
        }
        return bellek;
    }

    /** Günde en çok bir kez, arka planda sürüm bilgisini okur; bitince bitti (arayüzde) çalışır. */
    static void bak(MainActivity a, Runnable bitti) {
        if (ADRES.isEmpty() || bakiliyor) return;
        SharedPreferences p = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long an = System.currentTimeMillis();
        if (!gerek(p.getLong("bakildi", 0), an) || !agVar(a)) return; // ağ yokken deneme hakkı harcanmaz
        bakiliyor = true;
        p.edit().putLong("bakildi", an).apply();
        Context app = a.getApplicationContext();
        new Thread(() -> {
            String j = null;
            try {
                j = metin(ADRES);
                Surum y = coz(j, sunucu(ADRES));
                Log.i("AnaEkran", "sürüm bilgisi: " + y.kod + " (kurulu " + kurulu(app) + ")");
                if (y.kod <= kurulu(app)) j = null;
                SharedPreferences.Editor e = p.edit();
                (j == null ? e.remove("json") : e.putString("json", j)).apply();
            } catch (Exception e) {
                Log.w("AnaEkran", "sürüm bilgisi alınamadı: " + e.getMessage()); // eski bilgi kalır, yarın yeniden denenir
            }
            new Handler(Looper.getMainLooper()).post(() -> {
                bakiliyor = false;
                okundu = false;
                if (!a.isDestroyed()) bitti.run();
            });
        }, "surum-bak").start();
    }

    private static boolean agVar(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        return cm != null && cm.getActiveNetwork() != null;
    }

    // ---------------------------------------------------------------- ağ

    /** Yönlendirmeleri kendisi izler: her adımda sunucu denetlenir. Dönen bağlantı 200 durumundadır. */
    private static HttpURLConnection baglan(String adres) throws Exception {
        String ana = sunucu(ADRES);
        URL u = new URL(adres);
        if (!izinli(u, ana)) throw new IOException("izin verilmeyen adres");
        for (int i = 0; i < 5; i++) {
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            boolean tamam = false;
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(8000);
                c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AnaEkran/1.0");
                c.setRequestProperty("Accept-Encoding", "identity");
                int k = c.getResponseCode();
                if (k == 200) {
                    tamam = true;
                    return c;
                }
                String yer = c.getHeaderField("Location");
                if (k < 301 || k > 308 || k == 304 || yer == null) throw new IOException("HTTP " + k);
                u = new URL(u, yer);
                if (!gecisIzinli(u, ana)) throw new IOException("izin verilmeyen yönlendirme: " + u.getHost());
            } finally {
                if (!tamam) c.disconnect();
            }
        }
        throw new IOException("çok fazla yönlendirme");
    }

    private static String metin(String adres) throws Exception {
        HttpURLConnection c = baglan(adres);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            aktar(in, o, JSON_EN_COK, 20_000, null);
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    /** En çok max bayt ve ms süre; aşılırsa hata. Aktarılan bayt sayısını döndürür. */
    static long aktar(InputStream in, OutputStream out, long max, long ms, MessageDigest md) throws IOException {
        long son = System.nanoTime() + ms * 1_000_000, n = 0;
        byte[] b = new byte[16384];
        for (int k; (k = in.read(b)) > 0; ) {
            n += k;
            if (n > max) throw new IOException("beklenenden büyük");
            if (System.nanoTime() > son) throw new IOException("çok yavaş");
            if (md != null) md.update(b, 0, k);
            out.write(b, 0, k);
        }
        return n;
    }

    // ---------------------------------------------------------------- pencere ve kurulum

    static void panel(MainActivity a) {
        Surum y = hazir(a);
        if (y == null) return;
        KartMenu m = new KartMenu(a).ekle("Şimdi güncelle", () -> baslat(a, y)).ekle("Sonra", () -> {});
        m.maddeler = y.maddeler;
        m.not = "Kutu bir kez onay sorar. Ayarların ve izlediklerin silinmez.";
        m.goster("Yeni sürüm hazır", y.altYazi(), null, null);
    }

    static void baslat(MainActivity a, Surum y) {
        if (suruyor) {
            yaz(a, "Güncelleme zaten indiriliyor…");
            return;
        }
        UserManager um = a.getSystemService(UserManager.class);
        if (um != null && (um.hasUserRestriction(UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES) || um.hasUserRestriction(UserManager.DISALLOW_INSTALL_APPS))) {
            yaz(a, "Bu kutu uygulama güncellemeye izin vermiyor. Bilgisayardan KUR.bat ile güncelleyebilirsin.");
            return;
        }
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            izinSayfasi(a);
            return;
        }
        if (!agVar(a)) {
            yaz(a, "İnternet yok. Bağlantı gelince yeniden dene.");
            return;
        }
        suruyor = true;
        yaz(a, "Güncelleme indiriliyor…");
        Context app = a.getApplicationContext();
        new Thread(() -> {
            File f = new File(app.getCacheDir(), "guncelleme.apk");
            try {
                indir(app, y, f);
                denetle(app, y, f);
                kur(app, f);
            } catch (Hata e) {
                Log.w("AnaEkran", "güncelleme: " + e.getMessage());
                yaz(app, e.getMessage());
            } catch (Exception | LinkageError e) {
                Log.w("AnaEkran", "güncelleme kurulamadı: " + e);
                yaz(app, "Güncelleme kurulamadı. Daha sonra yeniden dene.");
            } finally {
                f.delete(); // kurulum kendi kopyasını kullanır
                suruyor = false;
            }
        }, "guncelleme").start();
    }

    /** "Bilinmeyen uygulama yükleme" izni sayfası; kutuda böyle bir sayfa yoksa ne yapılacağını söyler. */
    private static void izinSayfasi(MainActivity a) {
        if (Kilit.settingsNeeds(a)) {
            Kilit.ask(a, "Ayarlar kilitli", () -> izinSayfasi(a), null);
            return;
        }
        try {
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
            yaz(a, "Ana Ekran'ın uygulama yüklemesine izin ver, sonra geri dönüp yeniden dene.");
        } catch (Exception e) {
            yaz(a, "Bu kutuda izin sayfası yok. Bilgisayardan KUR.bat ile güncelleyebilirsin.");
        }
    }

    /** İndirilen dosya + kurulum kopyası + kurulan uygulama için yer. */
    private static boolean yerVar(Context c, long boyut) {
        return c.getCacheDir().getUsableSpace() > 3 * boyut + 10 * 1024 * 1024;
    }

    private static Hata yerYok() {
        return new Hata("Kutuda yeterli yer yok. Biraz yer açıp yeniden dene.");
    }

    private static void indir(Context c, Surum y, File f) throws Exception {
        f.delete();
        if (!yerVar(c, y.boyut)) throw yerYok();
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        long n;
        HttpURLConnection h = null;
        try {
            h = baglan(y.apk);
            try (InputStream in = h.getInputStream(); OutputStream o = new FileOutputStream(f)) {
                n = aktar(in, o, y.boyut, 10 * 60_000L, md);
            }
        } catch (IOException e) {
            Log.w("AnaEkran", "güncelleme indirilemedi: " + e.getMessage());
            if (!yerVar(c, 0)) throw yerYok();
            throw new Hata("Güncelleme indirilemedi. İnternet bağlantısını kontrol edip yeniden dene.");
        } finally {
            if (h != null) h.disconnect();
        }
        if (n != y.boyut || !onalti(md.digest()).equals(y.sha)) throw new Hata("İndirilen dosya eksik ya da bozuk. Kurulmadı.");
    }

    static String onalti(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }

    /** Paket adı, sürüm ve imza: üçü de tutmazsa kurulmaz (Android da kurarken imzayı ayrıca denetler). */
    @SuppressWarnings("deprecation") // Android 9, imzayı yalnızca eski GET_SIGNATURES bayrağı da verilirse okuyor
    private static void denetle(Context c, Surum y, File f) throws Exception {
        PackageManager pm = c.getPackageManager();
        int fl = PackageManager.GET_SIGNING_CERTIFICATES | PackageManager.GET_SIGNATURES;
        PackageInfo yeni = pm.getPackageArchiveInfo(f.getAbsolutePath(), fl), eski = pm.getPackageInfo(c.getPackageName(), fl);
        if (yeni == null) throw new Hata("İndirilen dosya açılamadı. Kurulmadı.");
        String neden = uygun(c.getPackageName(), eski.getLongVersionCode(), imzalar(eski), y.kod, yeni.packageName, yeni.getLongVersionCode(), imzalar(yeni));
        if (neden != null) {
            Log.w("AnaEkran", "güncelleme reddedildi: " + neden);
            throw new Hata("İndirilen dosya Ana Ekran'ın kendi güncellemesi değil. Kurulmadı.");
        }
    }

    /** Uygunsa null, değilse neden. İmzacıların tamamı aynı olmalı. */
    static String uygun(String pkt, long eskiKod, Set<String> eskiImza, long beklenen, String yeniPkt, long yeniKod, Set<String> yeniImza) {
        if (!pkt.equals(yeniPkt)) return "paket adı";
        if (yeniKod != beklenen || yeniKod <= eskiKod) return "sürüm";
        if (eskiImza.isEmpty() || !eskiImza.equals(yeniImza)) return "imza";
        return null;
    }

    @SuppressWarnings("deprecation")
    private static Set<String> imzalar(PackageInfo p) {
        Signature[] l = p.signingInfo != null ? p.signingInfo.getApkContentsSigners() : p.signatures;
        Set<String> s = new HashSet<>();
        if (l != null) for (Signature x : l) s.add(x.toCharsString());
        return s;
    }

    /** Sürmekte olan kurulumun numarası; eski kurulumdan geç gelen haber karışmasın. */
    private static volatile int oturum;

    private static void kur(Context c, File f) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        // Önceki denemeden onaylanmadan kalan oturumlar
        oturum = -1;
        for (PackageInstaller.SessionInfo s : pi.getMySessions()) birak(c, s.getSessionId());
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(c.getPackageName());
        sp.setSize(f.length());
        int id = pi.createSession(sp);
        boolean tamam = false;
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream o = s.openWrite("AnaEkran.apk", 0, f.length())) {
                aktar(in, o, f.length(), 60_000, null);
                s.fsync(o);
            }
            if (onde() == null) { // bu arada başka uygulamaya geçildi: izlenenin üstüne onay penceresi açma
                Log.i("AnaEkran", "güncelleme bekletildi: ana ekran önde değil");
                return;
            }
            oturum = id;
            // Sistem sonucu bu niyete ekleyerek yollar: değiştirilebilir olmalı; hedefi bizim dışa kapalı alıcımız
            int fl = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, id, new Intent(c, GuncellemeAlici.class), fl).getIntentSender());
            tamam = true;
        } catch (IOException e) {
            if (!yerVar(c, 0)) throw yerYok();
            throw e;
        } finally {
            if (!tamam) birak(c, id);
        }
    }

    private static void birak(Context c, int id) {
        try {
            c.getPackageManager().getPackageInstaller().abandonSession(id);
        } catch (Exception ignored) {} // zaten bitmiş
    }

    /** Ekranda duran ana ekran; önde değilse null. */
    private static MainActivity onde() {
        MainActivity a = MainActivity.live.get();
        return a != null && a.resumed && !a.isDestroyed() ? a : null;
    }

    /** Android'in kurulum haberi (GuncellemeAlici). */
    @SuppressWarnings("deprecation")
    static void sonuc(Context c, Bundle x) {
        if (x == null) return;
        int id = x.getInt(PackageInstaller.EXTRA_SESSION_ID, -1), d = x.getInt(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        Log.i("AnaEkran", "güncelleme sonucu: " + d + " " + x.getString(PackageInstaller.EXTRA_STATUS_MESSAGE));
        if (d == PackageInstaller.STATUS_SUCCESS || id != oturum) return; // başarılıysa uygulama yeni sürümle yeniden başlar
        if (d == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent onay = x.getParcelable(Intent.EXTRA_INTENT);
            MainActivity a = onde();
            try {
                if (a != null && onay != null) {
                    a.startActivity(onay);
                    return;
                }
            } catch (Exception e) {
                Log.w("AnaEkran", "onay penceresi açılamadı: " + e);
                yaz(c, "Kutu onay penceresini açamadı. Bilgisayardan KUR.bat ile güncelleyebilirsin.");
            }
            oturum = -1;
            birak(c, id);
            return;
        }
        oturum = -1;
        yaz(c, mesaj(d));
    }

    static String mesaj(int durum) {
        switch (durum) {
            case PackageInstaller.STATUS_FAILURE_ABORTED: return "Güncelleme iptal edildi.";
            case PackageInstaller.STATUS_FAILURE_STORAGE: return "Kutuda yeterli yer yok. Biraz yer açıp yeniden dene.";
            case PackageInstaller.STATUS_FAILURE_BLOCKED: return "Kutu güncellemeyi engelledi. Bilgisayardan KUR.bat ile güncelleyebilirsin.";
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE: return "Bu güncelleme kutunla uyumlu değil.";
            default: return "Güncelleme kurulamadı. Daha sonra yeniden dene.";
        }
    }

    /** Kısa bilgi; ana ekran önde değilse (bir şey izleniyorsa) gösterilmez. İzin sayfası açılırken önde sayılır. */
    private static void yaz(Context c, String s) {
        Context app = c.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() -> {
            if (onde() != null || c instanceof MainActivity) Toast.makeText(app, s, Toast.LENGTH_LONG).show();
        });
    }
}
