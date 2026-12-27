package com.anaekran.tv;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Bağlantı izleyicisi: kopmaları nedeniyle birlikte baglanti.log dosyasına yazar.
 * Dosya: /sdcard/Android/data/com.anaekran.tv/files/baglanti.log (adb ile okunabilir, yeniden başlatmada silinmez).
 *
 * Üç kaynak:
 *  1. Android ağ olayları: kablo/Wi-Fi bağlantısı geldi/gitti, "internet doğrulandı" değişti.
 *  2. 30 sn'de bir kendi testi: DNS çözümü, Google'a HTTPS, DNS'siz (IP ile) HTTPS.
 *     Hangisinin düştüğüne bakarak DNS / internet / yerel bağlantı sorununu ayırır.
 *  3. Sadece durum değişiklikleri yazılır (sorun başladı / bitti + süresi), her test değil.
 */
final class NetWatch {
    private static NetWatch instance;
    /** Ana ekranın okuduğu özet durum: state=ok|bad, detail, since, lastStart/lastEnd/lastWhat. */
    static final String PREFS = "net";

    static synchronized void start(Context ctx) {
        if (instance == null) instance = new NetWatch(ctx.getApplicationContext());
    }

    /** Sorun başladı (zaten sorun varsa yalnızca açıklama güncellenir, başlangıç saati korunur). */
    private synchronized void problem(String text) {
        android.content.SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        android.content.SharedPreferences.Editor e = p.edit().putString("detail", text);
        if (!"bad".equals(p.getString("state", "ok"))) {
            e.putString("state", "bad").putLong("since", System.currentTimeMillis());
            badSinceEl = android.os.SystemClock.elapsedRealtime();
        }
        e.apply();
    }

    /** Sorunun başladığı an, açılıştan beri geçen süre olarak (duvar saatinden bağımsız); 0: bilinmiyor. */
    private long badSinceEl;
    private static final long MAX_OUTAGE = 30L * 24 * 3600 * 1000;

