package com.anaekran.tv;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * YouTube'da en son ne oynatıldığını kaydeder.
 * Bildirimlerle ilgilenmez; yalnızca bildirim dinleyicisi olmak, oynatma oturumlarını (MediaSession)
 * okuma izni verdiği için bu sınıf var. Kayıt "yt" ayar dosyasına ve files/yt_last.jpg'ye yazılır.
 */
public class MediaListener extends NotificationListenerService {
    static final String PREFS = "yt";
    static final String ART_FILE = "yt_last.jpg";
    static final String PRIME = "com.amazon.amazonvideo.livingroom";
    /** "Son izlenen"i tutulan uygulamalar. YouTube eski kayıt adlarını korur. */
    static final java.util.Set<String> TRACKED = new java.util.HashSet<>(java.util.Arrays.asList(MainActivity.YT, PRIME));

    static String prefsFor(String pkg) {
        return MainActivity.YT.equals(pkg) ? PREFS : "media_" + pkg;
    }

    static String artFor(String pkg) {
        return MainActivity.YT.equals(pkg) ? ART_FILE : "last_" + pkg + ".jpg";
    }
    private static final long ID_RETRY_MS = 5 * 60 * 1000L;

    private MediaSessionManager msm;
    /** Her YouTube oturumu için ayrı geri çağrı: bir oturumun olayı yalnızca kendisini kaydeder. */
    private final Map<MediaSession.Token, Tracked> tracked = new HashMap<>();
    private final MediaSessionManager.OnActiveSessionsChangedListener sessions = this::onSessions;

    private final class Tracked extends MediaController.Callback {
        final MediaController c;

        Tracked(MediaController c) {
            this.c = c;
        }

        @Override
        public void onMetadataChanged(MediaMetadata m) {
            save(MediaListener.this, c);
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState s) {
            save(MediaListener.this, c);
        }

        @Override
        public void onSessionDestroyed() {
            save(MediaListener.this, c);
            c.unregisterCallback(this);
            tracked.remove(c.getSessionToken());
            durdu(c.getPackageName());
        }
    }

    @Override
    public void onListenerConnected() {
        NetWatch.start(this); // sistem bu servisi sürekli bağlı tuttuğu için izleyici açılışta da başlar
        try {
            msm = getSystemService(MediaSessionManager.class);
            ComponentName me = new ComponentName(this, MediaListener.class);
            for (String pkg : TRACKED) durdu(pkg); // önceki çalışmadan kalan "oynatılıyor" bilgisi
            msm.addOnActiveSessionsChangedListener(sessions, me);
            onSessions(msm.getActiveSessions(me));
        } catch (Exception e) {
            Log.w("AnaEkran", "oturumlar okunamadı: " + e);
        }
    }

    @Override
    public void onListenerDisconnected() {
        if (msm != null) msm.removeOnActiveSessionsChangedListener(sessions);
        for (Tracked t : tracked.values()) t.c.unregisterCallback(t);
        tracked.clear();
    }

    private void onSessions(List<MediaController> list) {
        if (list == null) return;
        Map<MediaSession.Token, MediaController> now = new HashMap<>();
        for (MediaController c : list) if (TRACKED.contains(c.getPackageName())) now.put(c.getSessionToken(), c);
        // Listeden düşen oturumları bırak
        for (MediaSession.Token tok : new java.util.ArrayList<>(tracked.keySet())) {
            if (!now.containsKey(tok)) {
                Tracked t = tracked.remove(tok);
                if (t != null) {
                    t.c.unregisterCallback(t);
                    durdu(t.c.getPackageName());
                }
            }
        }
        // Yenileri takip et; yalnızca yeni eklenen oturumu hemen kaydet (başka uygulamanın olayı eskisini ezmesin)
        for (Map.Entry<MediaSession.Token, MediaController> e : now.entrySet()) {
            if (tracked.containsKey(e.getKey())) continue;
            Tracked t = new Tracked(e.getValue());
            e.getValue().registerCallback(t);
            tracked.put(e.getKey(), t);
            save(this, e.getValue());
        }
    }

    /** Oturum kapandı: uygulama "durdu" bilgisini göndermeden kapanınca "şu an oynatılıyor" takılı kalmasın. */
    private void durdu(String pkg) {
        for (Tracked t : tracked.values()) if (pkg.equals(t.c.getPackageName())) return; // başka oturumu sürüyor
        SharedPreferences p = getSharedPreferences(prefsFor(pkg), MODE_PRIVATE);
        if (p.getBoolean("playing", false)) p.edit().putBoolean("playing", false).apply();
    }

