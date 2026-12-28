package com.anaekran.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;

/** Ana ekranın kendi ayarları: solda bölümler, sağda o bölümün satırları. */
public class SettingsActivity extends Activity {
    static final int W = ViewGroup.LayoutParams.WRAP_CONTENT, M = ViewGroup.LayoutParams.MATCH_PARENT;

    interface Value { String get(); }

    static final class Row {
        final String label;
        final Value value;
        final Runnable click;
        final boolean toggle;
        String sub;
        View custom;

        Row(String label, Value value, Runnable click, boolean toggle) {
            this.label = label;
            this.value = value;
            this.click = click;
            this.toggle = toggle;
        }

        Row sub(String s) {
            sub = s;
            return this;
        }

        /** Satır yerine bilgi kartı (odaklanmaz). */
        static Row view(View v) {
            Row r = new Row("", () -> "", null, false);
            r.custom = v;
            return r;
        }
    }

    static final int KISISEL = 0, KORUYUCU = 1, UYKU = 2, ANA = 3, GORUNUM = 4, KUMANDA = 5, KILIT = 6, BAGLANTI = 7, BAKIM = 8, HAKKINDA = 9;

    float s = 1f;
    LinearLayout cats, rows;
    TextView rowsTitle, note;
    FrameLayout root, preview;
    SaverView previewView;
    int current = -1;
    final List<View> catViews = new ArrayList<>();
    final String[] catNames = {"Kişisel", "Ekran koruyucu", "Uyku ve kapanma", "Ana ekran", "Görünüm", "Kumanda", "Çocuk kilidi", "Bağlantı", "Bakım", "Hakkında"};
    final int[] catIcons = {Icons.USER, Icons.MOON, Icons.CLOCK, Icons.HOME, Icons.DISPLAY, Icons.REMOTE, Icons.LOCK, Icons.WIFI, Icons.CHIP, Icons.INFO};

    int px(float v) {
        return Math.round(v * s);
    }

    SharedPreferences ayar() {
        return Ayar.p(this);
    }

    SharedPreferences home() {
        return getSharedPreferences("anaekran", MODE_PRIVATE);
    }

    static GradientDrawable rr(int fill, int stroke, float sw, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(r);
        if (sw > 0) g.setStroke(Math.round(sw), stroke);
        return g;
    }

