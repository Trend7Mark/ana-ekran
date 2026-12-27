package com.anaekran.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Ağ işleri: YouTube kanal beslemeleri ve kapak resimleri. Hepsi arka plan iş parçacığında çağrılır. */
final class Net {
    private Net() {}

    static final class Video {
        String id, title, channel;
        long published, views = -1;
        long at; // kaldığı yer (ms); 0: baştan ya da YouTube karar versin
        boolean isShort;

        String thumb() {
            return "https://i.ytimg.com/vi/" + id + "/hq720.jpg";
        }

        String thumbSmall() {
            return "https://i.ytimg.com/vi/" + id + "/mqdefault.jpg";
        }
    }

    static byte[] get(String url) throws Exception {
        return get(url, false);
    }

    /**
     * MGM (Meteoroloji Genel Müdürlüğü) verisi: mgm.gov.tr sitesinin kendi kullandığı adres.
     * Belgelenmiş bir arayüz değil; Origin/Referer olmadan cevap vermiyor.
     */
    static String mgm(String path) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://servis.mgm.gov.tr/web/" + path).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(10000);
        c.setRequestProperty("Origin", "https://www.mgm.gov.tr");
        c.setRequestProperty("Referer", "https://www.mgm.gov.tr/");
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AnaEkran/1.0");
        try {
            if (c.getResponseCode() != 200) throw new Exception("MGM HTTP " + c.getResponseCode());
            return new String(readLimited(c.getInputStream(), 2 * MB, 20_000), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    private static final int MB = 1024 * 1024;

    /**
     * Cevabı en fazla max bayt ve toplam ms süre içinde okur; aşılırsa hata.
     * (Tek tek okuma zaman aşımı, damla damla veri gönderen bir sunucuyu durdurmaz; dev bir cevap da belleği doldurmasın.)
     */
    private static byte[] readLimited(InputStream in, int max, long ms) throws Exception {
        long end = System.currentTimeMillis() + ms;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > max) throw new Exception("cevap çok büyük");
                if (System.currentTimeMillis() > end) throw new Exception("cevap çok yavaş");
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    /** MGM hadise kodunun Türkçe açıklaması. */
    /** MGM MeteoUyarı hadise türleri (meteouyari/hadise/*.svg adları). */
    static String alertText(String k) {
        switch (k) {
            case "rain": return "Yağmur";
            case "snow": return "Kar";
            case "wind": return "Rüzgâr";
            case "thunderstorm": return "Gök gürültülü sağanak";
            case "fog": return "Sis";
            case "ice": return "Buzlanma ve don";
            case "agricultural": return "Zirai don";
            case "avalanche": return "Çığ";
            case "snowmelt": return "Kar erimesi";
            case "dust": return "Toz taşınımı";
            case "hot": return "Aşırı sıcak";
            case "cold": return "Aşırı soğuk";
            default: return k;
        }
    }

    static String mgmText(String k) {
        if (k == null) return "";
        switch (k) {
            case "A": return "Açık";
            case "AB": return "Az bulutlu";
            case "PB": return "Parçalı bulutlu";
            case "CB": return "Çok bulutlu";
            case "HY": return "Hafif yağmurlu";
            case "Y": return "Yağmurlu";
            case "KY": return "Kuvvetli yağmurlu";
            case "KKY": return "Karla karışık yağmurlu";
            case "HKY": return "Hafif kar yağışlı";
            case "K": return "Kar yağışlı";
            case "YKY": return "Yoğun kar yağışlı";
            case "HSY": return "Hafif sağanak yağışlı";
            case "SY": return "Sağanak yağışlı";
            case "KSY": return "Kuvvetli sağanak";
            case "MSY": return "Mevzi sağanak";
            case "DY": return "Dolu";
            case "GSY": return "Gök gürültülü sağanak";
            case "KGSY": return "Kuvvetli gök gürültülü sağanak";
            case "SIS": return "Sisli";
            case "PUS": return "Puslu";
            case "DMN": return "Dumanlı";
            case "KF": return "Toz veya kum fırtınası";
            case "R": return "Rüzgârlı";
            case "GKR": case "KKR": return "Kuvvetli rüzgârlı";
            case "SCK": return "Sıcak";
            case "SGK": return "Soğuk";
            case "HHY": return "Yağışlı";
            default: return k;
        }
    }

    /** MGM hadise kodu → Open-Meteo (WMO) koduna yakın karşılık; ikon seçimi tek yerden yapılsın diye. */
    static int mgmToWmo(String k) {
        if (k == null) return 3;
        switch (k) {
            case "A": return 0;
            case "AB": case "PB": return 2;
            case "CB": case "SIS": case "PUS": case "DMN": case "R": case "GKR": case "KKR": case "KF": return 3;
            case "HY": case "Y": case "KY": case "HSY": case "SY": case "KSY": case "MSY": case "DY": case "HHY": return 61;
            case "KKY": case "HKY": case "K": case "YKY": return 71;
            case "GSY": case "KGSY": return 95;
            default: return 3;
        }
    }

    /** desktop=true: YouTube arama sayfası sonuçları yalnızca masaüstü tarayıcısına verdiği için. */
    static byte[] get(String url, boolean desktop) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(15000);
        if (desktop) {
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Safari/537.36");
            c.setRequestProperty("Accept-Language", "tr-TR,tr;q=0.9");
            c.setRequestProperty("Cookie", "CONSENT=YES+1; SOCS=CAI");
        } else {
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AnaEkran/1.0");
        }
        try {
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            return readLimited(c.getInputStream(), 6 * MB, 30_000);
        } finally {
            c.disconnect();
        }
    }

    /**
     * En fazla maxW genişlikte çözülmüş resim; hata olursa null.
     * Yükseklik de sınırlı (çok uzun bir afiş belleği doldurmasın); saydamlık gerekmediği için 16 bit (RGB_565): yarı bellek.
     */
    static Bitmap image(String url, int maxW) {
        try {
            return coz(get(url), maxW);
        } catch (Exception e) {
            return null;
        }
    }

    /** content: adresi (başka uygulamanın verdiği kapak) okunabiliyorsa oradan, değilse ağdan. */
    static Bitmap image(android.content.Context c, String url, int maxW) {
        if (!url.startsWith("content://")) return image(url, maxW);
        try {
            InputStream in = c.getContentResolver().openInputStream(android.net.Uri.parse(url));
            return in == null ? null : coz(readLimited(in, 6 * MB, 15_000), maxW);
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap coz(byte[] d, int maxW) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(d, 0, d.length, o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int maxH = maxW; // yatay kapak beklenir; dikey afiş de bu kareye sığdırılır
            int sample = 1;
            while (o.outWidth / (sample * 2) >= maxW || o.outHeight / sample > maxH * 2) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            o2.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(d, 0, d.length, o2);
        } catch (Exception e) {
            return null;
        }
    }

    /** Bir kanalın son videoları (Shorts hariç). */
    static List<Video> channelFeed(String channelId) throws Exception {
        String xml = new String(get("https://www.youtube.com/feeds/videos.xml?channel_id=" + channelId), StandardCharsets.UTF_8);
        List<Video> out = new ArrayList<>();
        XmlPullParser x = Xml.newPullParser();
        // Android'in ayrıştırıcısı varsayılan olarak ad alanlarını işler ve "yt:" önekini siler; önekli adlarla çalışıyoruz.
        x.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        x.setInput(new StringReader(xml));
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
        Video v = null;
        boolean inAuthor = false;
        String tag = null;
        for (int ev = x.next(); ev != XmlPullParser.END_DOCUMENT; ev = x.next()) {
            if (ev == XmlPullParser.START_TAG) {
                tag = x.getName();
                if ("entry".equals(tag)) {
                    v = new Video();
                } else if (v != null) {
                    if ("author".equals(tag)) inAuthor = true;
                    else if ("link".equals(tag)) {
                        String href = x.getAttributeValue(null, "href");
                        if (href != null && href.contains("/shorts/")) v.isShort = true;
                    } else if ("media:statistics".equals(tag)) {
                        try {
                            v.views = Long.parseLong(x.getAttributeValue(null, "views"));
                        } catch (Exception ignored) {}
                    }
                }
            } else if (ev == XmlPullParser.TEXT && v != null && tag != null) {
                String t = x.getText().trim();
                if (t.isEmpty()) continue;
                switch (tag) {
                    case "yt:videoId": v.id = t; break;
                    case "title": if (v.title == null) v.title = t; break;
                    case "name": if (inAuthor) v.channel = t; break;
                    case "published":
                        try { v.published = iso.parse(t).getTime(); } catch (Exception ignored) {}
                        break;
                    default: break;
                }
            } else if (ev == XmlPullParser.END_TAG) {
                String n = x.getName();
                if ("author".equals(n)) inAuthor = false;
                if ("entry".equals(n) && v != null) {
                    if (v.id != null && v.title != null && !v.isShort) out.add(v);
                    v = null;
                }
                tag = null;
            }
        }
        return out;
    }

    /** YouTube oynatma bilgisi video kimliği içermiyor; başlık (+ kanal, süre) ile arayıp kimliği bulur. Bulamazsa null. */
    static String findVideoId(String title, String channel, long durMs) {
        try {
            String q = java.net.URLEncoder.encode(title + (channel != null ? " " + channel : ""), "UTF-8");
            return YtBul.sec(new String(get("https://www.youtube.com/results?search_query=" + q, true), StandardCharsets.UTF_8), title, channel, durMs);
        } catch (Exception e) {
            android.util.Log.w("AnaEkran", "video aranamadı: " + e);
            return null;
        }
    }

    /** Prime Video içerik kimliği (amzn1.dv.gti…) → {başlık, afiş adresi}. Sitenin detay sayfasından; bulamazsa null. */
    static final Pattern GTI = Pattern.compile("amzn1\\.dv\\.gti\\.[\\w.-]{8,80}");

    static String[] primeInfo(String gti) {
        // Kimlik başka uygulamanın oturumundan geliyor: yalnızca beklenen biçimdeyse adrese konur
        if (gti == null || !GTI.matcher(gti).matches()) return null;
        try {
            String html = new String(get("https://www.primevideo.com/-/tr/detail/" + gti + "/", true), StandardCharsets.UTF_8);
            Matcher t = Pattern.compile("<title>([^<]+)</title>").matcher(html);
            String title = t.find() ? t.group(1).trim() : null;
            if (title != null) {
                title = title.replaceFirst("^Prime Video:\\s*", "").replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"");
                if (title.isEmpty() || title.equalsIgnoreCase("Prime Video")) title = null;
            }
            Matcher im = Pattern.compile("<meta property=\"og:image\" content=\"([^\"]+)\"").matcher(html);
            String img = im.find() ? im.group(1) : null;
            return title == null && img == null ? null : new String[]{title != null ? title : "Prime Video", img};
        } catch (Exception e) {
            return null;
        }
    }

    static final Pattern CHANNEL_ID = Pattern.compile("UC[\\w-]{22}");

    /** kanallar.txt: her satırda bir kanal kimliği (UC...). '#' sonrası açıklamadır. */
    static List<String> readChannels(File f, String defaults) {
        try {
            if (!f.exists()) {
                File dir = f.getParentFile();
                if (dir != null) dir.mkdirs();
                try (FileOutputStream o = new FileOutputStream(f)) {
                    o.write(defaults.getBytes(StandardCharsets.UTF_8));
                }
            }
            List<String> ids = new ArrayList<>();
            for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                String s = line.contains("#") ? line.substring(0, line.indexOf('#')) : line;
                Matcher m = CHANNEL_ID.matcher(s);
                if (m.find() && !ids.contains(m.group())) ids.add(m.group());
            }
            return ids;
        } catch (Exception e) {
            List<String> ids = new ArrayList<>();
            Matcher m = CHANNEL_ID.matcher(defaults);
            while (m.find()) ids.add(m.group());
            return ids;
        }
    }
}
