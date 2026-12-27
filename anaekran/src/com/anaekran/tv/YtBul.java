package com.anaekran.tv;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * YouTube arama sayfasından izlenen videoyu seçer. YouTube uygulaması başlığı kısaltıp kelime sırasını değiştirebiliyor
 * ("Zalim - (30. Yıl Senfonik)" / "Levent Yüksel - Zalim (30. Yıl Senfonik) - …"), bu yüzden kelimeler + süre karşılaştırılır.
 * Emin olunamazsa null: yanlış videoyu açmaktansa arama sonucunu göstermek daha iyi. Android'e bağlı değil (bilgisayarda denenebilir).
 */
final class YtBul {
    private YtBul() {}

    static final Pattern BASLIK = Pattern.compile("\"title\":\\{\"runs\":\\[\\{\"text\":\"((?:[^\"\\\\]|\\\\.)*)\"");
    static final Pattern KANAL = Pattern.compile("\"ownerText\":\\{\"runs\":\\[\\{\"text\":\"((?:[^\"\\\\]|\\\\.)*)\"");
    static final Pattern SURE = Pattern.compile("\"lengthText\":\\{.{0,300}?\"simpleText\":\"([\\d:.]+)\"");

    /** durMs: oynatıcının bildirdiği süre, bilinmiyorsa 0. */
    static String sec(String html, String title, String channel, long durMs) {
        String[] parca = html.split("\"videoRenderer\":\\{\"videoId\":\"");
        Set<String> want = kelimeler(title);
        if (want.isEmpty()) return null;
        String best = null;
        double bestPuan = 0;
        for (int i = 1; i < parca.length && i <= 20; i++) {
            String p = parca[i];
            if (p.length() < 12) continue;
            String t = bul(BASLIK, p), kanal = bul(KANAL, p);
            if (t == null) continue;
            Set<String> got = kelimeler(t + " " + (kanal != null ? kanal : ""));
            int var = 0;
            for (String w : want) if (got.contains(w)) var++;
            double oran = var / (double) want.size();
            boolean ayni = t.equalsIgnoreCase(title);
            boolean kanalAyni = channel != null && kanal != null && kelimeler(kanal).equals(kelimeler(channel));
            long len = saniye(bul(SURE, p));
            boolean sureVar = durMs > 0 && len > 0, sureTutar = sureVar && Math.abs(durMs / 1000.0 - len) <= 3;
            boolean kabul = sureTutar ? oran >= 0.6 : ayni && (kanalAyni || !sureVar) || !sureVar && oran == 1 && kanalAyni;
            if (!kabul) continue;
            double puan = oran + (sureTutar ? 2 : 0) + (ayni ? 1 : 0) + (kanalAyni ? 0.5 : 0);
            if (puan > bestPuan) {
                bestPuan = puan;
                best = p.substring(0, 11);
            }
        }
        return best;
    }

    private static String bul(Pattern p, String s) {
        Matcher m = p.matcher(s.length() > 12000 ? s.substring(0, 12000) : s);
        return m.find() ? m.group(1).replace("\\u0026", "&").replace("\\\"", "\"").replace("\\/", "/") : null;
    }

    static long saniye(String s) {
        if (s == null) return 0;
        long n = 0;
        for (String x : s.split("[:.]")) n = n * 60 + Long.parseLong(x);
        return n;
    }

    static Set<String> kelimeler(String s) {
        Set<String> out = new HashSet<>();
        for (String w : s.toLowerCase(new Locale("tr", "TR")).split("[^\\p{L}\\p{N}]+")) if (!w.isEmpty()) out.add(w);
        return out;
    }
}