    /**
     * Sorun bitti: son kopma olarak kaydet. Süre duvar saatinden değil açılıştan beri geçen süreden hesaplanır:
     * kutunun saati açılışta internetten ayarlanana kadar yazılımın üretim tarihini gösterir (birinci kutu:
     * 18 Kas 2025), o sırada başlayan bir sorun "8602 saat" sürmüş görünüyordu (11 Kas 2026).
     */
    private synchronized void recovered() {
        android.content.SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!"bad".equals(p.getString("state", "ok"))) return;
        long now = System.currentTimeMillis();
        long dur = badSinceEl > 0 ? android.os.SystemClock.elapsedRealtime() - badSinceEl : now - p.getLong("since", now);
        badSinceEl = 0;
        android.content.SharedPreferences.Editor e = p.edit().putString("state", "ok");
        if (dur >= 0 && dur < MAX_OUTAGE)
            e.putLong("lastStart", now - dur).putLong("lastEnd", now).putString("lastWhat", p.getString("detail", ""));
        e.apply();
    }

    /** Eski sürümün yazdığı bozuk kaydı (bitişten sonra başlayan ya da 30 günden uzun kopma) siler. */
    private void dropBogusRecord() {
        android.content.SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long d = p.getLong("lastEnd", 0) - p.getLong("lastStart", 0);
        if (p.contains("lastEnd") && (d < 0 || d > MAX_OUTAGE)) p.edit().remove("lastStart").remove("lastEnd").remove("lastWhat").apply();
    }

    /** Test için (adb ile): ana ekranın göstergesini sahte bir sorunla dener. */
    static void test(Context ctx, String mode) {
        start(ctx);
        if ("on".equals(mode)) instance.problem("Test: internet yok");
        else if ("off".equals(mode)) instance.recovered();
        else if ("clear".equals(mode)) ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }

    private final Context ctx;
    private final ConnectivityManager cm;
    private final ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor();
    private final Map<Network, String> names = new HashMap<>();
    private final Map<Network, Long> lostAt = new HashMap<>();
    private final Map<String, Long> downSince = new HashMap<>();
    private final Map<Network, Boolean> validated = new HashMap<>();
    private String probeState = "ok";
    private long probeBadSince;
    private String probeDetail = "";
    private int fails;
    private boolean asleep;
    private long wokeAt;

    private NetWatch(Context ctx) {
        this.ctx = ctx;
        cm = ctx.getSystemService(ConnectivityManager.class);
        dropBogusRecord();
        write("İzleyici başladı");
        try {
            NetworkRequest req = new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build(); // NOT_VPN varsayılan kalır: VPN kurulursa asıl kablo/Wi-Fi izlenmeye devam eder
            cm.registerNetworkCallback(req, callback, cb); // olaylar ana iş parçacığında (gecikmeli kopma kontrolüyle aynı)
        } catch (Exception e) {
            write("Ağ olayları dinlenemedi: " + e);
        }
        // İlk test 45 sn sonra: açılışta Wi-Fi/DHCP henüz hazır değilken sahte "internet yok" yazılmasın
        exec.scheduleWithFixedDelay(this::probe, 45, 30, TimeUnit.SECONDS);
    }

    private static String kind(NetworkCapabilities c) {
        if (c == null) return "Ağ";
        if (c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "Ethernet";
        if (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
        if (c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return "VPN";
        return "Ağ";
    }

    /**
     * Android bağlantıyı Wi-Fi kopmadan da yeniden kurabiliyor: birinci kutuda modem kendi adresine bazen 5 GHz
     * radyosunun MAC'iyle cevap veriyor, Android 14 bunu "ağ geçidi değişti" sayıp IP katmanını 1-2 dk'da bir
     * yeniden kuruyor (yeni Network gelir, eskisi kaybolur; kesinti <1 sn). Bunlar kopma sayılmaz:
     *  - aynı türde başka bir ağ zaten varken gelen/giden ağ "yenileme"dir, yazılmaz;
     *  - yeni ağın henüz doğrulanmamış olması sorun değildir; yalnızca doğrulanmış bir ağın doğrulamayı kaybetmesi;
     *  - kopma ancak 10 sn içinde yerine ağ gelmezse yazılır.
     */
    private final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onCapabilitiesChanged(Network n, NetworkCapabilities c) {
            String k = kind(c);
            boolean first = !names.containsKey(n);
            boolean handover = first && names.containsValue(k);
            names.put(n, k);
            if (first && !handover) {
                Long since = downSince.remove(k);
                // 10 sn'den kısa kesintiler kopma yazılmadı; geri gelişleri de yazılmaz
                if (since == null) write(k + " bağlandı");
                else if (reported.remove(k)) write(k + " bağlandı (kesinti " + dur(System.currentTimeMillis() - since) + ")");
            }
            if (first) downSince.remove(k);
            boolean v = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
            Boolean old = validated.put(n, v);
            if (Boolean.TRUE.equals(old) && !v) {
                write(k + ": BAĞLI AMA İNTERNET YOK (Android testi başarısız)");
                problem("İnternet yok");
            } else if (Boolean.FALSE.equals(old) && v && wasInvalid.remove(n)) {
                write(k + ": internet yeniden doğrulandı");
                recovered();
            } else if (v) {
                recovered();
            }
            if (Boolean.TRUE.equals(old) && !v) wasInvalid.add(n);
        }

        @Override
        public void onLinkPropertiesChanged(Network n, LinkProperties lp) {
            // IP/DNS değişimlerini kaydet: DHCP yenilemesi ya da modemin DNS'i değiştirmesi kopmaya yol açabilir.
            String k = names.containsKey(n) ? names.get(n) : "Ağ";
            String sig = lp.getLinkAddresses() + " dns=" + lp.getDnsServers();
            String key = "lp:" + k;
            String prev = lastLp.put(key, sig);
            if (prev != null && !prev.equals(sig)) write(k + " ayarları değişti: " + sig);
        }

        @Override
        public void onLost(Network n) {
            String k = names.containsKey(n) ? names.remove(n) : "Ağ";
            validated.remove(n);
            wasInvalid.remove(n);
            if (names.containsValue(k)) return; // yenileme: aynı türde yeni ağ zaten geldi
            long lost = System.currentTimeMillis();
            downSince.put(k, lost);
            // 10 sn içinde yerine ağ gelmezse gerçek kopma
            exec.schedule(() -> cb.post(() -> {
                Long since = downSince.get(k);
                if (since == null || since != lost || names.containsValue(k)) return;
                reported.add(k);
                write(k + " BAĞLANTISI KOPTU" + ("Ethernet".equals(k) ? " (kablo/bağlantı noktası tarafı)" : ""));
                if (cm.getActiveNetwork() == null || names.isEmpty()) problem(k + " bağlantısı koptu");
            }), 10, TimeUnit.SECONDS);
        }
    };
    /** Ağ olayları ConnectivityThread'de gelir; gecikmeli kopma kontrolü de aynı iş parçacığında çalışsın (haritalar paylaşılmasın). */
    private final android.os.Handler cb = new android.os.Handler(android.os.Looper.getMainLooper());
    /** Kopması yazılmış türler: geri gelişi de yazılır. */
    private final java.util.Set<String> reported = new java.util.HashSet<>();
    /** Doğrulamayı kaybetmiş (sorun yazılmış) ağlar. */
    private final java.util.Set<Network> wasInvalid = new java.util.HashSet<>();
    private final Map<String, String> lastLp = new HashMap<>();

    /** DNS + HTTPS + IP üzerinden HTTPS. Sonuca göre: ok / dns / internet / yerel. */
    private void probe() {
        try {
            // Kutu TV kapanınca (HDMI-CEC) uyuyor. Uykudayken test anlamsız; uyanınca Wi-Fi güç tasarrufundan
            // çıkıp Bluetooth kumanda yeniden bağlanırken ilk ~1-2 dk ağ yavaş: o arada alarm verilmesin.
            // (İkinci kutuda 10 Kas 2026: her TV açılışında 2 dk sahte "DNS cevap vermiyor" görünüyordu.)
            android.os.PowerManager pm = ctx.getSystemService(android.os.PowerManager.class);
            long now0 = System.currentTimeMillis();
            if (pm != null && !pm.isInteractive()) {
                asleep = true;
                fails = 0;
                return;
            }
            if (asleep) {
                asleep = false;
                wokeAt = now0;
            }
            if (now0 - wokeAt < 90_000) return;

            boolean anyNet = cm.getActiveNetwork() != null;
            long t0 = System.currentTimeMillis();
            Boolean dnsRes = dnsOk("www.google.com");
            if (dnsRes == null) return; // önceki sorgu hâlâ sürüyor (ör. uykuda başlamıştı): bu tur bilinmiyor, sayılmaz
            boolean dns = dnsRes;
            long dnsMs = System.currentTimeMillis() - t0;
            boolean web = dns && httpsOk("https://www.google.com/generate_204", 204);
            boolean ip = web || httpsOk("https://1.1.1.1/cdn-cgi/trace", 200);
            String state, detail, shortText;
            if (!anyNet) { state = "yerel"; detail = "kutunun etkin bir ağ bağlantısı yok"; shortText = "Bağlantı yok"; }
            else if (web) { state = dnsMs > 3000 ? "yavas-dns" : "ok"; detail = "DNS " + dnsMs + " ms"; shortText = "DNS yavaş"; }
            else if (!dns && ip) { state = "dns"; detail = "DNS cevap vermiyor ama internet var (DNS sorunu)"; shortText = "DNS cevap vermiyor"; }
            else if (dns && ip) { state = "google"; detail = "Google'a ulaşılamıyor, diğer siteler açık"; shortText = "Google'a ulaşılamıyor"; }
            else { state = "internet"; detail = "bağlı ama internete çıkılamıyor (modem/servis sağlayıcı)"; shortText = "İnternet yok"; }
            // Yavaş DNS kayda geçer ama ekranda alarm sayılmaz (internet çalışıyor)
            boolean good = "ok".equals(state) || "yavas-dns".equals(state);
            // Tek bir başarısız test (anlık paket kaybı) alarm sayılmaz: üst üste 2 test (~30 sn) gerekir
            fails = good ? 0 : fails + 1;
            if (!good && fails < 2) return;
            if (good) recovered();
            else problem(shortText);

            if (!state.equals(probeState)) {
                long now = System.currentTimeMillis();
                if (!"ok".equals(probeState)) write("Düzeldi: " + probeDetail + " — süre " + dur(now - probeBadSince));
                if (!"ok".equals(state)) {
                    probeBadSince = now;
                    write("SORUN: " + detail);
                }
                probeState = state;
                probeDetail = detail;
            }
        } catch (Exception e) {
            Log.w("AnaEkran", "test hatası: " + e);
        }
    }

    /**
     * DNS sorgusu zaman aşımı desteklemediği (ve iptal edilemediği) için ayrı iş parçacığında.
     * Tek iş parçacığı: DNS takılırsa önceki sorgu bitene kadar yenisi açılmaz (iş parçacıkları birikmez).
     */
    private static final java.util.concurrent.ExecutorService DNS = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "dns-test");
        t.setDaemon(true);
        return t;
    });
    private static java.util.concurrent.Future<Boolean> dnsPending;
    private static long dnsPendingSince;

    /**
     * @return true/false; null: önceki sorgu 60 sn'den kısa süredir sürüyor (sonuç bilinmiyor, bu tur sayılmaz).
     * Önceden takılı sorgu her turda "DNS cevap vermiyor" sayılıyordu; uykuda başlayan bir sorgu uyanınca
     * dakikalarca sahte alarm veriyordu.
     */
    private static Boolean dnsOk(String host) {
        if (dnsPending != null && !dnsPending.isDone())
            return System.currentTimeMillis() - dnsPendingSince > 60_000 ? Boolean.FALSE : null;
        java.util.concurrent.Future<Boolean> f = DNS.submit(() -> InetAddress.getAllByName(host).length > 0);
        dnsPending = f;
        dnsPendingSince = System.currentTimeMillis();
        try {
            return f.get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean httpsOk(String url, int expect) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setUseCaches(false);
            return c.getResponseCode() == expect;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String dur(long ms) {
        long s = ms / 1000;
        if (s < 60) return s + " sn";
        if (s < 3600) return (s / 60) + " dk " + (s % 60) + " sn";
        return (s / 3600) + " sa " + (s % 3600 / 60) + " dk";
    }

    private synchronized void write(String msg) {
        String line = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + "  " + msg + "\n";
        Log.i("AnaEkran", "ağ: " + msg);
        try {
            File dir = ctx.getExternalFilesDir(null);
            if (dir == null) dir = ctx.getFilesDir();
            File f = new File(dir, "baglanti.log");
            if (f.length() > 512 * 1024) {
                File old = new File(dir, "baglanti.eski.log");
                old.delete();
                f.renameTo(old);
            }
            try (FileOutputStream o = new FileOutputStream(f, true)) {
                o.write(line.getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {}
    }
}
