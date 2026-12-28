package com.anaekran.tv;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    static final Locale TR = new Locale("tr", "TR");
    static final String SETTINGS_ID = "#settings";
    static final String YT = "com.google.android.youtube.tv";
    /** Kumanda tuşu kilitli bir uygulamayı açmak istedi: önce PIN sorulur (Kumanda.open). */
    static final String EXTRA_GATE = "com.anaekran.tv.GATE";
    /** Boştayken RAM boşaltıldıktan sonra ekran koruyucuyu yeniden aç (Uyku.onIdle). */
    static final String EXTRA_SAVER = "com.anaekran.tv.SAVER";
    static final String STOCK_HOME_PKG = "com.google.android.apps.tv.launcherx";

    /** Kutuda seçili ana ekran: "Tam ekran + rıhtım" (RihtimActivity) etkinse o, değilse klasik ekran. */
    static boolean isRihtim(Context c) {
        return homeClass(c) == RihtimActivity.class;
    }

    /** Ana ekran düzenini değiştirir. Aynı pakette tek HOME açık kalsın diye diğeri kapatılır (Android 14 tercihi böyle değişiyor). */
    static void setRihtim(Context c, boolean on) {
        PackageManager pm = c.getPackageManager();
        EskiEv.durum(c, EskiEv.class, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT); // eski ana ekrandan dönüldü
        // Önce açılacak olanı aç, sonra diğerini kapat: arada hiç ana ekransız an kalmasın
        if (on) {
            pm.setComponentEnabledSetting(new android.content.ComponentName(c, RihtimActivity.class),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(new android.content.ComponentName(c, MainActivity.class),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        } else {
            pm.setComponentEnabledSetting(new android.content.ComponentName(c, MainActivity.class),
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
            pm.setComponentEnabledSetting(new android.content.ComponentName(c, RihtimActivity.class),
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
        }
    }

    static Class<? extends MainActivity> homeClass(Context c) {
        try {
            int st = c.getPackageManager().getComponentEnabledSetting(new android.content.ComponentName(c, RihtimActivity.class));
            if (st == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) return RihtimActivity.class;
        } catch (Exception ignored) {}
        return MainActivity.class;
    }
    // Ad ve şehir artık Ayar'da (ayarlar sayfasından değişir); MGM istasyonları Cities tablosunda.
    static final int W = ViewGroup.LayoutParams.WRAP_CONTENT, M = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int BG = 0xFF09090C;

    /** Şeritteki sabit sıra. Listede olmayanlar alfabetik olarak arkaya, Play Store en sona gelir. */
    static final String[] ORDER = {
            YT, "com.netflix.ninja", "com.turkcell.ott", "com.ttnet.tivibutv",
            "com.dsmart.go.android", "com.amazon.amazonvideo.livingroom", "com.ottplay.ottplay",
            "com.trt.tabii.android", "com.spotify.tv.android"};

    static final Map<String, Integer> BRAND = new HashMap<>();
    static {
        BRAND.put(YT, 0xFFD32020);
        BRAND.put("com.netflix.ninja", 0xFFD60A14);
        BRAND.put("com.turkcell.ott", 0xFF3445A0);
        BRAND.put("com.ttnet.tivibutv", 0xFF1167D6);
        BRAND.put("com.dsmart.go.android", 0xFFE8720C);
        BRAND.put("com.amazon.amazonvideo.livingroom", 0xFF1A8FE8);
        BRAND.put("com.ottplay.ottplay", 0xFFC9A000);
        BRAND.put("com.trt.tabii.android", 0xFF7B3FE4);
        BRAND.put("com.spotify.tv.android", 0xFF1DB954);
        BRAND.put("com.android.vending", 0xFFD99A1E);
    }

    static final class App {
        String pkg, label;
        Drawable icon, banner;
        int iconType;
        int color;
        Intent launch;
    }

    final Handler h = new Handler(Looper.getMainLooper());
    final ExecutorService io = Executors.newFixedThreadPool(2);
    boolean resumed;

    /** Arka plan işi; ekran kapandıysa ya da havuz kapatıldıysa sessizce atlanır (çökme olmasın). */
    void bg(Runnable r) {
        bg(io, r);
    }

    void bg(ExecutorService ex, Runnable r) {
        if (isDestroyed() || ex.isShutdown()) return;
        try {
            ex.execute(r);
        } catch (java.util.concurrent.RejectedExecutionException ignored) {}
    }

    /** Ana iş parçacığında çalıştırır; ekran kapandıysa çalıştırmaz. */
    void ui(Runnable r) {
        runOnUiThread(() -> {
            if (!isDestroyed()) r.run();
        });
    }
    final Map<String, Bitmap> images = new LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) {
            return size() > 12;
        }
    };
    float s = 1f;
    /** Yeniden kurulumda kullanılacak ölçek (pencerenin gerçek boyutundan); 0: ekran ölçülerinden hesapla. */
    static float nextScale;
    SharedPreferences prefs;
    Tema T = Tema.of(null, Tema.GECE);

    FrameLayout main, overlay;
    HeroBg bg;
    GradText title;
    TextView greet, subtitle, timeTv, dateTv, weatherTv, sectionCount, hintName, hintAction;
    LinearLayout okBtn, infoBtn, tumuBtn, row, hint;
    Icons.IconView weatherIcon;
    HorizontalScrollView scroller;
    final List<View> quickPills = new ArrayList<>();

    // İçerik paneli
    LinearLayout panel, pMain, pSecond;
    FrameLayout thumbFrame;
    ImageView thumb, sThumb;
    TextView badge, pill, pTitle, metaLeft, metaRight, otherLabel, sTitle, sSub;
    Icons.IconView playIcon;
    LinearLayout.LayoutParams thumbLp;
    String[] mainChannel; // kanal uygulamasında büyük karttaki kanal
    ProgressLine pProg;

    // 3 günlük tahmin
    LinearLayout clockPill, forecastBox;
    String[] fcDays, fcText;
    String fcSource = "";
    int[] fcCodes, fcRain;
    long[] fcMax, fcMin;

    // Ekran koruyucu: sistem koruyucusu (AnaDream) çalışıyorsa o açılır; değilse ana ekran öndeyken bu
    long lastInput = System.currentTimeMillis();
    FrameLayout saverRoot;
    SaverView saver;
    TextView avatar, warnText;
    LinearLayout helloPill, warnPill;
    Icons.IconView warnIcon;
    /** Geçerli uyarı: seviye (1 sarı, 2 turuncu, 3 kırmızı; 0 yok), türler, gün. */
    int warnLevel;
    String warnWhat = "", warnDay = "";
    String weatherCity;

    List<App> apps = new ArrayList<>();
    final List<Card> cards = new ArrayList<>();
    App selected;
    int accent = 0xFFB00010;
    ValueAnimator colorAnim, glowAnim;
    String appsSig = "";
    int weatherCode = -1;

    List<Net.Video> videos = new ArrayList<>();

    int px(float v) {
        return Math.round(v * s);
    }

    static Typeface tf(int weight) {
        return Typeface.create(Typeface.SANS_SERIF, weight, false);
    }

    static int withA(int c, int a) {
        return (c & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
    }

    static int lighten(int c, float f) {
        int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
        return Color.argb(Color.alpha(c), (int) (r + (255 - r) * f), (int) (g + (255 - g) * f), (int) (b + (255 - b) * f));
    }

    static int darken(int c, float f) {
        return Color.argb(Color.alpha(c), (int) (Color.red(c) * (1 - f)), (int) (Color.green(c) * (1 - f)), (int) (Color.blue(c) * (1 - f)));
    }

    static int mix(int a, int b, float f) {
        return Color.argb((int) (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * f),
                (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * f),
                (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * f),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f));
    }

    static String ago(long t) {
        long m = (System.currentTimeMillis() - t) / 60000;
        if (m < 1) return "az önce";
        if (m < 60) return m + " dk önce";
        long hr = m / 60;
        if (hr < 24) return hr + " saat önce";
        long d = hr / 24;
        if (d < 7) return d + " gün önce";
        if (d < 30) return (d / 7) + " hafta önce";
        return (d / 30) + " ay önce";
    }

    // ---------------------------------------------------------------- yaşam döngüsü

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ayar.hazirla(this);
        prefs = getSharedPreferences("anaekran", MODE_PRIVATE);
        live = new java.lang.ref.WeakReference<>(this);
        NetWatch.start(this);
        Ayar.applySystem(this); // sistem ekran koruyucusu ayarlarla uyumlu olsun (izin varsa)
        DisplayMetrics dm = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        s = Math.max(dm.widthPixels, dm.heightPixels) / 1920f;
        if (nextScale > 0) { // ekran boyutu değiştiği için yeniden kuruluyor: gerçek pencere boyutundan gelen ölçek
            s = nextScale;
            nextScale = 0;
        }
        T = Tema.of(this);

        FrameLayout root = new FrameLayout(this);
        root.setClipChildren(false);
        root.setBackgroundColor(T.shade);
        bg = new HeroBg(this);
        root.addView(bg, new FrameLayout.LayoutParams(M, M));
        main = new FrameLayout(this);
        main.setClipChildren(false);
        root.addView(main, new FrameLayout.LayoutParams(M, M));
        buildTop(main);
        buildHero(main);
        buildPanel(main);
        buildApps(main);
        buildQuick(main);
        overlay = new FrameLayout(this);
        overlay.setVisibility(View.GONE);
        root.addView(overlay, new FrameLayout.LayoutParams(M, M));
        buildSaver(root);
        setContentView(root);
        // Kutu TV kapalıyken açılırsa ekran 720p görünür, TV açılınca 1080p olur: arayüz sol üstte küçük kalıyordu
        // (11 Kas 2026, birinci kutu). Pencerenin gerçek boyutu hesaplanan ölçekle uyuşmuyorsa ekran yeniden kurulur.
        root.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
            int big = Math.max(r - l, bt - t);
            if (big <= 0) return;
            float real = big / 1920f;
            if (Math.abs(real - s) / s > 0.03f && !isFinishing() && !isDestroyed()) {
                nextScale = real;
                h.post(this::recreate);
            }
        });
        hideBars();

        reloadApps();

        IntentFilter time = new IntentFilter();
        time.addAction(Intent.ACTION_TIME_TICK);
        time.addAction(Intent.ACTION_TIME_CHANGED);
        time.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        register(timeReceiver, time);
        IntentFilter pk = new IntentFilter();
        pk.addAction(Intent.ACTION_PACKAGE_ADDED);
        pk.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pk.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pk.addDataScheme("package");
        register(packageReceiver, pk);

        h.post(weatherLoop);
        if (!handleGate(getIntent())) maybeBootApp();
    }

    /** Kumandadan kilitli uygulama istendi: PIN doğruysa açılır. */
    boolean handleGate(Intent i) {
        String pkg = i != null ? i.getStringExtra(EXTRA_GATE) : null;
        if (pkg == null) return false;
        i.removeExtra(EXTRA_GATE);
        h.post(() -> Kilit.ask(this, Kumanda.label(this, pkg) + " kilitli", () -> Kumanda.open(this, pkg), null));
        return true;
    }

    /**
     * Ayarlar › Ana ekran › "Kutu açılınca başlat": her açılışta bir kez seçilen uygulama açılır.
     * Açılış, Android'in açılış sayacıyla (BOOT_COUNT) ayırt edilir: ana ekran sonradan yeniden kurulsa da tekrar açmaz.
     */
    void maybeBootApp() {
        int boot = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, -1);
        if (boot < 0 || prefs.getInt("bootSeen", -1) == boot) return;
        prefs.edit().putInt("bootSeen", boot).apply();
        String pkg = Ayar.p(this).getString("bootApp", "");
        // Açılıştan uzun süre sonra (ör. güncelleme sonrası ilk kurulum) açma
        if (pkg.isEmpty() || android.os.SystemClock.elapsedRealtime() > 10 * 60_000L || !Kumanda.installed(this, pkg)) return;
        h.postDelayed(() -> {
            if (!resumed) return; // kullanıcı bu arada başka bir şey açtı
            if (Kilit.needs(this, pkg)) Kilit.ask(this, Kumanda.label(this, pkg) + " kilitli", () -> Kumanda.open(this, pkg), null);
            else Kumanda.open(this, pkg);
        }, 1500);
    }

    /** Görünüm ayarları: üstteki düğmeler ve bağlantı durumu gizlenebilir. */
    void applyLook() {
        helloPill.setVisibility(Ayar.on(this, "greet") ? View.VISIBLE : View.GONE);
        netBox.setVisibility(Ayar.on(this, "net") ? View.VISIBLE : View.GONE);
    }

    void register(BroadcastReceiver r, IntentFilter f) {
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(r, f, Context.RECEIVER_EXPORTED);
        else registerReceiver(r, f);
    }

    void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Ayar.yeni(this)) { // yeni kurulum: önce ad ve şehir sorulur
            ilkBekliyor = true;
            startActivity(new Intent(this, IlkAcilis.class));
            return;
        }
        if (ilkBekliyor) {
            ilkBekliyor = false;
            recreate();
            return;
        }
        if (Tema.selected(this) != T.id) { // ayarlardan tema değişti: ekranı yeni renklerle yeniden kur
            recreate();
            return;
        }
        resumed = true;
        hideBars();
        applyLook();
        updateClock();
        reloadApps();
        if (selected != null) updatePanel(selected);
        if (weatherCity != null && !weatherCity.equals(Ayar.city(this))) { // ayarlardan şehir değişti
            weatherCity = null;
            weatherCode = -1;
            fcDays = null;
            weatherTv.setText("--° · " + Ayar.city(this));
            applyWarning(0, "", "");
            fetchWeather();
        }
        applyWarning(warnLevel, warnWhat, warnDay); // "Hava uyarıları" ayarı değişmiş olabilir
        lastInput = System.currentTimeMillis();
        h.removeCallbacks(saverLoop);
        h.postDelayed(saverLoop, 30_000);
        getSharedPreferences(MediaListener.PREFS, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(watchedListener);
        getSharedPreferences(MediaListener.prefsFor(MediaListener.PRIME), MODE_PRIVATE).registerOnSharedPreferenceChangeListener(watchedListener);
        getSharedPreferences(NetWatch.PREFS, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(netListener);
        updateNetStatus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        endMove(false);
        h.removeCallbacks(saverLoop);
        hideSaver();
        showForecast(false);
        getSharedPreferences(MediaListener.PREFS, MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(watchedListener);
        getSharedPreferences(MediaListener.prefsFor(MediaListener.PRIME), MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(watchedListener);
        getSharedPreferences(NetWatch.PREFS, MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(netListener);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        io.shutdownNow();
        if (live.get() == this) live.clear();
        if (colorAnim != null) colorAnim.cancel();
        if (glowAnim != null) glowAnim.cancel();
        for (Card c : cards) if (c.an != null) c.an.cancel();
        try { unregisterReceiver(timeReceiver); } catch (Exception ignored) {}
        try { unregisterReceiver(packageReceiver); } catch (Exception ignored) {}
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Ana ekrandayken Home'a basılırsa: ekran koruyucuyu ve açık listeyi kapat, en son açılan uygulamaya dön.
        hideSaver();
        hideOverlay();
        // Test komutları artık intent ekstralarıyla gelmiyor: MainActivity dışa açık (HOME), her uygulama gönderebilirdi.
        // Yalnızca adb'nin sahip olduğu DUMP izniyle korunan ExportReceiver → runTest().
        App last = find(prefs.getString("last", null));
        focusApp(last != null ? last : selected);
        handleGate(intent);
        if (intent.getBooleanExtra(EXTRA_SAVER, false)) { // boştayken RAM boşaltıldı: koruyucuya geri dön
            intent.removeExtra(EXTRA_SAVER);
            h.postDelayed(() -> { if (resumed) showSaver(Ayar.style(this)); }, 600);
        }
    }

    /** Çalışan ana ekran (ExportReceiver'ın test komutları için). */
    static java.lang.ref.WeakReference<MainActivity> live = new java.lang.ref.WeakReference<>(null);

    /** adb test komutları (ExportReceiver üzerinden, ana iş parçacığında). */
    void runTest(Bundle x) {
        if (x.containsKey("net_test")) NetWatch.test(this, x.getString("net_test"));
        else if (x.getBoolean("ram_test")) Temizle.run(this, null);
        else if (x.containsKey("warn_test")) applyWarning(x.getInt("warn_test"), "Kar, Çığ", "bugün");
        else if (x.containsKey("settings_test"))
            startActivity(new Intent(this, SettingsActivity.class).putExtra("cat", x.getInt("settings_test")));
        else if (x.getBoolean("saver_test")) showSaver(x.getInt("saver_style", Ayar.style(this)));
    }

    @Override
    public void onBackPressed() {
        if (overlay.getVisibility() == View.VISIBLE) hideOverlay();
        // Aksi halde ana ekranda geri tuşu bir şey yapmaz.
    }

    final BroadcastReceiver timeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            updateClock();
            updateNetStatus(); // "İnternet yok · 3 dk'dır" süresi ilerlesin
            // "x dk önce" tazelensin; başka uygulama öndeyken boşuna çizme ve indirme yapma
            if (resumed && selected != null && YT.equals(selected.pkg)) updatePanel(selected);
        }
    };

    final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            hideOverlay(); // açık "Tümü" listesi eski kalmasın
            if (i.getData() != null) LogoTiles.forget(i.getData().getSchemeSpecificPart()); // güncellenen uygulamanın afişi yenilensin
            reloadApps();
        }
    };


    /** Tekrar denemeler tek bir Runnable: önce eskisi silinir, çevrimdışıyken denemeler birikmez. */
    final Runnable weatherRetry = () -> fetchWeather();

    final Runnable weatherLoop = new Runnable() {
        @Override
        public void run() {
            fetchWeather();
            h.postDelayed(this, 30 * 60 * 1000L);
        }
    };

    // ---------------------------------------------------------------- arayüz yardımcıları

    TextView tv(String t, float size, int color, int weight) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        v.setTextColor(T.text(color));
        v.setTypeface(tf(weight));
        v.setIncludeFontPadding(false);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    /** Renkler koyu tema için yazıldı; tema hepsini burada (ve tv/iv'de) kendine çevirir. */
    GradientDrawable rr(int fill, int stroke, float strokeW, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(T.c(fill));
        g.setCornerRadius(radius);
        if (stroke != 0) g.setStroke(Math.max(1, px(strokeW)), T.stroke(stroke));
        return g;
    }

    /** Temadan geçmeyen sabit renkli zemin. */
    GradientDrawable solid(int fill, int stroke, float strokeW, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (stroke != 0) g.setStroke(Math.max(1, px(strokeW)), stroke);
        return g;
    }

    Icons.IconView iv(int type, int color) {
        return new Icons.IconView(this, type, T.text(color));
    }

    LinearLayout hbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout vbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout.LayoutParams ll(int w, int hgt, int ml, int mr) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, hgt);
        p.leftMargin = ml;
        p.rightMargin = mr;
        p.gravity = Gravity.CENTER_VERTICAL;
        return p;
    }

    LinearLayout.LayoutParams lt(int w, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, W);
        p.topMargin = top;
        return p;
    }

    FrameLayout.LayoutParams fl(int w, int hgt, int x, int y) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, hgt, Gravity.TOP | Gravity.START);
        p.leftMargin = x;
        p.topMargin = y;
        return p;
    }

    void focusable(View v, Drawable normal, Drawable focused, float scale, Runnable click) {
        v.setFocusable(true);
        v.setClickable(true);
        v.setBackground(normal);
        v.setOnFocusChangeListener((x, f) -> {
            x.setBackground(f ? focused : normal);
            x.animate().scaleX(f ? scale : 1f).scaleY(f ? scale : 1f).setDuration(150).start();
        });
        v.setOnClickListener(x -> click.run());
    }

    TextView keycap(String t, float size) {
        TextView k = tv(t, size, 0xFFB4B4BC, 700);
        k.setGravity(Gravity.CENTER);
        k.setPadding(px(9), px(4), px(9), px(4));
        k.setBackground(rr(0x0DFFFFFF, 0x40FFFFFF, 1.5f, px(7)));
        return k;
    }

    void roundClip(View v, float radius) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        v.setClipToOutline(true);
    }

    int id(View v) {
        if (v.getId() == View.NO_ID) v.setId(View.generateViewId());
        return v.getId();
    }

    // ---------------------------------------------------------------- arayüz kurulumu

    void buildTop(FrameLayout root) {
        LinearLayout clock = hbox();
        clock.setBackground(rr(0x0FFFFFFF, 0x1CFFFFFF, 2, px(32)));
        clock.setPadding(px(28), 0, px(28), 0);
        timeTv = tv("", 40, 0xFFFFFFFF, 700);
        clock.addView(timeTv, ll(W, W, 0, 0));
        dateTv = tv("", 24, 0xFFB9B9C2, 500);
        clock.addView(dateTv, ll(W, W, px(18), 0));
        View div = new View(this);
        div.setBackgroundColor(T.c(0x26FFFFFF));
        clock.addView(div, ll(px(2), px(30), px(22), px(22)));
        weatherIcon = iv(Icons.CLOUD, 0xFFE8E8EE);
        clock.addView(weatherIcon, ll(px(32), px(32), 0, px(12)));
        weatherTv = tv("--° · " + Ayar.city(this), 24, 0xFFE8E8EE, 500);
        clock.addView(weatherTv, ll(W, W, 0, 0));
        clock.addView(iv(Icons.CHEVRON, 0xFF8A8A92), ll(px(18), px(18), px(12), 0));
        root.addView(clock, fl(W, px(64), px(96), px(60)));
        // MGM hava uyarısı (yalnızca uyarı varken): saat kutusunun altında; üst satırda RAM'le çakışmasın diye
        warnPill = hbox();
        warnPill.setPadding(px(20), 0, px(24), 0);
        warnIcon = iv(Icons.WARN, 0xFFFFD98A);
        warnPill.addView(warnIcon, ll(px(26), px(26), 0, 0));
        warnText = tv("", 21, 0xFFFFD98A, 600);
        warnPill.addView(warnText, ll(W, W, px(12), 0));
        warnPill.setVisibility(View.GONE);
        root.addView(warnPill, fl(W, px(50), px(96), px(140)));
        clockPill = clock;
        // Saat kutusu seçilince 3 günlük tahmin açılır
        GradientDrawable cn = rr(0x0FFFFFFF, 0x1CFFFFFF, 2, px(32)), cf = rr(0x33FFFFFF, 0xFFFFFFFF, 3, px(32));
        clock.setFocusable(true);
        clock.setClickable(true);
        clock.setOnFocusChangeListener((v, f) -> {
            v.setBackground(f ? cf : cn);
            v.animate().scaleX(f ? 1.03f : 1f).scaleY(f ? 1.03f : 1f).setDuration(150).start();
            showForecast(f);
        });
        clock.setOnClickListener(v -> showForecast(forecastBox.getVisibility() != View.VISIBLE));
        forecastBox = vbox();
        forecastBox.setBackground(rr(0xFF141418, 0x24FFFFFF, 2, px(24)));
        forecastBox.setPadding(px(26), px(18), px(26), px(18));
        forecastBox.setVisibility(View.GONE);
        forecastBox.setElevation(px(20));
        root.addView(forecastBox, fl(W, W, px(96), px(138)));

        LinearLayout right = hbox();
        // Selamlama: "İyi akşamlar, <ad>" + baş harf
        LinearLayout hello = hbox();
        hello.setBackground(rr(0x12FFFFFF, 0x1FFFFFFF, 2, px(32)));
        hello.setPadding(px(26), 0, px(10), 0);
        greet = tv("", 24, 0xFFFFFFFF, 500);
        hello.addView(greet, ll(W, W, 0, 0));
        avatar = tv("", 20, 0xFF2A1A00, 800);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(rr(0xFFF2B233, 0, 0, px(22)));
        hello.addView(avatar, ll(px(44), px(44), px(16), 0));
        right.addView(hello, ll(W, px(64), 0, 0));
        helloPill = hello;

        FrameLayout.LayoutParams rl = new FrameLayout.LayoutParams(W, px(64), Gravity.TOP | Gravity.END);
        rl.topMargin = px(60);
        rl.rightMargin = px(96);
        root.addView(right, rl);
    }

    void buildHero(FrameLayout root) {
        LinearLayout hero = vbox();
        hero.setClipChildren(false);

        title = new GradText(this);
        title.setTypeface(tf(800));
        title.setTextColor(T.c(0xFFFFFFFF));
        title.top = T.c(0xFFFFFFFF);
        title.bottom = T.c(0xFFB4B4BC);
        title.setIncludeFontPadding(false);
        title.setSingleLine(true);
        title.setLetterSpacing(-0.045f);
        // Başlık: uygulamanın orijinal simgesi (orta boy) + adı
        LinearLayout titleRow = hbox();
        titleRow.setClipChildren(false);
        heroLogo = new ImageView(this);
        heroLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        roundClip(heroLogo, px(30));
        heroLogo.setElevation(px(10));
        titleRow.addView(heroLogo, ll(px(124), px(124), 0, px(30)));
        titleRow.addView(title, ll(W, W, 0, 0));
        hero.addView(titleRow, lt(W, px(4)));

        subtitle = tv("", 34, 0xFFE6E6EC, 400);
        hero.addView(subtitle, lt(W, -px(6)));

        LinearLayout btns = hbox();
        btns.setClipChildren(false);
        okBtn = hbox();
        okBtn.setPadding(px(11), 0, px(32), 0);
        TextView ok = tv("OK", 15, 0xFFFFFFFF, 800);
        ok.setGravity(Gravity.CENTER);
        ok.setBackground(rr(0xFF111114, 0, 0, px(22)));
        okBtn.addView(ok, ll(px(44), px(44), 0, 0));
        okBtn.addView(tv("ile aç", 28, 0xFF111114, 600), ll(W, W, px(14), 0));
        focusable(okBtn, rr(0xFFFFFFFF, 0, 0, px(33)), rr(0xFFFFFFFF, 0xFF5E5E66, 4, px(33)), 1.07f,
                () -> launch(selected));
        btns.addView(okBtn, ll(W, px(66), 0, 0));

        infoBtn = hbox();
        infoBtn.setPadding(px(28), 0, px(30), 0);
        infoBtn.addView(iv(Icons.INFO, 0xFFFFFFFF), ll(px(28), px(28), 0, 0));
        infoBtn.addView(tv("Uygulama bilgisi", 28, 0xFFFFFFFF, 500), ll(W, W, px(14), 0));
        focusable(infoBtn, rr(0x14FFFFFF, 0x24FFFFFF, 2, px(33)), rr(0x33FFFFFF, 0xFFFFFFFF, 3, px(33)), 1.06f,
                () -> appInfo(selected));
        btns.addView(infoBtn, ll(W, px(66), px(18), 0));
        hero.addView(btns, lt(W, px(40)));

        root.addView(hero, fl(px(880), W, px(96), px(240)));
        heroBox = hero;
    }

    /** Sağdaki içerik paneli: YouTube için kanalların son videoları, diğer uygulamalar için tanıtım görseli. */
    void buildPanel(FrameLayout root) {
        panel = vbox();
        panel.setBackground(rr(0xD9141114, 0x1FFFFFFF, 2, px(30)));
        panel.setPadding(px(12), px(12), px(12), px(14));
        panel.setClipChildren(false);

        pMain = vbox();
        pMain.setPadding(px(10), px(10), px(10), px(10));
        thumbFrame = new FrameLayout(this);
        thumb = new ImageView(this);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumbFrame.addView(thumb, new FrameLayout.LayoutParams(M, M));
        badge = tv("", 20, 0xFFFFFFFF, 700);
        badge.setPadding(px(12), px(6), px(12), px(6));
        badge.setBackground(rr(0xB3141414, 0, 0, px(10)));
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(W, W, Gravity.TOP | Gravity.START);
        bl.leftMargin = px(14);
        bl.topMargin = px(14);
        thumbFrame.addView(badge, bl);
        FrameLayout playBox = new FrameLayout(this);
        playBox.setBackground(rr(0xF2FFFFFF, 0, 0, px(26)));
        playIcon = iv(Icons.PLAY, 0xFF111114);
        playBox.addView(playIcon, new FrameLayout.LayoutParams(px(26), px(26), Gravity.CENTER));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(px(52), px(52), Gravity.TOP | Gravity.END);
        pl.rightMargin = px(14);
        pl.topMargin = px(14);
        thumbFrame.addView(playBox, pl);
        roundClip(thumbFrame, px(18));
        // Geniş panel (A): kapak 2:1, 16:9 kapağın neredeyse tamamı görünür
        thumbLp = new LinearLayout.LayoutParams(M, px(390));
        pMain.addView(thumbFrame, thumbLp);

        pill = tv("", 20, 0xFFD6D6DC, 600);
        pill.setPadding(px(12), px(6), px(12), px(6));
        pill.setBackground(rr(0x1AFFFFFF, 0, 0, px(10)));
        pMain.addView(pill, lt(W, px(14)));
        pTitle = tv("", 29, 0xFFFFFFFF, 700);
        pTitle.setSingleLine(false);
        pTitle.setMaxLines(1);
        pTitle.setLineSpacing(px(4), 1f);
        pMain.addView(pTitle, lt(M, px(10)));
        LinearLayout meta = hbox();
        metaLeft = tv("", 22, 0xFFA8A8B0, 500);
        meta.addView(metaLeft, new LinearLayout.LayoutParams(0, W, 1f));
        metaRight = tv("", 22, 0xFFA8A8B0, 500);
        meta.addView(metaRight, ll(W, W, px(12), 0));
        pMain.addView(meta, lt(M, px(10)));
        pProg = new ProgressLine(this);
        pProg.setVisibility(View.GONE);
        LinearLayout.LayoutParams pgl = new LinearLayout.LayoutParams(M, px(6));
        pgl.topMargin = px(12);
        pMain.addView(pProg, pgl);
        focusable(pMain, rr(0x00000000, 0, 0, px(22)), rr(0x14FFFFFF, 0xFFFFFFFF, 3, px(22)), 1.0f, this::panelMainClick);
        panel.addView(pMain, new LinearLayout.LayoutParams(M, W));

        otherLabel = tv("Diğer kanallardan", 20, 0xFF8A8A92, 600);
        LinearLayout.LayoutParams ol = lt(W, px(8));
        ol.leftMargin = px(10);
        panel.addView(otherLabel, ol);
        pSecond = hbox();
        pSecond.setPadding(px(10), px(8), px(10), px(8));
        sThumb = new ImageView(this);
        sThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        sThumb.setBackgroundColor(T.c(0xFF1E1E22));
        roundClip(sThumb, px(10));
        pSecond.addView(sThumb, ll(px(128), px(72), 0, 0));
        LinearLayout st = vbox();
        sTitle = tv("", 23, 0xFFFFFFFF, 700);
        st.addView(sTitle, lt(M, 0));
        sSub = tv("", 20, 0xFFA8A8B0, 500);
        st.addView(sSub, lt(M, px(6)));
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(0, W, 1f);
        stl.leftMargin = px(16);
        stl.gravity = Gravity.CENTER_VERTICAL;
        pSecond.addView(st, stl);
        focusable(pSecond, rr(0x00000000, 0, 0, px(16)), rr(0x14FFFFFF, 0xFFFFFFFF, 3, px(16)), 1.0f, this::panelSecondClick);
        panel.addView(pSecond, lt(M, px(2)));

        // Kanal paneli (TV+ / D-Smart GO seçiliyken pMain yerine görünür)
        chBox = vbox();
        chBox.setPadding(px(10), px(6), px(10), px(4));
        chBox.setVisibility(View.GONE);
        chBox.setClipChildren(false); // büyüyen kanal kutusunun çerçevesi kesilmesin
        chBox.setClipToPadding(false);
        chGrid = hbox(); // son açılan dışındaki kanallar: küçük logolar tek sıra
        chGrid.setClipChildren(false);
        chBox.addView(chGrid, lt(M, px(2)));
        panel.addView(chBox, new LinearLayout.LayoutParams(M, W));

        root.addView(panel, fl(px(824), W, px(1000), px(140)));
    }

    void buildApps(FrameLayout root) {
        LinearLayout sec = hbox();
        sec.addView(tv("Uygulamalar", 24, 0xFFA3A3AB, 600), ll(W, W, 0, 0));
        sectionCount = tv("", 20, 0xFF6F6F78, 600);
        sec.addView(sectionCount, ll(W, W, px(12), 0));
        tumuBtn = hbox();
        tumuBtn.setPadding(px(14), px(5), px(10), px(5));
        tumuBtn.addView(tv("Tümü", 19, 0xFFFFFFFF, 700), ll(W, W, 0, 0));
        tumuBtn.addView(iv(Icons.CHEVRON, 0xFFFFFFFF), ll(px(18), px(18), px(4), 0));
        focusable(tumuBtn, rr(0x1AFFFFFF, 0, 0, px(9)), rr(0x40FFFFFF, 0xFFFFFFFF, 2.5f, px(9)), 1.08f, this::showOverlay);
        sec.addView(tumuBtn, ll(W, W, px(18), 0));
        root.addView(sec, fl(W, W, px(96), px(672)));

        scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroller.setClipChildren(false);
        scroller.setClipToPadding(false);
        scroller.setPadding(px(84), 0, px(84), 0); // ilk kutucuk "Uygulamalar" yazısıyla aynı hizada (96)
        scroller.setFocusable(false);
        row = hbox();
        row.setClipChildren(false);
        row.setClipToPadding(false);
        scroller.addView(row, new FrameLayout.LayoutParams(W, M));
        root.addView(scroller, fl(M, px(200), 0, px(716)));

        hint = hbox();
        hintName = tv("", 22, 0xFFFF8A94, 700);
        hint.addView(hintName, ll(W, W, 0, 0));
        hint.addView(tv("·", 22, 0xFF8A8A92, 500), ll(W, W, px(12), px(12)));
        hint.addView(keycap("OK", 15), ll(W, W, 0, 0));
        hintAction = tv("ile aç", 22, 0xFF8A8A92, 500);
        hint.addView(hintAction, ll(W, W, px(10), 0));
        root.addView(hint, fl(W, W, 0, px(918)));
    }

    void buildQuick(FrameLayout root) {
        LinearLayout q = hbox();
        q.setClipChildren(false);
        // Tek "Ayarlar" düğmesi: basınca uygulama ayarları mı cihaz ayarları mı diye sorar
        String[] names = {"Ayarlar"};
        int[] icons = {Icons.GEAR};
        String[] actions = {null};
        for (int i = 0; i < names.length; i++) {
            LinearLayout p = hbox();
            id(p);
            p.setPadding(px(10), 0, px(22), 0);
            FrameLayout box = new FrameLayout(this);
            box.setBackground(rr(0x17FFFFFF, 0, 0, px(9)));
            box.addView(iv(icons[i], 0xFFFFFFFF), new FrameLayout.LayoutParams(px(20), px(20), Gravity.CENTER));
            p.addView(box, ll(px(34), px(34), 0, 0));
            p.addView(tv(names[i], 23, 0xFFFFFFFF, 600), ll(W, W, px(12), 0));
            final String action = actions[i];
            focusable(p, rr(0x0FFFFFFF, 0x17FFFFFF, 2, px(14)), rr(0x33FFFFFF, 0xFFFFFFFF, 3, px(14)), 1.06f,
                    () -> {
                        if (action == null) settingsMenu();
                        else openSettings(new Intent(action));
                    });
            q.addView(p, ll(W, px(54), 0, px(16)));
            quickPills.add(p);
        }
        // CPU, depolama ve hız testi kullanıcı isteğiyle ana ekrandan kaldırıldı (Ayarlar › Bakım / Bağlantı'da)
        root.addView(q, fl(W, px(54), px(96), px(976)));

        // Sağ alt: bağlantı durumu (NetWatch'ın özeti): yeşil "Bağlantı iyi · son kopma …" ya da kırmızı sorun
        LinearLayout br = hbox();
        br.setClipChildren(false);
        netBox = hbox();
        netBox.setPadding(px(18), 0, px(20), 0);
        netDot = new View(this);
        netBox.addView(netDot, ll(px(12), px(12), 0, 0));
        netText = tv("Bağlantı iyi", 21, 0xFFB9B9C2, 500);
        netBox.addView(netText, ll(W, W, px(12), 0));
        br.addView(netBox, ll(W, px(54), 0, 0));
        FrameLayout.LayoutParams kl = new FrameLayout.LayoutParams(W, px(54), Gravity.TOP | Gravity.END);
        kl.topMargin = px(976);
        kl.rightMargin = px(96);
        root.addView(br, kl);
        updateNetStatus();
    }

    void settingsMenu() {
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Ayarlar")
                .setItems(new String[]{"Uygulama ayarları", "RAM'i boşalt", "Uyku zamanlayıcısı · " + Uyku.timerText(this), "Cihaz ayarları"}, (d, w) -> {
                    if (w == 0) startActivity(new Intent(this, SettingsActivity.class));
                    else if (w == 1) Temizle.run(this, null);
                    else if (w == 2) SettingsActivity.pickTimer(this, null);
                    else openSettings(new Intent(Settings.ACTION_SETTINGS));
                })
                .show();
    }

    ImageView heroLogo;
    View heroBox;

    LinearLayout netBox;
    View netDot;
    TextView netText;

    final SharedPreferences.OnSharedPreferenceChangeListener netListener = (sp, key) -> h.post(this::updateNetStatus);

    static String durText(long ms) {
        long s = Math.max(1, ms / 1000);
        if (s < 60) return s + " sn";
        if (s < 3600) return (s / 60) + " dk";
        return (s / 3600) + " sa " + (s % 3600 / 60) + " dk";
    }

    /** "bugün 21:40", "dün 21:40", "18 Eki 21:40" */
    static String whenText(long t) {
        String hm = new SimpleDateFormat("HH:mm", TR).format(new Date(t));
        // Takvim günü farkı (artık yılda ve yılbaşında da doğru)
        long dd = java.time.temporal.ChronoUnit.DAYS.between(
                java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate(),
                java.time.LocalDate.now());
        if (dd == 0) return "bugün " + hm;
        if (dd == 1) return "dün " + hm;
        return new SimpleDateFormat("d MMM", TR).format(new Date(t)) + " " + hm;
    }

    void updateNetStatus() {
        if (netText == null) return;
        SharedPreferences p = getSharedPreferences(NetWatch.PREFS, MODE_PRIVATE);
        boolean bad = "bad".equals(p.getString("state", "ok"));
        long now = System.currentTimeMillis();
        if (bad) {
            netDot.setBackground(rr(0xFFFF4D4F, 0, 0, px(6)));
            netText.setTextColor(T.text(0xFFFF8A8C));
            long badMs = now - p.getLong("since", now);
            // Saat sonradan ayarlandıysa (açılışta üretim tarihi) süre anlamsız çıkar: o zaman süre yazılmaz
            netText.setText(p.getString("detail", "Bağlantı sorunu") + (badMs >= 0 && badMs < 30L * 24 * 3600 * 1000 ? " · " + durText(badMs) + "'dır" : ""));
            netBox.setBackground(rr(0x33FF4D4F, 0x66FF4D4F, 2, px(14)));
            return;
        }
        netDot.setBackground(rr(0xFF22D39A, 0, 0, px(6)));
        netText.setTextColor(T.text(0xFFB9B9C2));
        netBox.setBackground(null);
        long ls = p.getLong("lastStart", 0), le = p.getLong("lastEnd", 0);
        if (le > 0 && now - le < 7L * 24 * 3600 * 1000)
            netText.setText("Bağlantı iyi · son kopma: " + whenText(ls) + ", " + durText(le - ls));
        else netText.setText("Bağlantı iyi");
    }

    // ---------------------------------------------------------------- uygulamalar

    int rank(String p) {
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i].equals(p)) return i;
        return "com.android.vending".equals(p) ? 900 : 500;
    }

    App appFrom(ResolveInfo ri, String category, PackageManager pm) {
        String p = ri.activityInfo.packageName;
        App a = new App();
        a.pkg = p;
        a.label = String.valueOf(ri.loadLabel(pm));
        a.icon = ri.loadIcon(pm);
        try {
            a.banner = ri.activityInfo.loadBanner(pm);
            if (a.banner == null) a.banner = pm.getApplicationBanner(p);
        } catch (Exception ignored) {}
        a.launch = new Intent(Intent.ACTION_MAIN).addCategory(category)
                .setComponent(new ComponentName(p, ri.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        Integer brand = BRAND.get(p);
        a.color = brand != null ? brand : colorFromIcon(a.icon);
        return a;
    }

    App settingsApp() {
        App st = new App();
        st.pkg = SETTINGS_ID;
        st.label = "Android ayarları";
        st.iconType = Icons.GEAR;
        st.color = 0xFF5B6270;
        st.launch = new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return st;
    }

    // ---------------------------------------------------------------- kullanıcı sırası ve gizlenenler

    List<String> userOrder() {
        String s = prefs.getString("order", "");
        List<String> l = new ArrayList<>();
        for (String p : s.split(",")) if (!p.isEmpty()) l.add(p);
        return l;
    }

    java.util.Set<String> hiddenApps() {
        return new java.util.HashSet<>(prefs.getStringSet("hidden", new java.util.HashSet<>()));
    }

    /** Şerit: TV uygulamaları (LEANBACK_LAUNCHER) + Ayarlar; kullanıcının sırası ve gizledikleri uygulanır. */
    List<App> loadApps() {
        return loadApps(false);
    }

    List<App> loadApps(boolean includeHidden) {
        PackageManager pm = getPackageManager();
        java.util.Set<String> hidden = includeHidden ? new java.util.HashSet<>() : hiddenApps();
        LinkedHashMap<String, App> m = new LinkedHashMap<>();
        String sysSettings = sysSettingsPkg(pm);
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
            String p = ri.activityInfo.packageName;
            if (p.equals(getPackageName()) || m.containsKey(p) || hidden.contains(p) || p.equals(sysSettings)) continue;
            m.put(p, appFrom(ri, Intent.CATEGORY_LEANBACK_LAUNCHER, pm));
        }
        List<App> l = new ArrayList<>(m.values());
        l.add(settingsApp());
        List<String> order = userOrder();
        // Kullanıcının sıraladıkları önce (kendi sırasıyla); sonradan yüklenenler varsayılan sırayla arkaya, Ayarlar en sona
        Collections.sort(l, (x, y) -> {
            int d = sortKey(x, order) - sortKey(y, order);
            return d != 0 ? d : x.label.compareToIgnoreCase(y.label);
        });
        return l;
    }

    int sortKey(App a, List<String> order) {
        // Önce Ayarlar: eski sürümler onu da kayıtlı sıraya yazıyordu, yine de hep en sonda kalsın
        if (SETTINGS_ID.equals(a.pkg)) return 5000;
        int i = order.indexOf(a.pkg);
        if (i >= 0) return i;
        return 1000 + rank(a.pkg);
    }

    /** Kart menüsü (OK'u basılı tut): taşı / gizle / gizlenenleri geri getir / bilgi. */
    void cardMenu(App a) {
        int idx = apps.indexOf(a);
        // Ayarlar kartı taşınmaz; diğerleri onun sağına geçemez
        int movable = apps.isEmpty() ? 0 : apps.size() - (SETTINGS_ID.equals(apps.get(apps.size() - 1).pkg) ? 1 : 0);
        if (SETTINGS_ID.equals(a.pkg)) idx = -1;
        List<String> labels = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        final int idx0 = idx;
        if (idx > 0) {
            labels.add("Başa taşı");
            acts.add(() -> moveApp(a, 0));
            labels.add("Sola taşı");
            acts.add(() -> moveApp(a, idx0 - 1));
        }
        if (idx >= 0 && idx < movable - 1) {
            labels.add("Sağa taşı");
            acts.add(() -> moveApp(a, idx0 + 1));
        }
        if (!SETTINGS_ID.equals(a.pkg)) {
            labels.add("Şeritten gizle (Tümü listesinde kalır)");
            acts.add(() -> hideApp(a));
        }
        java.util.Set<String> hidden = hiddenApps();
        if (!hidden.isEmpty()) {
            labels.add("Gizlenenleri geri getir (" + hidden.size() + ")");
            acts.add(() -> {
                prefs.edit().remove("hidden").apply();
                forceReload(a.pkg);
            });
        }
        if (prefs.contains("order")) {
            labels.add("Varsayılan sıraya dön");
            acts.add(() -> {
                prefs.edit().remove("order").apply();
                forceReload(a.pkg);
            });
        }
        labels.add("Uygulama bilgisi");
        acts.add(() -> appInfo(a));
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(a.label)
                .setItems(labels.toArray(new String[0]), (d, w) -> acts.get(w).run())
                .show();
    }

    void moveApp(App a, int to) {
        List<String> ord = new ArrayList<>();
        for (App x : apps) if (!SETTINGS_ID.equals(x.pkg)) ord.add(x.pkg); // Ayarlar kartı hep en sonda kalır
        ord.remove(a.pkg);
        ord.add(Math.max(0, Math.min(to, ord.size())), a.pkg);
        prefs.edit().putString("order", TextUtils.join(",", ord)).apply();
        forceReload(a.pkg);
    }

    void hideApp(App a) {
        int idx = apps.indexOf(a);
        java.util.Set<String> h2 = hiddenApps();
        h2.add(a.pkg);
        prefs.edit().putStringSet("hidden", h2).apply();
        String next = idx + 1 < apps.size() ? apps.get(idx + 1).pkg : (idx > 0 ? apps.get(idx - 1).pkg : null);
        forceReload(next);
    }

    void forceReload(String focusPkg) {
        appsSig = "";
        if (focusPkg != null) prefs.edit().putString("focusAfterReload", focusPkg).apply();
        reloadApps();
        App f = find(prefs.getString("focusAfterReload", null));
        prefs.edit().remove("focusAfterReload").apply();
        if (f != null) {
            select(f);
            focusApp(f);
        }
    }

    /**
     * Kutunun kendi ayar uygulaması (Android 11'de TV uygulaması olarak da listeleniyor). Şeritte ve Tümü'de
     * gösterilmez: ayarlara "Android ayarları" kartından ve alttaki Ayarlar düğmesinden girilir, iki ayarlar olmasın.
     */
    static String sysSettingsPkg(PackageManager pm) {
        ResolveInfo si = pm.resolveActivity(new Intent(Settings.ACTION_SETTINGS), 0);
        return si != null ? si.activityInfo.packageName : null;
    }

    /** "Tümü" listesi: TV uygulamalarına ek olarak telefon tipi (LAUNCHER) uygulamalar da; gizlenenler dahil. */
    List<App> loadAllApps() {
        PackageManager pm = getPackageManager();
        LinkedHashMap<String, App> m = new LinkedHashMap<>();
        for (App a : loadApps(true)) if (!SETTINGS_ID.equals(a.pkg)) m.put(a.pkg, a);
        String sysSettings = sysSettingsPkg(pm);
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
            String p = ri.activityInfo.packageName;
            if (p.equals(getPackageName()) || m.containsKey(p) || p.equals(sysSettings)) continue;
            // Uygulama değil, açık kaynak lisans sayfası (ör. Google TV'nin "Third Party Notices"): listede yer kaplamasın
            if (ri.activityInfo.name.contains("License")) continue;
            m.put(p, appFrom(ri, Intent.CATEGORY_LAUNCHER, pm));
        }
        List<App> l = new ArrayList<>(m.values());
        Collections.sort(l, (x, y) -> x.label.compareToIgnoreCase(y.label));
        l.add(settingsApp());
        return l;
    }

    /** İkondaki en canlı renklerin ağırlıklı ortalaması. */
    static int colorFromIcon(Drawable d) {
        if (d == null) return 0xFF4B5563;
        try {
            Bitmap bm = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bm);
            Rect old = d.copyBounds();
            d.setBounds(0, 0, 24, 24);
            d.draw(c);
            d.setBounds(old);
            float[] hsv = new float[3];
            double r = 0, g = 0, b = 0, w = 0;
            for (int y = 0; y < 24; y++)
                for (int x = 0; x < 24; x++) {
                    int px = bm.getPixel(x, y);
                    Color.colorToHSV(px, hsv);
                    double wt = Color.alpha(px) / 255.0 * hsv[1] * hsv[1] * hsv[2];
                    r += wt * Color.red(px);
                    g += wt * Color.green(px);
                    b += wt * Color.blue(px);
                    w += wt;
                }
            bm.recycle();
            if (w < 2) return 0xFF4B5563;
            Color.colorToHSV(Color.rgb((int) (r / w), (int) (g / w), (int) (b / w)), hsv);
            hsv[1] = Math.max(hsv[1], 0.6f);
            hsv[2] = 0.78f;
            return Color.HSVToColor(hsv);
        } catch (Exception e) {
            return 0xFF4B5563;
        }
    }

    App find(String pkg) {
        if (pkg == null) return null;
        for (App a : apps) if (a.pkg.equals(pkg)) return a;
        return null;
    }

    /** Kurulu TV uygulamalarının ucuz imzası (paket + etkinlik + güncelleme zamanı); ikon/banner yüklemeden. */
    String appsSignature() {
        PackageManager pm = getPackageManager();
        StringBuilder sb = new StringBuilder();
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
            sb.append(ri.activityInfo.packageName).append('/').append(ri.activityInfo.name);
            try {
                sb.append('@').append(pm.getPackageInfo(ri.activityInfo.packageName, 0).lastUpdateTime);
            } catch (Exception ignored) {}
            sb.append(';');
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- taşıma modu (kartta OK'u basılı tut)

    /** Taşınan kart (yoksa null); başladığı sıra; OK basılı tutmanın bırakılması bekleniyor mu. */
    Card moving;
    int moveFrom;
    boolean moveWaitRelease;

    void startMove(Card c) {
        if (moving != null) return; // uzun basma hem tuş bayrağından hem görünümün zamanlayıcısından gelebilir
        moving = c;
        moveFrom = row.indexOfChild(c);
        moveWaitRelease = true; // uzun basmanın kendi OK bırakışı "yerleştir" sayılmasın
        for (Card o : cards) if (o != c) o.setAlpha(0.4f);
        heroBox.setAlpha(0.55f);
        panel.setAlpha(0.55f);
        hint.getChildAt(2).setVisibility(View.GONE); // "OK" tuş simgesi
        hintAction.setText("◀ ▶ istediğin yere kaydır  ·  OK buraya yerleştir  ·  Geri vazgeç  ·  ▼ gizle / bilgi");
        c.invalidate();
        h.post(() -> ensureVisible(c));
    }

    /** Ayarlar kartı en sonda sabit: kartlar onun sağına geçemez. */
    int movableCount() {
        int n = row.getChildCount();
        return n > 0 && ((Card) row.getChildAt(n - 1)).app.pkg.equals(SETTINGS_ID) ? n - 1 : n;
    }

    void moveTo(int to) {
        Card c = moving;
        int from = row.indexOfChild(c);
        to = Math.max(0, Math.min(movableCount() - 1, to));
        if (to == from) return;
        ViewGroup.LayoutParams lp = c.getLayoutParams();
        row.removeView(c);
        row.addView(c, to, lp);
        cards.remove(c);
        cards.add(to, c);
        c.requestFocus();
        c.invalidate();
        h.post(() -> ensureVisible(c));
    }

    /** @param save true: yeni sıra kaydedilir; false: kart başladığı yere döner. */
    void endMove(boolean save) {
        Card c = moving;
        if (c == null) return;
        if (!save) moveTo(moveFrom);
        moving = null;
        for (Card o : cards) o.setAlpha(1f);
        heroBox.setAlpha(1f);
        panel.setAlpha(1f);
        hint.getChildAt(2).setVisibility(View.VISIBLE);
        c.invalidate();
        if (save && row.indexOfChild(c) != moveFrom) {
            List<String> ord = new ArrayList<>();
            for (Card x : cards) if (!SETTINGS_ID.equals(x.app.pkg)) ord.add(x.app.pkg);
            prefs.edit().putString("order", TextUtils.join(",", ord)).apply();
            forceReload(c.app.pkg);
        } else {
            select(c.app);
            hintAction.setText(c.app.pkg.equals(prefs.getString("last", null)) ? "ile devam et" : "ile aç");
        }
    }

    /** Taşıma modundaki tuşlar; true: tuş burada kullanıldı. */
    boolean moveKey(android.view.KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == android.view.KeyEvent.ACTION_DOWN;
        boolean ok = k == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k == android.view.KeyEvent.KEYCODE_ENTER;
        if (ok && moveWaitRelease) {
            if (!down) moveWaitRelease = false;
            return true;
        }
        if (k == android.view.KeyEvent.KEYCODE_VOLUME_UP || k == android.view.KeyEvent.KEYCODE_VOLUME_DOWN
                || k == android.view.KeyEvent.KEYCODE_VOLUME_MUTE || k == android.view.KeyEvent.KEYCODE_HOME) return false;
        if (!down) return true;
        if (k == android.view.KeyEvent.KEYCODE_DPAD_LEFT) moveTo(row.indexOfChild(moving) - 1);
        else if (k == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) moveTo(row.indexOfChild(moving) + 1);
        else if (ok && e.getRepeatCount() == 0) endMove(true);
        else if (k == android.view.KeyEvent.KEYCODE_BACK) endMove(false);
        else if (k == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
            App a = moving.app;
            endMove(false);
            cardMenu(a);
        }
        return true;
    }

    void reloadApps() {
        endMove(false); // liste yeniden kurulurken taşınan kart ortada kalmasın
        // Her ana ekrana dönüşte ikonları yeniden yüklememek için önce ucuz imza: değişmediyse çık.
        String sig = appsSignature() + "|" + prefs.getString("order", "") + "|" + hiddenApps();
        if (sig.equals(appsSig)) return;
        appsSig = sig;
        List<App> list = loadApps();
        String keep = selected != null ? selected.pkg : prefs.getString("last", null);
        boolean hadFocus = getCurrentFocus() instanceof Card || getCurrentFocus() == null;
        apps = list;
        row.removeAllViews();
        cards.clear();
        for (App a : apps) {
            Card c = new Card(this, a, false);
            id(c);
            c.setOnClickListener(v -> launch(a));
            c.setLongClickable(true);
            c.setOnLongClickListener(v -> {
                if (SETTINGS_ID.equals(a.pkg)) cardMenu(a); // Ayarlar kartı taşınmaz (hep en sonda)
                else startMove(c);
                return true;
            });
            c.setOnFocusChangeListener((v, f) -> {
                if (f) {
                    select(a);
                    h.post(() -> ensureVisible(c));
                }
            });
            row.addView(c, new LinearLayout.LayoutParams(px(294), px(200))); // 270'lik kutucuk + 24 boşluk: 6'sı ekrana tam sığar
            cards.add(c);
        }
        sectionCount.setText(String.valueOf(apps.size()));
        int firstQuick = quickPills.isEmpty() ? View.NO_ID : quickPills.get(0).getId();
        for (Card c : cards) {
            c.setNextFocusUpId(id(tumuBtn));
            c.setNextFocusDownId(firstQuick);
        }
        tumuBtn.setNextFocusUpId(id(okBtn));
        // Üst satırda seçilebilen tek öğe saat kutusu (RAM ve selamlama yalnızca gösterge)
        okBtn.setNextFocusUpId(id(clockPill));
        infoBtn.setNextFocusUpId(id(clockPill));
        clockPill.setNextFocusRightId(id(pMain));
        clockPill.setNextFocusDownId(id(okBtn));
        okBtn.setNextFocusRightId(id(infoBtn));
        infoBtn.setNextFocusRightId(id(pMain));
        pMain.setNextFocusLeftId(id(infoBtn));
        pSecond.setNextFocusLeftId(id(infoBtn));
        pMain.setNextFocusUpId(id(clockPill));
        pMain.setNextFocusDownId(id(pSecond));
        App k = find(keep);
        if (k == null && !apps.isEmpty()) k = apps.get(0);
        if (k != null) {
            select(k);
            if (hadFocus) focusApp(k);
        }
    }

    Card cardOf(App a) {
        for (Card c : cards) if (c.app == a) return c;
        return null;
    }

    void focusApp(App a) {
        if (a == null) return;
        Card c = cardOf(a);
        if (c == null) return;
        c.requestFocus();
        h.post(() -> ensureVisible(c));
    }

    /** Kartı kenarlardan 96 px içeride görünür tutar; arka plan parıltısını ve alt ipucunu kartın altına taşır. */
    void ensureVisible(Card c) {
        int inset = px(20), margin = px(96);
        int left = row.getLeft() + c.getLeft() + inset, right = row.getLeft() + c.getRight() - inset;
        int x = scroller.getScrollX(), w = scroller.getWidth();
        if (right > x + w - margin) x = right - (w - margin);
        if (left < x + margin) x = left - margin;
        int max = Math.max(0, row.getLeft() + row.getWidth() + scroller.getPaddingRight() - w);
        x = Math.max(0, Math.min(x, max));
        if (x != scroller.getScrollX()) scroller.smoothScrollTo(x, 0);
        float cx = row.getLeft() + c.getLeft() + c.getWidth() / 2f - x;
        moveGlow(cx);
        float hx = Math.max(px(96), Math.min(cx - hint.getWidth() / 2f, getWindow().getDecorView().getWidth() - px(96) - hint.getWidth()));
        hint.animate().translationX(hx).setDuration(220).start();
    }

    void moveGlow(float to) {
        if (glowAnim != null) glowAnim.cancel();
        glowAnim = ValueAnimator.ofFloat(bg.glowX < 0 ? to : bg.glowX, to);
        glowAnim.setDuration(260);
        glowAnim.addUpdateListener(v -> bg.setGlowX((float) v.getAnimatedValue()));
        glowAnim.start();
    }

    void select(App a) {
        if (a == null) return;
        boolean changed = selected != a;
        selected = a;
        String last = prefs.getString("last", null);
        boolean isLast = a.pkg.equals(last);
        String sub;
        if (SETTINGS_ID.equals(a.pkg)) sub = "Kutunun tüm ayarları";
        else if ("com.android.vending".equals(a.pkg)) sub = "Yeni uygulamalar keşfet";
        else if (YT.equals(a.pkg)) sub = isLast ? "Kaldığın yerden devam et" : "Video izle";
        else if (isChannelApp(a.pkg)) sub = "Canlı kanallar · sağdan seç";
        else if (MediaListener.PRIME.equals(a.pkg) && lastWatched(a.pkg) != null) sub = "Kaldığın yerden devam et";
        else if (isLast) sub = "Kaldığın yerden devam et";
        else sub = "İzlemeye hazır";
        subtitle.setText(sub);
        // Ayarlar kartının simgesi çizimle (Icons) yapılıyor: onda logo yerine boşluk kalmasın, gizlenir
        boolean hasLogo = a.icon != null && a.iconType == 0;
        heroLogo.setVisibility(hasLogo ? View.VISIBLE : View.GONE);
        if (hasLogo) heroLogo.setImageDrawable(a.icon);
        setTitle(a.label);
        hintName.setText(a.label);
        if (moving == null) hintAction.setText(isLast ? "ile devam et" : "ile aç"); // taşırken tuş açıklaması kalsın
        Card c = cardOf(a);
        if (c != null) {
            okBtn.setNextFocusDownId(id(tumuBtn));
            infoBtn.setNextFocusDownId(id(tumuBtn));
            tumuBtn.setNextFocusDownId(c.getId());
            pSecond.setNextFocusDownId(c.getId());
            for (View q : quickPills) q.setNextFocusUpId(c.getId());
        }
        if (changed) {
            updatePanel(a);
            animateColor(a.color);
        }
    }

    void setTitle(String label) {
        float size = px(150);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        float w = title.getPaint().measureText(label);
        float max = px(heroLogo.getVisibility() == View.VISIBLE ? 860 - 154 : 860); // logo yanında daha az yer
        if (w > max) title.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * max / w);
        title.setText(label);
    }

    void animateColor(int to) {
        if (colorAnim != null) colorAnim.cancel();
        colorAnim = ValueAnimator.ofObject(new ArgbEvaluator(), accent, to);
        colorAnim.setDuration(380);
        colorAnim.addUpdateListener(v -> applyAccent((Integer) v.getAnimatedValue()));
        colorAnim.start();
    }

    void applyAccent(int c) {
        accent = c;
        bg.setColor(c);
        hintName.setTextColor(T.light ? darken(c, 0.2f) : lighten(c, 0.5f));
    }

    // ---------------------------------------------------------------- içerik paneli

    Net.Video mainVideo, secondVideo;
    boolean mainIsWatched;

    /** MediaListener'ın kaydettiği "YouTube'da en son oynatılan". Kayıt yoksa null. */
    static final class Watched {
        String title, channel, id, gti, pkg, key, art;
        long pos = -1, posTime, dur, time, artTime;
        boolean playing, hasArt;
        /** Android'in ortak listesinden gelen kayıt (OrtakListe): açılacak niyet, görseller; sirada = sıradaki bölüm. */
        boolean ortak, sirada;
        String uri, poster, poster2;
    }

    Watched lastWatched(String pkg) {
        boolean ytPkg = YT.equals(pkg);
        SharedPreferences p = getSharedPreferences(MediaListener.prefsFor(pkg), MODE_PRIVATE);
        String t = p.getString("title", null);
        if (t == null && !ytPkg && p.getString("key", null) != null) t = "Prime Video'da izlediğin içerik"; // başlık henüz çekilmediyse
        if (t == null) return null;
        Watched w = new Watched();
        w.pkg = pkg;
        w.key = p.getString("key", t);
        w.art = MediaListener.artFor(pkg);
        w.title = t;
        w.channel = p.getString("channel", null);
        w.pos = p.getLong("pos", -1);
        w.posTime = p.getLong("posTime", 0);
        w.dur = p.getLong("dur", 0);
        w.time = p.getLong("time", 0);
        w.playing = p.getBoolean("playing", false);
        w.hasArt = p.getBoolean("hasArt", false);
        w.artTime = p.getLong("artTime", 0);
        String mid = p.getString("mediaId", null);
        if (!ytPkg) w.gti = p.getString("mediaId", null);
        if (!ytPkg) return w; // YouTube dışı: video kimliği aranmaz, OK uygulamayı açar (uygulama kaldığı yeri kendisi gösterir)
        if (mid != null && mid.matches("[\\w-]{11}")) w.id = mid;
        if (w.id == null) w.id = p.getString("id", null);
        if (w.id == null) for (Net.Video v : videos) if (t.equals(v.title)) { w.id = v.id; break; }
        if (w.id == null) MediaListener.resolveIdAsync(this); // eski kayıtlar için de bir kez dene
        return w;
    }

    static String remaining(long pos, long dur) {
        if (dur <= 0 || pos < 0) return "";
        long m = Math.max(0, dur - pos) / 60000;
        if (dur - pos < 30_000) return "İzlendi";
        if (m < 1) return "1 dk'dan az kaldı";
        if (m >= 60) return (m / 60) + " sa " + (m % 60) + " dk kaldı";
        return m + " dk kaldı";
    }

    final Runnable refreshYt = () -> {
        if (selected != null && (YT.equals(selected.pkg) || MediaListener.PRIME.equals(selected.pkg))) updatePanel(selected);
    };

    final SharedPreferences.OnSharedPreferenceChangeListener watchedListener = (sp, key) -> {
        h.removeCallbacks(refreshYt);
        h.postDelayed(refreshYt, 300);
    };

    // ---------------------------------------------------------------- kanal paneli (TV+, D-Smart GO)

    static final String TVPLUS = "com.turkcell.ott", DSMART = "com.dsmart.go.android";

    /** Kanal: ad, yedek logo rengi, yedek yazı rengi, TV+ adres parçası, D-Smart kısa adı, orijinal logo (res/drawable-nodpi, TV+ sitesinden). */
    static final String[][] CHANNELS = {
            {"TRT 1", "#D7202A", "#FFFFFF", "trt1-hd--144", "trt-1", "logo_trt1"},
            {"ATV", "#F59C00", "#2A1600", "atv-hd--124", "atv", "logo_atv"},
            {"Kanal D", "#0A4EA2", "#FFFFFF", "kanal-d-hd--88", "kanal-d", "logo_kanald"},
            {"Show TV", "#E30613", "#FFFFFF", "show-tv-hd--130", "show-tv", "logo_showtv"},
            {"Star TV", "#C8102E", "#FFFFFF", "star-tv-hd--89", "star", "logo_startv"},
            {"NOW", "#111114", "#FFFFFF", "now--93", "now", "logo_now"},
            {"TV8", "#5B2D90", "#FFFFFF", "tv8-hd--134", "tv8", "logo_tv8"},
    };

    LinearLayout chBox, chGrid;

    static boolean isChannelApp(String pkg) {
        return TVPLUS.equals(pkg) || DSMART.equals(pkg);
    }

    /** Sık açılanlar başa; eşitlikte varsayılan sıra. Sayaçlar bu panelden açılışlarla tutulur. */
    List<String[]> channelOrder(String pkg) {
        List<String[]> l = new ArrayList<>(java.util.Arrays.asList(CHANNELS));
        Collections.sort(l, (x, y) -> {
            int d = prefs.getInt("chUse_" + pkg + "_" + y[0], 0) - prefs.getInt("chUse_" + pkg + "_" + x[0], 0);
            return d != 0 ? d : java.util.Arrays.asList(CHANNELS).indexOf(x) - java.util.Arrays.asList(CHANNELS).indexOf(y);
        });
        return l;
    }

    /** YouTube "son izlenen" düzeni: büyük kartta son açılan kanal, altta diğer kanallar küçük logolarla. */
    void showChannels(App a) {
        String last = prefs.getString("chLast_" + a.pkg, null);
        List<String[]> order = channelOrder(a.pkg);
        String[] main = order.get(0);
        if (last != null) for (String[] ch : CHANNELS) if (ch[0].equals(last)) main = ch;
        mainChannel = main;

        thumbLp.height = px(290);
        thumbFrame.setLayoutParams(thumbLp);
        pMain.setVisibility(View.VISIBLE);
        otherLabel.setVisibility(View.GONE);
        pSecond.setVisibility(View.GONE);
        pProg.setVisibility(View.GONE);
        thumb.setTag(null);
        thumb.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{darken(Color.parseColor(main[1]), 0.15f), darken(Color.parseColor(main[1]), 0.65f)}));
        thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        thumb.setPadding(px(150), px(60), px(150), px(60));
        int res = getResources().getIdentifier(main[5], "drawable", getPackageName());
        thumb.setImageDrawable(res != 0 ? getDrawable(res) : null);
        badge.setText("CANLI");
        badge.setVisibility(View.VISIBLE);
        ((View) playIcon.getParent()).setVisibility(View.VISIBLE);
        long lt0 = prefs.getLong("chTime_" + a.pkg + "_" + main[0], 0);
        pill.setText(lt0 > 0 ? "Son açılan · " + ago(lt0) : "Sık izlenen kanal");
        pill.setVisibility(View.VISIBLE);
        pTitle.setText(main[0]);
        metaLeft.setText(a.label + " · Canlı yayın");
        metaRight.setText("OK ile canlı aç");

        chGrid.removeAllViews();
        chBox.setVisibility(View.VISIBLE);
        List<View> tiles = new ArrayList<>();
        int n = 0;
        for (int i = 0; i <= order.size(); i++) {
            final String[] ch = i < order.size() ? order.get(i) : null;
            if (ch == main) continue;
            if (n >= 7) break;
            LinearLayout tl = vbox();
            tl.setGravity(Gravity.CENTER);
            id(tl);
            int r2 = ch != null ? getResources().getIdentifier(ch[5], "drawable", getPackageName()) : 0;
            if (r2 != 0) {
                ImageView lg = new ImageView(this);
                lg.setImageResource(r2);
                lg.setScaleType(ImageView.ScaleType.FIT_CENTER);
                tl.addView(lg, new LinearLayout.LayoutParams(px(76), px(44)));
            } else {
                TextView lg = tv(ch != null ? ch[0] : "+ Tümü", 18, 0xFFE6E6EA, 700);
                lg.setGravity(Gravity.CENTER);
                tl.addView(lg, new LinearLayout.LayoutParams(px(90), px(44)));
            }
            // Kanal logoları koyu zemine göre tasarlandı: Gündüz temasında da kutucuk koyu kalır
            Drawable tn = T.light ? solid(0xFF2A2B31, 0, 0, px(12)) : rr(0x14FFFFFF, 0x1AFFFFFF, 1.5f, px(12));
            Drawable tf = T.light ? solid(0xFF3A3B43, T.ring, 3, px(12)) : rr(0x2EFFFFFF, 0xFFFFFFFF, 3, px(12));
            if (T.light && r2 == 0) ((TextView) tl.getChildAt(0)).setTextColor(0xFFE6E6EA);
            focusable(tl, tn, tf, 1.08f,
                    () -> {
                        if (ch == null) launch(a);
                        else openChannel(a, ch);
                    });
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, px(70), 1f);
            if (n < 6) tp.rightMargin = px(10);
            chGrid.addView(tl, tp);
            tiles.add(tl);
            n++;
        }
        // Kumanda: büyük karttan aşağı → küçük kanallar; onlardan aşağı → uygulama kartı, yukarı → büyük kart
        Card c = cardOf(a);
        infoBtn.setNextFocusRightId(id(pMain));
        if (!tiles.isEmpty()) pMain.setNextFocusDownId(tiles.get(0).getId());
        for (int i = 0; i < tiles.size(); i++) {
            View tl = tiles.get(i);
            tl.setNextFocusUpId(id(pMain));
            if (c != null) tl.setNextFocusDownId(c.getId());
            if (i == 0) tl.setNextFocusLeftId(id(infoBtn));
        }
    }
    /** Çocuk kilidi: kilitliyse PIN sorar, doğruysa go çalışır. true: kilitliydi (çağıran devam etmesin). */
    boolean gated(App a, Runnable go) {
        if (a == null || !Kilit.needs(this, a.pkg)) return false;
        Kilit.ask(this, a.label + " kilitli", go, null);
        return true;
    }

    void openChannel(App a, String[] ch) {
        if (gated(a, () -> openChannel(a, ch))) return;
        Uri u = TVPLUS.equals(a.pkg)
                ? Uri.parse("tvplus://tvplus.com.tr/tv-izle/" + ch[3])
                : Uri.parse("deep-link-open://live-player/tv-kanallari-tum/" + ch[4] + "?x=1");
        String key = "chUse_" + a.pkg + "_" + ch[0];
        long now = System.currentTimeMillis();
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).putString("chLast_" + a.pkg, ch[0])
                .putLong("chTime_" + a.pkg + "_" + ch[0], now).putLong("open_" + a.pkg, now).putString("last", a.pkg).apply();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u).setPackage(a.pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            launch(a); // uygulama bağlantıyı tanımazsa en azından uygulamayı aç
        }
    }

    void updatePanel(App a) {
        if (isChannelApp(a.pkg)) {
            mainVideo = secondVideo = null;
            showChannels(a);
            return;
        }
        chBox.setVisibility(View.GONE);
        mainChannel = null;
        if (thumbLp.height != px(390)) {
            thumbLp.height = px(390);
            thumbFrame.setLayoutParams(thumbLp);
        }
        pMain.setVisibility(View.VISIBLE);
        infoBtn.setNextFocusRightId(id(pMain));
        mainVideo = secondVideo = null;
        mainIsWatched = false;
        pProg.setVisibility(View.GONE);
        boolean yt = YT.equals(a.pkg);
        boolean prime = MediaListener.PRIME.equals(a.pkg);
        Watched w = (yt || prime) ? lastWatched(a.pkg) : null;
        if (w != null) {
            mainIsWatched = true;
            if (w.id != null) {
                mainVideo = new Net.Video();
                mainVideo.id = w.id;
                mainVideo.title = w.title;
            }
            badge.setText(w.channel != null ? w.channel : a.label);
            badge.setVisibility(View.VISIBLE);
            ((View) playIcon.getParent()).setVisibility(View.VISIBLE);
            // Oynarken MediaSession sürekli bilgi göndermez: konumu son kayıttan bu yana geçen süreyle tahmin et.
            boolean now = w.playing;
            long pos = w.pos;
            if (now && pos >= 0 && w.posTime > 0) pos += System.currentTimeMillis() - w.posTime;
            if (w.dur > 0 && pos > w.dur) pos = w.dur;
            pill.setText(now ? "Şu an oynatılıyor" : "Son izlenen · " + ago(w.time));
            pill.setVisibility(View.VISIBLE);
            pTitle.setText(w.title);
            metaLeft.setText((w.channel != null ? w.channel + " · " : "") + a.label);
            metaRight.setText(remaining(pos, w.dur));
            if (w.dur > 0 && pos >= 0) {
                pProg.set((float) pos / w.dur, lighten(a.color, 0.1f));
                pProg.setVisibility(View.VISIBLE);
            }
            thumb.setBackgroundColor(T.c(0xFF1E1E22));
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setPadding(0, 0, 0, 0);
            if (w.hasArt) loadFileInto(thumb, new File(getFilesDir(), MediaListener.artFor(a.pkg)), w.artTime);
            else if (w.id != null) loadInto(thumb, "https://i.ytimg.com/vi/" + w.id + "/hq720.jpg",
                    "https://i.ytimg.com/vi/" + w.id + "/mqdefault.jpg", px(800));
            else {
                thumb.setTag(null);
                thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
                thumb.setPadding(px(40), px(40), px(40), px(40));
                thumb.setImageDrawable(a.banner != null ? a.banner : a.icon);
            }
            // Kullanıcı isteği: altta abonelik videosu yok, yalnızca son izlenen
            secondVideo = null;
            otherLabel.setVisibility(View.GONE);
            pSecond.setVisibility(View.GONE);
            Card c = cardOf(a);
            pMain.setNextFocusDownId(c != null ? c.getId() : View.NO_ID);
            return;
        }
        // Akışı olmayan uygulama: uygulamanın TV tanıtım görseli (banner)
        badge.setVisibility(View.GONE);
        ((View) playIcon.getParent()).setVisibility(View.GONE);
        thumb.setTag(null);
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{lighten(a.color, 0.10f), darken(a.color, 0.55f)});
        thumb.setBackground(gd);
        Drawable art = a.banner != null ? a.banner : a.icon;
        if (a.iconType > 0) art = null;
        thumb.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = a.banner != null ? px(40) : px(70);
        thumb.setPadding(pad, pad, pad, pad);
        thumb.setImageDrawable(art);
        long opened = prefs.getLong("open_" + a.pkg, 0);
        if (yt) {
            pill.setText("İzlediğin son video burada görünür");
            pill.setVisibility(View.VISIBLE);
        } else if (opened > 0 && !SETTINGS_ID.equals(a.pkg)) {
            pill.setText("Son açıldı · " + whenText(opened));
            pill.setVisibility(View.VISIBLE);
        } else {
            pill.setVisibility(View.GONE);
        }
        pTitle.setText(a.label);
        metaLeft.setText(SETTINGS_ID.equals(a.pkg) ? "Kutunun ayarlarını aç" : "Uygulamayı açmak için OK");
        metaRight.setText("");
        otherLabel.setVisibility(View.GONE);
        pSecond.setVisibility(View.GONE);
        Card c = cardOf(a);
        pMain.setNextFocusDownId(c != null ? c.getId() : View.NO_ID);
    }

    void panelMainClick() {
        // Son izlenen: videonun kimliği biliniyorsa doğrudan o video açılır (YouTube kalınan yerden sürdürür),
        // bilinmiyorsa YouTube açılır; YouTube son oynatılanı kendisi gösterir.
        if (mainChannel != null && selected != null && isChannelApp(selected.pkg)) openChannel(selected, mainChannel);
        else if (selected != null && MediaListener.PRIME.equals(selected.pkg) && openPrimeTitle(selected)) return;
        else if (mainVideo != null) openVideo(mainVideo);
        else launch(selected);
    }

    /** Prime Video: son izlenen içeriğin sayfasını doğrudan açar (app.primevideo.com/detail?gti=…). */
    boolean openPrimeTitle(App a) {
        Watched w = lastWatched(a.pkg);
        return w != null && openPrimeTitle(a, w.gti);
    }

    boolean openPrimeTitle(App a, String gti) {
        if (gti == null) return false;
        if (gated(a, () -> openPrimeTitle(a, gti))) return true;
        prefs.edit().putString("last", a.pkg).putLong("open_" + a.pkg, System.currentTimeMillis()).apply();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://app.primevideo.com/detail?gti=" + gti))
                    .setPackage(a.pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    void loadFileInto(ImageView iv, File f, long version) {
        String key = "file:" + f.getName() + ":" + version;
        iv.setTag(key);
        Bitmap b = images.get(key);
        if (b != null) {
            iv.setImageBitmap(b);
            return;
        }
        iv.setImageDrawable(null); // yüklenene kadar başka içeriğin kapağı görünmesin
        bg(() -> {
            Bitmap bm = android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath());
            if (bm != null) ui(() -> {
                images.put(key, bm);
                if (key.equals(iv.getTag())) iv.setImageBitmap(bm);
            });
        });
    }

    void panelSecondClick() {
        if (secondVideo != null) openVideo(secondVideo);
    }

    void openVideo(Net.Video v) {
        if (Kilit.needs(this, YT)) {
            Kilit.ask(this, "YouTube kilitli", () -> openVideo(v), null);
            return;
        }
        prefs.edit().putString("last", YT).apply();
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + v.id + (v.at > 0 ? "&t=" + v.at / 1000 + "s" : "")))
                .setPackage(YT).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:" + v.id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception e2) {
                Toast.makeText(this, "Video açılamadı", Toast.LENGTH_SHORT).show();
            }
        }
    }

    void loadInto(ImageView iv, String url, String fallback, int maxW) {
        iv.setTag(url);
        Bitmap b = images.get(url);
        if (b != null) {
            iv.setImageBitmap(b);
            return;
        }
        iv.setImageDrawable(null);
        bg(() -> {
            Bitmap bm = Net.image(this, url, maxW);
            if (bm == null && fallback != null) bm = Net.image(this, fallback, maxW);
            final Bitmap res = bm;
            if (res != null) ui(() -> {
                images.put(url, res);
                if (url.equals(iv.getTag())) iv.setImageBitmap(res);
            });
        });
    }

    // ---------------------------------------------------------------- "Tümü" listesi

    void showOverlay() {
        overlay.removeAllViews();
        overlay.setBackgroundColor(T.c(0xFC09090C));
        overlay.setClickable(true);
        TextView t = tv("Tüm uygulamalar", 44, 0xFFFFFFFF, 800);
        overlay.addView(t, fl(W, W, px(96), px(70)));
        TextView back = tv("Geri tuşu ile kapat", 22, 0xFF8A8A92, 500);
        FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(W, W, Gravity.TOP | Gravity.END);
        bl.topMargin = px(86);
        bl.rightMargin = px(96);
        overlay.addView(back, bl);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        sv.setPadding(0, px(10), 0, px(60));
        LinearLayout grid = vbox();
        grid.setClipChildren(false);
        List<App> all = loadAllApps();
        int cols = 5;
        LinearLayout line = null;
        Card first = null;
        for (int i = 0; i < all.size(); i++) {
            if (i % cols == 0) {
                line = hbox();
                line.setClipChildren(false);
                grid.addView(line, new LinearLayout.LayoutParams(W, px(200)));
            }
            App a = all.get(i);
            Card c = new Card(this, a, true);
            c.setOnClickListener(v -> {
                hideOverlay();
                launch(a);
            });
            line.addView(c, new LinearLayout.LayoutParams(px(310), px(200)));
            if (first == null) first = c;
        }
        sv.addView(grid, new FrameLayout.LayoutParams(W, W));
        overlay.addView(sv, fl(M, M, px(76), px(150)));
        main.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        overlay.setVisibility(View.VISIBLE);
        if (first != null) first.requestFocus();
    }

    void hideOverlay() {
        if (overlay.getVisibility() != View.VISIBLE) return;
        overlay.setVisibility(View.GONE);
        overlay.removeAllViews();
        main.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        tumuBtn.requestFocus();
    }

    // ---------------------------------------------------------------- eylemler

    void launch(App a) {
        if (a == null) return;
        if (gated(a, () -> launch(a))) return;
        if (!SETTINGS_ID.equals(a.pkg)) prefs.edit().putString("last", a.pkg).putLong("open_" + a.pkg, System.currentTimeMillis()).apply();
        try {
            startActivity(a.launch);
        } catch (Exception e) {
            Toast.makeText(this, a.label + " açılamadı", Toast.LENGTH_SHORT).show();
        }
    }

    void appInfo(App a) {
        if (a == null) return;
        if (SETTINGS_ID.equals(a.pkg)) {
            openSettings(new Intent(Settings.ACTION_SETTINGS));
            return;
        }
        openSettings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg)));
    }

    void openSettings(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (i.resolveActivity(getPackageManager()) == null) i = new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Ayar sayfası açılamadı", Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------- saat, hava, RAM, yayın

    private boolean ilkBekliyor;
    /** "İyi akşamlar, Ad"; ad yoksa yalnızca selam. */
    static String selam(String ad) {
        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String g = hr >= 5 && hr < 12 ? "Günaydın" : hr >= 12 && hr < 18 ? "İyi günler" : hr >= 18 && hr < 23 ? "İyi akşamlar" : "İyi geceler";
        return ad.isEmpty() ? g : g + ", " + ad;
    }

    static String basHarf(String ad) {
        return ad.isEmpty() ? "" : ad.substring(0, ad.offsetByCodePoints(0, 1)).toUpperCase(TR);
    }

    void updateClock() {
        Date now = new Date();
        timeTv.setText(new SimpleDateFormat("HH:mm", TR).format(now));
        dateTv.setText(new SimpleDateFormat("EEE d MMM", TR).format(now));
        int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String name = Ayar.name(this).trim();
        greet.setText(selam(name));
        avatar.setText(basHarf(name));
        avatar.setVisibility(name.isEmpty() ? View.GONE : View.VISIBLE);
        if (weatherCode >= 0) weatherIcon.set(weatherIcon(weatherCode, hr), T.text(0xFFE8E8EE));
        if (T.sky) { // Gökyüzü teması: arka plan saatle birlikte değişir
            T = Tema.of(this);
            bg.invalidate();
        }
    }

    static int weatherIcon(int code, int hour) {
        boolean night = hour >= 19 || hour < 6;
        if (code == 0) return night ? Icons.MOON : Icons.SUN;
        if (code >= 95) return Icons.STORM;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return Icons.SNOW;
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return Icons.RAIN;
        return Icons.CLOUD;
    }

    /**
     * Hava durumu: önce MGM (resmi; seçilen ilin istasyon ölçümü + günlük tahmin), ulaşılamazsa Open-Meteo.
     * Karşılaştırma (20 Eki): şu an ikisi de 10°; tahminde Open-Meteo en yüksekleri 1–2° düşük veriyordu.
     */
    /**
     * MGM MeteoUyarı: bugün, yoksa yarın için şehrin il merkezini ya da ilçelerini kapsayan en yüksek seviyeli uyarı.
     * İlçe kodlarının ilk 3 hanesi ilin kodu. Ağ hatasında eski uyarı ekranda kalır.
     */
    void fetchWarnings() {
        String city = Ayar.city(this);
        String prefix = Ayar.cityInfo(this)[2].substring(0, 3);
        String[] days = {"today", "tomorrow"}, dayNames = {"bugün", "yarın"};
        String[] lv = {"yellow", "orange", "red"};
        for (int d = 0; d < 2; d++) {
            int level = 0;
            java.util.LinkedHashSet<String> what = new java.util.LinkedHashSet<>();
            try {
                org.json.JSONArray arr = new org.json.JSONArray(Net.mgm("meteoalarm/" + days[d]));
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    JSONObject towns = o.optJSONObject("towns"), weather = o.optJSONObject("weather");
                    if (towns == null || weather == null) continue;
                    for (int k = 0; k < 3; k++) {
                        org.json.JSONArray t = towns.optJSONArray(lv[k]);
                        boolean hit = false;
                        for (int j = 0; t != null && j < t.length() && !hit; j++) hit = String.valueOf(t.get(j)).startsWith(prefix);
                        if (!hit || k + 1 < level) continue;
                        if (k + 1 > level) {
                            level = k + 1;
                            what.clear();
                        }
                        org.json.JSONArray wt = weather.optJSONArray(lv[k]);
                        for (int j = 0; wt != null && j < wt.length(); j++) what.add(Net.alertText(wt.getString(j)));
                    }
                }
            } catch (Exception e) {
                android.util.Log.w("AnaEkran", "MGM uyarı alınamadı: " + e);
                return;
            }
            if (level > 0 || d == 1) {
                final int lvl = level;
                final String txt = TextUtils.join(", ", what), day = dayNames[d];
                ui(() -> {
                    if (city.equals(Ayar.city(this))) applyWarning(lvl, txt, day); // bu arada şehir değiştiyse eski ilin uyarısı gösterilmesin
                });
                return;
            }
        }
    }

    void applyWarning(int level, String what, String day) {
        warnLevel = level;
        warnWhat = what;
        warnDay = day;
        if (level == 0 || !Ayar.on(this, "warn")) {
            warnPill.setVisibility(View.GONE);
            return;
        }
        String[] names = {"", "Sarı", "Turuncu", "Kırmızı"};
        int[] fg = {0, 0xFFFFF08A, 0xFFFFD98A, 0xFFFF9AA8}, fill = {0, 0x40F7F739, 0x4DFFA51F, 0x59F94B65},
                edge = {0, 0xFFE8E04A, 0xFFFFC757, 0xFFF94B65};
        warnText.setText(names[level] + " uyarı · " + what + " · " + day);
        // Uyarı renkleri temadan bağımsız (MGM'nin renkleri); Gündüz'de yazı koyu olsun
        int text = T.light ? darken(edge[level], 0.45f) : fg[level];
        warnText.setTextColor(text);
        warnIcon.set(Icons.WARN, text);
        GradientDrawable g = new GradientDrawable();
        g.setColor(T.light ? withA(edge[level], 0x55) : fill[level]);
        g.setCornerRadius(px(32));
        g.setStroke(Math.max(1, px(2)), edge[level]);
        warnPill.setBackground(g);
        warnPill.setVisibility(View.VISIBLE);
        if (forecastBox.getVisibility() == View.VISIBLE) showForecast(true);
    }

    void fetchWeather() {
        bg(() -> {
            fetchWarnings();
            if (!fetchWeatherMgm() && !fetchWeatherOpenMeteo()) {
                // Açılışta ağ henüz hazır olmayabilir: 30 dk beklemeden 1 dk sonra tekrar dene.
                h.removeCallbacks(weatherRetry);
                h.postDelayed(weatherRetry, 60 * 1000L);
            }
        });
    }

    boolean fetchWeatherMgm() {
        String[] ci = Ayar.cityInfo(this);
        try {
            org.json.JSONArray now = new org.json.JSONArray(Net.mgm("sondurumlar?istno=" + ci[1]));
            JSONObject o = now.getJSONObject(0);
            double temp = o.optDouble("sicaklik", -9999);
            if (temp < -90) return false;
            String kod = o.optString("hadiseKodu", "");
            JSONObject g = new org.json.JSONArray(Net.mgm("tahminler/gunluk?istno=" + ci[2])).getJSONObject(0);
            int n = 0;
            while (n < 5 && g.has("tarihGun" + (n + 1))) n++;
            String[] days = new String[n], texts = new String[n];
            int[] codes = new int[n];
            long[] mx = new long[n], mn = new long[n];
            for (int i = 0; i < n; i++) {
                String k = g.optString("hadiseGun" + (i + 1), "");
                days[i] = g.getString("tarihGun" + (i + 1)).substring(0, 10);
                codes[i] = Net.mgmToWmo(k);
                texts[i] = Net.mgmText(k);
                mx[i] = Math.round(g.optDouble("enYuksekGun" + (i + 1), 0));
                mn[i] = Math.round(g.optDouble("enDusukGun" + (i + 1), 0));
            }
            long t = Math.round(temp);
            int wmo = Net.mgmToWmo(kod);
            String nowText = Net.mgmText(kod);
            ui(() -> applyWeather(ci[0], t, wmo, nowText, days, codes, texts, null, mx, mn, "MGM"));
            return true;
        } catch (Exception e) {
            android.util.Log.w("AnaEkran", "MGM hava durumu alınamadı: " + e);
            return false;
        }
    }

    boolean fetchWeatherOpenMeteo() {
        String[] ci = Ayar.cityInfo(this);
        try {
            String js = new String(Net.get("https://api.open-meteo.com/v1/forecast?latitude=" + ci[3] + "&longitude=" + ci[4]
                    + "&current=temperature_2m,weather_code"
                    + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                    + "&forecast_days=4&timezone=auto"), "UTF-8");
            JSONObject root = new JSONObject(js);
            JSONObject cur = root.getJSONObject("current");
            long t = Math.round(cur.getDouble("temperature_2m"));
            int code = cur.getInt("weather_code");
            JSONObject d = root.getJSONObject("daily");
            org.json.JSONArray dt = d.getJSONArray("time");
            int n = dt.length();
            String[] days = new String[n];
            int[] codes = new int[n], rain = new int[n];
            long[] mx = new long[n], mn = new long[n];
            for (int i = 0; i < n; i++) {
                days[i] = dt.getString(i);
                codes[i] = d.getJSONArray("weather_code").optInt(i, 3);
                mx[i] = Math.round(d.getJSONArray("temperature_2m_max").optDouble(i, 0));
                mn[i] = Math.round(d.getJSONArray("temperature_2m_min").optDouble(i, 0));
                rain[i] = d.getJSONArray("precipitation_probability_max").optInt(i, -1);
            }
            ui(() -> applyWeather(ci[0], t, code, null, days, codes, null, rain, mx, mn, "Open-Meteo"));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    void applyWeather(String city, long t, int code, String nowText, String[] days, int[] codes, String[] texts, int[] rain, long[] mx, long[] mn, String source) {
        if (!city.equals(Ayar.city(this))) return; // bu arada şehir değiştiyse eski şehrin sonucu gösterilmez
        weatherCode = code;
        weatherCity = city;
        weatherTv.setText(t + "° · " + city);
        SaverView.saveWeather(this, t, code, city, nowText, days, codes, mx, mn);
        fcDays = days;
        fcCodes = codes;
        fcText = texts;
        fcRain = rain;
        fcMax = mx;
        fcMin = mn;
        fcSource = source;
        if (forecastBox.getVisibility() == View.VISIBLE) showForecast(true);
        updateClock();
    }
    /** Saat kutusunun altındaki 3 günlük tahmin (bugün + 3 gün). */
    void showForecast(boolean show) {
        if (!show) {
            forecastBox.setVisibility(View.GONE);
            return;
        }
        forecastBox.removeAllViews();
        TextView head = tv(Ayar.city(this) + " · hava durumu" + (fcSource.isEmpty() ? "" : " · " + fcSource), 20, 0xFF8A8A92, 600);
        forecastBox.addView(head, lt(W, 0));
        if (warnLevel > 0 && Ayar.on(this, "warn")) {
            TextView wt = tv(new String[]{"", "Sarı", "Turuncu", "Kırmızı"}[warnLevel] + " uyarı (" + warnDay + "): " + warnWhat,
                    22, warnText.getCurrentTextColor(), 600);
            forecastBox.addView(wt, lt(W, px(12)));
            wt.setTextColor(warnText.getCurrentTextColor());
        }
        if (fcDays == null) {
            forecastBox.addView(tv("Tahmin yükleniyor…", 24, 0xFFE8E8EE, 500), lt(W, px(14)));
        } else {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            SimpleDateFormat out = new SimpleDateFormat("EEEE", TR);
            int hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            String today = in.format(new Date());
            String tomorrow = in.format(new Date(System.currentTimeMillis() + 24 * 3600 * 1000L));
            for (int i = 0; i < fcDays.length && i < 4; i++) {
                // Gün adı tarihe göre: MGM gece yarısına yakın bugünü listeden çıkarabiliyor
                String name;
                if (fcDays[i].equals(today)) name = "Bugün";
                else if (fcDays[i].equals(tomorrow)) name = "Yarın";
                else {
                    try {
                        name = out.format(in.parse(fcDays[i]));
                        name = name.substring(0, 1).toUpperCase(TR) + name.substring(1);
                    } catch (Exception e) {
                        name = fcDays[i];
                    }
                }
                LinearLayout r = hbox();
                r.addView(tv(name, 24, 0xFFFFFFFF, i == 0 ? 700 : 500), ll(px(170), W, 0, 0));
                r.addView(iv(weatherIcon(fcCodes[i], i == 0 ? hr : 12), 0xFFE8E8EE), ll(px(32), px(32), 0, px(16)));
                TextView temp = tv(fcMax[i] + "°", 24, 0xFFFFFFFF, 700);
                r.addView(temp, ll(px(64), W, 0, 0));
                r.addView(tv(fcMin[i] + "°", 24, 0xFF8A8A92, 500), ll(px(64), W, 0, px(10)));
                if (fcText != null) r.addView(tv(fcText[i], 20, fcCodes[i] >= 51 ? 0xFF7CB7FF : 0xFF8A8A92, 500), ll(W, W, 0, 0));
                else if (fcRain != null && fcRain[i] >= 0)
                    r.addView(tv("Yağış %" + fcRain[i], 20, fcRain[i] >= 50 ? 0xFF7CB7FF : 0xFF8A8A92, 500), ll(W, W, 0, 0));
                forecastBox.addView(r, lt(W, px(14)));
            }
        }
        forecastBox.setVisibility(View.VISIBLE);
    }

    // ---------------------------------------------------------------- ekran koruyucu

    void buildSaver(FrameLayout root) {
        saverRoot = root;
    }

    final Runnable saverLoop = new Runnable() {
        @Override
        public void run() {
            boolean busy = overlay.getVisibility() == View.VISIBLE;
            int min = Ayar.minutes(MainActivity.this);
            // Sistem koruyucusu açıksa o zaten bu ekranın üstünde de açılır: ikisi birden çalışmasın
            if (saver == null && resumed && !busy && min > 0 && !Ayar.systemSaverActive(MainActivity.this)
                    && System.currentTimeMillis() - lastInput > min * 60_000L) showSaver(Ayar.style(MainActivity.this));
            h.postDelayed(this, 30_000);
        }
    };

    void showSaver(int style) {
        if (saver != null) return;
        showForecast(false);
        saver = new SaverView(this, style, Ayar.saverClock(this));
        saver.setAlpha(0f);
        saverRoot.addView(saver, new FrameLayout.LayoutParams(M, M));
        saver.animate().alpha(1f).setDuration(800).start();
        saver.start();
        Uyku.idle = true;
        Uyku.onIdle(this);
    }

    void hideSaver() {
        lastInput = System.currentTimeMillis();
        if (saver != null) Uyku.idle = false;
        if (saver != null) {
            saver.stop();
            saver.animate().cancel();
            saverRoot.removeView(saver);
            saver = null;
        }
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        lastInput = System.currentTimeMillis();
        if (saver != null) {
            // Ekran koruyucu açıkken ilk tuş yalnızca onu kapatır (Son izlenen'de OK o içeriği açar)
            if (e.getAction() == android.view.KeyEvent.ACTION_UP) {
                Intent ok = saver.okIntent();
                int k = e.getKeyCode();
                hideSaver();
                if (ok != null && (k == android.view.KeyEvent.KEYCODE_DPAD_CENTER || k == android.view.KeyEvent.KEYCODE_ENTER)) {
                    try {
                        startActivity(ok);
                    } catch (Exception ignored) {}
                }
            }
            return true;
        }
        if (moving != null && moveKey(e)) return true;
        // TV tuşu → TV+ (erişilebilirlik servisi kapalıysa da ana ekrandayken çalışsın)
        if (TvKeyService.isTvKey(e.getKeyCode()) && !Kumanda.KUTU.equals(Kumanda.target(this, Kumanda.TV))) {
            if (e.getAction() == android.view.KeyEvent.ACTION_UP && e.getRepeatCount() == 0) TvKeyService.openTvPlus(this);
            return true;
        }
        // Kumanda OK'u basılı tutunca Android tekrar eden tuşa "uzun basma" bayrağı koyar: zamanlayıcıyı beklemeden taşımaya geç
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.isLongPress()
                && (e.getKeyCode() == android.view.KeyEvent.KEYCODE_DPAD_CENTER || e.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER)
                && getCurrentFocus() instanceof Card && getCurrentFocus().getParent() == row) {
            Card c = (Card) getCurrentFocus();
            if (SETTINGS_ID.equals(c.app.pkg)) cardMenu(c.app);
            else startMove(c);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ---------------------------------------------------------------- özel görünümler

    /** Dikey beyazdan griye geçişli büyük başlık. */
    static final class GradText extends TextView {
        int top = 0xFFFFFFFF, bottom = 0xFFB4B4BC;

        GradText(Context c) {
            super(c);
        }

        @Override
        protected void onSizeChanged(int w, int hgt, int ow, int oh) {
            super.onSizeChanged(w, hgt, ow, oh);
            getPaint().setShader(new LinearGradient(0, hgt * 0.1f, 0, hgt * 0.85f, top, bottom, Shader.TileMode.CLAMP));
        }
    }

    /** İnce izleme ilerleme çubuğu. */
    final class ProgressLine extends View {
        float v;
        int color = 0xFFE53935;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        ProgressLine(Context c) {
            super(c);
        }

        void set(float value, int col) {
            v = Math.max(0, Math.min(1, value));
            color = col;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), r = hh / 2f;
            p.setColor(T.c(0x26FFFFFF));
            c.drawRoundRect(0, 0, w, hh, r, r, p);
            p.setColor(color);
            if (v > 0) c.drawRoundRect(0, 0, Math.max(hh, w * v), hh, r, r, p);
        }
    }

    /** Arka plan: sağ üstte seçili uygulamanın renginde ışık, seçili kartın altında parıltı. */
    final class HeroBg extends View {
        int color = accent;
        float glowX = -1;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        HeroBg(Context c) {
            super(c);
        }

        void setColor(int c) {
            color = c;
            invalidate();
        }

        void setGlowX(float x) {
            glowX = x;
            invalidate();
        }

        Path hills;
        int hillsW;

        /** Yayla/Gökyüzü temalarında altta silik sıradağ (ekran koruyucudakine benzer, durağan). */
        Path hills(float w, float hgt) {
            if (hills != null && hillsW == (int) w) return hills;
            java.util.Random r = new java.util.Random(29);
            Path pa = new Path();
            int n = 14;
            float seg = w / n;
            float[] ys = new float[n + 1];
            for (int i = 0; i <= n; i++) ys[i] = hgt * (i % 2 == 0 ? 0.62f - 0.12f * r.nextFloat() : 0.74f - 0.06f * r.nextFloat());
            pa.moveTo(0, hgt);
            pa.lineTo(0, ys[0]);
            for (int i = 1; i <= n; i++) {
                float x0 = (i - 1) * seg, x1 = i * seg;
                boolean fromPeak = (i - 1) % 2 == 0;
                if (fromPeak) pa.cubicTo(x0 + seg * 0.15f, ys[i - 1], x1 - seg * 0.45f, ys[i], x1, ys[i]);
                else pa.cubicTo(x0 + seg * 0.45f, ys[i - 1], x1 - seg * 0.15f, ys[i], x1, ys[i]);
            }
            pa.lineTo(w, hgt);
            pa.close();
            hillsW = (int) w;
            return hills = pa;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), hgt = getHeight();
            int sh = T.shade & 0x00FFFFFF;
            // Temanın zemini (Gece'de düz siyah)
            p.setShader(new LinearGradient(0, 0, 0, hgt, T.top, T.bot, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, hgt, p);
            p.setShader(null);

            // Seçili uygulamanın renginde sağ üst ışık (temaya göre güçlü ya da hafif)
            int ga = (int) (225 * T.glow), gb = (int) (110 * T.glow);
            p.setShader(new RadialGradient(w * 0.84f, hgt * 0.08f, w * 0.55f,
                    new int[]{withA(darken(color, 0.05f), ga), withA(darken(color, 0.45f), gb), withA(darken(color, 0.7f), 0)},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, hgt, p);
            // Yazılar okunsun diye soldan ve alttan temanın gölge rengiyle karartma
            p.setShader(new LinearGradient(0, 0, w * 0.62f, 0, new int[]{0xF2000000 | sh, 0xA6000000 | sh, sh},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, hgt, p);
            p.setShader(new LinearGradient(0, hgt * 0.50f, 0, hgt, sh, (T.hills ? 0x99000000 : 0xE6000000) | sh, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, hgt, p);
            if (T.hills) { // silüet karartmaların üstünde: kartların arkasında belirgin dursun
                p.setShader(null);
                p.setColor(withA(T.sky ? mix(T.bot, 0xFF05070C, 0.55f) : lighten(T.bot, 0.12f), 0xCC));
                c.drawPath(hills(w, hgt), p);
            }            if (glowX >= 0) {
                float gy = hgt * 0.755f;
                p.setShader(new RadialGradient(glowX, gy, 430 * s,
                        new int[]{withA(color, (int) (150 * Math.max(0.5f, T.glow))), withA(darken(color, 0.25f), 55), withA(color, 0)},
                        new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(0, gy - 430 * s, w, gy + 430 * s, p);
            }
            p.setShader(null);
        }
    }

    /** Koyu yatay uygulama kartı: solda ikon, yanında ad. Odaklanınca büyür ve beyaz kenar alır. */
    final class Card extends View {
        final App app;
        final boolean inGrid;
        float f;
        ValueAnimator an;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint ip = new Paint();
        final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();
        final Path clip = new Path();
        int strip;
        Bitmap feather;

        /** Simgeyi kenarlarında %14 boyunca saydamlaşacak şekilde bir kez çizip saklar (boyut değişince yeniden). */
        Bitmap featheredIcon(int size) {
            if (size <= 0 || app.icon == null) return null;
            if (feather != null) return feather; // her zaman odaklı boyutta çizildi; küçük boyutta ölçeklenerek kullanılır
            try {
                int big = Math.max(size, Math.round(px(176) * 0.57f)); // odaklı (büyük) boyutta çiz, küçükte ölçeklenir
                Bitmap b = Bitmap.createBitmap(big, big, Bitmap.Config.ARGB_8888);
                Canvas cc = new Canvas(b);
                Rect old = app.icon.copyBounds();
                app.icon.setBounds(0, 0, big, big);
                app.icon.draw(cc);
                app.icon.setBounds(old);
                Paint m = new Paint(Paint.ANTI_ALIAS_FLAG);
                m.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
                int[] cols = {0x00000000, 0xFF000000, 0xFF000000, 0x00000000};
                float[] pos = {0f, 0.14f, 0.86f, 1f};
                m.setShader(new LinearGradient(0, 0, big, 0, cols, pos, Shader.TileMode.CLAMP));
                cc.drawRect(0, 0, big, big, m);
                m.setShader(new LinearGradient(0, 0, 0, big, cols, pos, Shader.TileMode.CLAMP));
                cc.drawRect(0, 0, big, big, m);
                if (feather != null) feather.recycle();
                feather = b;
                return b;
            } catch (Exception e) {
                return null;
            }
        }

        /** Şerit rengi: simgenin köşe pikseli (simgenin kendi zemini); saydamsa uygulamanın koyu rengi. */
        int stripColor() {
            if (strip != 0) return strip;
            if (app.iconType > 0 || app.icon == null) return strip = 0xFF3A3F4A;
            try {
                Bitmap b = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
                Canvas cc = new Canvas(b);
                Rect old = app.icon.copyBounds();
                app.icon.setBounds(0, 0, 48, 48);
                app.icon.draw(cc);
                app.icon.setBounds(old);
                // Dört kenarın ortasından (köşe yuvarlaklığından uzak) örnek al, opak olanların ortalaması
                int[][] pts = {{24, 3}, {24, 44}, {3, 24}, {44, 24}};
                int rs = 0, gs = 0, bs = 0, n = 0;
                for (int[] q : pts) {
                    int px0 = b.getPixel(q[0], q[1]);
                    if (Color.alpha(px0) > 200) { rs += Color.red(px0); gs += Color.green(px0); bs += Color.blue(px0); n++; }
                }
                b.recycle();
                strip = n >= 2 ? Color.rgb(rs / n, gs / n, bs / n) : darken(app.color, 0.35f);
            } catch (Exception e) {
                strip = darken(app.color, 0.35f);
            }
            return strip;
        }

        Card(Context c, App a, boolean inGrid) {
            super(c);
            app = a;
            this.inGrid = inGrid;
            setFocusable(true);
            setClickable(true);
            tp.setColor(T.text(0xFFFFFFFF));
            tp.setTypeface(tf(700));
            if (inGrid) setOnFocusChangeListener((v, g) -> {
                if (g) {
                    View sv = (View) getParent().getParent().getParent();
                    if (sv instanceof ScrollView) {
                        View line = (View) getParent();
                        int top = line.getTop() - px(10), bottom = line.getBottom() + px(60);
                        ScrollView s = (ScrollView) sv;
                        if (bottom > s.getScrollY() + s.getHeight()) s.smoothScrollTo(0, bottom - s.getHeight());
                        else if (top < s.getScrollY()) s.smoothScrollTo(0, Math.max(0, top));
                    }
                }
            });
        }

        @Override
        protected void onFocusChanged(boolean gain, int dir, Rect prev) {
            super.onFocusChanged(gain, dir, prev);
            if (an != null) an.cancel();
            an = ValueAnimator.ofFloat(f, gain ? 1f : 0f);
            an.setDuration(170);
            an.addUpdateListener(v -> {
                f = (float) v.getAnimatedValue();
                invalidate();
            });
            an.start();
            setTranslationZ(gain ? px(8) : 0);
        }

        @Override
        protected void onDraw(Canvas c) {
            drawCard(c);
            if (moving == this) drawMove(c);
        }

        final Paint mp = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF mr = new RectF();

        /** Taşıma modu: sarı dış hale, üstte "Taşınıyor · N. sıra", iki yanda ‹ › (şerit kırpmadığı için kartın dışına taşar). */
        void drawMove(Canvas c) {
            float Wd = getWidth(), H = getHeight();
            float tw = px(270) * 1.08f, th = px(152) * 1.08f;
            mr.set((Wd - tw) / 2f, (H - th) / 2f, (Wd + tw) / 2f, (H + th) / 2f);
            float rad = px(23);
            mp.setStyle(Paint.Style.STROKE);
            mp.setStrokeWidth(px(6));
            mp.setColor(0x8CFFD23C);
            mr.inset(-px(9), -px(9));
            c.drawRoundRect(mr, rad + px(9), rad + px(9), mp);
            mr.inset(px(9), px(9));
            mp.setStyle(Paint.Style.FILL);
            // Rozet
            int pos = row.indexOfChild(this) + 1;
            String b = "Taşınıyor · " + pos + ". sıra";
            mp.setTypeface(tf(800));
            mp.setTextSize(px(19));
            float bw = mp.measureText(b) + px(28), bh = px(34), bx = mr.left, by = mr.top - bh - px(4);
            mp.setColor(0xFFFFD23C);
            c.drawRoundRect(bx, by, bx + bw, by + bh, px(10), px(10), mp);
            mp.setColor(0xFF1A1400);
            c.drawText(b, bx + px(14), by + bh / 2f - (mp.descent() + mp.ascent()) / 2f, mp);
            // Oklar (gidilemeyen yöndeki ok gösterilmez)
            float ar = px(29), cy = mr.centerY();
            if (pos > 1) arrow(c, mr.left - px(4), cy, ar, -1);
            if (pos < movableCount()) arrow(c, mr.right + px(4), cy, ar, 1);
        }

        void arrow(Canvas c, float cx, float cy, float r, int dir) {
            mp.setStyle(Paint.Style.FILL);
            mp.setColor(0xFFFFFFFF);
            c.drawCircle(cx, cy, r, mp);
            mp.setStyle(Paint.Style.STROKE);
            mp.setStrokeWidth(px(5));
            mp.setStrokeCap(Paint.Cap.ROUND);
            mp.setColor(0xFF111114);
            float s = r * 0.32f;
            c.drawLine(cx - dir * s * 0.5f, cy - s, cx + dir * s * 0.5f, cy, mp);
            c.drawLine(cx + dir * s * 0.5f, cy, cx - dir * s * 0.5f, cy + s, mp);
            mp.setStyle(Paint.Style.FILL);
        }

        void drawCard(Canvas c) {
            float Wd = getWidth(), H = getHeight();
            Bitmap tb = LogoTiles.get(getContext(), app);
            if (tb != null) {
                // Logolu kutucuk: uygulamanın kendi afişi (bazılarında marka renginde zemin); odakta %8 büyür, beyaz çerçeve
                float tw = px(270) * (1 + 0.08f * f), th = px(152) * (1 + 0.08f * f);
                r.set((Wd - tw) / 2f, (H - th) / 2f, (Wd + tw) / 2f, (H + th) / 2f);
                float rad = px(20);
                c.save();
                clip.reset();
                clip.addRoundRect(r, rad, rad, Path.Direction.CW);
                c.clipPath(clip);
                ip.reset();
                ip.setFilterBitmap(true);
                c.drawBitmap(tb, null, r, ip);
                c.restore();
                if (f > 0) {
                    p.setShader(null);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(px(4));
                    p.setColor(withA(T.ring, (int) (255 * f)));
                    RectF rs = new RectF(r);
                    rs.inset(-px(3), -px(3));
                    c.drawRoundRect(rs, rad + px(3), rad + px(3), p);
                    p.setStyle(Paint.Style.FILL);
                }
                return;
            }
            float cw = px(270) + (px(306) - px(270)) * f, ch = px(150) + (px(176) - px(150)) * f;
            float l = (Wd - cw) / 2f, t = (H - ch) / 2f;
            r.set(l, t, l + cw, t + ch);
            float rad = px(22);

            p.setShader(null);
            p.setStyle(Paint.Style.FILL);
            p.setColor(mix(T.c(0xF21A1A1E), T.c(0xFF26262B), f));
            c.drawRoundRect(r, rad, rad, p);
            // Eğik kesimli şerit (\): orijinal logo çerçevesiz, kesimin içine tam sığar; üstte cam parlaması
            float sw = ch * 0.9f;
            c.save();
            clip.reset();
            clip.addRoundRect(r, rad, rad, Path.Direction.CW);
            c.clipPath(clip);
            Path cut = new Path();
            cut.moveTo(r.left, r.top);
            cut.lineTo(r.left + sw * 0.62f, r.top);
            cut.lineTo(r.left + sw, r.bottom);
            cut.lineTo(r.left, r.bottom);
            cut.close();
            c.clipPath(cut);
            p.setColor(stripColor());
            c.drawRect(r.left, r.top, r.left + sw, r.bottom, p);
            // Logo: yükseklik %57; sağ üst köşesi eğik çizginin içinde kalacak şekilde (hesap: s ≤ 0.57·yükseklik)
            float is = ch * 0.57f, ix = r.left + ch * 0.06f, iy = r.centerY() - is / 2f;
            if (app.iconType > 0) {
                float gs = is * 0.8f;
                Icons.draw(c, app.iconType, ix + (is - gs) / 2f, r.centerY() - gs / 2f, gs, 0xFFE6EAF2, ip);
            } else if (app.icon != null) {
                // Kenarları yumuşatılmış simge: kendi zemini şeride karışır, arkada kare çizgisi kalmaz
                Bitmap fb = featheredIcon(Math.round(is));
                if (fb != null) {
                    ip.reset();
                    ip.setFilterBitmap(true);
                    ip.setAntiAlias(true);
                    c.drawBitmap(fb, null, new RectF(ix, iy, ix + is, iy + is), ip);
                }
            }
            // Cam etkisi: üst yarıda yumuşak parlama + ince çapraz yansıma
            p.setShader(new LinearGradient(0, r.top, 0, r.top + ch * 0.5f, 0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.drawRect(r.left, r.top, r.left + sw, r.top + ch * 0.5f, p);
            p.setShader(null);
            c.save();
            c.rotate(28, r.left + sw * 0.25f, r.centerY());
            p.setColor(0x16FFFFFF);
            c.drawRect(r.left + sw * 0.18f, r.top - ch, r.left + sw * 0.30f, r.bottom + ch, p);
            c.restore();            c.restore();

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, px(1.5f)));
            p.setColor(T.c(0x14FFFFFF));
            c.drawRoundRect(r, rad, rad, p);
            if (f > 0) {
                p.setStrokeWidth(px(4));
                p.setColor(withA(T.ring, (int) (255 * f)));
                RectF rs = new RectF(r);
                rs.inset(px(2), px(2));
                c.drawRoundRect(rs, rad - px(2), rad - px(2), p);
            }
            p.setStyle(Paint.Style.FILL);

            // Ad: şeridin sağında, gerekirse iki satır
            tp.setTextSize(px(23) + px(2) * f);
            float tx = r.left + sw + px(16);
            int tw = (int) Math.max(1, r.right - px(14) - tx);
            android.text.StaticLayout sl = android.text.StaticLayout.Builder.obtain(app.label, 0, app.label.length(), tp, tw)
                    .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build();
            c.save();
            c.translate(tx, r.centerY() - sl.getHeight() / 2f);
            sl.draw(c);
            c.restore();        }
    }
}
