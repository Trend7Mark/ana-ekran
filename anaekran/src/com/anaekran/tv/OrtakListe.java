package com.anaekran.tv;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.tv.TvContract.WatchNextPrograms;
import android.net.Uri;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Android TV'nin ortak "sırada izle" listesi: Netflix gibi uygulamalar yarım kalan içeriklerini buraya kendileri yazar.
 * "Devam et" sırasında YouTube ve Prime'ın yanında gösterilir (bu ikisini MediaListener zaten tutuyor, buradan alınmaz).
 * İzin (READ_TV_LISTINGS) kurulumda verilir; izin, liste ya da kayıt yoksa sonuç boştur ve sıra eskisi gibi kalır.
 * Satırları başka uygulamalar yazdığı için içeriklerine güvenilmez: yazılar kısaltılır, niyet süzülür (niyet()).
 */
final class OrtakListe {
    static final String IZIN = "android.permission.READ_TV_LISTINGS";
    /** Okunacak en çok satır; liste normalde birkaç düzine satırdır. */
    static final int SATIR = 300;
    static final int NIYET_EN_COK = 8 * 1024;

    static final String[] SUTUN = {
            WatchNextPrograms._ID, WatchNextPrograms.COLUMN_PACKAGE_NAME, WatchNextPrograms.COLUMN_TITLE, WatchNextPrograms.COLUMN_EPISODE_TITLE,
            WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER, WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
            WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE, WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS,
            WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, WatchNextPrograms.COLUMN_DURATION_MILLIS,
            WatchNextPrograms.COLUMN_BROWSABLE, WatchNextPrograms.COLUMN_INTENT_URI,
            WatchNextPrograms.COLUMN_POSTER_ART_URI, WatchNextPrograms.COLUMN_THUMBNAIL_URI,
            WatchNextPrograms.COLUMN_CONTENT_ID, WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID};

    private OrtakListe() {}

    static boolean izinVar(Context c) {
        return c.checkSelfPermission(IZIN) == PackageManager.PERMISSION_GRANTED;
    }

    /** Arka planda çağrılır. Okunamazsa null (eldeki liste korunur), kayıt yoksa boş. */
    static List<MainActivity.Watched> oku(Context c) {
        List<MainActivity.Watched> l = new ArrayList<>();
        // Seçim ve sıralama verilmez: ACCESS_ALL_EPG_DATA izni olmayan uygulamaya SecurityException döner. Süzme burada.
        try (Cursor k = c.getContentResolver().query(WatchNextPrograms.CONTENT_URI, SUTUN, null, null, null)) {
            if (k == null) return l; // kutuda TV sağlayıcısı yok
            long an = System.currentTimeMillis();
            int n = 0;
            while (n < SATIR && k.moveToNext()) {
                n++;
                String[] s = new String[SUTUN.length];
                for (int i = 0; i < s.length; i++) s[i] = k.getString(i);
                MainActivity.Watched w = cevir(s, an);
                if (w != null) l.add(w);
            }
            Log.i("AnaEkran", "ortak liste: " + n + " kayıt, " + l.size() + " uygun");
        } catch (Exception e) {
            Log.w("AnaEkran", "ortak liste okunamadı: " + e);
            return null;
        }
        return tekille(l);
    }

    /** Satırı (SUTUN sırasıyla) karta çevirir; gösterilmeyecekse null. */
    static MainActivity.Watched cevir(String[] s, long an) {
        String pkg = s[1], ad = temiz(s[2]);
        if (pkg == null || pkg.isEmpty() || ad == null || MediaListener.TRACKED.contains(pkg)) return null;
        if ("0".equals(s[10])) return null; // kullanıcı başka ana ekranda kaldırmış
        // Yalnızca yarım kalan ve sıradaki bölüm; "yeni bölüm" ve "izleme listem" önerileri devam edilecek bir şey değil
        long tur = sayi(s[6], -1);
        if (tur != WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE && tur != WatchNextPrograms.WATCH_NEXT_TYPE_NEXT) return null;
        MainActivity.Watched w = new MainActivity.Watched();
        w.ortak = true;
        w.sirada = tur == WatchNextPrograms.WATCH_NEXT_TYPE_NEXT;
        w.pkg = pkg;
        w.title = ad;
        w.channel = bolum(temiz(s[4]), temiz(s[5]), temiz(s[3]));
        // Kalıcı kimlik: "Listeden kaldır" uygulama satırı yeniden yazsa da geçerli kalsın
        w.key = "ortak:" + kisalt(dolu(s[14]) ? s[14] : dolu(s[15]) ? s[15] : s[0], 200);
        w.time = Math.max(0, sayi(s[7], 0));
        if (w.time > an + 60_000) w.time = 0; // ileri tarihli kayıt hep en başta durmasın
        w.dur = Math.max(0, sayi(s[9], 0));
        long pos = sayi(s[8], -1);
        w.pos = pos > 0 ? pos : -1;
        w.uri = dolu(s[11]) && s[11].length() <= NIYET_EN_COK ? s[11] : null;
        w.poster = gorsel(s[12]);
        w.poster2 = gorsel(s[13]);
        if (w.poster == null) {
            w.poster = w.poster2;
            w.poster2 = null;
        }
        return w;
    }

