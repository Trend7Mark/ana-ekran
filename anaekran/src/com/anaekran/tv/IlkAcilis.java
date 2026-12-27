package com.anaekran.tv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Yeni kurulumda bir kez çıkan iki adım (27 Ara onayı): ad ve şehir. Güncellenen kutularda görünmez (Ayar.hazirla). */
public class IlkAcilis extends Activity {
    private static final int GRI = 0xFF9A9BA3, MAVI = 0xFF8FB4FF;
    private static final String TASLAK = "ilkAd";
    private float s;
    private FrameLayout kok;
    private String ad = "";
    private int adim = 1;

    private int px(float v) { return Math.round(v * s); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        DisplayMetrics dm = new DisplayMetrics();
        getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        s = Math.max(dm.widthPixels, dm.heightPixels) / 1920f;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        kok = new FrameLayout(this);
        kok.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientCenter(0.78f, 0.12f);
        g.setGradientRadius(px(900));
        g.setColors(new int[]{0xFF1D2A4A, 0xFF0D0E12});
        kok.setBackground(g);
        setContentView(kok);
        ad = Ayar.p(this).getString(TASLAK, ""); // Ev tuşuna basılırsa ekran baştan kurulur: yazılan ad kaybolmasın
        if (b != null) {
            ad = b.getString("ad", "");
            adim = b.getInt("adim", 1);
        }
        if (adim == 2) sehirAdimi(); else adAdimi();
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("ad", ad);
        b.putInt("adim", adim);
    }

    /** Kurulum bitmeden ana ekrana dönülmez; ikinci adımda Geri birinciye götürür. */
    @Override
    public void onBackPressed() {
        if (adim == 2) adAdimi();
    }

