package com.anaekran.tv;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Kanalda şu an ne var (27 Ara onayı). Kaynak: tvplus.com.tr yayın akışı sayfası; sayfa o günün akışını verir. */
final class Yayin {
    static final class Program {
        final String ad;
        final long bas, son;
        /** Programın görseli: kart için küçük (446x252), arka plan için büyük (1280x720); yoksa null. */
        String img, buyuk;

        Program(String ad, long bas, long son) {
            this.ad = ad;
            this.bas = bas;
            this.son = son;
        }
    }

    private static final Pattern P = Pattern.compile("\"name\":\"((?:\\\\+[^\\\\]|[^\"\\\\])*)\",\"starttime\":(\\d{13}),\"endtime\":(\\d{13})");
    private static final Pattern IMG = Pattern.compile("\"srcItem\":\"([^\"]*)\""), BUYUK = Pattern.compile("\"still\":\"([^\"]*)\"");
    private static final Pattern ADRES = Pattern.compile("https://[a-z0-9.-]+\\.tvplus\\.com\\.tr(:\\d+)?/\\S+");
    private static final long BEKLE = 10 * 60_000L;
    private static final Map<String, List<Program>> akis = new HashMap<>();
    private static final Map<String, Long> denendi = new HashMap<>();

    private Yayin() {}

    static List<Program> coz(String sayfa) {
        List<Program> l = new ArrayList<>();
        String t = sayfa.replace("\\\"", "\"");
        Matcher m = P.matcher(t);
        boolean var = m.find();
        while (var) {
            int ucu = m.end();
            String ad = temiz(m.group(1));
            long b = Long.parseLong(m.group(2)), s = Long.parseLong(m.group(3));
            var = m.find();
            if (ad.isEmpty() || s <= b) continue;
            Program p = new Program(ad, b, s);
            // Görseller programın hemen ardında; sonraki programınkine taşma
            String ek = t.substring(ucu, Math.min(t.length(), Math.min(ucu + 3000, var ? m.start() : t.length())));
            p.img = adres(IMG, ek);
            p.buyuk = adres(BUYUK, ek);
            if (p.buyuk == null) p.buyuk = p.img;
            l.add(p);
        }
        return l;
    }

    private static String adres(Pattern p, String s) {
        Matcher m = p.matcher(s);
        if (!m.find()) return null;
        String u = m.group(1).replace("\\u002F", "/").replace("\\/", "/");
        return ADRES.matcher(u).matches() ? u : null;
    }

    private static String temiz(String s) {
        Matcher u = Pattern.compile("\\\\+u([0-9a-fA-F]{4})").matcher(s);
        StringBuffer b = new StringBuffer();
        while (u.find()) u.appendReplacement(b, Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(u.group(1), 16))));
        u.appendTail(b);
        String t = b.toString().replace("\\", "").replace("&amp;", "&").trim();
        return t.length() > 44 ? t.substring(0, 43).trim() + "…" : t;
    }

    /** Bellekteki akıştan; yoksa null. Ağa çıkmaz. */
    static synchronized Program simdi(String kanal, long an) {
        List<Program> l = akis.get(kanal);
        if (l != null) for (Program p : l) if (p.bas <= an && an < p.son) return p;
        return null;
    }

    /** p bitince başlayan program; bilinmiyorsa null. */
    static synchronized Program sonraki(String kanal, Program p) {
        List<Program> l = akis.get(kanal);
        if (l != null) for (Program x : l) if (x.bas >= p.son) return x;
        return null;
    }

    /** Günün akışı; hiç alınmadıysa boş. */
    static synchronized List<Program> liste(String kanal) {
        List<Program> l = akis.get(kanal);
        return l == null ? new ArrayList<>() : new ArrayList<>(l);
    }

    /** Akış istenmeli mi? İstenecekse denemeyi de işaretler: aynı kanal 10 dakikada en çok bir kez sorulur. */
    static synchronized boolean gerek(String kanal, long an) {
        if (simdi(kanal, an) != null) return false;
        Long d = denendi.get(kanal);
        if (d != null && an >= d && an - d < BEKLE) return false;
        denendi.put(kanal, an);
        return true;
    }

    /** Arka planda çağrılır. */
    static void getir(String kanal) {
        try {
            List<Program> l = coz(new String(Net.get("https://tvplus.com.tr/canli-tv/yayin-akisi/" + kanal), "UTF-8"));
            synchronized (Yayin.class) {
                if (!l.isEmpty()) akis.put(kanal, l);
            }
            android.util.Log.i("AnaEkran", "yayın akışı " + kanal + ": " + l.size());
        } catch (Exception e) {
            android.util.Log.w("AnaEkran", "yayın akışı alınamadı " + kanal + ": " + e.getMessage());
        }
    }
}
