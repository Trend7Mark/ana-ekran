package com.anaekran.tv;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashSet;
import java.util.Set;

/**
 * Çocuk kilidi: seçilen uygulamalar (ve istenirse Ayarlar) açılırken 4 haneli PIN sorulur.
 * Doğru PIN'den sonra seçilen süre boyunca (varsayılan 30 dk) yeniden sorulmaz.
 * PIN unutulursa: adb shell am broadcast -n com.anaekran.tv/.ExportReceiver --ez pin_reset true
 */
final class Kilit {
    static final int[] MINUTES = {5, 15, 30, 60, 120};

    private Kilit() {}

    static SharedPreferences p(Context c) { return Ayar.p(c); }

    static boolean on(Context c) { return p(c).getBoolean("lockOn", false) && hasPin(c); }
    static boolean hasPin(Context c) { return p(c).getString("lockPin", "").length() == 4; }
    static Set<String> apps(Context c) { return new HashSet<>(p(c).getStringSet("lockPkgs", new HashSet<>())); }
    static int minutes(Context c) { return p(c).getInt("lockMin", 30); }
    static boolean settings(Context c) { return p(c).getBoolean("lockSettings", true); }

    static boolean unlocked(Context c) {
        return System.currentTimeMillis() < p(c).getLong("unlockUntil", 0);
    }

    static boolean needs(Context c, String pkg) {
        return on(c) && !unlocked(c) && apps(c).contains(pkg);
    }

    static boolean settingsNeeds(Context c) {
        return on(c) && settings(c) && !unlocked(c);
    }

    static void unlock(Context c) {
        p(c).edit().putLong("unlockUntil", System.currentTimeMillis() + minutes(c) * 60_000L).apply();
    }

    static void relock(Context c) {
        p(c).edit().remove("unlockUntil").apply();
    }

    interface Entered { boolean on(String pin); }

    /** Kilitli bir şey açılırken: doğru PIN → kilit süre boyunca açılır, ok çalışır. */
    static void ask(Activity a, String title, Runnable ok, Runnable cancel) {
        show(a, title, "Açmak için PIN gir", pin -> {
            if (!pin.equals(p(a).getString("lockPin", ""))) return false;
            unlock(a);
            ok.run();
            return true;
        }, cancel);
    }

    /** Yeni PIN: iki kez girilir, eşleşirse kaydedilir. */
    static void setPin(Activity a, Runnable done) {
        show(a, "Yeni PIN", "4 haneli bir PIN seç", first -> {
            a.getWindow().getDecorView().post(() -> show(a, "Yeni PIN", "Aynı PIN'i bir daha gir", second -> {
                if (!second.equals(first)) return false;
                p(a).edit().putString("lockPin", first).apply();
                unlock(a); // PIN'i yeni koyan kişi bir süre yeniden sorulmasın
                if (done != null) done.run();
                return true;
            }, null));
            return true;
        }, null);
    }