    private TextView yazi(String t, float boy, int renk, int kalin, float x, float y) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(boy));
        v.setTextColor(renk);
        v.setIncludeFontPadding(false);
        v.setTypeface(Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), kalin, false));
        if (x >= 0) kok.addView(v, yer(-2, -2, x, y));
        return v;
    }

    private FrameLayout.LayoutParams yer(float w, float h, float x, float y) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w < 0 ? -2 : px(w), h < 0 ? -2 : px(h), Gravity.TOP | Gravity.START);
        p.leftMargin = px(x);
        p.topMargin = px(y);
        return p;
    }

    private GradientDrawable dolgu(int renk, float r, int cizgi, float kalinlik) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(renk);
        d.setCornerRadius(px(r));
        if (kalinlik > 0) d.setStroke(Math.max(1, px(kalinlik)), cizgi);
        return d;
    }

    private void secilir(TextView v, GradientDrawable bos, float r) {
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_focused}, dolgu(0xFFFFFFFF, r, 0, 0));
        d.addState(new int[]{}, bos);
        v.setBackground(d);
        v.setFocusable(true);
        v.setFocusableInTouchMode(false);
        v.setOnFocusChangeListener((x, f) -> v.setTextColor(f ? 0xFF111111 : 0xFFFFFFFF));
    }

    private TextView dugme(String t, Runnable is) {
        TextView v = yazi(t, 28, 0xFFFFFFFF, 600, -1, 0);
        v.setGravity(Gravity.CENTER);
        v.setPadding(px(38), 0, px(38), 0);
        secilir(v, dolgu(0x1FFFFFFF, 36, 0x29FFFFFF, 1), 36);
        v.setOnClickListener(x -> is.run());
        return v;
    }

    private void bas(int n) {
        adim = n;
        kok.removeAllViews();
        yazi(n + " / 2", 22, GRI, 400, 1702, 77);
        for (int i = 1; i <= 2; i++) {
            View c = new View(this);
            c.setBackground(dolgu(i == n ? 0xFFFFFFFF : 0x40FFFFFF, 5, 0, 0));
            kok.addView(c, yer(i == n ? 44 : 14, 10, i == 1 ? 1756 : n == 1 ? 1810 : 1780, 83));
        }
    }

    private void adAdimi() {
        bas(1);
        yazi("Hoş geldin", 26, MAVI, 600, 160, 156);
        yazi("Sana nasıl seslenelim?", 76, 0xFFFFFFFF, 800, 157, 204);
        yazi("Adın yalnızca ana ekrandaki selamlamada görünür, kutudan dışarı çıkmaz.", 28, GRI, 400, 160, 306);

        EditText e = new EditText(this);
        e.setText(ad);
        e.setSelection(ad.length());
        e.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(38));
        e.setTextColor(0xFFFFFFFF);
        e.setTypeface(Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 600, false));
        e.setPadding(px(34), 0, px(34), 0);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(20)}); // ayarlardaki sınırla aynı
        e.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        StateListDrawable zemin = new StateListDrawable();
        zemin.addState(new int[]{android.R.attr.state_focused}, dolgu(0xFF17181E, 24, 0xFFFFFFFF, 3));
        zemin.addState(new int[]{}, dolgu(0xFF17181E, 24, 0x33FFFFFF, 2));
        e.setBackground(zemin);
        kok.addView(e, yer(760, 96, 160, 376));

        LinearLayout sira = new LinearLayout(this);
        TextView devam = dugme("Devam", () -> {
            ad = e.getText().toString().trim();
            sehirAdimi();
        });
        TextView adsiz = dugme("Adsız devam et", () -> {
            ad = "";
            sehirAdimi();
        });
        sira.addView(devam, new LinearLayout.LayoutParams(-2, px(72)));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, px(72));
        ap.leftMargin = px(18);
        sira.addView(adsiz, ap);
        kok.addView(sira, yer(-1, -1, 160, 508));

        View kart = new View(this);
        kart.setBackground(dolgu(0xFF17181E, 28, 0, 0));
        kok.addView(kart, yer(680, 204, 1080, 376));
        yazi("Ana ekranda böyle görünecek", 21, GRI, 400, 1116, 408);
        TextView harf = yazi("", 30, 0xFF2A1A00, 800, -1, 0);
        harf.setGravity(Gravity.CENTER);
        harf.setBackground(dolgu(0xFFF2B233, 16, 0, 0));
        kok.addView(harf, yer(64, 64, 1116, 457));
        TextView selam = yazi("", 36, 0xFFFFFFFF, 600, 1200, 469);
        selam.setSingleLine(true);
        selam.setMaxWidth(px(540));
        selam.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Runnable goster = () -> {
            String n = e.getText().toString().trim();
            harf.setVisibility(n.isEmpty() ? View.GONE : View.VISIBLE);
            if (!n.isEmpty()) harf.setText(MainActivity.basHarf(n));
            selam.setText(MainActivity.selam(n));
            ((FrameLayout.LayoutParams) selam.getLayoutParams()).leftMargin = px(n.isEmpty() ? 1116 : 1200);
            selam.requestLayout();
        };
        goster.run();
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable x) {
                ad = x.toString().trim();
                Ayar.p(IlkAcilis.this).edit().putString(TASLAK, ad).apply();
                goster.run();
            }
        });
        InputMethodManager im = getSystemService(InputMethodManager.class);
        // Klavyede "Bitti": klavye kapanır, seçim Devam'a geçer
        e.setOnEditorActionListener((v, a, ev) -> {
            if (a != EditorInfo.IME_ACTION_DONE) return false;
            im.hideSoftInputFromWindow(e.getWindowToken(), 0);
            devam.requestFocus();
            return true;
        });
        e.setOnClickListener(v -> im.showSoftInput(e, 0));
        e.requestFocus();
        e.postDelayed(() -> {
            if (e.isFocused()) im.showSoftInput(e, 0);
        }, 400);
    }

    private void sehirAdimi() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(kok.getWindowToken(), 0);
        bas(2);
        yazi(ad.isEmpty() ? "Az kaldı" : "Memnun oldum, " + ad, 26, MAVI, 600, 96, 70);
        yazi("Hangi şehirdesin?", 64, 0xFFFFFFFF, 800, 94, 112);
        yazi("Hava durumu ve uyarılar bu şehre göre gösterilir. Sonra Ayarlar'dan değiştirebilirsin.", 26, GRI, 400, 96, 197);
        View kart = new View(this);
        kart.setBackground(dolgu(0xFF17181E, 32, 0, 0));
        kok.addView(kart, yer(1776, 718, 72, 252));
        View ilk = null;
        for (int i = 0; i < Cities.ALL.length; i++) { // 81 il: 9 x 9
            String c = Cities.ALL[i].split("\\|")[0];
            TextView v = yazi(c, 24, 0xFFFFFFFF, 500, -1, 0);
            v.setGravity(Gravity.CENTER);
            v.setSingleLine(true);
            secilir(v, dolgu(0x00000000, 18, 0, 0), 18);
            v.setOnClickListener(x -> bitir(c));
            kok.addView(v, yer(184, 66, 96 + (i % 9) * 192, 276 + (i / 9) * 75));
            if (c.equals(Ayar.SEHIR)) ilk = v;
        }
        yazi("Seçmek için OK   ·   Ada dönmek için Geri", 23, GRI, 400, 96, 994);
        if (ilk != null) ilk.requestFocus();
    }

    private void bitir(String sehir) {
        Ayar.p(this).edit().remove(TASLAK).putString("name", ad).putString("city", sehir).putBoolean(Ayar.KURULDU, true).commit();
        if (!MainActivity.isRihtim(this)) MainActivity.setRihtim(this, true);
        startActivity(new Intent(this, MainActivity.homeClass(this)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }
}
