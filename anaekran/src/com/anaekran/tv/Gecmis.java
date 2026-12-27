package com.anaekran.tv;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/**
 * "Devam et" sırası için yarım kalan içerikler (26 Ara). MediaListener uygulama başına yalnız son izleneni tutar;
 * yeni içerik başlayınca eskisi buraya taşınır. Yalnızca kutuda durur, hiçbir yere gönderilmez.
 */
final class Gecmis {
    static final String PREFS = "gecmis";
    static final int MAX = 10;

    private Gecmis() {}

    /** Son kayıt yeni içerikle ezilmeden önce çağrılır. newKey: başlayan içerik (listede varsa çıkarılır). */
    static synchronized void archive(Context ctx, String pkg, SharedPreferences p, String newKey) {
        try {
            SharedPreferences g = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            JSONArray old = new JSONArray(g.getString("liste", "[]")), out = new JSONArray();
            String key = p.getString("key", p.getString("title", null)), title = p.getString("title", null);
            String mid = p.getString("mediaId", null);
            boolean yt = MainActivity.YT.equals(pkg);
            String id = !yt ? mid : mid != null && mid.matches("[\\w-]{11}") ? mid : p.getString("id", null);
            long pos = p.getLong("pos", -1), dur = p.getLong("dur", 0);
            // Oynarken yeni içeriğe geçildiyse konum son bildirimden beri ilerlemiştir
            if (pos >= 0 && p.getBoolean("playing", false)) pos += Math.max(0, System.currentTimeMillis() - p.getLong("posTime", System.currentTimeMillis()));
            // Yalnızca gerçekten yarım kalan; YouTube kimliği henüz bulunamadıysa açılırken aranır
            boolean half = yarim(pkg, pos, dur);
            if (key != null && !gizli(ctx, pkg, key, p.getLong("time", 0)) && title != null && (id != null || yt) && half) {
                String art = null;
                File src = new File(ctx.getFilesDir(), MediaListener.artFor(pkg));
                if (p.getBoolean("hasArt", false) && src.exists()) {
                    art = "gecmis_" + Integer.toHexString((pkg + key).hashCode()) + ".jpg";
                    copy(src, new File(ctx.getFilesDir(), art));
                }
                out.put(new JSONObject().put("pkg", pkg).put("key", key).put("title", title).put("id", id)
                        .put("channel", p.getString("channel", null)).put("pos", pos).put("dur", dur)
                        .put("time", p.getLong("time", 0)).put("art", art));
            }
            for (int i = 0; i < old.length(); i++) {
                JSONObject o = old.getJSONObject(i);
                boolean same = pkg.equals(o.optString("pkg")) && (o.optString("key").equals(key) || o.optString("key").equals(newKey));
                if (!same && out.length() < MAX) out.put(o);
            }
            g.edit().putString("liste", out.toString()).apply();
            // Listeden düşenlerin kapağını sil
            String all = out.toString();
            File[] fs = ctx.getFilesDir().listFiles((d, n) -> n.startsWith("gecmis_"));
            if (fs != null) for (File f : fs) if (!all.contains(f.getName())) f.delete();
        } catch (Exception e) {
            android.util.Log.w("AnaEkran", "geçmiş yazılamadı: " + e);
        }
    }

    /** En az 1 dk (kısa videoda onda biri) izlenmiş, sonuna gelinmemiş. Prime süre göndermiyor; kaldığı yeri kendisi bilir. */
    static boolean yarim(String pkg, long pos, long dur) {
        if (dur <= 0) return !MainActivity.YT.equals(pkg);
        return pos >= Math.min(60_000, dur / 10) && pos < dur * 0.95;
    }

