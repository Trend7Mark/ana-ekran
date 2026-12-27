package com.anaekran.tv;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Ana Ekran'ın erişilebilirlik servisi (kurulumda adb ile ya da kullanıcı tarafından açılır):
 *  1. Kumandanın uygulama tuşları ve TV tuşu → Ayarlar › Kumanda'da seçilen uygulama (Kumanda.java).
 *  2. RAM boşaltma: Ayarlar'daki uygulama sayfasında "Zorla durdur"a basar (Temizle.java). Ekran içeriğini
 *     yalnızca bu iş sürerken okur; olay türü istemez, başka zaman hiçbir pencereye bakmaz.
 * Tuşları uygulamalardan ve kutunun kendi tuş alıcısından önce görür.
 */
public class TvKeyService extends AccessibilityService {
    static final String TV_PLUS = "com.turkcell.ott";
    static volatile TvKeyService instance;

    /**
     * Kumandadaki TV simgeli tuş (Ev tuşunun sağı) HID 0x0c008d = KEY_PROGRAM gönderiyor, iki kutunun tuş
     * haritasında da KEYCODE_GUIDE (6 Kas 2026, getevent ile ölçüldü). TV ve TV_INPUT başka kumandalar için.
     */
    static boolean isTvKey(int k) {
        return k == KeyEvent.KEYCODE_GUIDE || k == KeyEvent.KEYCODE_TV || k == KeyEvent.KEYCODE_TV_INPUT;
    }

    /** TV tuşunun uygulamasını açar (varsayılan TV+); kurulu değilse false. */
    static boolean openTvPlus(Context c) {
        String pkg = Kumanda.target(c, Kumanda.TV);
        if (Kumanda.NONE.equals(pkg) || Kumanda.KUTU.equals(pkg)) return false;
        Kumanda.open(c, pkg);
        return true;
    }

    Uyku.Ticker ticker;

    @Override
    protected void onServiceConnected() {
        instance = this;
        if (ticker == null) {
            ticker = new Uyku.Ticker(this);
            ticker.start();
        }
    }