    TextView tv(String t, float size, int color, int weight) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(size));
        v.setTextColor(color);
        v.setTypeface(Typeface.create(Typeface.SANS_SERIF, weight, false));
        v.setSingleLine(true);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return v;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        s = Math.max(dm.widthPixels, dm.heightPixels) / 1920f;

        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0D0E12);
        LinearLayout split = new LinearLayout(this);
        split.setPadding(px(96), px(70), px(96), px(70));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView head = tv("Ayarlar", 52, 0xFFFFFFFF, 700);
        left.addView(head, lp(W, W, 0, px(10), 0, px(36)));
        cats = new LinearLayout(this);
        cats.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < catNames.length; i++) {
            final int idx = i;
            LinearLayout c = new LinearLayout(this);
            c.setGravity(Gravity.CENTER_VERTICAL);
            c.setPadding(px(24), 0, px(24), 0);
            c.setFocusable(true);
            c.setId(View.generateViewId());
            Icons.IconView ic = new Icons.IconView(this, catIcons[i], 0xFF9A9AA6);
            c.addView(ic, new LinearLayout.LayoutParams(px(30), px(30)));
            TextView t = tv(catNames[i], 28, 0xFF9A9AA6, 500);
            c.addView(t, lp(W, W, px(18), 0, 0, 0));
            c.setOnFocusChangeListener((v, f) -> {
                v.setBackground(f ? rr(0xFFFFFFFF, 0, 0, px(16)) : idx == current ? rr(0x1FFFFFFF, 0, 0, px(16)) : null);
                t.setTextColor(f ? 0xFF111114 : idx == current ? 0xFFFFFFFF : 0xFF9A9AA6);
                ic.set(catIcons[idx], f ? 0xFF111114 : idx == current ? 0xFFFFFFFF : 0xFF9A9AA6);
                if (f && !rebuilding) show(idx);
            });
            c.setOnClickListener(v -> focusRows());
            cats.addView(c, lp(M, px(72), 0, 0, 0, px(6)));
            catViews.add(c);
        }
        left.addView(cats, new LinearLayout.LayoutParams(M, W));
        split.addView(left, new LinearLayout.LayoutParams(px(470), M));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setBackground(rr(0xFF17181E, 0, 0, px(28)));
        right.setPadding(px(36), px(30), px(36), px(30));
        rowsTitle = tv("", 34, 0xFFFFFFFF, 700);
        right.addView(rowsTitle, lp(W, W, px(20), 0, 0, px(20)));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setClipToPadding(false);
        sv.setPadding(px(6), px(6), px(6), px(6));
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        sv.addView(rows, new FrameLayout.LayoutParams(M, W));
        right.addView(sv, new LinearLayout.LayoutParams(M, 0, 1f));
        note = tv("", 22, 0xFF7A7A86, 400);
        note.setSingleLine(false);
        right.addView(note, lp(M, W, px(20), px(12), px(20), 0));
        split.addView(right, lp(0, M, px(40), 0, 0, 0, 1f));
        root.addView(split, new FrameLayout.LayoutParams(M, M));
        setContentView(root);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);

        int start = Math.max(0, Math.min(catNames.length - 1, getIntent().getIntExtra("cat", 0)));
        show(start);
        catViews.get(start).requestFocus();
        if (Kilit.settingsNeeds(this)) { // çocuk kilidi: ayarlar da kilitli
            root.setVisibility(View.INVISIBLE);
            root.post(() -> Kilit.ask(this, "Ayarlar kilitli", () -> root.setVisibility(View.VISIBLE), this::finish));
        }
    }

    LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(l, t, r, b);
        return p;
    }

    LinearLayout.LayoutParams lp(int w, int h, int l, int t, int r, int b, float weight) {
        LinearLayout.LayoutParams p = lp(w, h, l, t, r, b);
        p.weight = weight;
        return p;
    }

    void focusRows() {
        for (int i = 0; i < rows.getChildCount(); i++)
            if (rows.getChildAt(i).isFocusable()) {
                rows.getChildAt(i).requestFocus();
                return;
            }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (eskiEvBekle) {
            eskiEvBekle = false;
            android.content.pm.ApplicationInfo e = EskiEv.bul(this);
            if (e != null && e.enabled) {
                EskiEv.don(this);
                return;
            }
        }
        if (current >= 0) refresh(); // Android ayarlarından dönünce (ör. bildirim erişimi) değerler tazelensin
    }

    // ---------------------------------------------------------------- bölümler

    void show(int idx) {
        int old = current;
        current = idx;
        // Önceki seçili bölümün arka planını temizle
        if (old >= 0 && old != idx) catViews.get(old).getOnFocusChangeListener().onFocusChange(catViews.get(old), catViews.get(old).hasFocus());
        rowsTitle.setText(catNames[idx]);
        refresh();
    }

    boolean rebuilding;

    void refresh() {
        View f = getCurrentFocus();
        int focusedRow = f != null && f.getParent() == rows ? rows.indexOfChild(f) : -1;
        // Satırlar silinirken odak bir anlığına soldaki bölüme kayar; o bölüme geçilmesin
        rebuilding = true;
        cats.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        rows.removeAllViews();
        List<Row> list = rowsFor(current);
        int catId = catViews.get(current).getId();
        for (Row r : list) rows.addView(rowView(r, catId));
        // Bölümden sağa basınca hep ilk satıra gidilsin (en yakın satıra değil)
        View first = null, last = null;
        for (int i = 0; i < rows.getChildCount(); i++) {
            View c = rows.getChildAt(i);
            if (!c.isFocusable()) continue; // bilgi kartları
            if (first == null) first = c;
            last = c;
        }
        if (first != null) {
            first.setId(View.generateViewId());
            if (last.getId() == View.NO_ID) last.setId(View.generateViewId());
            catViews.get(current).setNextFocusRightId(first.getId());
            // İlk satırdan yukarı / son satırdan aşağı basınca odak soldaki başka bölüme kaçıp sayfayı değiştirmesin
            first.setNextFocusUpId(first.getId());
            last.setNextFocusDownId(last.getId());
        }
        note.setText(noteFor(current));
        if (focusedRow >= 0 && focusedRow < rows.getChildCount()) rows.getChildAt(Math.min(focusedRow, rows.getChildCount() - 1)).requestFocus();
        cats.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        rebuilding = false;
    }

    String noteFor(int idx) {
        switch (idx) {
            case 0: return "Şehir değişince hava durumu o ilin MGM istasyonundan gelir.";
            case 1:
                if (Ayar.everywhere(this) && !Ayar.canWriteSystem(this))
                    return "Diğer uygulamalarda çalışması için kurulumda verilen bir izin gerekiyor; şimdilik yalnızca ana ekranda çalışır.";
                return "Video oynarken ekran koruyucu açılmaz. Herhangi bir tuş kapatır.";
            case UYKU: return "Bu ayarlar \"Ekran koruyucu\"dan buraya taşındı.";
            case ANA: return (MainActivity.isRihtim(this) ? "Kapatılan sıra silinmez; açınca kanalların ve izlediklerin geri gelir. " : "") + "Kartları taşımak ya da gizlemek için ana ekranda karta OK'u basılı tut.";
            case KUMANDA:
                return Kumanda.serviceOn(this) ? "OK ile tuşa başka uygulama ata. Tuşlar kilitli uygulamada PIN sorar."
                        : "Servis kapalı: tuşlar şimdilik kutunun kendi ayarıyla çalışıyor.";
            case KILIT: return "PIN unutulursa kurulum bilgisayarından sıfırlanabilir. Kumanda tuşlarıyla açılınca da PIN sorulur.";
            case BAGLANTI: return "Kopmalar bağlantı izleyicisinin kaydından okunur.";
            case BAKIM: return "RAM boşaltma, arka planda bekleyen uygulamaları Ayarlar'dan zorla durdurur; açık ve oynatan uygulamalara dokunmaz.";
            default: return "";
        }
    }

    List<Row> rowsFor(int idx) {
        List<Row> l = new ArrayList<>();
        switch (idx) {
            case 0:
                l.add(new Row("Ad", () -> Ayar.name(this).isEmpty() ? "Yok" : Ayar.name(this), this::editName, false));
                l.add(new Row("Şehir", () -> Ayar.city(this), this::pickCity, false));
                break;
            case 1:
                l.add(new Row("Stil", () -> Ayar.STYLES[Ayar.style(this)], () -> pick("Stil", Ayar.STYLES, Ayar.style(this), w -> {
                    ayar().edit().putInt("saverStyle", w).apply();
                }), false));
                l.add(new Row("Başlama süresi", () -> Ayar.minutesText(Ayar.minutes(this)), this::pickMinutes, false));
                l.add(new Row("Diğer uygulamalarda da çalışsın", () -> Ayar.everywhere(this) ? "1" : "0", () -> {
                    ayar().edit().putBoolean("saverEverywhere", !Ayar.everywhere(this)).commit();
                    applySystem();
                }, true));
                l.add(new Row("Saati göster", () -> Ayar.saverClock(this) ? "1" : "0",
                        () -> ayar().edit().putBoolean("saverClock", !Ayar.saverClock(this)).apply(), true));
                l.add(new Row("Şimdi dene", () -> "", this::showPreview, false));
                break;
            case UYKU:
                l.add(new Row("Uyku zamanlayıcısı", () -> Uyku.timerText(this), () -> pickTimer(this, this::refresh), false)
                        .sub(Uyku.remainText(this) != null ? Uyku.remainText(this) + " · ana ekrandaki Ayarlar düğmesinden de kurulur"
                                : "Ana ekrandaki Ayarlar düğmesinden de kurulur"));
                l.add(new Row("Her gece kapat", () -> Uyku.nightText(Uyku.night(this)), this::pickNight, false)
                        .sub("O saatte bir şey oynuyorsa 1 dk önce uyarır"));
                l.add(new Row("Kapanmadan önce RAM'i boşalt", () -> Uyku.cleanFirst(this) ? "1" : "0",
                        () -> ayar().edit().putBoolean("sleepClean", !Uyku.cleanFirst(this)).apply(), true));
                break;
            case ANA: {
                if (MainActivity.isRihtim(this)) {
                    l.add(new Row("\"Devam et\" sırası", () -> Ayar.on(this, Ayar.DEVAM_SIRA) ? "1" : "0",
                            () -> cevir(Ayar.DEVAM_SIRA), true).sub("YouTube ve Prime Video'da yarım kalanlar"));
                    if (Kumanda.installed(this, MainActivity.TVPLUS)) { // TV+ yoksa kanal sırası da yok
                        l.add(new Row("\"Şu an TV'de\" sırası", () -> Ayar.on(this, Ayar.TV_SIRA) ? "1" : "0",
                                () -> cevir(Ayar.TV_SIRA), true).sub("TV+ kanallarında oynayan programlar"));
                        l.add(new Row("Üstte hangisi olsun", () -> Ayar.UST[Ayar.ust(this)], () -> pick("Üstte hangisi olsun", Ayar.UST, Ayar.ust(this),
                                w -> ayar().edit().putInt("siraUst", w).apply()), false));
                    }
                }
                String boot = ayar().getString("bootApp", "");
                l.add(new Row("Kutu açılınca başlat", () -> boot.isEmpty() || !Kumanda.installed(this, boot) ? "Kapalı" : Kumanda.label(this, boot),
                        this::pickBootApp, false).sub("Açılışta ana ekran yerine bu uygulama açılır · Geri ile ana ekrana dönülür"));
                Set<String> hidden = home().getStringSet("hidden", new java.util.HashSet<>());
                l.add(new Row("Gizlenen uygulamalar", () -> hidden.isEmpty() ? "Yok" : hidden.size() + " uygulama", this::hiddenApps, false));
                l.add(new Row("Kart sırasını sıfırla", () -> home().contains("order") ? "" : "Varsayılan", () -> {
                    home().edit().remove("order").apply();
                    Toast.makeText(this, "Kartlar varsayılan sıraya döndü", Toast.LENGTH_SHORT).show();
                    refresh();
                }, false));
                l.add(new Row("Eski ana ekrana dön", () -> "", this::stockHome, false));
                break;
            }
            case GORUNUM:
                l.add(new Row("Tema", () -> MainActivity.isRihtim(this) ? RIHTIM_NAME : Tema.NAMES[Tema.selected(this)],
                        this::pickTheme, false).sub("Rıhtım: tam ekran görsel + altta uygulama çubuğu · diğerleri klasik ekran"));
                if (MainActivity.isRihtim(this)) { // klasik ekranlar bu iki ayarı kullanmaz
                    l.add(new Row("Yazı boyutu", () -> Ayar.YAZI[Ayar.yazi(this)], () -> pick("Yazı boyutu", Ayar.YAZI, Ayar.yazi(this),
                            w -> ayar().edit().putInt("yaziBoyu", w).apply()), false).sub("Normal · Büyük · Çok büyük"));
                    l.add(new Row("Arka plan görseli", () -> Ayar.ARKA[Ayar.arka(this)], () -> pick("Arka plan görseli", Ayar.ARKA, Ayar.arka(this),
                            w -> ayar().edit().putInt("arkaGorsel", w).apply()), false).sub("Parlak · Karartılmış · Kapalı (düz koyu zemin)"));
                }
                toggle(l, "Hava uyarıları (MGM)", "warn");
                toggle(l, "Selamlama (Günaydın" + (Ayar.name(this).isEmpty() ? "" : ", " + Ayar.name(this)) + ")", "greet");
                toggle(l, "Bağlantı durumu", "net");
                break;
            case KUMANDA:
                if (!Kumanda.serviceOn(this))
                    l.add(new Row("Servis", () -> "Kapalı · aç", () -> open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)), false)
                            .sub("Ana Ekran: kumanda ve RAM"));
                for (int i = 0; i < Kumanda.NAMES.length; i++) {
                    final int slot = i;
                    l.add(new Row(Kumanda.NAMES[i], () -> Kumanda.label(this, Kumanda.target(this, slot)), () -> pickHotkey(slot), false)
                            .sub(Kumanda.note(this, slot)));
                }
                l.add(new Row("Varsayılana döndür", () -> "", () -> {
                    SharedPreferences.Editor e = ayar().edit();
                    for (String k : Kumanda.PREF) e.remove(k);
                    e.apply();
                    Toast.makeText(this, Kumanda.tanidik() ? "Her tuş kendi uygulamasını açacak" : "Tuşlar kutunun kendi işini yapacak", Toast.LENGTH_SHORT).show();
                    refresh();
                }, false).sub(Kumanda.tanidik() ? "Her tuş kendi uygulamasını açar" : "Tuşlar kutunun kendi işini yapar"));
                break;
            case KILIT:
                l.add(new Row("Çocuk kilidi", () -> Kilit.on(this) ? "1" : "0", this::toggleLock, true)
                        .sub("Seçilen uygulamalar açılırken PIN sorulur"));
                l.add(new Row("Kilitli uygulamalar", this::lockedText, this::pickLocked, false));
                l.add(new Row("PIN", () -> Kilit.hasPin(this) ? "••••  Değiştir" : "Belirlenmedi", this::changePin, false));
                l.add(new Row("Kilit açılınca", () -> Kilit.minutes(this) + " dakika açık kalsın", this::pickLockMinutes, false));
                l.add(new Row("Ayarları da kilitle", () -> Kilit.settings(this) ? "1" : "0",
                        () -> ayar().edit().putBoolean("lockSettings", !Kilit.settings(this)).apply(), true)
                        .sub("Ana Ekran ayarları açılırken de PIN sorulur"));
                if (Kilit.on(this) && Kilit.unlocked(this))
                    l.add(new Row("Şimdi kilitle", () -> "Açık · " + new SimpleDateFormat("HH:mm", MainActivity.TR)
                            .format(new Date(ayar().getLong("unlockUntil", 0))) + "'e kadar", () -> {
                        Kilit.relock(this);
                        Toast.makeText(this, "Kilitlendi", Toast.LENGTH_SHORT).show();
                        refresh();
                    }, false));
                break;
            case BAGLANTI:
                l.add(Row.view(netCard()));
                l.add(Row.view(dropChart()));
                l.add(new Row("Hız testi yap", () -> speedStatus != null ? speedStatus : lastSpeed(), this::runSpeed, false));
                l.add(new Row("Son kopmalar", () -> "", this::showDrops, false));
                l.add(new Row("Wi-Fi ve Ethernet ayarları", () -> "", () -> open(new Intent(Settings.ACTION_WIFI_SETTINGS)), false));
                measureNet();
                break;
            case BAKIM: {
                l.add(new Row("RAM'i boşalt", () -> Temizle.lastText(this), () -> Temizle.run(this, () -> {
                    if (!isDestroyed()) refresh();
                }), false).sub("Arka planda bekleyen uygulamaları kapatır"));
                l.add(new Row("Boştayken kendiliğinden boşalt", () -> Uyku.autoClean(this) ? "1" : "0",
                        () -> ayar().edit().putBoolean("autoClean", !Uyku.autoClean(this)).apply(), true)
                        .sub("Ekran koruyucu açılınca, en fazla 3 saatte bir · izleyen varsa çalışmaz"));
                l.add(new Row("RAM kullanımı", () -> "%" + RamGuard.usedPct(this) + " · " + RamGuard.availMb(this) + " MB boş", null, false));
                l.add(new Row("İşlemci sıcaklığı", () -> cpuText, null, false));
                l.add(new Row("Depolama", () -> {
                    long[] st = SysInfo.storage();
                    return SysInfo.gb(st[0]) + " / " + SysInfo.gb(st[1]) + " GB dolu";
                }, null, false));
                l.add(new Row("Tüm ayarları sıfırla", () -> "", this::sifirlaSor, false).sub("Uygulamalar ve hesaplar silinmez"));
                readCpu();
                break;
            }
            case HAKKINDA:
                l.add(new Row("Sistem güncellemesi", () -> {
                    long t = home().getLong("updOpened", 0);
                    return t > 0 ? "Son bakış " + MainActivity.whenText(t) : "Denetle";
                }, this::openUpdate, false).sub("OK ile Google'ın güncelleme ekranında şimdi denetle"));
                l.add(new Row("Android", this::androidText, null, false));
                l.add(new Row("Kutu", () -> android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL, null, false));
                l.add(new Row("Açık kalma süresi", () -> upText(android.os.SystemClock.elapsedRealtime()), null, false));
                l.add(new Row("Sürüm", this::version, null, false));
                l.add(new Row("Son izlenen için bildirim erişimi", () -> listenerOn() ? "Açık" : "Kapalı",
                        () -> open(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")), false));
                l.add(new Row("Android ayarları", () -> "", () -> open(new Intent(Settings.ACTION_SETTINGS)), false));
                break;
        }
        return l;
    }

    void toggle(List<Row> l, String label, String key) {
        l.add(new Row(label, () -> Ayar.on(this, key) ? "1" : "0", () -> cevir(key), true));
    }

    void cevir(String key) {
        ayar().edit().putBoolean(key, !Ayar.on(this, key)).apply();
    }

    /** Onay penceresi (taslak: ayar-sifirla.png); odak "Vazgeç"te açılır. */
    void sifirlaSor() {
        android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar);
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setPadding(px(40), px(40), px(40), px(34));
        p.setBackground(rr(0xFF202127, 0, 0, px(28)));
        p.addView(tv("Tüm ayarlar sıfırlansın mı?", 34, 0xFFFFFFFF, 700));
        TextView m = tv("Ana Ekran'ın görünümü, kart sırası, kanallar, kumanda tuşları ve uyku ayarları ilk hâline döner.\n"
                + "Adın, şehrin, izlediklerin ve çocuk kilidin korunur. Uygulamaların ve hesapların silinmez.", 23, 0xFFB4B5BD, 400);
        m.setSingleLine(false);
        m.setLineSpacing(px(7), 1f);
        p.addView(m, lp(M, W, 0, px(12), 0, px(24)));
        TextView vaz = sifirlaDugme("Vazgeç", d::dismiss);
        p.addView(vaz, new LinearLayout.LayoutParams(M, px(70)));
        p.addView(sifirlaDugme("Sıfırla", () -> {
            d.dismiss();
            sifirla();
        }), new LinearLayout.LayoutParams(M, px(70)));
        FrameLayout f = new FrameLayout(this);
        f.addView(p, new FrameLayout.LayoutParams(px(800), W, Gravity.CENTER));
        d.setContentView(f);
        d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xB3000000));
        d.show();
        vaz.requestFocus();
    }

    TextView sifirlaDugme(String ad, Runnable is) {
        TextView t = tv(ad, 27, 0xFFFFFFFF, 600);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(px(26), 0, px(26), 0);
        t.setFocusable(true);
        t.setOnFocusChangeListener((v, g) -> {
            t.setBackground(g ? rr(0xFFFFFFFF, 0, 0, px(14)) : null);
            t.setTextColor(g ? 0xFF111114 : 0xFFFFFFFF);
        });
        t.setOnClickListener(v -> is.run());
        return t;
    }

    void sifirla() {
        Ayar.sifirla(this);
        Toast.makeText(this, "Ayarlar ilk hâline döndü", Toast.LENGTH_SHORT).show();
        if (MainActivity.isRihtim(this)) refresh();
        else rihtimaGec(true); // ilk hâli Rıhtım
    }

    View rowView(Row r, int catId) {
        if (r.custom != null) {
            if (r.custom.getParent() != null) ((ViewGroup) r.custom.getParent()).removeView(r.custom);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(M, W);
            cp.bottomMargin = px(16);
            r.custom.setLayoutParams(cp);
            r.custom.setFocusable(false);
            return r.custom;
        }
        LinearLayout v = new LinearLayout(this);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(px(24), 0, px(24), 0);
        v.setFocusable(true);
        v.setNextFocusLeftId(catId);
        TextView label = tv(r.label, 27, 0xFFFFFFFF, 500);
        if (r.sub != null) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(label);
            TextView sub = tv(r.sub, 20, 0xFF8A8C94, 400);
            col.addView(sub, lp(W, W, 0, px(2), 0, 0));
            v.addView(col, new LinearLayout.LayoutParams(0, W, 1f));
        } else v.addView(label, new LinearLayout.LayoutParams(0, W, 1f));
        String val = r.value.get();
        if (r.toggle) {
            boolean on = "1".equals(val);
            FrameLayout sw = new FrameLayout(this);
            sw.setBackground(rr(on ? 0xFF2FAF6A : 0xFF4A4B55, 0, 0, px(17)));
            View knob = new View(this);
            knob.setBackground(rr(0xFFFFFFFF, 0, 0, px(13)));
            FrameLayout.LayoutParams kl = new FrameLayout.LayoutParams(px(26), px(26), Gravity.CENTER_VERTICAL | (on ? Gravity.END : Gravity.START));
            kl.setMargins(px(4), 0, px(4), 0);
            sw.addView(knob, kl);
            v.addView(sw, new LinearLayout.LayoutParams(px(62), px(34)));
        } else {
            TextView value = tv(val + (r.click != null ? "  ›" : ""), 25, 0xFF9A9AA6, 500);
            v.addView(value, new LinearLayout.LayoutParams(W, W));
        }
        v.setOnFocusChangeListener((x, f) -> x.setBackground(f ? rr(0xFF262833, 0xFFFFFFFF, px(3), px(16)) : null));
        v.setOnClickListener(x -> {
            if (r.click == null) return;
            r.click.run();
            if (r.toggle) refresh();
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(M, px(r.sub != null ? 90 : 78));
        p.bottomMargin = px(6);
        v.setLayoutParams(p);
        return v;
    }

    // ---------------------------------------------------------------- satır işleri

    interface Picked { void on(int which); }

    void pick(String title, String[] items, int checked, Picked done) {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(title)
                .setSingleChoiceItems(items, checked, (d, w) -> {
                    done.on(w);
                    d.dismiss();
                    refresh();
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    void editName() {
        EditText e = new EditText(this);
        e.setText(Ayar.name(this));
        e.setSelectAllOnFocus(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setSingleLine(true);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(20)}); // selamlama satırına sığsın
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        Runnable save = () -> {
            String n = e.getText().toString().trim();
            ayar().edit().putString("name", n).apply();
            refresh();
        };
        AlertDialog dlg = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Adın")
                .setView(e)
                .setPositiveButton("Kaydet", (d, w) -> save.run())
                .setNegativeButton("Vazgeç", null)
                .show();
        // TV klavyesinde "Bitti"ye basınca da kaydedilsin
        e.setOnEditorActionListener((v, action, ev) -> {
            if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE) return false;
            save.run();
            dlg.dismiss();
            return true;
        });
    }

    void pickCity() {
        String[] names = new String[Cities.ALL.length];
        int checked = -1;
        for (int i = 0; i < names.length; i++) {
            names[i] = Cities.ALL[i].split("\\|")[0];
            if (names[i].equals(Ayar.city(this))) checked = i;
        }
        pick("Şehir", names, checked, w -> {
            // Ana ekran şehir değişimini görünce hava durumunu hemen yeniden çeker
            ayar().edit().putString("city", names[w]).apply();
            getSharedPreferences(SaverView.WEATHER, MODE_PRIVATE).edit().clear().apply();
        });
    }

    void pickMinutes() {
        String[] items = new String[Ayar.MINUTES.length];
        int checked = 1;
        for (int i = 0; i < items.length; i++) {
            items[i] = Ayar.minutesText(Ayar.MINUTES[i]);
            if (Ayar.MINUTES[i] == Ayar.minutes(this)) checked = i;
        }
        pick("Başlama süresi", items, checked, w -> {
            ayar().edit().putInt("saverMin", Ayar.MINUTES[w]).commit();
            applySystem();
        });
    }

    void applySystem() {
        if (Ayar.applySystem(this)) return;
        // İzin yoksa sistemdeki (kurulumda yazılan) değerler değişmeden kalır: bunu açıkça söyle
        Toast.makeText(this, Ayar.systemSaverActive(this)
                ? "Sistem izni yok: Android'in ekran koruyucusu eski ayarıyla çalışmaya devam ediyor"
                : "Sistem izni yok: ekran koruyucu yalnızca ana ekranda çalışacak", Toast.LENGTH_LONG).show();
    }

    void hiddenApps() {
        Set<String> hidden = new java.util.HashSet<>(home().getStringSet("hidden", new java.util.HashSet<>()));
        if (hidden.isEmpty()) {
            Toast.makeText(this, "Gizlenen uygulama yok", Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> pkgs = new ArrayList<>(hidden);
        String[] labels = new String[pkgs.size()];
        boolean[] keep = new boolean[pkgs.size()];
        PackageManager pm = getPackageManager();
        for (int i = 0; i < labels.length; i++) {
            try {
                labels[i] = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkgs.get(i), 0)));
            } catch (Exception e) {
                labels[i] = pkgs.get(i);
            }
            keep[i] = true;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Gizli kalacaklar (işareti kaldırılan şeride döner)")
                .setMultiChoiceItems(labels, keep, (d, w, c) -> keep[w] = c)
                .setPositiveButton("Kaydet", (d, w) -> {
                    Set<String> n = new java.util.HashSet<>();
                    for (int i = 0; i < keep.length; i++) if (keep[i]) n.add(pkgs.get(i));
                    home().edit().putStringSet("hidden", n).apply();
                    refresh();
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    static final String RIHTIM_NAME = "Rıhtım (tam ekran)";

    /** Klasik ekranın renk temaları + "Rıhtım" düzeni tek listede. Düzen değişirse ana ekran yeniden açılır. */
    void pickTheme() {
        String[] items = new String[Tema.NAMES.length + 1];
        items[0] = RIHTIM_NAME;
        System.arraycopy(Tema.NAMES, 0, items, 1, Tema.NAMES.length);
        boolean was = MainActivity.isRihtim(this);
        int checked = was ? 0 : Tema.selected(this) + 1;
        pick("Tema", items, checked, w -> {
            boolean rihtim = w == 0;
            if (!rihtim) ayar().edit().putInt("theme", w - 1).commit();
            if (rihtim != was) {
                Toast.makeText(this, (rihtim ? RIHTIM_NAME : Tema.NAMES[w - 1]) + " açılıyor…", Toast.LENGTH_SHORT).show();
                rihtimaGec(rihtim);
            }
        });
    }

    void rihtimaGec(boolean rihtim) {
        MainActivity.setRihtim(this, rihtim);
        // Yeni ana ekranı aç (kısa bekleme: paket yöneticisi bileşen değişikliğini işlesin)
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            try {
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            } catch (Exception ignored) {}
            finish();
        }, 600);
    }

    /** Eski ana ekranın sayfası açıldı; "Etkinleştir"e basılıp dönülünce geçiş kendiliğinden tamamlanır. */
    boolean eskiEvBekle;

    void stockHome() {
        android.content.pm.ApplicationInfo e = EskiEv.bul(this);
        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Eski ana ekrana dön").setNegativeButton("Vazgeç", null);
        if (e == null) {
            b.setMessage("Kutuda başka ana ekran bulunamadı. Kurulumu yaptığın bilgisayarda GERI-AL.bat dosyasını çalıştır.").show();
            return;
        }
        String ad = String.valueOf(getPackageManager().getApplicationLabel(e));
        String geri = "\n\nBu ekran silinmez. Uygulama listesinden \"Ana Ekran\"ı açarak geri gelebilirsin.";
        if (e.enabled) b.setMessage("\"" + ad + "\" yeniden ana ekranın olacak." + geri)
                .setPositiveButton("Dön", (d, w) -> EskiEv.don(this)).show();
        else b.setMessage("Eski ana ekran (" + ad + ") kapalı. Dönmek için:\n\n1. Aşağıdaki düğmeye bas.\n2. Açılan sayfada \"Etkinleştir\"i seç.\n3. Kumandada Geri'ye bas." + geri)
                .setPositiveButton("Sayfayı aç", (d, w) -> {
                    eskiEvBekle = true;
                    open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + e.packageName)));
                }).show();
    }

    String lastSpeed() {
        SharedPreferences p = home();
        float d = p.getFloat("spDown", -1), u = p.getFloat("spUp", -1), ping = p.getFloat("spPing", -1);
        long t = p.getLong("spTime", 0);
        if (d < 0) return "Henüz yapılmadı";
        return String.format(MainActivity.TR, "↓ %.0f  ↑ %.0f Mbps · %.0f ms · %s", d, u, ping, MainActivity.whenText(t));
    }

    String cpuText = "Ölçülüyor…", speedStatus;
    SpeedTest speed;
    long cpuAt;

    /** CPU sıcaklığı dumpsys ile okunur (birkaç yüz ms): arka planda, en fazla 10 sn'de bir. */
    void readCpu() {
        if (System.currentTimeMillis() - cpuAt < 10_000) return;
        cpuAt = System.currentTimeMillis();
        new Thread(() -> {
            float t = SysInfo.cpuTemp();
            String s;
            if (!Float.isNaN(t)) s = Math.round(t) + "°C" + (t >= 75 ? " · çok sıcak" : t >= 65 ? " · ısınıyor" : " · normal");
            else {
                String[] n = {"Normal", "Hafif ısınma", "Isınıyor", "Çok sıcak"};
                int st = SysInfo.thermalStatus(this);
                s = st >= 0 ? n[Math.min(3, st)] : "Okunamadı";
            }
            runOnUiThread(() -> {
                cpuText = s;
                if (!isDestroyed() && current == BAKIM) refresh();
            });
        }, "cpu").start();
    }

    /** Hız testi (eskiden ana ekranın alt satırındaydı): sonuç satırın sağında, ilerleme de orada. */
    void runSpeed() {
        if (speed != null) return;
        speed = new SpeedTest();
        final SpeedTest st = speed;
        speedStatus = "Ölçülüyor…";
        refresh();
        new Thread(() -> st.run(new SpeedTest.Listener() {
            @Override
            public void progress(String phase, double v) {
                runOnUiThread(() -> {
                    speedStatus = "ping".equals(phase) ? "Gecikme " + Math.round(v) + " ms" : ("down".equals(phase) ? "↓ " : "↑ ") + Math.round(v) + " Mbps…";
                    if (!isDestroyed() && current == BAGLANTI) refresh();
                });
            }

            @Override
            public void done(double ping, double down, double up) {
                runOnUiThread(() -> {
                    home().edit().putFloat("spDown", (float) down).putFloat("spUp", (float) up).putFloat("spPing", (float) ping)
                            .putLong("spTime", System.currentTimeMillis()).apply();
                    speed = null;
                    speedStatus = null;
                    if (!isDestroyed()) refresh();
                });
            }

            @Override
            public void failed(String why) {
                runOnUiThread(() -> {
                    speed = null;
                    speedStatus = "Yapılamadı";
                    if (!isDestroyed()) refresh();
                });
            }
        }), "hiz-testi").start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (speed != null) speed.cancel(); // ayarlardan çıkınca hız testi bant genişliği harcamaya devam etmesin
    }

    /** Kayıt dosyası 512 KB'a kadar büyüyebilir: arka planda, yalnızca son 64 KB'ı okunur. */
    void showDrops() {
        File dir = getExternalFilesDir(null);
        File f = new File(dir != null ? dir : getFilesDir(), "baglanti.log");
        new Thread(() -> {
            List<String> lines = new ArrayList<>();
            try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "r")) {
                long from = Math.max(0, raf.length() - 64 * 1024);
                byte[] buf = new byte[(int) (raf.length() - from)];
                raf.seek(from);
                raf.readFully(buf);
                for (String ln : new String(buf, java.nio.charset.StandardCharsets.UTF_8).split("\n"))
                    if (ln.length() > 5 && (ln.contains("KOPTU") || ln.contains("SORUN") || ln.contains("Düzeldi") || ln.contains("İNTERNET YOK")))
                        lines.add(ln);
            } catch (Exception ignored) {}
            StringBuilder sb = new StringBuilder();
            for (int i = lines.size() - 1; i >= Math.max(0, lines.size() - 12); i--) sb.append(lines.get(i).substring(5)).append('\n');
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Son kopmalar")
                        .setMessage(sb.length() == 0 ? "Kayıtta kopma yok." : sb.toString().trim())
                        .setPositiveButton("Tamam", null)
                        .show();
            });
        }, "kopmalar").start();
    }

    String version() {
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return "Ana Ekran " + pi.versionName + " (" + pi.getLongVersionCode() + ")";
        } catch (Exception e) {
            return "";
        }
    }

    boolean listenerOn() {
        String l = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return l != null && l.contains(new ComponentName(this, MediaListener.class).flattenToString());
    }

    void open(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Ayar sayfası açılamadı", Toast.LENGTH_SHORT).show();
        }
    }

    // ---------------------------------------------------------------- uyku

    /** Ana ekrandaki Ayarlar menüsünden de çağrılır. */
    static void pickTimer(Activity a, Runnable after) {
        String[] items = new String[Uyku.TIMER_MIN.length];
        for (int i = 0; i < items.length; i++) items[i] = Uyku.TIMER_MIN[i] == 0 ? "Kapalı" : Uyku.TIMER_MIN[i] + " dakika sonra kapat";
        int checked = 0;
        if (Uyku.timerEnd(a) > System.currentTimeMillis())
            for (int i = 0; i < items.length; i++) if (Uyku.TIMER_MIN[i] == Uyku.p(a).getInt("sleepMin", 0)) checked = i;
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Uyku zamanlayıcısı")
                .setSingleChoiceItems(items, checked, (d, w) -> {
                    Uyku.setTimer(a, Uyku.TIMER_MIN[w]);
                    d.dismiss();
                    if (w > 0 && TvKeyService.instance == null)
                        Toast.makeText(a, "Erişilebilirlik servisi kapalı: kutu kapatılamaz (Ayarlar › Kumanda › Servis)", Toast.LENGTH_LONG).show();
                    else Toast.makeText(a, w == 0 ? "Uyku zamanlayıcısı kapatıldı" : "Kutu " + Uyku.TIMER_MIN[w] + " dakika sonra kapanacak", Toast.LENGTH_SHORT).show();
                    if (after != null) after.run();
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    void pickNight() {
        String[] items = new String[Uyku.NIGHT.length];
        int checked = 0;
        for (int i = 0; i < items.length; i++) {
            items[i] = Uyku.nightText(Uyku.NIGHT[i]);
            if (Uyku.NIGHT[i] == Uyku.night(this)) checked = i;
        }
        pick("Her gece kapat", items, checked, w -> ayar().edit().putInt("nightOff", Uyku.NIGHT[w]).remove("nightSkip").apply());
    }

    // ---------------------------------------------------------------- uygulama seçimi

    /** Ana ekrandan açılabilen uygulamalar (paket, ad), ada göre sıralı; bu uygulama hariç. */
    List<String[]> launchables() {
        PackageManager pm = getPackageManager();
        java.util.Map<String, String> m = new java.util.TreeMap<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER})
            for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                String p = ri.activityInfo.packageName;
                if (p.equals(getPackageName()) || m.containsValue(p)) continue;
                if (p.equals("com.android.tv.settings") || p.equals("com.droidlogic.tv.settings")
                        || p.equals("com.google.android.tv.axel")) continue; // ayarlar ve "Third Party Notices" lisans sayfası
                m.put(String.valueOf(ri.loadLabel(pm)) + "\u0000" + p, p);
            }
        List<String[]> out = new ArrayList<>();
        for (java.util.Map.Entry<String, String> e : m.entrySet())
            out.add(new String[]{e.getValue(), e.getKey().substring(0, e.getKey().indexOf('\u0000'))});
        return out;
    }

    void pickHotkey(int slot) {
        List<String[]> apps = launchables();
        String[] items = new String[apps.size() + 2];
        items[0] = "Varsayılan (" + Kumanda.label(this, Kumanda.defaultTarget(this, slot)) + ")";
        items[1] = "Hiçbiri";
        String cur = ayar().getString(Kumanda.PREF[slot], null);
        int checked = cur == null ? 0 : Kumanda.NONE.equals(cur) ? 1 : -1;
        for (int i = 0; i < apps.size(); i++) {
            items[i + 2] = apps.get(i)[1];
            if (apps.get(i)[0].equals(cur)) checked = i + 2;
        }
        pick(Kumanda.NAMES[slot], items, checked, w -> {
            SharedPreferences.Editor e = ayar().edit();
            if (w == 0) e.remove(Kumanda.PREF[slot]);
            else e.putString(Kumanda.PREF[slot], w == 1 ? Kumanda.NONE : apps.get(w - 2)[0]);
            e.apply();
        });
    }

    void pickBootApp() {
        List<String[]> apps = launchables();
        String[] items = new String[apps.size() + 1];
        items[0] = "Kapalı (ana ekran)";
        String cur = ayar().getString("bootApp", "");
        int checked = 0;
        for (int i = 0; i < apps.size(); i++) {
            items[i + 1] = apps.get(i)[1];
            if (apps.get(i)[0].equals(cur)) checked = i + 1;
        }
        pick("Kutu açılınca başlat", items, checked, w -> ayar().edit().putString("bootApp", w == 0 ? "" : apps.get(w - 1)[0]).apply());
    }

    // ---------------------------------------------------------------- çocuk kilidi

    void toggleLock() {
        if (Kilit.on(this)) { // kapatmak için PIN (kilit açık süredeyse sorulmaz)
            Runnable off = () -> {
                ayar().edit().putBoolean("lockOn", false).apply();
                refresh();
            };
            if (Kilit.unlocked(this)) off.run();
            else Kilit.ask(this, "Çocuk kilidini kapat", off, null);
            return;
        }
        Runnable on = () -> {
            ayar().edit().putBoolean("lockOn", true).apply();
            if (Kilit.apps(this).isEmpty()) pickLocked();
            refresh();
        };
        if (Kilit.hasPin(this)) on.run();
        else Kilit.setPin(this, on);
    }

    String lockedText() {
        Set<String> s = Kilit.apps(this);
        if (s.isEmpty()) return "Seçilmedi";
        List<String> names = new ArrayList<>();
        for (String p : s) if (Kumanda.installed(this, p)) names.add(Kumanda.label(this, p));
        java.util.Collections.sort(names);
        if (names.size() <= 3) return android.text.TextUtils.join(", ", names);
        return android.text.TextUtils.join(", ", names.subList(0, 2)) + " +" + (names.size() - 2);
    }

    void pickLocked() {
        List<String[]> apps = launchables();
        Set<String> cur = Kilit.apps(this);
        String[] labels = new String[apps.size()];
        boolean[] on = new boolean[apps.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = apps.get(i)[1];
            on[i] = cur.contains(apps.get(i)[0]);
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Kilitli uygulamalar")
                .setMultiChoiceItems(labels, on, (d, w, c) -> on[w] = c)
                .setPositiveButton("Kaydet", (d, w) -> {
                    Set<String> n = new java.util.HashSet<>();
                    for (int i = 0; i < on.length; i++) if (on[i]) n.add(apps.get(i)[0]);
                    ayar().edit().putStringSet("lockPkgs", n).apply();
                    refresh();
                })
                .setNegativeButton("Vazgeç", null)
                .show();
    }

    void changePin() {
        if (Kilit.hasPin(this) && !Kilit.unlocked(this)) Kilit.ask(this, "Şu anki PIN", () -> Kilit.setPin(this, this::refresh), null);
        else Kilit.setPin(this, this::refresh);
    }

    void pickLockMinutes() {
        String[] items = new String[Kilit.MINUTES.length];
        int checked = -1;
        for (int i = 0; i < items.length; i++) {
            items[i] = Kilit.MINUTES[i] + " dakika";
            if (Kilit.MINUTES[i] == Kilit.minutes(this)) checked = i;
        }
        pick("PIN girildikten sonra açık kalsın", items, checked, w -> ayar().edit().putInt("lockMin", Kilit.MINUTES[w]).apply());
    }

    // ---------------------------------------------------------------- bağlantı ayrıntıları

    String latency = "Ölçülüyor…";
    int[] drops;
    long netAt;

    /** Google gecikmesi ve son 7 günün kopmaları arka planda, en fazla 15 sn'de bir. */
    void measureNet() {
        if (System.currentTimeMillis() - netAt < 15_000) return;
        netAt = System.currentTimeMillis();
        new Thread(() -> {
            String lat;
            try {
                java.net.InetAddress a = java.net.InetAddress.getByName("www.google.com");
                long best = Long.MAX_VALUE;
                for (int i = 0; i < 3; i++) {
                    long t0 = System.nanoTime();
                    try (java.net.Socket so = new java.net.Socket()) {
                        so.connect(new java.net.InetSocketAddress(a, 443), 3000);
                    }
                    best = Math.min(best, (System.nanoTime() - t0) / 1_000_000);
                }
                lat = best + " ms";
            } catch (Exception e) {
                lat = "Ulaşılamadı";
            }
            int[] d = countDrops();
            String fl = lat;
            runOnUiThread(() -> {
                latency = fl;
                drops = d;
                if (!isDestroyed() && current == BAGLANTI) refresh();
            });
        }, "baglanti").start();
    }

    /** Kayıttaki sorun başlangıçları, gün gün (0 = 6 gün önce … 6 = bugün). */
    int[] countDrops() {
        int[] c = new int[7];
        File dir = getExternalFilesDir(null);
        File f = new File(dir != null ? dir : getFilesDir(), "baglanti.log");
        SimpleDateFormat day = new SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
        String[] keys = new String[7];
        java.util.Calendar cal = java.util.Calendar.getInstance();
        for (int i = 6; i >= 0; i--) {
            keys[i] = day.format(cal.getTime());
            cal.add(java.util.Calendar.DAY_OF_YEAR, -1);
        }
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String ln;
            while ((ln = r.readLine()) != null) {
                if (ln.length() < 10 || !(ln.contains("KOPTU") || ln.contains("SORUN") || ln.contains("İNTERNET YOK"))) continue;
                String k = ln.substring(0, 10);
                for (int i = 0; i < 7; i++) if (keys[i].equals(k)) c[i]++;
            }
        } catch (Exception ignored) {}
        return c;
    }

    View netCard() {
        android.net.ConnectivityManager cm = getSystemService(android.net.ConnectivityManager.class);
        android.net.Network n = cm.getActiveNetwork();
        android.net.NetworkCapabilities nc = n != null ? cm.getNetworkCapabilities(n) : null;
        android.net.LinkProperties lpr = n != null ? cm.getLinkProperties(n) : null;
        boolean wifi = nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI);
        boolean eth = nc != null && nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET);
        boolean ok = nc != null && nc.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        String state = n == null ? "Bağlı değil" : ok ? "Bağlı" : "İnternet yok";
        String sig = "—", band = eth ? "Ethernet" : "—", speed = "—";
        if (wifi) {
            try {
                android.net.wifi.WifiInfo wi = getApplicationContext().getSystemService(android.net.wifi.WifiManager.class).getConnectionInfo();
                int rssi = wi.getRssi(), f = wi.getFrequency();
                if (rssi > -127) sig = (rssi >= -55 ? "Çok iyi" : rssi >= -67 ? "İyi" : rssi >= -75 ? "Orta" : "Zayıf") + " · " + rssi + " dBm";
                if (f > 0) band = (f < 3000 ? "2,4 GHz" : f < 5950 ? "5 GHz" : "6 GHz") + " · kanal " + (f < 3000 ? (f == 2484 ? 14 : (f - 2407) / 5) : f < 5950 ? (f - 5000) / 5 : (f - 5950) / 5);
                if (wi.getLinkSpeed() > 0) speed = wi.getLinkSpeed() + " Mbps";
            } catch (Exception ignored) {}
        }
        String ip = "—", dns = "—";
        if (lpr != null) {
            for (android.net.LinkAddress la : lpr.getLinkAddresses())
                if (la.getAddress() instanceof java.net.Inet4Address) ip = la.getAddress().getHostAddress();
            for (java.net.InetAddress d : lpr.getDnsServers())
                if (d instanceof java.net.Inet4Address) { dns = d.getHostAddress(); break; }
        }
        SharedPreferences np = getSharedPreferences(NetWatch.PREFS, MODE_PRIVATE);
        String calm;
        if ("bad".equals(np.getString("state", "ok")) || !ok) calm = "Sorun var";
        else {
            long now = System.currentTimeMillis(), bootWall = now - android.os.SystemClock.elapsedRealtime();
            long end = np.getLong("lastEnd", 0);
            calm = upText(now - Math.max(end, bootWall));
        }
        String[][] cells = {{"Durum", state}, {"Sinyal", sig}, {"Bant", band}, {"Google gecikmesi", latency},
                {"IP adresi", ip}, {"DNS", dns}, {"Bağlantı hızı", speed}, {"Kesintisiz", calm}};
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rr(0xFF1F2128, 0, 0, px(20)));
        card.setPadding(px(28), px(20), px(28), px(20));
        for (int r = 0; r < 2; r++) {
            LinearLayout line = new LinearLayout(this);
            for (int c = 0; c < 4; c++) {
                String[] cell = cells[r * 4 + c];
                LinearLayout col = new LinearLayout(this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.addView(tv(cell[0], 18, 0xFF8A8C94, 400));
                int color = cell[0].equals("Durum") ? (ok ? 0xFF2BD69B : 0xFFFF6B6B) : 0xFFFFFFFF;
                col.addView(tv(cell[1], 24, color, 600), lp(W, W, 0, px(2), 0, 0));
                line.addView(col, new LinearLayout.LayoutParams(0, W, 1f));
            }
            card.addView(line, lp(M, W, 0, r == 0 ? 0 : px(14), 0, 0));
        }
        return card;
    }

    View dropChart() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rr(0xFF1F2128, 0, 0, px(20)));
        card.setPadding(px(28), px(18), px(28), px(14));
        card.addView(tv("SON 7 GÜN · KOPMA SAYISI", 18, 0xFF8A8C94, 600));
        View chart = new View(this) {
            final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(android.graphics.Canvas c) {
                int[] d = drops;
                float w = getWidth(), h = getHeight(), col = w / 7f, base = h - px(28);
                int max = 1;
                if (d != null) for (int v : d) max = Math.max(max, v);
                java.util.Calendar cal = java.util.Calendar.getInstance();
                cal.add(java.util.Calendar.DAY_OF_YEAR, -6);
                p.setTextAlign(android.graphics.Paint.Align.CENTER);
                for (int i = 0; i < 7; i++) {
                    float cx = col * i + col / 2, bw = col * 0.5f;
                    int v = d != null ? d[i] : 0;
                    float bh = v == 0 ? px(5) : Math.max(px(10), (base - px(30)) * v / max);
                    p.setColor(v == 0 ? 0xFF3A3C45 : 0xFF2F7BF6);
                    c.drawRoundRect(cx - bw / 2, base - bh, cx + bw / 2, base, px(6), px(6), p);
                    p.setTextSize(px(18));
                    p.setColor(0xFF8A8C94);
                    String lbl = i == 6 ? "Bugün" : new SimpleDateFormat("EEE", MainActivity.TR).format(cal.getTime());
                    c.drawText(lbl, cx, h - px(4), p);
                    if (v > 0) {
                        p.setColor(0xFFFFFFFF);
                        p.setTextSize(px(20));
                        c.drawText(String.valueOf(v), cx, base - bh - px(8), p);
                    }
                    cal.add(java.util.Calendar.DAY_OF_YEAR, 1);
                }
                if (d == null) {
                    p.setColor(0xFF8A8C94);
                    p.setTextSize(px(20));
                    c.drawText("Okunuyor…", w / 2, base / 2, p);
                }
            }
        };
        card.addView(chart, lp(M, px(130), 0, px(8), 0, 0));
        return card;
    }

    // ---------------------------------------------------------------- hakkında

    void openUpdate() {
        home().edit().putLong("updOpened", System.currentTimeMillis()).apply();
        Intent i = new Intent().setComponent(new ComponentName("com.google.android.gms", "com.google.android.gms.update.SystemUpdatePanoActivity"));
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            open(new Intent("android.settings.SYSTEM_UPDATE_SETTINGS"));
        }
    }

    String androidText() {
        String patch = android.os.Build.VERSION.SECURITY_PATCH;
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(patch);
            patch = new SimpleDateFormat("d MMMM yyyy", MainActivity.TR).format(d);
        } catch (Exception ignored) {}
        return android.os.Build.VERSION.RELEASE + " · güvenlik yaması " + patch;
    }

    static String upText(long ms) {
        long m = Math.max(0, ms / 60_000), d = m / 1440, h = m % 1440 / 60;
        if (d > 0) return d + " gün " + h + " saat";
        if (h > 0) return h + " saat " + (m % 60) + " dk";
        return (m % 60) + " dk";
    }

    // ---------------------------------------------------------------- önizleme

    void showPreview() {
        previewView = new SaverView(this, Ayar.style(this), Ayar.saverClock(this));
        root.addView(previewView, new FrameLayout.LayoutParams(M, M));
        previewView.start();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (previewView != null) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                Intent ok = previewView.okIntent();
                int k = e.getKeyCode();
                root.removeView(previewView);
                previewView = null;
                if (ok != null && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER)) open(ok);
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