    /** "Listeden kaldır": kayıttan siler; uygulamanın son izleneniyse yeniden izlenene kadar gizler. İzleme geçmişine dokunmaz. */
    static synchronized void kaldir(Context ctx, String pkg, String key) {
        SharedPreferences g = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray out = new JSONArray();
        try {
            JSONArray old = new JSONArray(g.getString("liste", "[]"));
            for (int i = 0; i < old.length(); i++) {
                JSONObject o = old.getJSONObject(i);
                if (!pkg.equals(o.optString("pkg")) || !key.equals(o.optString("key"))) out.put(o);
                else if (!o.isNull("art")) new File(ctx.getFilesDir(), o.optString("art")).delete();
            }
        } catch (Exception e) {
            android.util.Log.w("AnaEkran", "geçmişten silinemedi: " + e);
        }
        // Kaldırılanların hepsi hatırlanır (en çok 40; en eskisi düşer)
        JSONArray giz = new JSONArray();
        try {
            JSONArray e = new JSONArray(g.getString("gizli", "[]"));
            for (int i = Math.max(0, e.length() - 39); i < e.length(); i++)
                if (!(pkg + "|" + key).equals(e.getJSONObject(i).optString("k"))) giz.put(e.getJSONObject(i));
            giz.put(new JSONObject().put("k", pkg + "|" + key).put("t", System.currentTimeMillis()));
        } catch (Exception e) {
            android.util.Log.w("AnaEkran", "gizli liste yazılamadı: " + e);
        }
        g.edit().putString("liste", out.toString()).putString("gizli", giz.toString()).apply();
    }

    /** Test sonrası: deneme kartlarını siler, verilen uygulamanın gizlenen kartlarını geri getirir. */
    static synchronized void denemeTemizle(Context ctx, String pkg) throws org.json.JSONException {
        SharedPreferences g = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray a = new JSONArray(g.getString("liste", "[]")), l = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!"Deneme".equals(a.getJSONObject(i).optString("channel"))) l.put(a.getJSONObject(i));
        JSONArray e = new JSONArray(g.getString("gizli", "[]")), z = new JSONArray();
        for (int i = 0; i < e.length(); i++) if (!e.getJSONObject(i).optString("k").startsWith(pkg + "|")) z.put(e.getJSONObject(i));
        g.edit().putString("liste", l.toString()).putString("gizli", z.toString()).commit();
        android.util.Log.i("AnaEkran", "deneme temizlendi: liste " + a.length() + "->" + l.length() + ", gizli " + e.length() + "->" + z.length());
    }

    /** Test: listeye deneme kartı ekler (gerçek kartlara dokunmadan silmeyi ve uzun başlığı denemek için). */
    static synchronized void denemeEkle(Context ctx, String title) throws org.json.JSONException {
        SharedPreferences g = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        JSONArray a = new JSONArray(g.getString("liste", "[]"));
        a.put(new JSONObject().put("pkg", MainActivity.YT).put("key", title).put("title", title).put("id", JSONObject.NULL)
                .put("channel", "Deneme").put("pos", 600_000).put("dur", 3_000_000).put("time", System.currentTimeMillis()));
        g.edit().putString("liste", a.toString()).apply();
    }

    static boolean gizli(Context ctx, String pkg, String key, long time) {
        try {
            JSONArray e = new JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("gizli", "[]"));
            for (int i = 0; i < e.length(); i++)
                if ((pkg + "|" + key).equals(e.getJSONObject(i).optString("k"))) return time <= e.getJSONObject(i).optLong("t");
        } catch (Exception e) {
            android.util.Log.w("AnaEkran", "gizli liste okunamadı: " + e);
        }
        return false;
    }

    /** Yarım kalanlar, en son izlenen önce. */
    static synchronized java.util.List<MainActivity.Watched> list(Context ctx) {
        java.util.List<MainActivity.Watched> out = new java.util.ArrayList<>();
        try {
            JSONArray a = new JSONArray(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("liste", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                MainActivity.Watched w = new MainActivity.Watched();
                w.pkg = o.getString("pkg");
                w.key = o.getString("key");
                w.title = o.getString("title");
                if (MainActivity.YT.equals(w.pkg)) w.id = o.isNull("id") ? null : o.optString("id", null);
                else w.gti = o.getString("id");
                w.channel = o.isNull("channel") ? null : o.optString("channel", null);
                w.pos = o.optLong("pos", -1);
                w.dur = o.optLong("dur", 0);
                w.time = w.artTime = o.optLong("time", 0);
                w.art = o.isNull("art") ? null : o.optString("art", null);
                w.hasArt = w.art != null && new File(ctx.getFilesDir(), w.art).exists();
                out.add(w);
            }
        } catch (Exception e) {
            android.util.Log.w("AnaEkran", "geçmiş okunamadı: " + e);
        }
        return out;
    }

    private static void copy(File a, File b) throws java.io.IOException {
        try (FileInputStream i = new FileInputStream(a); FileOutputStream o = new FileOutputStream(b)) {
            byte[] buf = new byte[16384];
            for (int n; (n = i.read(buf)) > 0; ) o.write(buf, 0, n);
        }
    }
}