    @Override
    public boolean onUnbind(Intent i) {
        if (instance == this) instance = null;
        if (ticker != null) ticker.stop();
        ticker = null;
        return super.onUnbind(i);
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        if (ticker != null) ticker.stop();
        hideOverlay();
        hideWarning();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- kapanma uyarısı

    FrameLayout warn;
    TextView warnTitle;
    long warnFor;
    final android.os.Handler wh = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Kapanmadan 1 dk önce, izlenenin üstünde sağ altta. OK uzatır, Geri iptal eder (onKeyEvent). */
    void showWarning(long t) {
        hideWarning();
        warnFor = t;
        try {
            float sc = getResources().getDisplayMetrics().widthPixels / 1920f;
            warn = new FrameLayout(this);
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(Math.round(34 * sc), Math.round(28 * sc), Math.round(34 * sc), Math.round(30 * sc));
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xF2121318);
            g.setCornerRadius(24 * sc);
            g.setStroke(Math.round(2 * sc), 0xFF2B2D35);
            box.setBackground(g);
            TextView k = new TextView(this);
            k.setText("UYKU ZAMANLAYICISI");
            k.setTextColor(0xFF8A8C94);
            k.setLetterSpacing(0.1f);
            k.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 20 * sc);
            k.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            box.addView(k);
            warnTitle = new TextView(this);
            warnTitle.setTextColor(0xFFFFFFFF);
            warnTitle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 36 * sc);
            warnTitle.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
            tl.topMargin = Math.round(8 * sc);
            box.addView(warnTitle, tl);
            LinearLayout btns = new LinearLayout(this);
            btns.addView(pill("OK · 30 dk uzat", true, sc));
            TextView b2 = pill("Geri · iptal et", false, sc);
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-2, -2);
            bl.leftMargin = Math.round(14 * sc);
            btns.addView(b2, bl);
            LinearLayout.LayoutParams btl = new LinearLayout.LayoutParams(-2, -2);
            btl.topMargin = Math.round(22 * sc);
            box.addView(btns, btl);
            FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(Math.round(640 * sc), -2, Gravity.END | Gravity.BOTTOM);
            fl.rightMargin = fl.bottomMargin = Math.round(72 * sc);
            warn.addView(box, fl);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            getSystemService(WindowManager.class).addView(warn, lp);
            updateWarning.run();
        } catch (Exception e) {
            Log.w("AnaEkran", "uyku uyarısı gösterilemedi: " + e);
            warn = null;
        }
    }

    final Runnable updateWarning = new Runnable() {
        @Override
        public void run() {
            if (warn == null || warnTitle == null) return;
            long left = Math.max(0, warnFor - System.currentTimeMillis());
            warnTitle.setText(left > 45_000 ? "Kutu 1 dakika sonra kapanacak" : "Kutu " + Math.max(1, left / 1000) + " sn sonra kapanacak");
            wh.postDelayed(this, 1000);
        }
    };

    TextView pill(String t, boolean primary, float sc) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(primary ? 0xFF111114 : 0xFFFFFFFF);
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 24 * sc);
        v.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        v.setPadding(Math.round(26 * sc), Math.round(12 * sc), Math.round(26 * sc), Math.round(12 * sc));
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? 0xFFFFFFFF : 0xFF2B2D35);
        g.setCornerRadius(12 * sc);
        v.setBackground(g);
        return v;
    }

    void hideWarning() {
        wh.removeCallbacks(updateWarning);
        if (warn == null) return;
        try {
            getSystemService(WindowManager.class).removeView(warn);
        } catch (Exception ignored) {}
        warn = null;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        if (warn != null && ticker != null) { // kapanma uyarısı açık: OK uzatır, Geri iptal eder
            int k = e.getKeyCode();
            boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER;
            if (ok || k == KeyEvent.KEYCODE_BACK) {
                if (e.getAction() == KeyEvent.ACTION_UP) {
                    long t = warnFor;
                    hideWarning();
                    if (ok) {
                        ticker.extend(t);
                        Toast.makeText(this, "30 dakika uzatıldı", Toast.LENGTH_SHORT).show();
                    } else {
                        ticker.cancel(t);
                        Toast.makeText(this, "Kapanma iptal edildi", Toast.LENGTH_SHORT).show();
                    }
                }
                return true;
            }
        }
        if (job != null) { // RAM boşaltılırken: Geri iptal eder, diğer tuşlar Ayarlar'a gitmesin
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) job.cancel();
            return true;
        }
        int slot = Kumanda.slot(this, e.getKeyCode());
        if (slot < 0) return false;
        String pkg = Kumanda.target(this, slot);
        if (Kumanda.KUTU.equals(pkg)) return false; // kutunun kendi işlevi
        if (Kumanda.NONE.equals(pkg)) {
            // Tuşa bir şey atanmamış: kutunun kendi alıcısına da gitmesin (birinci kutuda Disney+ yokken çöküyordu)
            if (e.getAction() == KeyEvent.ACTION_UP && e.getRepeatCount() == 0)
                Toast.makeText(this, "Bu tuşa uygulama atanmadı (Ayarlar › Kumanda)", Toast.LENGTH_SHORT).show();
            return true;
        }
        // Basışı da yut ki öndeki uygulama yarım bir tuş görmesin; açma bırakınca, bir kez
        if (e.getAction() == KeyEvent.ACTION_UP && e.getRepeatCount() == 0) Kumanda.open(this, pkg);
        return true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override
    public void onInterrupt() {}

    /** Kutuyu bekleme moduna alır (güç tuşunun kısa basışı gibi). Servis kapalıysa false. */
    static boolean sleepNow() {
        TvKeyService s = instance;
        if (s == null) return false;
        return s.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
    }

    // ---------------------------------------------------------------- RAM boşaltma

    Temizle.Job job;
    FrameLayout overlay;
    RamAnim anim;

    /** @return false: servis kapalı ya da zaten çalışıyor */
    static boolean clean(List<String> pkgs, Temizle.Listener l) {
        TvKeyService s = instance;
        if (s == null || s.job != null) return false;
        s.showOverlay(pkgs);
        s.job = new Temizle.Job(s, pkgs, new Temizle.Listener() {
            @Override
            public void progress(String label, int i, int n) {
                if (s.anim != null) s.anim.step(i - 1);
                l.progress(label, i, n);
            }

            @Override
            public void done(int stopped, long freedMb) {
                s.job = null;
                if (s.anim == null) {
                    s.hideOverlay();
                    l.done(stopped, freedMb);
                    return;
                }
                // Bitiş: boşalan MB sayarak çıkar, 1,6 sn kalır, sonra yavaşça kaybolur
                s.anim.finish(stopped, freedMb, RamGuard.availMb(s));
                s.wh.postDelayed(() -> {
                    if (s.overlay != null) s.overlay.animate().alpha(0f).setDuration(400).withEndAction(() -> {
                        s.hideOverlay();
                        l.done(stopped, freedMb);
                    }).start();
                    else l.done(stopped, freedMb);
                }, 1900);
            }
        });
        // Katman çizilsin, sonra ilk Ayarlar sayfası açılsın: arkadaki sayfa hiç görünmesin.
        // Ekran koruyucu açıksa Ayarlar sayfası onun arkasında açılır ve düğmeler bulunamaz (11 Kas 2026,
        // ikinci kutu: 0 uygulama). Önce Ev ile koruyucu kapatılır, sonra başlanır.
        long delay = 350;
        if (Uyku.idle) {
            s.performGlobalAction(GLOBAL_ACTION_HOME);
            delay = 1200;
        }
        s.wh.postDelayed(() -> { if (s.job != null) s.job.start(); }, delay);
        return true;
    }

    /** Tam ekran, tamamen örten katman (arkadaki "Zorla durdur" sayfaları görünmez). */
    void showOverlay(List<String> pkgs) {
        if (overlay != null) return;
        try {
            overlay = new FrameLayout(this);
            overlay.setBackgroundColor(0xFF0D0E12);
            anim = new RamAnim(this, pkgs);
            overlay.addView(anim, new FrameLayout.LayoutParams(-1, -1));
            overlay.setAlpha(0f);
            overlay.animate().alpha(1f).setDuration(200).start();
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                            | WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT); // açılış/kapanış solması için; arka plan yine tamamen opak
            getSystemService(WindowManager.class).addView(overlay, lp);
        } catch (Exception e) {
            Log.w("AnaEkran", "RAM katmanı gösterilemedi: " + e);
            overlay = null;
            anim = null;
        }
    }

    void hideOverlay() {
        anim = null;
        if (overlay == null) return;
        try {
            getSystemService(WindowManager.class).removeView(overlay);
        } catch (Exception ignored) {}
        overlay = null;
    }
}