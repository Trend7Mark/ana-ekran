package com.anaekran.tv;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * "Tam ekran + rıhtım" ana ekranı (taslak onaylandı: ekran/yeni-tasarim/dock-*.png, Figma wORtPPW4xLSpLF0hfITfJo).
 * Son izlenen tüm ekranı kaplar; uygulamalar altta yüzen rıhtımda. Seçilen uygulamaya göre arka plan ve bilgi değişir;
 * kanal uygulamalarında rıhtımın üstünde kanal şeridi açılır. 2 dk dokunulmayınca arayüz çekilir, görüntü yakınlaşır.
 *
 * MainActivity'nin bütün mantığını (uygulama listesi, son izlenen, kanallar, kilit, hava, bağlantı, ekran koruyucu)
 * devralır; eski görünüm kurulur ama gizlenir, metinleri (saat, hava, bağlantı) buradan okunur.
 * Varsayılan değil: kutuda `pm enable com.anaekran.tv/.RihtimActivity` + `cmd package set-home-activity` ile seçilir.
 */
public class RihtimActivity extends MainActivity {
    FrameLayout layer, ui;
    ImageView hero, bigLogo, srcIcon;
    View liveBg;
    FrameLayout arka;
    TextView hello, dateT, netT, wxT, clockT, srcT, titleT, metaT, labelT, idleClock, idleSub, idleHint;
    View netDotV, pbBg, pbFill;
    /** "Yeni sürüm hazır ›" (28 Ara onayı): yalnızca yeni sürüm varken görünür, yoksa yer kaplamaz. */
    LinearLayout surumV;
    LinearLayout cta, strip, idleBox, rowDots;
    /** Uygulama ızgarası: 6'lı sıralar; seçili sıra hep aynı yerde durur, diğerleri dikey kayar (Apple TV gibi, 26 Ara). */
    FrameLayout dock;
    static final int COLS = 6, CELL_W = 270, CELL_H = 152, STEP_X = 291, STEP_Y = 224, GRID_X = 97, GRID_Y = 826;
    CamBar bar;
    /** Uygulama değişirken eski arka planın solan kopyası. */
    ImageView eski;
    Bitmap eskiBuf;
    String shown;
    boolean bekliyor;
    /** Izgara hücreleri, 6'lı sıralar halinde; eksik sıranın boş yerleri null. */
    final List<View> cells = new ArrayList<>();
    /** "Devam et" sırası: yarım kalan içerikler (26 Ara onayı). Liste boşsa sıra hiç kurulmaz, devamRow = -1. */
    List<Watched> devam = new ArrayList<>();
    final List<Kart> kartlar = new ArrayList<>();
    int devamRow = -1;
    TextView devamT;
    /** "Kanallar" sırası (26 Ara onayı): TV+ yüklüyse, seçilen kanallar + "Kanal ekle". */
    int kanalRow = -1, kanalSon = -1;
    boolean ekKuruldu;
    /** Odak bir kanal kartındaysa o kanal. */
    String[] focusCh;
    /** Odak "Devam et" kartındaysa o içerik, uygulamadaysa null. */
    Watched focusItem;
    int curRow;
    final List<View> tiles = new ArrayList<>();
    final List<App> dockApps = new ArrayList<>();
    App focus;
    String dockSig = "";
    /** Ayarlar › Görünüm: yazı katsayısı (1 = bugünkü boy), üst şeridinki daha az büyür (sığsın), arka plan görseli. */
    float yz = 1f, yzUst = 1f;
    int arkaMod;
    String gorunum;
    LinearLayout srcL, topL, topR;
    boolean idle;
    ValueAnimator zoom;
    static final long IDLE_MS = 2 * 60_000L;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // Eski görünüm yalnızca veri kaynağı: görünmez ve odak almaz
        main.setVisibility(View.GONE);
        main.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        FrameLayout root = (FrameLayout) main.getParent();
        layer = new FrameLayout(this);
        layer.setBackgroundColor(0xFF000000);
        gorunum = Ayar.gorunum(this);
        yz = Ayar.yaziKat(this);
        yzUst = 1f + (yz - 1f) * 0.6f;
        arkaMod = Ayar.arka(this);
        root.addView(layer, root.indexOfChild(main) + 1, new FrameLayout.LayoutParams(M, M));
        build();
        rebuildDock(true);
        h.post(topLoop);
        h.postDelayed(idleLoop, 10_000);
    }

    // ---------------------------------------------------------------- kurulum

    void build() {
        // Değişmeyen tam ekran katmanlar tek görüntüde tutulur; menüde gezerken her karede yeniden çizilmez (27 Ara)
        arka = new FrameLayout(this);
        layer.addView(arka, new FrameLayout.LayoutParams(M, M));
        liveBg = new View(this);
        arka.addView(liveBg, new FrameLayout.LayoutParams(M, M));
        bigLogo = new ImageView(this);
        bigLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        hero = new ImageView(this) {
            @Override
            public void setImageDrawable(Drawable d) {
                super.setImageDrawable(d);
                if (d != null) h.post(RihtimActivity.this::arkaHazir); // görsel geldi: geçişi başlat
            }
        };
        hero.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (arkaMod == Ayar.ARKA_KARARTILMIS) hero.setColorFilter(KARART);
        arka.addView(hero, new FrameLayout.LayoutParams(M, M));
        eski = new ImageView(this);
        eski.setScaleType(ImageView.ScaleType.FIT_XY);
        eski.setVisibility(View.GONE);
        arka.addView(eski, new FrameLayout.LayoutParams(M, M));
        View shade = new View(this);
        GradientDrawable left = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xE6000000, 0xB3000000, 0x66000000, 0x14000000, 0x00000000});
        GradientDrawable bottom = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x8C000000, 0x00000000, 0x00000000, 0x40000000, 0xEB000000});
        shade.setBackground(new LayerDrawable(new Drawable[]{left, bottom}));
        arka.addView(shade, new FrameLayout.LayoutParams(M, M));
        // Logo karartmanın üstünde: beyazı grileşmesin
        arka.addView(bigLogo, fl(px(760), px(300), px(1000), px(300)));

        ui = new FrameLayout(this);
        ui.setClipChildren(false);
        layer.addView(ui, new FrameLayout.LayoutParams(M, M));

        // Üst şerit
        topL = hbox();
        String nm = Ayar.name(this).trim();
        TextView av = tv(basHarf(nm), 21, 0xFF2A1A00, 800);
        av.setGravity(Gravity.CENTER);
        av.setBackground(solid(0xFFF2B233, 0, 0, px(12)));
        av.setVisibility(nm.isEmpty() ? View.GONE : View.VISIBLE);
        topL.addView(av, ll(px(46), px(46), 0, px(16)));
        hello = tv("", 26 * yzUst, 0xFFFFFFFF, 600);
        topL.addView(hello, ll(W, W, 0, px(10)));
        dateT = tv("", 22 * yzUst, 0xA6FFFFFF, 400);
        topL.addView(dateT, ll(W, W, 0, 0));
        ui.addView(topL, fl(W, px(64), px(96), px(44)));
        topR = hbox();
        surumV = surumDugmesi();
        topR.addView(surumV, ll(W, px(40), 0, px(33)));
        netDotV = new View(this);
        topR.addView(netDotV, ll(px(11), px(11), 0, px(10)));
        netT = tv("", 24 * yzUst, 0xD9FFFFFF, 400);
        topR.addView(netT, ll(W, W, 0, px(32)));
        // Hava durumu: Gece temasındaki gibi seçilebilir; OK ile 3 günlük tahmin açılır/kapanır
        wxT = tv("", 24 * yzUst, 0xD9FFFFFF, 400);
        wxT.setPadding(px(18), px(8), px(18), px(8));
        wxT.setFocusable(true);
        id(wxT);
        android.graphics.drawable.StateListDrawable wxBg = new android.graphics.drawable.StateListDrawable();
        wxBg.addState(new int[]{android.R.attr.state_focused}, solid(0x40FFFFFF, 0xFFFFFFFF, 3, px(26)));
        wxBg.addState(new int[]{}, solid(0x00000000, 0, 0, px(26)));
        wxT.setBackground(wxBg);
        wxT.setOnClickListener(v -> toggleForecast());
        topR.addView(wxT, ll(W, W, 0, px(20)));
        clockT = tv("", 46 * yzUst, 0xFFFFFFFF, 300);
        topR.addView(clockT, ll(W, W, 0, 0));
        FrameLayout.LayoutParams trl = new FrameLayout.LayoutParams(W, px(64), Gravity.TOP | Gravity.END);
        trl.topMargin = px(44);
        trl.rightMargin = px(96);
        ui.addView(topR, trl);

        // İçerik
        LinearLayout src = srcL = hbox();
        srcIcon = new ImageView(this);
        srcIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        src.addView(srcIcon, ll(px(40 * yz), px(40 * yz), 0, px(14)));
        srcT = tv("", 22 * yz, 0xFFFFFFFF, 700);
        srcT.setLetterSpacing(0.14f);
        src.addView(srcT, ll(W, W, 0, 0));
        ui.addView(src, fl(W, px(40 * yz), px(100), srcUst()));
        titleT = tv("", 88 * yz, 0xFFFFFFFF, 800);
        titleT.setSingleLine(false);
        titleT.setMaxLines(2);
        titleT.setLineSpacing(0, 0.98f);
        titleT.setLetterSpacing(-0.015f);
        ui.addView(titleT, fl(px(1000), W, px(100), baslikUst()));
        metaT = tv("", 26 * yz, 0xE6FFFFFF, 400);
        ui.addView(metaT, fl(px(1000 * yz), W, px(104), px(566)));
        pbBg = new View(this);
        pbBg.setBackground(solid(0x38FFFFFF, 0, 0, px(3)));
        ui.addView(pbBg, fl(px(520), px(6), px(104), px(616)));
        pbFill = new View(this);
        pbFill.setBackground(solid(0xFFFFFFFF, 0, 0, px(3)));
        ui.addView(pbFill, fl(px(80), px(6), px(104), px(616)));
        siradaT = tv("", 24 * yz, 0xA6FFFFFF, 400);
        siradaT.setVisibility(View.GONE);
        ui.addView(siradaT, fl(px(1000 * yz), W, px(104), px(636)));
        cta = hbox();
        cta.setClipChildren(false);
        ui.addView(cta, fl(W, px(64 * yz), px(100), px(650)));

        // Kanal şeridi (yalnızca kanal uygulamalarında)
        strip = hbox();
        strip.setClipChildren(false);
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(W, px(90), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sl.bottomMargin = px(290);
        ui.addView(strip, sl);

        // Rıhtım
        // Tam ekran renk geçişleri her karede yeniden hesaplanmasın
        shade.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        arka.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        bar = new CamBar(this, px(44), liveBg, hero, shade);
        ui.addView(bar, fl(px(1796), px(232), px(62), px(796)));
        dock = new FrameLayout(this);
        dock.setClipChildren(false);
        ui.addView(dock, new FrameLayout.LayoutParams(M, M));
        rowDots = vbox();
        FrameLayout.LayoutParams rd = new FrameLayout.LayoutParams(px(10), W, Gravity.TOP | Gravity.END);
        rd.topMargin = px(880);
        rd.rightMargin = px(26);
        ui.addView(rowDots, rd);
        labelT = tv("", 23 * yz, 0xFFFFFFFF, 600); // Apple TV gibi: ad simgenin altında, çerçevesiz
        labelT.setShadowLayer(px(6), 0, px(2), 0x99000000);
        labelT.setElevation(px(40));
        labelT.setOutlineProvider(null);
        labelT.setSingleLine(true);
        labelT.setMaxWidth(px(560));
        labelT.setEllipsize(android.text.TextUtils.TruncateAt.END);
        devamT = tv("Devam et", 26 * yz, 0xFFFFFFFF, 700);
        devamT.setShadowLayer(px(8), 0, px(2), 0xCC000000);
        devamT.setAlpha(0f);
        ui.addView(devamT, fl(W, W, px(100), px(devamUst())));
        ui.addView(labelT, fl(W, W, 0, 0));

        // Boşta görünümü
        idleBox = vbox();
        idleClock = tv("", 150, 0xFFFFFFFF, 200);
        idleClock.setLetterSpacing(-0.03f);
        idleBox.addView(idleClock);
        idleSub = tv("", 30, 0xD9FFFFFF, 400);
        idleBox.addView(idleSub, lt(W, px(8)));
        idleHint = tv("", 24, 0xA6FFFFFF, 400);
        idleBox.addView(idleHint, lt(W, px(18)));
        idleBox.setAlpha(0f);
        FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(W, W, Gravity.BOTTOM | Gravity.START);
        il.leftMargin = px(96);
        il.bottomMargin = px(90);
        layer.addView(idleBox, il);
    }

    LinearLayout surumDugmesi() {
        LinearLayout l = hbox();
        l.setPadding(px(19), 0, px(18), 0);
        View n = new View(this);
        n.setBackground(solid(0xFFF2B233, 0, 0, px(5)));
        l.addView(n, ll(px(10), px(10), 0, px(11)));
        TextView t = tv("Yeni sürüm hazır ›", 22, 0xFFFFFFFF, 600);
        l.addView(t, ll(W, W, 0, 0));
        GradientDrawable bos = solid(0x40FFFFFF, 0x4DFFFFFF, 1, px(20)), dolu = solid(0xFFFFFFFF, 0, 0, px(20));
        l.setBackground(bos);
        l.setFocusable(true);
        id(l);
        l.setOnFocusChangeListener((v, g) -> {
            l.setBackground(g ? dolu : bos);
            t.setTextColor(g ? 0xFF111111 : 0xFFFFFFFF);
        });
        l.setOnClickListener(v -> Guncelleme.panel(this));
        l.setVisibility(View.GONE);
        return l;
    }

    /** Yeni sürüm düğmesini gösterir ya da kaldırır; kumandada hava durumunun solundadır. */
    void surumTazele() {
        boolean var = Guncelleme.hazir(this) != null;
        if (!var && surumV.isFocused()) wxT.requestFocus();
        surumV.setVisibility(var ? View.VISIBLE : View.GONE);
        wxT.setNextFocusLeftId(var ? surumV.getId() : wxT.getId());
        if (!var) return;
        surumV.setNextFocusRightId(wxT.getId());
        surumV.setNextFocusLeftId(surumV.getId());
        surumV.setNextFocusUpId(surumV.getId());
        surumV.setNextFocusDownId(wxT.getNextFocusDownId());
    }

    // ---------------------------------------------------------------- rıhtım

    /** Rıhtımdaki bir uygulama: logolu kutucuk; odakta büyüyüp öne kalkar (gölge + parlama). */
    class Tile extends View {
        final App app;
        float f;
        ValueAnimator an;
        boolean badge;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();

        Tile(App a) {
            super(RihtimActivity.this);
            app = a;
            setFocusable(true);
            setClickable(true);
            setElevation(px(3));
            roundOutline(this);
        }

        @Override
        protected void onFocusChanged(boolean g, int dir, android.graphics.Rect prev) {
            super.onFocusChanged(g, dir, prev);
            if (an != null) an.cancel();
            an = ValueAnimator.ofFloat(f, g ? 1f : 0f);
            an.setDuration(180);
            an.addUpdateListener(v -> {
                f = (float) v.getAnimatedValue();
                setScaleX(1f + 0.1f * f);
                setScaleY(1f + 0.1f * f);
                setTranslationY(-px(6) * f);
                setTranslationZ(f * px(22));
                invalidate();
            });
            an.start();
        }

        /** Solarken ayrı katman açılmasın. */
        @Override
        public boolean hasOverlappingRendering() {
            return false;
        }

        /** Kutucuğun yüzü; null ise uygulamanın afişi çizilir. */
        Bitmap source() {
            return LogoTiles.get(getContext(), app);
        }

        Bitmap face, faceSrc;
        android.graphics.Shader shine;

        /** Yüz %10 büyük çizilir: seçilip büyüyünce de net kalır. */
        Bitmap drawFace(Bitmap tb, int vw, int vh) {
            int w = Math.round(vw * 1.1f), hh = Math.round(vh * 1.1f);
            Bitmap out = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            RectF q = new RectF(0, 0, w, hh);
            Paint k = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            c.drawRoundRect(q, px(26) * 1.1f, px(26) * 1.1f, k);
            k.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP));
            if (tb != null) {
                c.drawBitmap(tb, null, q, k);
                return out;
            }
            k.setColor(darken(app.color, 0.35f));
            c.drawRect(q, k);
            Drawable d = app.banner != null ? app.banner : app.icon;
            if (d != null) {
                Bitmap t = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
                int is = Math.round(hh * 0.62f);
                android.graphics.Rect old = d.copyBounds();
                if (app.banner != null) d.setBounds(0, 0, w, hh);
                else d.setBounds((w - is) / 2, (hh - is) / 2, (w + is) / 2, (hh + is) / 2);
                d.draw(new Canvas(t));
                d.setBounds(old);
                k.setColor(0xFFFFFFFF);
                c.drawBitmap(t, 0, 0, k);
            }
            return out;
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), rad = px(26);
            r.set(0, 0, w, hh);
            Bitmap src = source();
            if (face == null || faceSrc != src || face.getWidth() != getWidth()) {
                faceSrc = src;
                face = drawFace(src, getWidth(), getHeight());
                shine = new android.graphics.LinearGradient(0, 0, w * 0.35f, hh, new int[]{0x5AFFFFFF, 0x0FFFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.4f, 0.6f}, android.graphics.Shader.TileMode.CLAMP);
            }
            p.reset();
            p.setFilterBitmap(true);
            c.drawBitmap(face, null, r, p);
            if (f > 0) { // üstten vuran hafif parlama
                p.reset();
                p.setAntiAlias(true);
                p.setShader(shine);
                p.setAlpha((int) (255 * f));
                c.drawRoundRect(r, rad, rad, p);
            }
            if (badge && f < 0.5f) {
                p.reset();
                p.setAntiAlias(true);
                p.setColor(0xFF101014);
                c.drawCircle(w - px(14), hh - px(14), px(9), p);
                p.setColor(0xFFFF4D4D);
                c.drawCircle(w - px(14), hh - px(14), px(6), p);
            }
        }
    }

    /** "Devam et" kartı: içeriğin kapağı, uygulama etiketi ve ilerleme çubuğu; odak davranışı kutucukla aynı. */
    final class Kart extends Tile {
        Watched w, istek; // istek: kapağı en son istenen kayıt (w bu arada aynı içeriğin taze kaydıyla değişebilir)
        Bitmap yuz;

        Kart(App a, Watched w) {
            super(a);
            setW(w);
        }

        @Override
        Bitmap source() {
            return yuz == null && w.ortak ? super.source() : yuz; // kapağı yoksa uygulamanın her zamanki kart yüzü
        }

        void setW(Watched n) {
            w = istek = n;
            int kw = Math.round(px(CELL_W) * 1.1f), kh = Math.round(px(CELL_H) * 1.1f);
            bg(() -> {
                Bitmap k = kapak(n, kw);
                if (k == null) return; // kapak yok: uygulamanın afişi kalır
                Bitmap b = kartCiz(app, n, k, kw, kh);
                ui(() -> {
                    if (istek != n) return;
                    yuz = b;
                    invalidate();
                });
            });
        }
    }

    Bitmap kapak(Watched w, int kw) {
        if (w.poster != null) {
            Bitmap b = Net.image(this, w.poster, kw * 2);
            return b != null || w.poster2 == null ? b : Net.image(this, w.poster2, kw * 2);
        }
        if (w.hasArt) {
            String f = new File(getFilesDir(), w.art).getAbsolutePath();
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeFile(f, o);
            o.inJustDecodeBounds = false;
            o.inSampleSize = o.outWidth >= kw * 2 ? 2 : 1;
            return android.graphics.BitmapFactory.decodeFile(f, o);
        }
        return w.id == null ? null : Net.image("https://i.ytimg.com/vi/" + w.id + "/hq720.jpg", kw * 2);
    }

    Bitmap kartCiz(App a, Watched w, Bitmap k, int kw, int kh) {
        float s = kw / (float) px(CELL_W);
        Bitmap b = Bitmap.createBitmap(kw, kh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float z = Math.max(kw / (float) k.getWidth(), kh / (float) k.getHeight());
        float dw = k.getWidth() * z, dh = k.getHeight() * z;
        c.drawBitmap(k, null, new RectF((kw - dw) / 2, (kh - dh) / 2, (kw + dw) / 2, (kh + dh) / 2), p);
        p.setShader(new android.graphics.LinearGradient(0, kh * 0.55f, 0, kh, 0x00000000, 0xA6000000, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, kw, kh, p);
        p.setShader(null);
        c.scale(s, s);
        float h0 = px(CELL_H), w0 = px(CELL_W);
        boolean yt = YT.equals(w.pkg);
        String ad = yt ? "▶ YouTube" : w.ortak ? a.label : "prime";
        p.setTextSize(px(15));
        p.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        if (w.ortak) ad = android.text.TextUtils.ellipsize(ad, new android.text.TextPaint(p), w0 - px(50), android.text.TextUtils.TruncateAt.END).toString();
        float bt = h0 - px(56), bh = px(26);
        p.setColor(yt ? 0xFFFFFFFF : w.ortak ? darken(a.color, 0.15f) : 0xFF0A7CFF);
        c.drawRoundRect(new RectF(px(16), bt, px(16) + p.measureText(ad) + px(18), bt + bh), px(7), px(7), p);
        p.setColor(yt ? 0xFFE00000 : 0xFFFFFFFF);
        Paint.FontMetrics fm = p.getFontMetrics();
        c.drawText(ad, px(25), bt + (bh - fm.ascent - fm.descent) / 2, p);
        if (w.dur > 0 && w.pos >= 0) {
            float x0 = px(18), x1 = w0 - px(18), y = h0 - px(20), oran = Math.min(1f, konum(w) / (float) w.dur);
            p.setColor(0x59FFFFFF);
            c.drawRoundRect(new RectF(x0, y, x1, y + px(6)), px(3), px(3), p);
            p.setColor(0xFFFFFFFF);
            c.drawRoundRect(new RectF(x0, y, x0 + Math.max(px(6), (x1 - x0) * oran), y + px(6)), px(3), px(3), p);
        }
        return b;
    }

    /** Oynarken konum sürekli kaydedilmez: son kayıttan bu yana geçen süre eklenir. */
    static long konum(Watched w) {
        long pos = w.pos;
        if (w.playing && pos >= 0 && w.posTime > 0) pos += System.currentTimeMillis() - w.posTime;
        return w.dur > 0 && pos > w.dur ? w.dur : pos;
    }

    /** Yarım kalanlar: her uygulamanın son izleneni + geçmiş kaydı; en yeni önce, en çok bir sıra. Gizli uygulamalar atlanır. */
    List<Watched> devamListe(List<App> apps) {
        List<Watched> all = new ArrayList<>(), out = new ArrayList<>();
        if (!Ayar.on(this, Ayar.DEVAM_SIRA)) return out;
        java.util.Set<String> var = new java.util.HashSet<>(), pk = new java.util.HashSet<>();
        for (App a : apps) pk.add(a.pkg);
        for (String p : MediaListener.TRACKED) {
            Watched w = lastWatched(p);
            if (w == null) continue;
            if (Gecmis.gizli(this, p, w.key, w.time)) continue; // kullanıcı listeden kaldırdı
            var.add(p + w.key); // bittiyse de geçmişteki eski kaydı gösterme
            long pos = konum(w);
            boolean yarim = Gecmis.yarim(p, pos, w.dur);
            if (yarim) all.add(w);
        }
        for (Watched w : Gecmis.list(this)) if (var.add(w.pkg + w.key)) all.add(w);
        int n = 0;
        for (Watched w : ortak) { // en yeni önce sıralı: bir sıralık yeter
            if (n == COLS) break;
            if (!pk.contains(w.pkg) || Gecmis.gizli(this, w.pkg, w.key, w.time)) continue;
            all.add(w);
            n++;
        }
        java.util.Collections.sort(all, (x, y) -> Long.compare(y.time, x.time));
        for (Watched w : all) if (pk.contains(w.pkg) && out.size() < COLS) out.add(w);
        return out;
    }

    /** Android'in ortak listesinden son okunanlar; izin ya da kayıt yoksa boş. */
    List<Watched> ortak = new ArrayList<>();
    boolean ortakOkunuyor;

    /** Ortak listeyi arka planda okur. Bu arada tuşa basıldıysa sıra değişmez (odak kaçmasın); yeni liste sonraki dönüşte görünür. */
    void ortakIste() {
        if (!OrtakListe.izinVar(this) || !Ayar.on(this, Ayar.DEVAM_SIRA)) {
            ortak = new ArrayList<>();
            return;
        }
        if (ortakOkunuyor) return;
        ortakOkunuyor = true;
        long bas = lastInput;
        new Thread(() -> {
            List<Watched> l = OrtakListe.oku(getApplicationContext());
            ui(() -> {
                ortakOkunuyor = false;
                if (l == null || l.isEmpty() && ortak.isEmpty()) return;
                ortak = l;
                if (resumed && !idle && lastInput == bas) devamTazele();
            });
        }, "ortak-liste").start();
    }

    static String devamSig(List<Watched> l) {
        StringBuilder sb = new StringBuilder();
        for (Watched w : l) sb.append(w.pkg).append(w.key).append(w.title).append(w.hasArt).append('\n');
        return sb.toString();
    }

    /** İçerik değiştiyse sırayı yeniden kurar, yalnızca ilerlediyse kartları tazeler. */
    void devamTazele() {
        List<Watched> l = devamListe(dockApps);
        if (!devamSig(l).equals(devamSig(devam))) {
            rebuildDock(true);
            return;
        }
        devam = l;
        for (int i = 0; i < kartlar.size(); i++) {
            Kart k = kartlar.get(i);
            Watched eskiW = k.w, n = l.get(i);
            if (focusItem == eskiW) focusItem = n;
            if (konum(n) != konum(eskiW) || n.artTime != eskiW.artTime || !java.util.Objects.equals(n.poster, eskiW.poster)) k.setW(n);
            else k.w = n;
        }
    }

    void devamKur() {
        devamRow = cells.size() / COLS;
        for (Watched w : devam) {
            App a = null;
            for (App x : dockApps0) if (x.pkg.equals(w.pkg)) a = x;
            final App fa = a;
            Kart k = new Kart(a, w);
            id(k);
            k.setOnClickListener(v -> devamEt(fa, k.w));
            k.setLongClickable(true);
            k.setOnLongClickListener(v -> {
                devamMenu(k, fa);
                return true;
            });
            k.setOnFocusChangeListener((v, g) -> {
                onCellFocus(v, g);
                if (g) {
                    focus = fa;
                    focusItem = k.w;
                    focusCh = null;
                    h.removeCallbacks(applyFocus);
                    h.postDelayed(applyFocus, 140);
                }
            });
            putCell(k, Baslik.kisa(w.title));
            kartlar.add(k);
        }
        while (cells.size() % COLS != 0) cells.add(null);
    }

    /** İlk uygulama sırasının altına "Devam et" ve "Kanallar" sıraları. */
    void ekSiralar() {
        ekKuruldu = true;
        while (cells.size() % COLS != 0) cells.add(null);
        boolean tvUstte = Ayar.ust(this) == 1;
        if (!tvUstte && !devam.isEmpty()) devamKur();
        if (Ayar.on(this, Ayar.TV_SIRA)) for (App x : dockApps0) if (TVPLUS.equals(x.pkg)) kanalKur(x);
        if (tvUstte && !devam.isEmpty()) devamKur();
    }

    /** Yalnızca "Kanallar" sırasında ve TV+'ta (D-Smart adresi yok); logosu olmayanın adı yazılır. */
    static final List<String[]> TUM_KANALLAR = new ArrayList<>(java.util.Arrays.asList(CHANNELS));

    static {
        TUM_KANALLAR.add(new String[]{"TRT Haber", "#B5121B", "#FFFFFF", "trt-haber-hd--30", "", "logo_trthaber"});
        TUM_KANALLAR.add(new String[]{"TRT Spor", "#0B6B3A", "#FFFFFF", "trt-spor-hd--31", "", "logo_trtspor"});
        TUM_KANALLAR.add(new String[]{"TRT Çocuk", "#F28C00", "#FFFFFF", "trt-cocuk-hd--99", "", "logo_trtcocuk"});
        TUM_KANALLAR.add(new String[]{"A Haber", "#C4161C", "#FFFFFF", "a-haber-hd--160", "", "logo_ahaber"});
        // 27 Ara onayı: ikinci sıra
        TUM_KANALLAR.add(new String[]{"NTV", "#0B4F8A", "#FFFFFF", "ntv-hd--81", "", "logo_ntv"});
        TUM_KANALLAR.add(new String[]{"CNN Türk", "#1C1C22", "#FFFFFF", "cnn-turk-hd--158", "", "logo_cnnturk"});
        TUM_KANALLAR.add(new String[]{"Habertürk", "#1A1A20", "#FFFFFF", "haberturk-hd--87", "", "logo_haberturk"});
        TUM_KANALLAR.add(new String[]{"A Spor", "#0A5F55", "#FFFFFF", "a-spor-hd--3", "", "logo_aspor"});
        TUM_KANALLAR.add(new String[]{"TRT 2", "#34343E", "#FFFFFF", "trt-2-hd--83", "", "logo_trt2"});
        TUM_KANALLAR.add(new String[]{"TRT Belgesel", "#3F5210", "#FFFFFF", "trt-belgesel-hd--21", "", "logo_trtbelgesel"});
        TUM_KANALLAR.add(new String[]{"Minika Çocuk", "#6A2BA8", "#FFFFFF", "minika-cocuk--102", "", "yok"});
    }

    /** İki sıra. */
    static final int KANAL_EN_COK = 2 * COLS;
    static final String KANAL_VARSAYILAN = "TRT 1,ATV,Kanal D,Show TV,NOW";

    List<String[]> kanallar() {
        List<String[]> out = new ArrayList<>();
        for (String ad : prefs.getString("kanallar", KANAL_VARSAYILAN).split(","))
            for (String[] ch : TUM_KANALLAR) if (ch[0].equals(ad) && out.size() < KANAL_EN_COK) out.add(ch);
        return out;
    }

    void kanalKaydet(List<String[]> l) {
        StringBuilder sb = new StringBuilder();
        for (String[] ch : l) sb.append(sb.length() > 0 ? "," : "").append(ch[0]);
        prefs.edit().putString("kanallar", sb.toString()).apply();
    }

    /** Program görselleri (küçük); rıhtım yeniden kurulunca tekrar indirilmesin. Yalnızca arayüz iş parçacığında. */
    final java.util.Map<String, Bitmap> kapaklar = new java.util.LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(java.util.Map.Entry<String, Bitmap> e) {
            return size() > KANAL_EN_COK;
        }
    };
    final java.util.Map<String, Bitmap> kucukLogolar = new java.util.HashMap<>();
    final List<KanalKart> kanalKartlar = new ArrayList<>();

    /** Koyu plaka üstünde küçük kanal logosu (60x40); logosu yoksa null. */
    Bitmap kucukLogo(String[] ch) {
        if (kucukLogolar.containsKey(ch[0])) return kucukLogolar.get(ch[0]);
        int res = getResources().getIdentifier(ch[5], "drawable", getPackageName());
        Drawable d = res != 0 ? getDrawable(res) : null;
        Bitmap out = null;
        if (d != null && d.getIntrinsicWidth() > 0) {
            int w = 240, hh = Math.max(1, 240 * d.getIntrinsicHeight() / d.getIntrinsicWidth());
            Bitmap b = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, w, hh);
            d.setFilterBitmap(true);
            d.draw(new Canvas(b));
            // Logoların kenar boşlukları farklı: görünen kısmına göre kırp
            int[] px0 = new int[w * hh];
            b.getPixels(px0, 0, w, 0, 0, w, hh);
            int x0 = w, y0 = hh, x1 = -1, y1 = -1;
            for (int i = 0; i < px0.length; i++) if (px0[i] >>> 24 > 24) {
                x0 = Math.min(x0, i % w);
                x1 = Math.max(x1, i % w);
                y0 = Math.min(y0, i / w);
                y1 = Math.max(y1, i / w);
            }
            if (x1 > x0 && y1 > y0) {
                float s = 1.2f, W0 = px(60) * s, H0 = px(40) * s;
                out = Bitmap.createBitmap(Math.round(W0), Math.round(H0), Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(out);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                p.setColor(0xDB101116);
                c.drawRoundRect(new RectF(0, 0, W0, H0), px(9) * s, px(9) * s, p);
                p.setColor(0xFFFFFFFF);
                float lw = x1 - x0 + 1, lh = y1 - y0 + 1, z = Math.min(W0 * 0.8f / lw, H0 * 0.72f / lh);
                c.drawBitmap(b, new android.graphics.Rect(x0, y0, x1 + 1, y1 + 1),
                        new RectF((W0 - lw * z) / 2, (H0 - lh * z) / 2, (W0 + lw * z) / 2, (H0 + lh * z) / 2), p);
            }
        }
        kucukLogolar.put(ch[0], out);
        return out;
    }

    /** "Şu an TV'de" kartı (27 Ara onayı): oynayan programın görseli; görsel ya da akış yoksa kanalın logosu. */
    final class KanalKart extends Tile {
        final String[] ch;
        final Bitmap logoYuz;
        Bitmap yuz;
        Yayin.Program prog; // yüzde görünen program; logo görünüyorsa null
        int yuzde = -1;
        String istenen; // indirilmekte olan görsel
        long istekAn;

        KanalKart(App a, String[] ch) {
            super(a);
            this.ch = ch;
            int kw = Math.round(px(CELL_W) * 1.1f), kh = Math.round(px(CELL_H) * 1.1f);
            logoYuz = yuz = Bitmap.createBitmap(kw, kh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(yuz);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new android.graphics.LinearGradient(0, 0, kw * 0.4f, kh, 0xFF2B2D35, 0xFF15161B, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, kw, kh, p);
            int res = getResources().getIdentifier(ch[5], "drawable", getPackageName());
            Drawable d = res != 0 ? getDrawable(res) : null;
            if (d != null) {
                float z = Math.min(kw * 0.667f / d.getIntrinsicWidth(), kh * 0.632f / d.getIntrinsicHeight());
                int dw = Math.round(d.getIntrinsicWidth() * z), dh = Math.round(d.getIntrinsicHeight() * z);
                d.setBounds((kw - dw) / 2, (kh - dh) / 2, (kw + dw) / 2, (kh + dh) / 2);
                d.setFilterBitmap(true);
                d.draw(c);
            } else {
                p.setShader(null);
                p.setColor(0xFFFFFFFF);
                p.setTextSize(px(40));
                p.setTypeface(tf(700));
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText(ch[0], kw / 2f, kh / 2f + px(14), p);
            }
        }

        /** Şu anki programa göre yüzü ve etiketi günceller; değişen bir şey yoksa çizmez. */
        void tazele() {
            long an = System.currentTimeMillis();
            Yayin.Program p = Yayin.simdi(ch[3], an);
            String ad = p == null ? ch[0] : ch[0] + " · " + p.ad;
            if (!ad.contentEquals(getContentDescription() == null ? "" : getContentDescription())) {
                setContentDescription(ad);
                if (isFocused()) h.post(RihtimActivity.this::placeLabel);
            }
            Bitmap k = p == null || p.img == null ? null : kapaklar.get(p.img);
            if (k == null) {
                if (prog != null) {
                    prog = null;
                    yuzde = -1;
                    yuz = logoYuz;
                    invalidate();
                }
                if (p != null && p.img != null) kapakIste(p.img, an);
                return;
            }
            int y = (int) (100 * (an - p.bas) / (p.son - p.bas));
            if (p == prog && y == yuzde) return;
            prog = p;
            yuzde = y;
            yuz = programCiz(k, kucukLogo(ch), y / 100f);
            invalidate();
        }

        void kapakIste(String u, long an) {
            if (u.equals(istenen) && an >= istekAn && an - istekAn < 10 * 60_000L) return; // sürüyor ya da az önce alınamadı
            istenen = u;
            istekAn = an;
            int kw = Math.round(px(CELL_W) * 1.1f);
            bg(() -> {
                Bitmap b = Net.image(u, kw);
                if (b != null) ui(() -> {
                    kapaklar.put(u, b);
                    tazele();
                });
            });
        }

        @Override
        Bitmap source() {
            return yuz;
        }
    }

    Bitmap programCiz(Bitmap k, Bitmap logo, float oran) {
        int kw = Math.round(px(CELL_W) * 1.1f), kh = Math.round(px(CELL_H) * 1.1f);
        Bitmap b = Bitmap.createBitmap(kw, kh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float z = Math.max(kw / (float) k.getWidth(), kh / (float) k.getHeight());
        float dw = k.getWidth() * z, dh = k.getHeight() * z;
        c.drawBitmap(k, null, new RectF((kw - dw) / 2, (kh - dh) / 2, (kw + dw) / 2, (kh + dh) / 2), p);
        p.setShader(new android.graphics.LinearGradient(0, kh * 0.45f, 0, kh, 0x00000000, 0xBF000000, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, kw, kh, p);
        p.setShader(null);
        c.scale(1.1f, 1.1f);
        float w0 = px(CELL_W), h0 = px(CELL_H);
        if (logo != null) c.drawBitmap(logo, null, new RectF(px(14), h0 - px(62), px(74), h0 - px(22)), p);
        float x0 = px(18), x1 = w0 - px(18), y = h0 - px(16);
        p.setColor(0x59FFFFFF);
        c.drawRoundRect(new RectF(x0, y, x1, y + px(5)), px(3), px(3), p);
        p.setColor(0xFFFFFFFF);
        c.drawRoundRect(new RectF(x0, y, x0 + Math.max(px(5), (x1 - x0) * Math.min(1f, oran)), y + px(5)), px(3), px(3), p);
        return b;
    }

    void kanalKur(App a) {
        kanalRow = cells.size() / COLS;
        List<String[]> l = kanallar();
        for (String[] ch : l) {
            KanalKart k = new KanalKart(a, ch);
            id(k);
            k.setOnClickListener(v -> openChannel(a, ch));
            k.setLongClickable(true);
            k.setOnLongClickListener(v -> {
                kanalMenu(k, a, ch);
                return true;
            });
            k.setOnFocusChangeListener((v, g) -> {
                onCellFocus(v, g);
                if (g) {
                    focus = a;
                    focusItem = null;
                    focusCh = ch;
                    h.removeCallbacks(applyFocus);
                    h.postDelayed(applyFocus, 140);
                }
            });
            putCell(k, ch[0]);
            kanalKartlar.add(k);
            k.tazele();
        }
        if (l.size() < KANAL_EN_COK) {
            TextView v0 = (TextView) iconButton("", this::kanalSec);
            android.text.SpannableString s = new android.text.SpannableString("＋\nKanal ekle");
            s.setSpan(new android.text.style.RelativeSizeSpan(0.5f), 2, s.length(), 0);
            v0.setSingleLine(false);
            v0.setText(s);
            id(v0);
            View.OnFocusChangeListener old = v0.getOnFocusChangeListener();
            v0.setOnFocusChangeListener((v, g) -> {
                if (old != null) old.onFocusChange(v, g);
                onCellFocus(v, g);
            });
            putCell(v0, "Kanalları seç");
        }
        while (cells.size() % COLS != 0) cells.add(null);
        kanalSon = cells.size() / COLS - 1;
        yayinIste();
    }

    void kanalMenu(KanalKart k, App a, String[] ch) {
        List<String[]> l = kanallar();
        int i = l.indexOf(ch);
        KartMenu m = new KartMenu(this).ekle("Canlı izle", () -> openChannel(a, ch));
        m.ekle("Günün akışı", () -> akisAc(a, ch));
        if (i > 0) m.ekle("Sola taşı", () -> kanalTasi(l, i, i - 1));
        if (i < l.size() - 1) m.ekle("Sağa taşı", () -> kanalTasi(l, i, i + 1));
        m.ekle("Kanalları seç", this::kanalSec);
        m.ekle("Sıradan kaldır", () -> {
            l.remove(i);
            kanalKaydet(l);
            yenidenKur(true, Math.max(0, i - 1));
        });
        m.goster(ch[0], "TV+ · canlı kanal", k, k.face);
    }

    /** Kanalın bugünkü yayın akışı; şu anki programa basmak kanalı açar. */
    void akisAc(App a, String[] ch) {
        if (Yayin.simdi(ch[3], System.currentTimeMillis()) != null) {
            akisGoster(a, ch);
            return;
        }
        bg(() -> {
            Yayin.getir(ch[3]);
            ui(() -> {
                if (resumed) akisGoster(a, ch);
            });
        });
    }

    void akisGoster(App a, String[] ch) {
        List<Yayin.Program> l = Yayin.liste(ch[3]);
        if (l.isEmpty()) {
            Toast.makeText(this, ch[0] + " için yayın akışı bulunamadı", Toast.LENGTH_SHORT).show();
            return;
        }
        long an = System.currentTimeMillis();
        KartMenu m = new KartMenu(this);
        for (Yayin.Program p : l) {
            boolean simdi = p.bas <= an && an < p.son;
            m.program(saat("HH:mm", p.bas), p.ad, p.son <= an, simdi, simdi ? () -> openChannel(a, ch) : null);
        }
        m.goster(ch[0] + " · Günün akışı", saat("EEEE, d MMMM", l.get(l.size() / 2).bas), null, null);
    }

    static String saat(String bicim, long t) {
        java.text.SimpleDateFormat sf = new java.text.SimpleDateFormat(bicim, TR);
        sf.setTimeZone(java.util.TimeZone.getTimeZone("Europe/Istanbul"));
        return sf.format(t);
    }

    void kanalTasi(List<String[]> l, int i, int j) {
        java.util.Collections.swap(l, i, j);
        kanalKaydet(l);
        yenidenKur(true, j);
    }

    void kanalSec() {
        List<String[]> l = kanallar();
        KartMenu m = new KartMenu(this);
        for (String[] ch : TUM_KANALLAR) m.anahtar(ch[0], () -> l.contains(ch), () -> {
            if (l.remove(ch)) return;
            if (l.size() >= KANAL_EN_COK) Toast.makeText(this, "En çok 12 kanal seçilebilir", Toast.LENGTH_SHORT).show();
            else l.add(ch);
        });
        m.ekle("Tamam", () -> {});
        m.kapaninca = () -> {
            kanalKaydet(l);
            if (layer != null && !isDestroyed()) yenidenKur(true, 0);
        };
        m.goster("Kanallar", "Sırada görünecekleri seç (en çok 12)", null, null);
    }

    /** Sıraları yeniden kurar, odağı kanal ya da "Devam et" sırasında tutar (o sıra kalmadıysa ilk sıra). */
    void yenidenKur(boolean kanal, int col) {
        rebuildDock(true);
        View v = hucre(Math.max(0, kanal ? kanalRow + col / COLS : devamRow), col % COLS);
        if (v != null) v.requestFocus();
    }

    void devamMenu(Kart k, App a) {
        Watched w = k.w;
        String rem = remaining(konum(w), w.dur);
        KartMenu m = new KartMenu(this).ekle("Devam et", () -> devamEt(a, w));
        if (YT.equals(a.pkg) && w.id != null) m.ekle("Baştan başla", () -> startOver(a, w.id));
        int col = kartlar.indexOf(k);
        m.ekle("Listeden kaldır", () -> {
            Gecmis.kaldir(this, w.pkg, w.key);
            yenidenKur(false, Math.max(0, col - 1));
        });
        m.goster(Baslik.kisa(w.title), a.label + (rem.isEmpty() ? "" : " · " + rem), k, k.face);
    }

    /** Uzun başlık: iki satıra sığana kadar küçülür (en az 52), kısa başlık 88 (büyük yazıda daha iri) kalır. */
    void baslikSigdir() {
        for (float b = 88 * yz; b >= 52; b -= 4) {
            titleT.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(b));
            CharSequence s = titleT.getText();
            if (android.text.StaticLayout.Builder.obtain(s, 0, s.length(), titleT.getPaint(), px(1000)).build().getLineCount() <= 2) return;
        }
    }

    /** Ortak listedeki içerik: yazan uygulamanın kendi bağlantısı; bağlantı uygun değilse ya da açılmazsa uygulamanın kendisi. */
    void ortakAc(App a, Watched w) {
        if (gated(a, () -> ortakAc(a, w))) return;
        Intent i = OrtakListe.niyet(w.uri, a.pkg);
        if (i != null) try {
            startActivity(i);
            prefs.edit().putString("last", a.pkg).putLong("open_" + a.pkg, System.currentTimeMillis()).apply();
            return;
        } catch (Exception e) {
            android.util.Log.w("AnaEkran", "ortak listedeki bağlantı açılamadı: " + a.pkg);
        }
        launch(a);
    }

    void devamEt(App a, Watched w) {
        if (w.ortak) {
            ortakAc(a, w);
            return;
        }
        if (openPrimeTitleOf(a, w)) return;
        if (!YT.equals(a.pkg)) {
            launch(a);
            return;
        }
        if (w.id != null) {
            devamAc(w, w.id);
            return;
        }
        if (araniyor) return;
        // Video kimliği henüz bilinmiyor: şimdi ara; yine bulunamazsa YouTube'da arama sonucunu göster
        if (gated(a, () -> devamEt(a, w))) return;
        araniyor = true;
        Toast.makeText(this, "Video aranıyor…", Toast.LENGTH_SHORT).show();
        bg(() -> {
            String id = Net.findVideoId(w.title, w.channel, w.dur);
            android.util.Log.i("AnaEkran", "açılırken arandı: " + w.title + " -> " + id);
            android.content.SharedPreferences yp = getSharedPreferences(MediaListener.PREFS, MODE_PRIVATE);
            if (id != null && w.title.equals(yp.getString("title", null))) yp.edit().putString("id", id).putString("idFor", w.title).apply(); // bir daha arama
            ui(() -> {
                araniyor = false;
                if (!resumed) return; // bu arada başka yere geçildi
                w.id = id;
                if (id != null) devamAc(w, id);
                else araYt(a, w);
            });
        });
    }

    boolean araniyor;

    void devamAc(Watched w, String id) {
        Net.Video v = new Net.Video();
        v.id = id;
        v.title = w.title;
        long pos = konum(w);
        if (Gecmis.yarim(YT, pos, w.dur)) v.at = pos; // kaldığı yerden; bittiyse baştan
        openVideo(v);
    }

    void araYt(App a, Watched w) {
        prefs.edit().putString("last", YT).apply();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query="
                    + Uri.encode(w.title + (w.channel != null ? " " + w.channel : "")))).setPackage(YT).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            launch(a);
        }
    }

    boolean openPrimeTitleOf(App a, Watched w) {
        return MediaListener.PRIME.equals(a.pkg) && openPrimeTitle(a, w.gti);
    }

    void roundOutline(View v) {
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View x, android.graphics.Outline o) {
                o.setRoundRect(0, 0, x.getWidth(), x.getHeight(), px(26));
            }
        });
    }

    View iconButton(String glyph, Runnable click) {
        TextView t = tv(glyph, 46, 0xFFFFFFFF, 400);
        t.setGravity(Gravity.CENTER);
        focusable(t, solid(0x33FFFFFF, 0, 0, px(26)), solid(0x80FFFFFF, 0, 0, px(26)), 1.1f, click);
        return t;
    }

    List<App> dockApps0 = new ArrayList<>();

    void rebuildDock(boolean force) {
        if (layer == null) return;
        List<App> list = loadApps();
        StringBuilder sb = new StringBuilder();
        for (App a : list) sb.append(a.pkg).append(',');
        if (!force && sb.toString().equals(dockSig)) return;
        dockSig = sb.toString();
        dock.removeAllViews();
        cells.clear();
        tiles.clear();
        dockApps.clear();
        kartlar.clear();
        kanalKartlar.clear();
        focusItem = null;
        focusCh = null;
        devamRow = kanalRow = kanalSon = -1;
        ekKuruldu = false;
        dockApps0 = list;
        devam = devamListe(list);
        for (App a : list) {
            if (SETTINGS_ID.equals(a.pkg)) continue;
            Tile t = new Tile(a);
            id(t);
            t.badge = lastWatched(a.pkg) != null;
            t.setOnClickListener(v -> launch(a));
            // OK basılı tutulunca: taşı / gizle / bilgi menüsü (sıra kayıtta tutulur, rıhtım yeniden kurulur)
            t.setLongClickable(true);
            t.setOnLongClickListener(v -> {
                cardMenu(a);
                return true;
            });
            t.setOnFocusChangeListener((v, g) -> {
                onCellFocus(v, g);
                if (g) {
                    focus = a;
                    focusItem = null;
                    focusCh = null;
                    h.removeCallbacks(applyFocus);
                    h.postDelayed(applyFocus, 140);
                }
            });
            addCell(t, a.label);
            tiles.add(t);
            dockApps.add(a);
        }
        View all = iconButton("⊞", this::showOverlay), set = iconButton("⚙", this::settingsMenu);
        String[] names = {"Tüm uygulamalar", "Ayarlar"};
        View[] icons = {all, set};
        for (int i = 0; i < 2; i++) {
            View v0 = icons[i];
            id(v0);
            View.OnFocusChangeListener old = v0.getOnFocusChangeListener();
            v0.setOnFocusChangeListener((v, g) -> {
                if (old != null) old.onFocusChange(v, g);
                onCellFocus(v, g);
            });
            addCell(v0, names[i]);
        }
        // Kumanda: sağ/sol sıra içinde kalır, aşağı/yukarı sıra değiştirir (ilk sıradan yukarısı showApp'te bağlanır)
        if (!ekKuruldu) ekSiralar(); // tek sıra uygulama var: altına ekle
        int n = cells.size();
        for (int i = 0; i < n; i++) {
            View c = cells.get(i);
            if (c == null) continue;
            int row = i / COLS, col = i % COLS;
            c.setNextFocusLeftId((col == 0 ? c : cells.get(i - 1)).getId());
            View sag = col < COLS - 1 && i + 1 < n ? cells.get(i + 1) : null, alt = hucre(row + 1, col);
            c.setNextFocusRightId((sag != null ? sag : c).getId());
            c.setNextFocusDownId((alt != null ? alt : c).getId());
            if (row > 0) c.setNextFocusUpId(hucre(row - 1, col).getId());
        }
        curRow = Math.min(curRow, (n - 1) / COLS);
        setRow(curRow, false);
        // Rıhtımdan yukarı: kanal şeridi ya da birincil düğme (applyFocus'ta bağlanır)
        String last = prefs.getString("focusAfterReload", prefs.getString("last", null));
        int idx = 0;
        for (int i = 0; i < dockApps.size(); i++) if (dockApps.get(i).pkg.equals(last)) idx = i;
        if (!tiles.isEmpty()) {
            final View t0 = tiles.get(idx);
            focus = dockApps.get(idx);
            t0.requestFocus();
            applyFocus.run();
        }
    }

    /** Sıradaki hücre; o sütun boşsa solundaki en yakın dolu hücre. Sıra yoksa null. */
    View hucre(int row, int col) {
        for (int c = col; c >= 0; c--) {
            int i = row * COLS + c;
            if (i < cells.size() && cells.get(i) != null) return cells.get(i);
        }
        return null;
    }

    void addCell(View v, String label) {
        if (cells.size() == COLS && !ekKuruldu) ekSiralar(); // ilk uygulama sırasının hemen altı
        putCell(v, label);
    }

    void putCell(View v, String label) {
        int i = cells.size();
        v.setContentDescription(label);
        dock.addView(v, fl(px(CELL_W), px(CELL_H), px(GRID_X + (i % COLS) * STEP_X), px(GRID_Y + (i / COLS) * STEP_Y)));
        cells.add(v);
    }

    void onCellFocus(View v, boolean g) {
        int i = cells.indexOf(v);
        if (g && i >= 0 && i / COLS != curRow) setRow(i / COLS, true);
        h.post(this::placeLabel);
    }

    /** Seçili sırayı yerine kaydırır; üstte kalan sıralar kaybolur, sonraki sıranın ucu altta görünür. */
    void setRow(int row, boolean anim) {
        curRow = row;
        dock.animate().cancel();
        float y = -row * px(STEP_Y);
        if (anim) dock.animate().translationY(y).setDuration(260).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        else dock.setTranslationY(y);
        for (int i = 0; i < cells.size(); i++) {
            float a = i / COLS < row ? 0f : 1f;
            View c = cells.get(i);
            if (c == null) continue;
            if (anim) c.animate().alpha(a).setDuration(a == 0f ? 120 : 220).start();
            else c.animate().alpha(a).setDuration(0).start();
        }
        boolean kn = row >= kanalRow && row <= kanalSon, ozel = row == devamRow || kn;
        if (ozel) devamT.setText(kn ? "Şu an TV'de" : "Devam et");
        devamT.animate().alpha(ozel ? 1f : 0f).setDuration(anim ? 220 : 0).start();
        int rows = (cells.size() + COLS - 1) / COLS;
        if (rows > 1 && rowDots.getChildCount() == rows) { // sıra sayısı aynı: yeniden kurma
            for (int r = 0; r < rows; r++) {
                View d = rowDots.getChildAt(r);
                int boy = px(r == row ? 36 : 10);
                if (d.getLayoutParams().height == boy) continue;
                d.getLayoutParams().height = boy;
                d.setBackground(solid(r == row ? 0xFFFFFFFF : 0x73FFFFFF, 0, 0, px(5)));
                d.requestLayout();
            }
            return;
        }
        rowDots.removeAllViews();
        for (int r = 0; rows > 1 && r < rows; r++) {
            View d = new View(this);
            d.setBackground(solid(r == row ? 0xFFFFFFFF : 0x73FFFFFF, 0, 0, px(5)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(10), px(r == row ? 36 : 10));
            lp.bottomMargin = px(14);
            rowDots.addView(d, lp);
        }
    }

    void placeLabel() {
        View t = getCurrentFocus();
        int i = t == null ? -1 : cells.indexOf(t);
        if (i < 0) {
            labelT.setVisibility(View.INVISIBLE);
            return;
        }
        labelT.setText(t.getContentDescription());
        labelT.setVisibility(View.VISIBLE);
        labelT.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) labelT.getLayoutParams();
        int lw = labelT.getMeasuredWidth(), orta = px(GRID_X + (i % COLS) * STEP_X) + px(CELL_W) / 2;
        // Uzun içerik adı barın dışına taşmasın
        lp.leftMargin = Math.max(px(GRID_X), Math.min(orta - lw / 2, px(1823) - lw));
        lp.topMargin = px(GRID_Y + CELL_H + 10);
        labelT.setLayoutParams(lp);
    }

    // ---------------------------------------------------------------- seçili uygulama

    final Runnable applyFocus = () -> {
        if (focus != null) showApp(focus, focusItem);
        placeLabel();
    };

    TextView button(String text, boolean primary, Runnable click) {
        TextView b = tv(text, 26 * yz, primary ? 0xFF000000 : 0xFFFFFFFF, 600);
        b.setGravity(Gravity.CENTER);
        b.setPadding(px(30), 0, px(30), 0);
        GradientDrawable n = primary ? solid(0xFFFFFFFF, 0, 0, px(32)) : solid(0x29FFFFFF, 0x2EFFFFFF, 1, px(32));
        GradientDrawable fo = primary ? solid(0xFFFFFFFF, 0xFF7CC4FF, 4, px(32)) : solid(0x59FFFFFF, 0xFFFFFFFF, 3, px(32));
        focusable(b, n, fo, 1.05f, click);
        id(b);
        return b;
    }

    void addCta(TextView b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(W, px(64 * yz));
        lp.rightMargin = px(16);
        cta.addView(b, lp);
    }

    /** Eski arka planın yarım boy kopyasını üste koyar; yenisi hazır olunca solar. */
    void gecisBaslat() {
        if (liveBg.getWidth() == 0) return;
        if (hero.getVisibility() == View.VISIBLE && hero.getDrawable() instanceof android.graphics.drawable.BitmapDrawable) {
            // Aynı resim: kopyalamadan kullan
            eski.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (arkaMod == Ayar.ARKA_KARARTILMIS) eski.setColorFilter(KARART);
            eskiGoster(((android.graphics.drawable.BitmapDrawable) hero.getDrawable()).getBitmap());
            return;
        }
        eski.setScaleType(ImageView.ScaleType.FIT_XY);
        eski.clearColorFilter(); // çizilirken zaten karartıldı
        if (eskiBuf == null) eskiBuf = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(eskiBuf);
        c.drawColor(0xFF000000);
        c.scale(960f / liveBg.getWidth(), 540f / liveBg.getHeight());
        liveBg.draw(c);
        if (hero.getVisibility() == View.VISIBLE) hero.draw(c);
        eskiGoster(eskiBuf);
    }

    void eskiGoster(Bitmap b) {
        eski.animate().cancel();
        eski.setImageBitmap(b);
        eski.setAlpha(1f);
        eski.setVisibility(View.VISIBLE);
        bekliyor = true;
        h.removeCallbacks(gecisZorla);
        h.postDelayed(gecisZorla, 1200); // görsel gelmezse de takılı kalma
    }

    final Runnable gecisZorla = this::gecisBitir;

    void arkaHazir() {
        if (bekliyor) gecisBitir();
        else if (bar != null) bar.refresh();
    }

    void gecisBitir() {
        h.removeCallbacks(gecisZorla);
        bekliyor = false;
        bar.refresh();
        // Solarken her kare değişiyor: ara katman yalnızca fazladan iş olur; bitince geri açılır
        arka.setLayerType(View.LAYER_TYPE_NONE, null);
        eski.animate().alpha(0f).setDuration(320).withEndAction(() -> {
            eski.setVisibility(View.GONE);
            if (idleBox.getAlpha() == 0f) arka.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        }).start();
    }

    int sonMetaTop;
    /** "Sırada: program · saat"; yalnızca kanallarda. */
    TextView siradaT;

    /** Karartılmış arka plan: görselin yaklaşık %40'ı. */
    static final android.graphics.PorterDuffColorFilter KARART =
            new android.graphics.PorterDuffColorFilter(0xFF666666, android.graphics.PorterDuff.Mode.MULTIPLY);
    static final int DUZ_ZEMIN = 0xFF0D0E12;

    /** Büyük yazıda içerik daha yukarıdan başlar (normalde 300, 352 ve 750). */
    int srcUst() { return px(300 - (yz - 1f) * 280); }
    int baslikUst() { return srcUst() + px(52 * yz); }
    float devamUst() { return 780 - 30 * yz; }

    void ustBosluk(View v, int top) {
        ((FrameLayout.LayoutParams) v.getLayoutParams()).topMargin = top;
    }

    /** Başlığın altı: bilgi satırı, varsa ilerleme çubuğu, düğmeler. */
    void altYerlestir(int metaTop) {
        sonMetaTop = metaTop;
        int pbTop = metaTop + px(50 * yz);
        int ctaTop = siradaT.getVisibility() == View.VISIBLE ? pbTop + px(75 * yz)
                : pbBg.getVisibility() == View.VISIBLE ? pbTop + px(34) : metaTop + px(56 * yz);
        // Büyük yazıda düğmeler sıranın adına değmesin: sığmazsa hepsi yukarı kayar
        int kay = yz > 1f ? Math.max(0, ctaTop + px(64 * yz) - px(devamUst() - 30)) : 0;
        ustBosluk(srcL, srcUst() - kay);
        ustBosluk(titleT, baslikUst() - kay);
        ustBosluk(metaT, metaTop - kay);
        ustBosluk(pbBg, pbTop - kay);
        ustBosluk(pbFill, pbTop - kay);
        ustBosluk(siradaT, pbTop + px(18) - kay);
        ustBosluk(cta, ctaTop - kay);
        metaT.requestLayout();
    }

    /** Ayarlar › Arka plan görseli: karartılmışta renkli zemin de kararır, kapalıda düz koyu zemin kalır. */
    void arkaUygula() {
        if (arkaMod == Ayar.ARKA_KARARTILMIS) liveBg.getBackground().mutate().setColorFilter(KARART);
        if (arkaMod != Ayar.ARKA_KAPALI) return;
        hero.setTag(null);
        hero.setImageDrawable(null);
        hero.setVisibility(View.GONE);
        liveBg.setBackgroundColor(DUZ_ZEMIN);
    }

    /** Ekrandaki kanalın yayın akışı anahtarı; kanal görünmüyorsa null. */
    String yayinKanal, yayinYedek;
    /** Kanal kartı seçili mi; büyük görünümde görseliyle duran program. */
    boolean kanalEkran;
    Yayin.Program gorunen;

    /** Program değiştiyse ya da akış bittiyse ekrandaki bilgiyi günceller. */
    void yayinTazele() {
        if (yayinKanal == null) return;
        if (kanalEkran && focus != null && gorselli(yayinKanal) != gorunen) {
            showApp(focus, focusItem); // program değişti: başlık ve arka plan da değişsin
            return;
        }
        if (!yayinYaz() && pbBg.getVisibility() == View.VISIBLE) {
            pbBg.setVisibility(View.GONE);
            pbFill.setVisibility(View.GONE);
            siradaT.setVisibility(View.GONE);
            metaT.setText(yayinYedek);
        }
        altYerlestir(sonMetaTop);
    }

    /** "Şu an: program · saat" ve çubuğu; akış bilinmiyorsa hiçbir şeye dokunmaz. */
    boolean yayinYaz() {
        long an = System.currentTimeMillis();
        Yayin.Program p = yayinKanal == null ? null : Yayin.simdi(yayinKanal, an);
        if (p == null) return false;
        String ara = saat("HH:mm", p.bas) + " – " + saat("HH:mm", p.son);
        String y = gorunen != null ? ara + "  ·  " + (p.son - an < 60_000 ? "bitmek üzere" : remaining(an - p.bas, p.son - p.bas)) : "Şu an: " + p.ad + "  ·  " + ara;
        Yayin.Program s = Yayin.sonraki(yayinKanal, p);
        siradaT.setText(s == null ? "" : "Sırada: " + s.ad + "  ·  " + saat("HH:mm", s.bas));
        siradaT.setVisibility(s == null ? View.GONE : View.VISIBLE);
        if (!y.contentEquals(metaT.getText())) metaT.setText(y);
        int g = Math.max(px(8), Math.round(px(520) * (float) (an - p.bas) / (p.son - p.bas)));
        ViewGroup.LayoutParams pl = pbFill.getLayoutParams();
        if (pl.width != g) {
            pl.width = g;
            pbFill.setLayoutParams(pl);
        }
        pbBg.setVisibility(View.VISIBLE);
        pbFill.setVisibility(View.VISIBLE);
        return true;
    }

    /** Ekrandaki kanalın ve sıradaki kanalların eksik akışlarını sırayla alır. */
    void yayinIste() {
        long an = System.currentTimeMillis();
        List<String> l = new ArrayList<>();
        if (yayinKanal != null) l.add(yayinKanal);
        for (KanalKart k : kanalKartlar) if (!l.contains(k.ch[3])) l.add(k.ch[3]);
        l.removeIf(k -> !Yayin.gerek(k, an));
        if (l.isEmpty()) return;
        bg(() -> {
            for (String k : l) {
                Yayin.getir(k);
                ui(() -> {
                    for (KanalKart x : kanalKartlar) if (k.equals(x.ch[3])) x.tazele();
                    if (k.equals(yayinKanal)) yayinTazele();
                });
            }
        });
    }

    /** Kartı seçili kanalda görseli olan şu anki program; yoksa null (eski logolu görünüm). */
    static Yayin.Program gorselli(String kanal) {
        Yayin.Program p = Yayin.simdi(kanal, System.currentTimeMillis());
        return p == null || p.img == null ? null : p;
    }

    void ikonBoy(int w) {
        ViewGroup.LayoutParams p = srcIcon.getLayoutParams();
        if (p.width == px(w * yz)) return;
        p.width = px(w * yz);
        srcIcon.setLayoutParams(p);
    }

    /** it: "Devam et" kartındaki içerik; uygulamanın kendisi seçiliyse null. */
    void showApp(App a, Watched it) {
        String[] kanal = it == null && TVPLUS.equals(a.pkg) ? focusCh : null;
        String yeni = a.pkg + (it != null ? "|" + it.key : kanal != null ? "#" + kanal[0] : "");
        boolean degisti = shown != null && !shown.equals(yeni);
        if (degisti) gecisBaslat();
        shown = yeni;
        yayinKanal = null;
        kanalEkran = kanal != null;
        gorunen = null;
        ikonBoy(40);
        siradaT.setVisibility(View.GONE);
        // Eski düğmeler yenileri kurulana kadar durur: bilgi tazelenirken odak düğmeden kaçmasın
        int eskiDugme = cta.getChildCount(), odakli = cta.indexOfChild(cta.getFocusedChild());
        strip.removeAllViews();
        strip.setVisibility(View.GONE);
        pbBg.setVisibility(View.GONE);
        pbFill.setVisibility(View.GONE);
        bigLogo.setImageDrawable(null);
        bigLogo.setPadding(0, 0, 0, 0);
        srcIcon.setImageDrawable(a.icon);
        String up = a.label.toUpperCase(TR);
        Watched w = it != null ? it : (YT.equals(a.pkg) || MediaListener.PRIME.equals(a.pkg)) ? lastWatched(a.pkg) : null;
        int titleTop = baslikUst(), metaTop;
        boolean gorsel = arkaMod != Ayar.ARKA_KAPALI;
        if (w != null) {
            if (w.ortak) liveBg.setBackground(parilti(cutout(a).glow)); // kapak yoksa ya da gelmezse boş siyah kalmasın
            else liveBg.setBackgroundColor(0xFF000000);
            srcT.setText(up + " · " + (w.playing ? "ŞU AN OYNATILIYOR" : w.sirada ? "SIRADAKİ" : it != null && !MediaListener.artFor(a.pkg).equals(w.art) ? "YARIM KALAN" : "SON İZLENEN"));
            titleT.setText(Baslik.buyuk(w.title));
            long pos = konum(w);
            String rem = remaining(pos, w.dur);
            metaT.setText((w.channel != null ? w.channel + "  ·  " : "") + (rem.isEmpty() ? "" : rem + (w.time > 0 ? "  ·  " : "")) + (w.time > 0 ? ago(w.time) : ""));
            if (w.dur > 0 && pos >= 0) {
                pbBg.setVisibility(View.VISIBLE);
                pbFill.setVisibility(View.VISIBLE);
                ViewGroup.LayoutParams pl = pbFill.getLayoutParams();
                pl.width = Math.max(px(8), Math.round(px(520) * (float) pos / w.dur));
                pbFill.setLayoutParams(pl);
            }
            hero.setVisibility(View.VISIBLE);
            if (!gorsel) hero.setImageDrawable(null);
            else if (w.hasArt) loadFileInto(hero, new File(getFilesDir(), w.art), w.artTime);
            else if (w.id != null) loadInto(hero, "https://i.ytimg.com/vi/" + w.id + "/maxresdefault.jpg", "https://i.ytimg.com/vi/" + w.id + "/hq720.jpg", px(1920));
            else if (w.poster != null) loadInto(hero, w.poster, w.poster2, px(1920));
            else {
                hero.setTag(null); // yüklenmekte olan başka kapak bunun üstüne gelmesin
                hero.setImageDrawable(null);
                if (w.ortak) {
                    hero.setVisibility(View.GONE);
                    logoGoster(a);
                }
            }
            final Watched fw = w;
            addCta(button("▶  Devam et", true, () -> devamEt(a, fw)));
            if (YT.equals(a.pkg) && w.id != null) addCta(button("↺  Baştan başla", false, () -> startOver(a, fw.id)));
            addCta(button("Uygulamayı aç", false, () -> launch(a)));
            metaTop = titleTop + px(214);
        } else if (isChannelApp(a.pkg)) {
            List<String[]> order = channelOrder(a.pkg);
            String last = prefs.getString("chLast_" + a.pkg, null);
            String[] mainCh = order.get(0);
            for (String[] ch : TVPLUS.equals(a.pkg) ? TUM_KANALLAR : java.util.Arrays.asList(CHANNELS)) if (ch[0].equals(last)) mainCh = ch;
            if (kanal != null) mainCh = kanal;
            final String[] fm = mainCh;
            hero.setVisibility(View.GONE);
            int base = Color.parseColor(mainCh[1]);
            GradientDrawable rg = new GradientDrawable();
            rg.setGradientType(GradientDrawable.RADIAL_GRADIENT);
            rg.setGradientCenter(0.70f, 0.42f);
            rg.setGradientRadius(px(1150));
            rg.setColors(new int[]{lighten(base, 0.05f), darken(base, 0.5f), 0xFF0A0206});
            liveBg.setBackground(rg);
            int res = getResources().getIdentifier(mainCh[5], "drawable", getPackageName());
            bigLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            if (res != 0) bigLogo.setImageResource(res);
            // Sonradan eklenen logolar kenar boşluksuz: aynı boyda görünsün diye boşluk burada
            if (TUM_KANALLAR.indexOf(mainCh) >= CHANNELS.length) bigLogo.setPadding(px(170), px(30), px(170), px(30));
            srcT.setText("CANLI · " + up);
            titleT.setText(mainCh[0]);
            long lt0 = prefs.getLong("chTime_" + a.pkg + "_" + mainCh[0], 0);
            metaT.setText(lt0 > 0 ? "Son açılış " + ago(lt0) : "Sık izlenen kanal");
            yayinKanal = mainCh[3];
            if (kanal != null) gorunen = gorselli(yayinKanal);
            if (gorunen != null) {
                bigLogo.setImageDrawable(null);
                hero.setVisibility(View.VISIBLE);
                if (gorsel) loadInto(hero, gorunen.buyuk, gorunen.img, px(1920));
                Bitmap kl = kucukLogo(mainCh);
                if (kl != null) {
                    srcIcon.setImageBitmap(kl);
                    ikonBoy(60);
                }
                srcT.setText(mainCh[0].toUpperCase(TR) + " · ŞU AN YAYINDA");
                titleT.setText(gorunen.ad);
            }
            yayinYedek = metaT.getText().toString();
            yayinYaz();
            yayinIste();
            addCta(button("▶  Canlı izle", true, () -> openChannel(a, fm)));
            addCta(button("Uygulamayı aç", false, () -> launch(a)));
            // Kanal şeridi yok (13 Ara onayı): yalnızca son kanal büyük; başka kanal için "Uygulamayı aç"
            metaTop = titleTop + px(118);
        } else {
            // TV+ gibi (13 Ara onayı): logo kutusuz, uygulamanın kendi renginde parlayan zemin
            hero.setVisibility(View.GONE);
            liveBg.setBackground(parilti(cutout(a).glow));
            logoGoster(a);
            srcT.setText(up);
            titleT.setText(a.label);
            long opened = prefs.getLong("open_" + a.pkg, 0);
            metaT.setText(opened > 0 ? "Son açıldı · " + whenText(opened) : "Açmak için OK");
            addCta(button("▶  Aç", true, () -> launch(a)));
            addCta(button("ⓘ  Uygulama bilgisi", false, () -> appInfo(a)));
            metaTop = titleTop + px(118);
        }
        arkaUygula();
        int yeniDugme = cta.getChildCount() - eskiDugme;
        if (odakli >= 0 && yeniDugme > 0) cta.getChildAt(eskiDugme + Math.min(odakli, yeniDugme - 1)).requestFocus();
        cta.removeViews(0, eskiDugme);
        baslikSigdir();
        // Başlık iki satırsa altındakiler aşağı kayar
        titleT.measure(View.MeasureSpec.makeMeasureSpec(px(1000), View.MeasureSpec.AT_MOST), View.MeasureSpec.UNSPECIFIED);
        metaTop = titleTop + titleT.getMeasuredHeight() + px(18);
        altYerlestir(metaTop);
        // Kumanda: rıhtım ↔ (şerit) ↔ düğmeler
        View firstBtn = cta.getChildCount() > 0 ? cta.getChildAt(0) : null;
        View tile = tileOf(a);
        View firstChip = strip.getVisibility() == View.VISIBLE && strip.getChildCount() > 1 ? strip.getChildAt(1) : null;
        for (int i = 0; i < Math.min(COLS, cells.size()); i++) if (cells.get(i) != null) cells.get(i).setNextFocusUpId(firstChip != null ? firstChip.getId() : firstBtn != null ? firstBtn.getId() : View.NO_ID);
        for (int i = 0; i < cta.getChildCount(); i++) {
            View b = cta.getChildAt(i);
            b.setNextFocusDownId(firstChip != null ? firstChip.getId() : tile != null ? tile.getId() : View.NO_ID);
            b.setNextFocusUpId(wxT.getId()); // düğmelerden yukarı: hava durumu
        }
        wxT.setNextFocusDownId(firstBtn != null ? firstBtn.getId() : tile != null ? tile.getId() : View.NO_ID);
        wxT.setNextFocusRightId(wxT.getId());
        wxT.setNextFocusUpId(wxT.getId());
        for (int i = 1; i < strip.getChildCount(); i++) {
            View ch = strip.getChildAt(i);
            ch.setNextFocusDownId(tile != null ? tile.getId() : View.NO_ID);
            if (firstBtn != null) ch.setNextFocusUpId(firstBtn.getId());
        }
        refreshTop();
        if (degisti) {
            bigLogo.setAlpha(0f);
            bigLogo.animate().alpha(1f).setDuration(320).start();
        }
        // Görsel hâlâ yükleniyorsa geçiş onu bekler (arkaHazir)
        if (hero.getVisibility() != View.VISIBLE || hero.getDrawable() != null) h.post(this::arkaHazir);
    }

    /** Uygulamanın renginde parlayan zemin. */
    GradientDrawable parilti(int base) {
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientCenter(0.70f, 0.42f);
        g.setGradientRadius(px(1150));
        g.setColors(new int[]{lighten(base, 0.05f), darken(base, 0.5f), 0xFF0A0206});
        return g;
    }

    void logoGoster(App a) {
        Cut cut = cutout(a);
        if (cut.logo != null) {
            bigLogo.setScaleType(ImageView.ScaleType.CENTER); // hazırlandığı boyutta, ikinci kez gerilmeden
            bigLogo.setImageBitmap(cut.logo);
        } else {
            bigLogo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            bigLogo.setImageDrawable(a.banner != null ? a.banner : a.icon);
        }
    }

    View tileOf(App a) {
        for (int i = 0; i < dockApps.size(); i++) if (dockApps.get(i) == a) return tiles.get(i);
        return null;
    }

    /** Afişten ayıklanmış logo + parıltı rengi. logo null ise afiş olduğu gibi kullanılır. */
    static final class Cut {
        android.graphics.Bitmap logo;
        int glow;
    }

    final java.util.Map<String, Cut> cuts = new java.util.HashMap<>();

    /**
     * Uygulamanın TV afişini çizip köşelerdeki zemin rengini saydam yapar (logo kutusuz kalır).
     * Parıltı rengi afişin zemini; zemin beyaz/siyah/gri ise uygulamanın kayıtlı rengi.
     */
    Cut cutout(App a) {
        Cut c = cuts.get(a.pkg);
        if (c != null) return c;
        c = new Cut();
        c.glow = a.color;
        if ("com.android.vending".equals(a.pkg)) c.logo = playLogo(a);
        android.graphics.drawable.Drawable d = a.banner;
        if (d != null && c.logo == null) {
            try {
                // Netlik (13 Ara): afişi uygulamanın verdiği gerçek piksel boyutunda al; ara büyütme yok
                Bitmap b = nativeBanner(a.pkg);
                boolean vector = false;
                if (b == null) {
                    Drawable hd = hiDrawable(a.pkg);
                    if (hd == null) hd = d.getConstantState() != null ? d.getConstantState().newDrawable() : d;
                    vector = hd instanceof android.graphics.drawable.VectorDrawable;
                    int dw = vector ? 960 : hd.getIntrinsicWidth() > 0 ? hd.getIntrinsicWidth() : 320;
                    int dh = vector ? 540 : hd.getIntrinsicHeight() > 0 ? hd.getIntrinsicHeight() : 180;
                    // Uyarlanır simge: beyaz kartı değil yalnız öndeki logoyu, büyük çiz
                    if (hd instanceof android.graphics.drawable.AdaptiveIconDrawable
                            && ((android.graphics.drawable.AdaptiveIconDrawable) hd).getForeground() != null) {
                        hd = ((android.graphics.drawable.AdaptiveIconDrawable) hd).getForeground();
                        dw = dh = 720;
                    }
                    b = Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888);
                    hd.setBounds(0, 0, dw, dh);
                    hd.draw(new Canvas(b));
                }
                int w = b.getWidth(), hh = b.getHeight();
                int[] px = new int[w * hh];
                b.getPixels(px, 0, w, 0, 0, w, hh);
                int[] corners = {px[3 * w + 3], px[3 * w + w - 4], px[(hh - 4) * w + 3], px[(hh - 4) * w + w - 4]};
                int bg = corners[0];
                boolean clear = true; // zemini zaten saydam: ayıklama koyu renkleri bozmasın
                for (int k : corners) if ((k >>> 24) > 10) clear = false;
                int opaque = 0;
                if (clear) {
                    for (int p : px) if ((p >>> 24) > 128) opaque++;
                } else if (isDark(corners)) opaque = keyDark(px, corners);
                else opaque = keyOut(px, corners);
                int[] box = trimBox(px, w, hh);
                // İkinci kat: logo kendi düz renkli kartının içindeyse o kartı da ayıkla
                if (box != null) {
                    int ix = (box[2] - box[0]) / 8, iy = (box[3] - box[1]) / 8;
                    int[] in = {px[(box[1] + iy) * w + box[0] + ix], px[(box[1] + iy) * w + box[2] - ix],
                            px[(box[3] - iy) * w + box[0] + ix], px[(box[3] - iy) * w + box[2] - ix]};
                    boolean solidCard = true;
                    for (int k : in) if ((k >>> 24) < 250 || colorDist(k, in[0]) > 40) solidCard = false;
                    if (solidCard) {
                        int[] keep = px.clone();
                        int op2 = keyOut(px, in);
                        float f2 = op2 / (float) px.length;
                        if (f2 > 0.02f) {
                            opaque = op2;
                            box = trimBox(px, w, hh);
                        } else System.arraycopy(keep, 0, px, 0, px.length);
                    }
                }
                float frac = opaque / (float) px.length;
                if (frac > 0.02f && frac < 0.85f) {
                    // Saydamlığı olmayan afiş dosyasında silinen zemin yine dolu çizilir: saydamlığı aç
                    b = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
                    b.setHasAlpha(true);
                    b.setPixels(px, 0, w, 0, 0, w, hh);
                    // Boş kenarları kırp
                    Bitmap crop = b;
                    if (box != null) {
                        int m = Math.max(2, w / 100);
                        int x0 = Math.max(0, box[0] - m), y0 = Math.max(0, box[1] - m);
                        int x1 = Math.min(w - 1, box[2] + m), y1 = Math.min(hh - 1, box[3] + m);
                        crop = Bitmap.createBitmap(b, x0, y0, x1 - x0 + 1, y1 - y0 + 1);
                    }
                    // Resmi hiç büyütme, yalnız sığmazsa küçült (vektörde sınır yok): net kalsın
                    float s = Math.min(px(760) / (float) crop.getWidth(), px(300) / (float) crop.getHeight());
                    if (!vector) s = Math.min(s, 1f);
                    int ow = Math.max(1, Math.round(crop.getWidth() * s)), oh = Math.max(1, Math.round(crop.getHeight() * s));
                    c.logo = (ow == crop.getWidth() && oh == crop.getHeight()) ? crop : Bitmap.createScaledBitmap(crop, ow, oh, true);
                }
                float[] hsv = new float[3];
                Color.colorToHSV(bg, hsv);
                if (hsv[1] > 0.25f && hsv[2] > 0.18f && hsv[2] < 0.98f) c.glow = bg | 0xFF000000;
            } catch (Throwable t) {
                android.util.Log.w("AnaEkran", "logo ayıklanamadı: " + a.pkg, t);
            }
        }
        // Kutucuklar için seçilmiş marka rengi varsa parıltı o renkte olsun (afiş zemini koyu olabiliyor)
        int brand = LogoTiles.brandColor(a.pkg);
        if (brand != 0) c.glow = brand;
        if ("com.android.vending".equals(a.pkg)) c.glow = 0xFF1F7A4D;
        cuts.put(a.pkg, c);
        return c;
    }

    /** Uygulamanın kaynakları, en yüksek ekran yoğunluğuyla: kutu 320 dpi olduğu için yoksa küçük görseller seçiliyor. */
    android.content.res.Resources hiRes(String pkg) throws Exception {
        android.content.res.Configuration cf = new android.content.res.Configuration(getResources().getConfiguration());
        cf.densityDpi = android.util.DisplayMetrics.DENSITY_XXXHIGH;
        return createPackageContext(pkg, 0).createConfigurationContext(cf).getResources();
    }

    int bannerId(String pkg) throws Exception {
        android.content.pm.PackageManager pm = getPackageManager();
        Intent li = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER).setPackage(pkg);
        android.content.pm.ResolveInfo ri = pm.resolveActivity(li, 0);
        int id = ri != null ? ri.activityInfo.getBannerResource() : 0;
        return id != 0 ? id : pm.getApplicationInfo(pkg, 0).banner;
    }

    static Bitmap decodeNative(android.content.res.Resources r, int id) {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inScaled = false;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return id == 0 ? null : android.graphics.BitmapFactory.decodeResource(r, id, o);
    }

    /** Uygulamanın en büyük TV afişini gerçek piksel boyutunda çözer; resim değilse (vektör/xml) null. */
    Bitmap nativeBanner(String pkg) {
        try {
            return decodeNative(hiRes(pkg), bannerId(pkg));
        } catch (Throwable t) {
            return null;
        }
    }

    Drawable hiDrawable(String pkg) {
        try {
            int id = bannerId(pkg);
            return id == 0 ? null : hiRes(pkg).getDrawable(id, null);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Play Store'un büyük logosu yok: simgesi kendi boyutunda + adı net yazıyla. */
    Bitmap playLogo(App a) {
        try {
            Bitmap ic = decodeNative(hiRes(a.pkg), getPackageManager().getApplicationInfo(a.pkg, 0).icon);
            if (ic == null) return null;
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
            t.setColor(0xFFFFFFFF);
            t.setTextSize(px(76));
            t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            String s = "Google Play";
            Paint.FontMetrics fm = t.getFontMetrics();
            int gap = px(24), hh = Math.max(ic.getHeight(), (int) Math.ceil(fm.descent - fm.ascent));
            Bitmap b = Bitmap.createBitmap(ic.getWidth() + gap + (int) Math.ceil(t.measureText(s)), hh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawBitmap(ic, 0, (hh - ic.getHeight()) / 2, null);
            c.drawText(s, ic.getWidth() + gap, (hh - fm.descent - fm.ascent) / 2f, t);
            return b;
        } catch (Throwable e) {
            return null;
        }
    }

    static int colorDist(int p, int k) {
        return Math.abs(Color.red(p) - Color.red(k)) + Math.abs(Color.green(p) - Color.green(k)) + Math.abs(Color.blue(p) - Color.blue(k));
    }

    static int maxCh(int p) {
        return Math.max(Color.red(p), Math.max(Color.green(p), Color.blue(p)));
    }

    static boolean isDark(int[] cs) {
        for (int k : cs) if ((k >>> 24) < 250 || maxCh(k) > 100) return false;
        return true;
    }

    /** Koyu zeminli afiş: saydamlık parlaklıktan; kenar piksellerinden zemin rengi çıkarılır (koyu iz kalmaz). */
    static int keyDark(int[] px, int[] cs) {
        int lo = 0, opaque = 0;
        for (int k : cs) lo = Math.max(lo, maxCh(k));
        lo += 12;
        for (int i = 0; i < px.length; i++) {
            int v = maxCh(px[i]);
            float a = Math.max(0f, Math.min(1f, (v - lo) / (float) (225 - lo)));
            if (a <= 0.02f) {
                px[i] = 0;
                continue;
            }
            int k = cs[0], r = 0;
            int[] sh = {16, 8, 0};
            for (int s : sh) {
                float c = (((px[i] >> s) & 255) - ((k >> s) & 255) * (1 - a)) / a;
                r |= Math.max(0, Math.min(255, Math.round(c))) << s;
            }
            if (a > 0.5f) opaque++;
            px[i] = (Math.round(a * 255) << 24) | r;
        }
        return opaque;
    }

    /** Verilen zemin renklerine yakın pikselleri saydam yapar; kalan (opak) piksel sayısını döndürür. */
    static int keyOut(int[] px, int[] bgs) {
        int tol = 54, opaque = 0;
        for (int i = 0; i < px.length; i++) {
            int p = px[i];
            if ((p >>> 24) == 0) continue;
            int best = 999;
            for (int k : bgs) best = Math.min(best, colorDist(p, k));
            int al = best < tol ? 0 : best < tol * 2 ? 255 * (best - tol) / tol : 255;
            al = al * (p >>> 24) / 255;
            if (al > 128) opaque++;
            px[i] = (al << 24) | (p & 0x00FFFFFF);
        }
        return opaque;
    }

    /** Opak piksellerin sınır kutusu {x0, y0, x1, y1}; hiç yoksa null. */
    static int[] trimBox(int[] px, int w, int hh) {
        int x0 = w, y0 = hh, x1 = -1, y1 = -1;
        for (int y = 0; y < hh; y++)
            for (int x = 0; x < w; x++)
                if ((px[y * w + x] >>> 24) > 40) {
                    if (x < x0) x0 = x;
                    if (x > x1) x1 = x;
                    if (y < y0) y0 = y;
                    if (y > y1) y1 = y;
                }
        return x1 > x0 && y1 > y0 ? new int[]{x0, y0, x1, y1} : null;
    }

    void buildStrip(App a, List<String[]> order, String[] selectedCh) {
        strip.setVisibility(View.VISIBLE);
        TextView t = tv("KANALLAR", 20, 0xBFFFFFFF, 700);
        t.setLetterSpacing(0.1f);
        strip.addView(t, ll(W, W, 0, px(14)));
        for (String[] ch : order) {
            FrameLayout c = new FrameLayout(this);
            id(c);
            int res = getResources().getIdentifier(ch[5], "drawable", getPackageName());
            if (res != 0) {
                ImageView lg = new ImageView(this);
                lg.setImageResource(res);
                lg.setScaleType(ImageView.ScaleType.FIT_CENTER);
                c.addView(lg, new FrameLayout.LayoutParams(px(96), px(56), Gravity.CENTER));
            } else {
                TextView lg = tv(ch[0], 20, 0xFFFFFFFF, 700);
                c.addView(lg, new FrameLayout.LayoutParams(W, W, Gravity.CENTER));
            }
            boolean on = ch == selectedCh;
            focusable(c, solid(on ? 0xE60E0E12 : 0xD10E0E12, on ? 0x80FFFFFF : 0x24FFFFFF, on ? 2 : 1, px(14)),
                    solid(0xF00E0E12, 0xFFFFFFFF, 4, px(14)), 1.12f, () -> openChannel(a, ch));
            strip.addView(c, ll(px(132), px(80), 0, px(14)));
        }
    }

    void startOver(App a, String id) {
        if (gated(a, () -> startOver(a, id))) return;
        prefs.edit().putString("last", YT).apply();
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + id + "&t=0s"))
                    .setPackage(YT).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            launch(a);
        }
    }

    // ---------------------------------------------------------------- üst şerit, boşta

    final Runnable topLoop = new Runnable() {
        @Override
        public void run() {
            refreshTop();
            if (resumed && !idle) {
                for (KanalKart k : kanalKartlar) k.tazele();
                yayinTazele();
                yayinIste();
                Guncelleme.bak(RihtimActivity.this, RihtimActivity.this::refreshTop);
            }
            h.postDelayed(this, 15_000);
        }
    };

    void refreshTop() {
        if (hello == null) return;
        surumTazele();
        if (greet != null) hello.setText(greet.getText());
        if (dateT != null && dateTv != null) dateT.setText("· " + dateTv.getText());
        if (timeTv != null) clockT.setText(timeTv.getText());
        if (weatherTv != null) wxT.setText(weatherTv.getText().toString().replace(" · ", " ") + "  ›");
        boolean bad = "bad".equals(getSharedPreferences(NetWatch.PREFS, MODE_PRIVATE).getString("state", "ok"));
        netDotV.setBackground(solid(bad ? 0xFFFF4D4F : 0xFF2BD69B, 0, 0, px(6)));
        netT.setText(bad ? getSharedPreferences(NetWatch.PREFS, MODE_PRIVATE).getString("detail", "Bağlantı sorunu") : "Bağlantı iyi");
        netT.setTextColor(bad ? 0xFFFF8A8C : 0xD9FFFFFF);
        netT.setVisibility(Ayar.on(this, "net") ? View.VISIBLE : View.GONE);
        netDotV.setVisibility(netT.getVisibility());
        ustSigdir();
        if (idleClock != null && timeTv != null) {
            idleClock.setText(timeTv.getText());
            idleSub.setText(dateT.getText().toString().replace("· ", "") + "  ·  " + wxT.getText().toString().replace("  ›", ""));
        }
    }

    /** Büyük yazıda üst şeridin iki yanı çakışacaksa tarih gizlenir. */
    void ustSigdir() {
        if (yz == 1f) return;
        dateT.setVisibility(View.VISIBLE);
        int o = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        topL.measure(o, o);
        topR.measure(o, o);
        if (topL.getMeasuredWidth() + topR.getMeasuredWidth() > px(1728 - 40)) dateT.setVisibility(View.GONE);
        topL.requestLayout();
        topR.requestLayout();
    }

    final Runnable idleLoop = new Runnable() {
        @Override
        public void run() {
            if (resumed && !idle && System.currentTimeMillis() - lastInput > IDLE_MS && overlay.getVisibility() != View.VISIBLE) enterIdle();
            h.postDelayed(this, 10_000);
        }
    };

    void enterIdle() {
        idle = true;
        refreshTop();
        Watched w = focusItem != null ? focusItem : focus != null && (YT.equals(focus.pkg) || MediaListener.PRIME.equals(focus.pkg)) ? lastWatched(focus.pkg) : null;
        idleHint.setText(w != null ? Baslik.kisa(w.title) + " — OK ile devam et" : "Herhangi bir tuş ile geri dön");
        arka.setLayerType(View.LAYER_TYPE_NONE, null); // boşta görsel yavaşça büyür: her kare değişiyor
        ui.animate().alpha(0f).setDuration(900).start();
        idleBox.animate().alpha(1f).setDuration(900).start();
        View target = hero.getVisibility() == View.VISIBLE ? hero : bigLogo;
        if (zoom != null) zoom.cancel();
        zoom = ValueAnimator.ofFloat(1f, 1.12f);
        zoom.setDuration(90_000);
        zoom.addUpdateListener(v -> {
            float sc = (float) v.getAnimatedValue();
            target.setScaleX(sc);
            target.setScaleY(sc);
        });
        zoom.start();
    }

    void exitIdle() {
        idle = false;
        if (zoom != null) zoom.cancel();
        for (View v : new View[]{hero, bigLogo}) v.animate().scaleX(1f).scaleY(1f).setDuration(400).start();
        arka.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        ui.animate().alpha(1f).setDuration(300).start();
        idleBox.animate().alpha(0f).setDuration(300).start();
        lastInput = System.currentTimeMillis();
    }

    // ---------------------------------------------------------------- MainActivity bağlantıları

    @Override
    void reloadApps() {
        super.reloadApps();
        rebuildDock(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (layer == null) return;
        if (!Ayar.gorunum(this).equals(gorunum)) { // ayarlardan görünüm ya da sıralar değişti
            recreate();
            return;
        }
        if (idle) exitIdle();
        for (View t : tiles) if (t instanceof Tile) ((Tile) t).badge = lastWatched(((Tile) t).app.pkg) != null;
        devamTazele();
        if (focus != null) showApp(focus, focusItem);
        refreshTop();
        if (resumed) ortakIste();
    }

    @Override
    void updatePanel(App a) {
        super.updatePanel(a);
        // Son izlenen değişti (MediaListener): seçili uygulamayı tazele
        if (layer != null && focus != null && resumed) {
            h.removeCallbacks(applyFocus);
            h.postDelayed(applyFocus, 200);
        }
    }

    @Override
    void showOverlay() {
        super.showOverlay();
        if (layer != null) layer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
    }

    @Override
    void hideOverlay() {
        boolean wasOpen = overlay.getVisibility() == View.VISIBLE;
        super.hideOverlay();
        if (layer == null || !wasOpen) return;
        layer.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        View t = focus != null ? tileOf(focus) : null;
        if (t != null) t.requestFocus();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (layer == null) return;
        if (idle) exitIdle();
        View t = focus != null ? tileOf(focus) : null;
        if (t != null) t.requestFocus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        KartMenu.kapat();
    }

    /** Klasik ekranın 3 günlük tahmin kutusunu bu ekranın üstüne, hava durumunun altına taşır ve açar/kapatır. */
    void toggleForecast() {
        if (forecastBox == null) return;
        if (forecastBox.getParent() != layer) {
            if (forecastBox.getParent() != null) ((ViewGroup) forecastBox.getParent()).removeView(forecastBox);
            FrameLayout.LayoutParams fb = new FrameLayout.LayoutParams(W, W, Gravity.TOP | Gravity.END);
            fb.topMargin = px(124);
            fb.rightMargin = px(96);
            layer.addView(forecastBox, fb);
        }
        boolean show = forecastBox.getVisibility() != View.VISIBLE;
        showForecast(show);
        if (show) forecastBox.bringToFront();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // Tahmin açıkken Geri ya da başka yere gitmek kutuyu kapatır
        if (forecastBox != null && forecastBox.getParent() == layer && forecastBox.getVisibility() == View.VISIBLE
                && e.getAction() == KeyEvent.ACTION_DOWN) {
            int k = e.getKeyCode();
            if (k == KeyEvent.KEYCODE_BACK) {
                showForecast(false);
                return true;
            }
            if (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_DPAD_LEFT) showForecast(false);
        }
        if (idle) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                int k = e.getKeyCode();
                exitIdle();
                // Boştayken OK: son izlenene devam
                if ((k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) && cta.getChildCount() > 0) cta.getChildAt(0).performClick();
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