    /** Aynı içerik birden çok yazılmışsa yalnızca en son izleneni kalır; en yeni önce. */
    static List<MainActivity.Watched> tekille(List<MainActivity.Watched> l) {
        Collections.sort(l, (x, y) -> Long.compare(y.time, x.time));
        List<MainActivity.Watched> out = new ArrayList<>();
        Set<String> var = new HashSet<>();
        for (MainActivity.Watched w : l) {
            boolean a = var.add(w.pkg + "\n" + w.key), b = var.add(w.pkg + "\n" + w.title + "\n" + w.channel);
            if (a && b) out.add(w);
        }
        return out;
    }

    /** "2. sezon 5. bölüm · Bölüm adı"; hiçbiri yoksa null. */
    static String bolum(String sezon, String no, String ad) {
        StringBuilder b = new StringBuilder();
        if (sezon != null) b.append(sezon.matches("\\d+") ? sezon + ". sezon" : sezon);
        if (no != null) b.append(b.length() > 0 ? " " : "").append(no.matches("\\d+") ? no + ". bölüm" : no);
        if (ad != null) b.append(b.length() > 0 ? " · " : "").append(ad);
        return b.length() == 0 ? null : b.toString();
    }

    private static boolean dolu(String s) {
        return s != null && !s.isEmpty();
    }

    private static long sayi(String s, long yoksa) {
        try {
            return s == null ? yoksa : Long.parseLong(s);
        } catch (NumberFormatException e) {
            return yoksa;
        }
    }

    private static String kisalt(String s, int n) {
        return s == null || s.length() <= n ? s : s.substring(0, n);
    }

    private static String temiz(String s) {
        if (s == null) return null;
        s = kisalt(s, 400).replaceAll("[\\p{Cntrl}\\p{Cf}]+", " ").trim();
        return s.isEmpty() ? null : kisalt(s, 120);
    }

    /** Yalnızca https ve content adresleri; diğerleri (http, file…) yok sayılır, kart uygulamanın afişiyle kalır. */
    static String gorsel(String u) {
        if (u == null || u.length() > 2048) return null;
        return u.startsWith("https://") || u.startsWith("content://") ? u : null;
    }

    /**
     * Satırdaki niyetin güvenli kopyası; uygun değilse null (çağıran uygulamanın kendisini açar).
     * Yalnızca satırı yazan paketin ekranı açılabilir. Seçici, pano ve bayraklar alınmaz: adres izni (GRANT_URI) taşınamaz.
     */
    static Intent niyet(String uri, String pkg) {
        if (uri == null || pkg == null || uri.length() > NIYET_EN_COK) return null;
        try {
            boolean yeniBicim = uri.startsWith("intent:") || uri.startsWith("android-app:") || !uri.contains("#Intent;");
            Intent g = Intent.parseUri(uri, yeniBicim ? Intent.URI_INTENT_SCHEME | Intent.URI_ANDROID_APP_SCHEME : 0);
            if (g.getSelector() != null) return null;
            if (g.getPackage() != null && !pkg.equals(g.getPackage())) return null;
            if (g.getComponent() != null && !pkg.equals(g.getComponent().getPackageName())) return null;
            Uri d = g.getData();
            if (d != null && "file".equalsIgnoreCase(d.getScheme())) return null;
            Intent i = new Intent(g.getAction());
            i.setDataAndType(d, g.getType());
            if (g.getCategories() != null) for (String k : g.getCategories()) i.addCategory(k);
            if (g.getExtras() != null) i.putExtras(g.getExtras()); // bu biçim yalnızca yazı ve sayı taşır
            if (g.getComponent() != null) i.setComponent(g.getComponent());
            return i.setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        } catch (Exception e) {
            return null;
        }
    }
}