    /**
     * PIN penceresi. Kumandada rakam tuşu yoksa: ▲▼ rakamı değiştirir, OK / ▶ sonraki haneye geçer, ◀ geri alır.
     * Rakam tuşları da çalışır. Dört hane dolunca kontrol edilir; yanlışsa sıfırlanır.
     */
    static void show(Activity a, String title, String sub, Entered entered, Runnable cancel) {
        float s = a.getResources().getDisplayMetrics().widthPixels / 1920f;
        if (s <= 0) s = 1;
        final float sc = s;
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(px(sc, 56), px(sc, 44), px(sc, 56), px(sc, 40));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF15161B);
        bg.setCornerRadius(px(sc, 28));
        bg.setStroke(px(sc, 2), 0xFF2B2D35);
        box.setBackground(bg);
        TextView t = text(a, sc, title, 34, 0xFFFFFFFF, 700);
        box.addView(t);
        TextView st = text(a, sc, sub, 23, 0xFF9A9AA6, 400);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.topMargin = px(sc, 8);
        box.addView(st, sl);
        Digits dg = new Digits(a, sc);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(px(sc, 420), px(sc, 120));
        dl.topMargin = px(sc, 26);
        dl.bottomMargin = px(sc, 20);
        box.addView(dg, dl);
        TextView hint = text(a, sc, "▲▼ rakam  ·  OK sonraki  ·  ◀ sil  ·  Geri vazgeç", 20, 0xFF7A7A86, 400);
        box.addView(hint);
        for (TextView tx : new TextView[]{t, st, hint}) {
            tx.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) tx.getLayoutParams();
            lp.width = LinearLayout.LayoutParams.MATCH_PARENT;
        }
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(px(sc, 640), android.view.WindowManager.LayoutParams.WRAP_CONTENT);
        }
        d.setOnCancelListener(x -> { if (cancel != null) cancel.run(); });
        d.setOnKeyListener((x, k, e) -> {
            if (e.getAction() != KeyEvent.ACTION_DOWN) return k != KeyEvent.KEYCODE_BACK;
            if (k == KeyEvent.KEYCODE_BACK) return false; // iptal (onCancel)
            if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) dg.put(k - KeyEvent.KEYCODE_0);
            else if (k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9) dg.put(k - KeyEvent.KEYCODE_NUMPAD_0);
            else if (k == KeyEvent.KEYCODE_DPAD_UP) dg.step(1);
            else if (k == KeyEvent.KEYCODE_DPAD_DOWN) dg.step(-1);
            else if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_DPAD_RIGHT) dg.put(dg.cur);
            else if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DEL) dg.back();
            else return true;
            if (dg.full()) {
                String pin = dg.value();
                if (entered.on(pin)) d.dismiss();
                else {
                    dg.reset();
                    st.setText("Yanlış PIN, yeniden dene");
                    st.setTextColor(0xFFFF6B6B);
                    box.animate().translationX(px(sc, 14)).setDuration(60).withEndAction(() ->
                            box.animate().translationX(-px(sc, 14)).setDuration(60).withEndAction(() ->
                                    box.animate().translationX(0).setDuration(60))).start();
                }
            }
            return true;
        });
        d.show();
    }

    static int px(float s, float v) { return Math.round(v * s); }

    static TextView text(Context c, float s, String t, float size, int color, int weight) {
        TextView v = new TextView(c);
        v.setText(t);
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(s, size));
        v.setTextColor(color);
        v.setTypeface(Typeface.create(Typeface.SANS_SERIF, weight, false));
        return v;
    }

    /** Dört hane: dolu olanlar nokta, şu anki hane seçilen rakamı gösterir. */
    static final class Digits extends View {
        final int[] d = new int[4];
        int n, cur;
        final float s;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Digits(Context c, float s) {
            super(c);
            this.s = s;
        }

        void put(int v) { if (n < 4) { d[n++] = v; cur = 0; invalidate(); } }
        void step(int dir) { cur = (cur + dir + 10) % 10; invalidate(); }
        void back() { if (n > 0) { n--; cur = d[n]; invalidate(); } }
        void reset() { n = 0; cur = 0; invalidate(); }
        boolean full() { return n == 4; }

        String value() {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 4; i++) b.append(d[i]);
            return b.toString();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cell = w / 4f;
            for (int i = 0; i < 4; i++) {
                float cx = cell * i + cell / 2, cy = h / 2;
                float bw = cell * 0.78f, bh = h * 0.92f;
                p.setStyle(Paint.Style.FILL);
                p.setColor(i == n ? 0xFF2A2C35 : 0xFF1E1F26);
                c.drawRoundRect(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2, 16 * s, 16 * s, p);
                if (i == n) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(3 * s);
                    p.setColor(0xFFFFFFFF);
                    c.drawRoundRect(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2, 16 * s, 16 * s, p);
                    p.setStyle(Paint.Style.FILL);
                    p.setTextSize(56 * s);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
                    c.drawText(String.valueOf(cur), cx, cy + 20 * s, p);
                    p.setTextSize(22 * s);
                    p.setColor(0xFF7A7A86);
                    c.drawText("▲", cx, cy - bh / 2 + 22 * s, p);
                    c.drawText("▼", cx, cy + bh / 2 - 6 * s, p);
                } else if (i < n) {
                    p.setColor(0xFFFFFFFF);
                    c.drawCircle(cx, cy, 11 * s, p);
                }
            }
        }
    }
}
