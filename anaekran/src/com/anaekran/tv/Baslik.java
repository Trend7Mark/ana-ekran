package com.anaekran.tv;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Uzun YouTube adlarını yalnızca EKRANDA kısaltır (27 Ara onayı). Kayıt, arama ve eşleştirme hep asıl adla yapılır. */
final class Baslik {
    private static final String EK = "(?:yüksek (?:görüntü )?kalite(?:si|de)?|(?:full|ultra) ?hd|u?hd|[48]k|(?:720|1080|1440|2160)p|(?:50|60) ?fps|tek parça|full (?:bölüm|izle)|izle)";
    /** Parçanın tamamı bu eklerden oluşuyorsa atılır; içinde başka söz varsa dokunulmaz. */
    private static final Pattern YALNIZ_EK = Pattern.compile("[(\\[]?" + EK + "(?:[\\s,·/-]+" + EK + ")*[)\\]]?");
    private static final Pattern SON_PARANTEZ = Pattern.compile("\\s*[(\\[]" + EK + "(?:[\\s,·/-]+" + EK + ")*[)\\]]\\s*$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private Baslik() {}

    private static List<String> parcalar(String ad) {
        List<String> l = new ArrayList<>();
        for (String s : ad.split("\\s*[|｜]\\s*")) {
            s = SON_PARANTEZ.matcher(s).replaceAll("").trim();
            if (!s.isEmpty() && !YALNIZ_EK.matcher(s.toLowerCase(new java.util.Locale("tr"))).matches()) l.add(s);
        }
        return l;
    }

    /** Tek satırlık yerler (kart altı, menü). */
    static String kisa(String ad) {
        if (ad == null) return null;
        List<String> l = parcalar(ad);
        return l.isEmpty() ? ad : String.join(" | ", l);
    }

    /** Büyük başlık: "Dizi | 36. Bölüm" ise bölüm alt satıra iner, çizgi kalkar. */
    static String buyuk(String ad) {
        if (ad == null) return null;
        List<String> l = parcalar(ad);
        if (l.size() == 2 && l.get(0).length() <= 26 && l.get(1).length() <= 26 && l.get(1).toLowerCase(new java.util.Locale("tr")).contains("bölüm"))
            return l.get(0) + "\n" + l.get(1);
        return kisa(ad);
    }
}
