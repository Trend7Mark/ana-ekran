package com.anaekran.tv;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Kartta OK basılı tutulunca açılan küçük menü (26 Ara onayı): koyu panel, seçili satır beyaz; kart karartmanın üstünde kalır. */
final class KartMenu {
    static final class Satir {
        final String ad;
        final Runnable is;
        /** null: basınca menü kapanır. Değilse açık/kapalı satırı: menü açık kalır, durum tik ile gösterilir. */
        final java.util.function.BooleanSupplier acik;
        /** Yayın akışı satırı: solda saat; gecti = soluk, simdi = sağda "Şu an" ve ilk odak. */
        String saat;
        boolean gecti, simdi;

        Satir(String ad, Runnable is, java.util.function.BooleanSupplier acik) {
            this.ad = ad;
            this.is = is;
            this.acik = acik;
        }
    }

    private static Dialog acikMenu;

    final MainActivity a;
    final List<Satir> satirlar = new ArrayList<>();
    Runnable kapaninca;
    /** Güncelleme penceresi (28 Ara onayı): başlık altında maddeler, düğmelerin altında not; panel daha geniş. */
    List<String> maddeler;
    String not;

    KartMenu(MainActivity a) {
        this.a = a;
    }

    KartMenu ekle(String ad, Runnable is) {
        satirlar.add(new Satir(ad, is, null));
        return this;
    }

    KartMenu anahtar(String ad, java.util.function.BooleanSupplier acik, Runnable is) {
        satirlar.add(new Satir(ad, is, acik));
        return this;
    }

    /** Akış satırı; is null ise basmak bir şey yapmaz. */
    KartMenu program(String saat, String ad, boolean gecti, boolean simdi, Runnable is) {
        Satir s = new Satir(ad, is, null);
        s.saat = saat;
        s.gecti = gecti;
        s.simdi = simdi;
        satirlar.add(s);
        return this;
    }