    static void save(Context ctx, MediaController c) {
        MediaMetadata m = c.getMetadata();
        if (m == null) return;
        String pkg = c.getPackageName();
        boolean yt = MainActivity.YT.equals(pkg);
        String title = m.getString(MediaMetadata.METADATA_KEY_TITLE);
        if (title == null || title.isEmpty()) title = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String mediaId = m.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
        String channel = null;
        String key;
        if (yt) {
            if (title == null || title.isEmpty()) return;
            key = title;
            channel = m.getString(MediaMetadata.METADATA_KEY_ARTIST);
            if (channel == null) channel = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        } else {
            // Prime Video gerçek başlık göndermiyor (yalnızca "PrimeVideo"), içerik kimliği (gti) gönderiyor:
            // kimlik anahtar olur, başlık ve kapak Prime Video sitesinden bir kez çekilir.
            if (mediaId == null || mediaId.isEmpty()) return;
            key = mediaId;
            title = null;
        }
        long dur = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        PlaybackState st = c.getPlaybackState();
        long pos = -1;
        boolean playing = false;
        if (st != null && st.getState() != PlaybackState.STATE_ERROR && st.getState() != PlaybackState.STATE_NONE) {
            pos = st.getPosition();
            playing = st.getState() == PlaybackState.STATE_PLAYING;
            if (playing && st.getLastPositionUpdateTime() > 0)
                pos += (long) ((SystemClock.elapsedRealtime() - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
        }

        SharedPreferences p = ctx.getSharedPreferences(prefsFor(pkg), MODE_PRIVATE);
        boolean newTitle = !key.equals(p.getString("key", p.getString("title", null)));
        boolean stateChanged = playing != p.getBoolean("playing", false);
        long nowMs = System.currentTimeMillis();
        if (newTitle) Gecmis.archive(ctx, pkg, p, key); // yarım kalan "Devam et" için saklansın
        SharedPreferences.Editor e = p.edit()
                .putString("key", key)
                .putString("mediaId", mediaId)
                .putBoolean("playing", playing);
        // YouTube kapanırken aynı video için süresi/konumu 0 olan bir bilgi daha gönderiyor:
        // aynı videoda geçerli değerleri sıfırla ezme.
        if (channel != null || newTitle) e.putString("channel", channel);
        if (dur > 0 || newTitle) e.putLong("dur", dur);
        // "Son izlenen · X önce": yalnızca gerçekten oynatılırken ya da yeni videoda/durum değişiminde güncellenir
        if (playing || newTitle || stateChanged) e.putLong("time", nowMs);
        if (pos > 0 || (pos == 0 && newTitle)) e.putLong("pos", pos).putLong("posTime", nowMs);
        else if (newTitle) e.remove("pos").remove("posTime");
        if (newTitle) e.remove("id").remove("idFor").remove("idTry");
        if (yt) e.putString("title", title);
        else if (newTitle) e.remove("title").putBoolean("hasArt", false);

        Bitmap art = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        if (yt && (newTitle || !p.getBoolean("hasArt", false))) {
            boolean ok = art != null && writeArt(ctx, art, artFor(pkg));
            e.putBoolean("hasArt", ok);
            if (ok) e.putLong("artTime", nowMs);
        }
        e.apply();
        if (newTitle && yt && (mediaId == null || !mediaId.matches("[\\w-]{11}"))) resolveIdAsync(ctx);
        if (!yt && (newTitle || p.getString("title", null) == null)) resolvePrimeAsync(ctx, pkg, mediaId);
        if (newTitle) Log.i("AnaEkran", "son izlenen [" + pkg + "]: " + title + " | " + channel + " | id=" + mediaId
                + " | süre=" + dur + " | kapak=" + (art != null));
    }

    /**
     * Kayıtlı son izlenenin video kimliğini arka planda aramayla bulur.
     * Başarılı olunca o başlık için bir daha aramaz; başarısızsa (ör. internet yok) 5 dk sonra yeniden dener.
     */
    static void resolveIdAsync(Context ctx) {
        Context app = ctx.getApplicationContext();
        SharedPreferences p = app.getSharedPreferences(PREFS, MODE_PRIVATE);
        String title = p.getString("title", null);
        if (title == null || title.equals(p.getString("idFor", null))) return;
        if (System.currentTimeMillis() - p.getLong("idTry", 0) < ID_RETRY_MS) return;
        p.edit().putLong("idTry", System.currentTimeMillis()).apply();
        String channel = p.getString("channel", null);
        new Thread(() -> {
            String id = Net.findVideoId(title, channel, p.getLong("dur", 0));
            Log.i("AnaEkran", "kimlik arandı: " + title + " -> " + id);
            if (id != null && title.equals(p.getString("title", null)))
                p.edit().putString("id", id).putString("idFor", title).apply();
        }, "yt-kimlik").start();
    }

    /** Prime Video: içerik kimliğinden (gti) başlık ve afişi sitesinden çeker; aynı kimlik için 5 dk içinde tekrar denemez. */
    static void resolvePrimeAsync(Context ctx, String pkg, String gti) {
        Context app = ctx.getApplicationContext();
        SharedPreferences p = app.getSharedPreferences(prefsFor(pkg), MODE_PRIVATE);
        if (gti.equals(p.getString("infoFor", null)) && System.currentTimeMillis() - p.getLong("infoTry", 0) < ID_RETRY_MS) return;
        p.edit().putString("infoFor", gti).putLong("infoTry", System.currentTimeMillis()).apply();
        new Thread(() -> {
            String[] info = Net.primeInfo(gti);
            Log.i("AnaEkran", "Prime içerik: " + gti + " -> " + (info != null ? info[0] : null));
            if (info == null || !gti.equals(p.getString("key", null))) return;
            SharedPreferences.Editor e = p.edit().putString("title", info[0]);
            if (info[1] != null) {
                Bitmap b = Net.image(info[1], 960);
                if (b != null && writeArt(app, b, artFor(pkg))) e.putBoolean("hasArt", true).putLong("artTime", System.currentTimeMillis());
            }
            e.apply();
        }, "prime-bilgi").start();
    }

    /** Önce geçici dosyaya yazar, sonra adını değiştirir: okuyan taraf yarım dosya görmez. */
    private static boolean writeArt(Context ctx, Bitmap b, String name) {
        Bitmap s = b;
        try {
            if (b.getWidth() > 960) s = Bitmap.createScaledBitmap(b, 960, Math.round(960f * b.getHeight() / b.getWidth()), true);
            File tmp = new File(ctx.getFilesDir(), name + ".tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                s.compress(Bitmap.CompressFormat.JPEG, 88, o);
            }
            return tmp.renameTo(new File(ctx.getFilesDir(), name));
        } catch (Exception ex) {
            return false;
        } finally {
            if (s != b) s.recycle();
        }
    }
}