    private View programSatiri(Satir x, Dialog d) {
        LinearLayout r = new LinearLayout(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(a.px(28), 0, a.px(28), 0);
        int renk = x.gecti ? 0xFF6D6F77 : 0xFFFFFFFF;
        TextView st = a.tv(x.saat, 26, renk, 400), ad = a.tv(x.ad, 26, renk, 600);
        ad.setSingleLine(true);
        ad.setEllipsize(android.text.TextUtils.TruncateAt.END);
        r.addView(st, new LinearLayout.LayoutParams(a.px(110), ViewGroup.LayoutParams.WRAP_CONTENT));
        r.addView(ad, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (x.simdi) r.addView(a.tv("● Şu an", 21, 0xFFE0383E, 500));
        r.setFocusable(true);
        r.setBackground(zemin());
        r.setOnFocusChangeListener((v, g) -> {
            st.setTextColor(g ? 0xFF111111 : renk);
            ad.setTextColor(g ? 0xFF111111 : renk);
        });
        r.setOnClickListener(v -> {
            if (x.is == null) return;
            d.dismiss();
            x.is.run();
        });
        return r;
    }

    private StateListDrawable zemin() {
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, a.solid(0xFFFFFFFF, 0, 0, a.px(18)));
        bg.addState(new int[]{}, a.solid(0x00000000, 0, 0, a.px(18)));
        return bg;
    }

    static void kapat() {
        if (acikMenu != null) acikMenu.dismiss();
        acikMenu = null;
    }

    private void maddeEkle(LinearLayout panel) {
        for (String m : maddeler) {
            LinearLayout r = new LinearLayout(a);
            r.addView(a.tv("•", 26, 0xFFF2B233, 700), new LinearLayout.LayoutParams(a.px(23), ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView y = a.tv(m, 26, 0xE6FFFFFF, 400);
            y.setSingleLine(false);
            y.setMaxLines(2);
            r.addView(y, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.setPadding(0, 0, 0, a.px(11));
            panel.addView(r);
        }
        panel.addView(new View(a), new LinearLayout.LayoutParams(1, a.px(28)));
    }

    private static String yazi(Satir s) {
        return s.acik == null ? s.ad : (s.acik.getAsBoolean() ? "✓   " : "＋   ") + s.ad;
    }

    /** kart null ise panel ortada açılır. */
    void goster(String baslik, String alt, View kart, Bitmap yuz) {
        kapat();
        Dialog d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        FrameLayout kok = new FrameLayout(a);
        kok.setBackground(new ColorDrawable(0x8C000000));
        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        boolean genis = maddeler != null;
        if (genis) panel.setPadding(a.px(40), a.px(44), a.px(40), a.px(36));
        else panel.setPadding(a.px(20), a.px(26), a.px(20), a.px(20));
        panel.setBackground(a.solid(0xFF17181E, 0x1FFFFFFF, 1, a.px(28)));
        panel.setElevation(a.px(30));
        TextView t = a.tv(baslik, genis ? 38 : 27, 0xFFFFFFFF, 700);
        int yan = genis ? 0 : a.px(28);
        t.setPadding(yan, 0, yan, a.px(6));
        panel.addView(t);
        TextView s = a.tv(alt, 21, 0xFF9A9BA3, 400);
        s.setPadding(yan, 0, yan, a.px(genis ? 32 : 18));
        panel.addView(s);
        if (genis) maddeEkle(panel);
        View ilk = null;
        // Uzun listeler (kanal seçimi, yayın akışı) ekrana sığmazsa kayar
        LinearLayout liste = new LinearLayout(a);
        liste.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView kay = new android.widget.ScrollView(a) {
            @Override
            protected void onMeasure(int w, int h) {
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(a.px(846), View.MeasureSpec.AT_MOST));
            }
        };
        kay.setVerticalScrollBarEnabled(false);
        kay.setVerticalFadingEdgeEnabled(true);
        kay.setFadingEdgeLength(a.px(50));
        kay.setFocusable(false);
        kay.addView(liste);
        panel.addView(kay);
        boolean akis = false;
        for (Satir x : satirlar) {
            if (x.saat != null) {
                akis = true;
                View p = programSatiri(x, d);
                liste.addView(p, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, a.px(64)));
                if (ilk == null || x.simdi) ilk = p;
                continue;
            }
            TextView r = a.tv(yazi(x), 27, 0xFFFFFFFF, 500);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(a.px(28), 0, a.px(28), 0);
            r.setFocusable(true);
            r.setBackground(zemin());
            r.setOnFocusChangeListener((v, g) -> r.setTextColor(g ? 0xFF111111 : 0xFFFFFFFF));
            r.setOnClickListener(v -> {
                if (x.acik == null) d.dismiss();
                x.is.run();
                if (x.acik != null) r.setText(yazi(x));
            });
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, a.px(genis ? 72 : satirlar.size() > 6 ? 66 : 78));
            if (genis && ilk != null) rl.topMargin = a.px(10);
            liste.addView(r, rl);
            if (ilk == null) ilk = r;
        }
        if (not != null) {
            TextView n = a.tv(not, 20, 0xFF85868E, 400);
            n.setPadding(0, a.px(20), 0, 0);
            panel.addView(n);
        }
        int pw = a.px(akis || genis ? 800 : 600);
        FrameLayout.LayoutParams pl;
        if (kart != null) {
            int[] yer = new int[2];
            kart.getLocationOnScreen(yer);
            int kw = Math.round(kart.getWidth() * kart.getScaleX()), kh = Math.round(kart.getHeight() * kart.getScaleY());
            if (yuz != null) {
                ImageView iv = new ImageView(a);
                iv.setImageBitmap(yuz);
                iv.setScaleType(ImageView.ScaleType.FIT_XY);
                iv.setPadding(a.px(4), a.px(4), a.px(4), a.px(4));
                iv.setBackground(a.solid(0xFFFFFFFF, 0, 0, a.px(32)));
                FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(kw + a.px(8), kh + a.px(8), Gravity.TOP | Gravity.START);
                il.leftMargin = yer[0] - a.px(4);
                il.topMargin = yer[1] - a.px(4);
                kok.addView(iv, il);
            }
            pl = new FrameLayout.LayoutParams(pw, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
            pl.leftMargin = Math.max(a.px(62), Math.min(yer[0], a.px(1858) - pw));
            pl.bottomMargin = a.px(1080) - yer[1] + a.px(58);
        } else pl = new FrameLayout.LayoutParams(pw, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        kok.addView(panel, pl);
        d.setContentView(kok);
        // Menüyü açan uzun basışın devamı ilk satıra basmış sayılmasın: yeni bir basış beklenir
        boolean[] yeni = {false};
        d.setOnKeyListener((dd, code, e) -> {
            if (!(code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A) || yeni[0]) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                yeni[0] = true;
                return false;
            }
            return true;
        });
        d.setOnDismissListener(x -> {
            if (acikMenu == d) acikMenu = null;
            if (kapaninca != null) kapaninca.run();
        });
        acikMenu = d;
        d.show();
        if (ilk != null) {
            ilk.requestFocus();
            final View f = ilk;
            if (akis) kay.post(() -> kay.scrollTo(0, Math.max(0, f.getTop() - a.px(320)))); // şu anki program ortada
        }
    }
}
