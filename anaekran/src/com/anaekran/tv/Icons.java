package com.anaekran.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Basit çizgi ikonlar. Hepsi (x, y) köşesinden başlayan u x u kareye çizilir. */
final class Icons {
    static final int CAST = 1, CHIP = 2, BOLT = 3, INFO = 4, SUN = 5, CLOUD = 6, RAIN = 7,
            SNOW = 8, STORM = 9, MOON = 10, WIFI = 11, BT = 12, SOUND = 13, DISPLAY = 14, GEAR = 15, HOME = 16, PLAY = 17, CHEVRON = 18, GAUGE = 19, USER = 20, WARN = 21, TEMP = 22, DISK = 23,
            HEART = 24, STAR = 25, SEARCH = 26, SORT = 27, BELL = 28, GRID = 29, TVSET = 30, SWAP = 31, MIC = 32,
            BACKSP = 33, CLOCK = 34, PALETTE = 35, CLOSE = 36, LOCK = 37, BACKKEY = 38, REMOTE = 39;
    /** Bir türe eklenince içi dolu çizilir (ör. FILLED + HEART = dolu kalp). */
    static final int FILLED = 1000;

    private Icons() {}

    static void draw(Canvas c, int type, float x, float y, float u, int color, Paint p) {
        p.reset();
        p.setAntiAlias(true);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, u * 0.085f));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        if (type >= FILLED) {
            type -= FILLED;
            p.setStyle(Paint.Style.FILL_AND_STROKE);
        }
        Path pa = new Path();
        switch (type) {
            case HEART:
                pa.moveTo(x + .5f * u, y + .84f * u);
                pa.cubicTo(x + .1f * u, y + .58f * u, x + .02f * u, y + .32f * u, x + .2f * u, y + .2f * u);
                pa.cubicTo(x + .34f * u, y + .1f * u, x + .46f * u, y + .18f * u, x + .5f * u, y + .3f * u);
                pa.cubicTo(x + .54f * u, y + .18f * u, x + .66f * u, y + .1f * u, x + .8f * u, y + .2f * u);
                pa.cubicTo(x + .98f * u, y + .32f * u, x + .9f * u, y + .58f * u, x + .5f * u, y + .84f * u);
                pa.close();
                c.drawPath(pa, p);
                break;
            case STAR:
                for (int i = 0; i < 10; i++) {
                    double a = Math.PI / 2 + i * Math.PI / 5;
                    float rr = (i % 2 == 0 ? .44f : .19f) * u;
                    float px = x + .5f * u + (float) Math.cos(a) * rr, py = y + .54f * u - (float) Math.sin(a) * rr;
                    if (i == 0) pa.moveTo(px, py);
                    else pa.lineTo(px, py);
                }
                pa.close();
                c.drawPath(pa, p);
                break;
            case SEARCH:
                c.drawCircle(x + .42f * u, y + .42f * u, .26f * u, p);
                line(c, p, x + .62f * u, y + .62f * u, x + .86f * u, y + .86f * u);
                break;
            case SORT:
                line(c, p, x + .16f * u, y + .28f * u, x + .84f * u, y + .28f * u);
                line(c, p, x + .16f * u, y + .5f * u, x + .84f * u, y + .5f * u);
                line(c, p, x + .16f * u, y + .72f * u, x + .84f * u, y + .72f * u);
                c.drawCircle(x + .64f * u, y + .28f * u, .07f * u, p);
                c.drawCircle(x + .34f * u, y + .5f * u, .07f * u, p);
                c.drawCircle(x + .58f * u, y + .72f * u, .07f * u, p);
                break;
            case BELL:
                pa.moveTo(x + .22f * u, y + .7f * u);
                pa.lineTo(x + .22f * u, y + .44f * u);
                pa.cubicTo(x + .22f * u, y + .2f * u, x + .78f * u, y + .2f * u, x + .78f * u, y + .44f * u);
                pa.lineTo(x + .78f * u, y + .7f * u);
                pa.close();
                c.drawPath(pa, p);
                line(c, p, x + .14f * u, y + .7f * u, x + .86f * u, y + .7f * u);
                line(c, p, x + .42f * u, y + .82f * u, x + .58f * u, y + .82f * u);
                line(c, p, x + .5f * u, y + .12f * u, x + .5f * u, y + .2f * u);
                break;
            case GRID:
                for (int i = 0; i < 4; i++) {
                    float gx = x + (i % 2 == 0 ? .14f : .56f) * u, gy = y + (i < 2 ? .14f : .56f) * u;
                    c.drawRoundRect(new RectF(gx, gy, gx + .3f * u, gy + .3f * u), .07f * u, .07f * u, p);
                }
                break;
            case TVSET:
                c.drawRoundRect(new RectF(x + .1f * u, y + .26f * u, x + .9f * u, y + .8f * u), .08f * u, .08f * u, p);
                line(c, p, x + .36f * u, y + .1f * u, x + .5f * u, y + .26f * u);
                line(c, p, x + .64f * u, y + .1f * u, x + .5f * u, y + .26f * u);
                line(c, p, x + .32f * u, y + .9f * u, x + .68f * u, y + .9f * u);
                break;
            case SWAP:
                line(c, p, x + .5f * u, y + .12f * u, x + .5f * u, y + .88f * u);
                pa.moveTo(x + .34f * u, y + .28f * u);
                pa.lineTo(x + .5f * u, y + .12f * u);
                pa.lineTo(x + .66f * u, y + .28f * u);
                pa.moveTo(x + .34f * u, y + .72f * u);
                pa.lineTo(x + .5f * u, y + .88f * u);
                pa.lineTo(x + .66f * u, y + .72f * u);
                c.drawPath(pa, p);
                break;
            case MIC:
                c.drawRoundRect(new RectF(x + .37f * u, y + .1f * u, x + .63f * u, y + .58f * u), .13f * u, .13f * u, p);
                arc(c, p, x + .5f * u, y + .46f * u, .25f * u, 0, 180);
                line(c, p, x + .5f * u, y + .71f * u, x + .5f * u, y + .88f * u);
                break;
            case BACKSP:
                pa.moveTo(x + .32f * u, y + .24f * u);
                pa.lineTo(x + .88f * u, y + .24f * u);
                pa.lineTo(x + .88f * u, y + .76f * u);
                pa.lineTo(x + .32f * u, y + .76f * u);
                pa.lineTo(x + .1f * u, y + .5f * u);
                pa.close();
                c.drawPath(pa, p);
                line(c, p, x + .48f * u, y + .38f * u, x + .7f * u, y + .62f * u);
                line(c, p, x + .7f * u, y + .38f * u, x + .48f * u, y + .62f * u);
                break;
            case CLOCK:
                c.drawCircle(x + .5f * u, y + .5f * u, .38f * u, p);
                line(c, p, x + .5f * u, y + .5f * u, x + .5f * u, y + .28f * u);
                line(c, p, x + .5f * u, y + .5f * u, x + .66f * u, y + .6f * u);
                break;
            case PALETTE:
                pa.moveTo(x + .5f * u, y + .1f * u);
                pa.cubicTo(x + .05f * u, y + .1f * u, x + .05f * u, y + .9f * u, x + .48f * u, y + .9f * u);
                pa.cubicTo(x + .6f * u, y + .9f * u, x + .58f * u, y + .74f * u, x + .66f * u, y + .7f * u);
                pa.cubicTo(x + .8f * u, y + .64f * u, x + .92f * u, y + .64f * u, x + .9f * u, y + .44f * u);
                pa.cubicTo(x + .88f * u, y + .22f * u, x + .72f * u, y + .1f * u, x + .5f * u, y + .1f * u);
                c.drawPath(pa, p);
                dot(c, p, x + .32f * u, y + .44f * u, .06f * u);
                dot(c, p, x + .44f * u, y + .28f * u, .06f * u);
                dot(c, p, x + .64f * u, y + .3f * u, .06f * u);
                break;
            case CLOSE:
                line(c, p, x + .2f * u, y + .2f * u, x + .8f * u, y + .8f * u);
                line(c, p, x + .8f * u, y + .2f * u, x + .2f * u, y + .8f * u);
                break;
            case LOCK:
                c.drawRoundRect(new RectF(x + .2f * u, y + .44f * u, x + .8f * u, y + .88f * u), .08f * u, .08f * u, p);
                arc(c, p, x + .5f * u, y + .44f * u, .2f * u, 180, 180);
                break;
            case REMOTE:
                c.drawRoundRect(new RectF(x + .32f * u, y + .06f * u, x + .68f * u, y + .94f * u), .18f * u, .18f * u, p);
                c.drawCircle(x + .5f * u, y + .3f * u, .08f * u, p);
                line(c, p, x + .42f * u, y + .56f * u, x + .58f * u, y + .56f * u);
                line(c, p, x + .42f * u, y + .72f * u, x + .58f * u, y + .72f * u);
                break;
            case BACKKEY:
                c.drawRoundRect(new RectF(x + .08f * u, y + .08f * u, x + .92f * u, y + .92f * u), .16f * u, .16f * u, p);
                pa.moveTo(x + .38f * u, y + .3f * u);
                pa.lineTo(x + .66f * u, y + .5f * u);
                pa.lineTo(x + .38f * u, y + .7f * u);
                pa.close();
                p.setStyle(Paint.Style.FILL);
                c.drawPath(pa, p);
                break;
            case CAST:
                pa.moveTo(x + .12f * u, y + .40f * u);
                pa.lineTo(x + .12f * u, y + .22f * u);
                pa.lineTo(x + .88f * u, y + .22f * u);
                pa.lineTo(x + .88f * u, y + .80f * u);
                pa.lineTo(x + .56f * u, y + .80f * u);
                c.drawPath(pa, p);
                arc(c, p, x + .12f * u, y + .80f * u, .18f * u, -90, 90);
                arc(c, p, x + .12f * u, y + .80f * u, .34f * u, -90, 90);
                dot(c, p, x + .13f * u, y + .79f * u, .05f * u);
                break;
            case CHIP:
                c.drawRoundRect(x + .24f * u, y + .24f * u, x + .76f * u, y + .76f * u, .08f * u, .08f * u, p);
                for (float k : new float[]{.38f, .5f, .62f}) {
                    line(c, p, x + k * u, y + .10f * u, x + k * u, y + .24f * u);
                    line(c, p, x + k * u, y + .76f * u, x + k * u, y + .90f * u);
                    line(c, p, x + .10f * u, y + k * u, x + .24f * u, y + k * u);
                    line(c, p, x + .76f * u, y + k * u, x + .90f * u, y + k * u);
                }
                p.setStyle(Paint.Style.FILL);
                c.drawRect(x + .41f * u, y + .41f * u, x + .59f * u, y + .59f * u, p);
                break;
            case BOLT:
                pa.moveTo(x + .58f * u, y + .06f * u);
                pa.lineTo(x + .22f * u, y + .56f * u);
                pa.lineTo(x + .48f * u, y + .56f * u);
                pa.lineTo(x + .40f * u, y + .94f * u);
                pa.lineTo(x + .78f * u, y + .42f * u);
                pa.lineTo(x + .52f * u, y + .42f * u);
                pa.close();
                c.drawPath(pa, p);
                break;
            case INFO:
                c.drawCircle(x + .5f * u, y + .5f * u, .40f * u, p);
                line(c, p, x + .5f * u, y + .46f * u, x + .5f * u, y + .70f * u);
                dot(c, p, x + .5f * u, y + .31f * u, .055f * u);
                break;
            case SUN:
                c.drawCircle(x + .5f * u, y + .5f * u, .19f * u, p);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    float cx = (float) Math.cos(a), cy = (float) Math.sin(a);
                    line(c, p, x + (.5f + .31f * cx) * u, y + (.5f + .31f * cy) * u,
                            x + (.5f + .43f * cx) * u, y + (.5f + .43f * cy) * u);
                }
                break;
            case CLOUD:
                cloud(c, p, x, y, u, 0);
                break;
            case RAIN:
                cloud(c, p, x, y, u, -.12f);
                for (float k : new float[]{.36f, .52f, .68f})
                    line(c, p, x + k * u, y + .72f * u, x + (k - .05f) * u, y + .86f * u);
                break;
            case SNOW:
                cloud(c, p, x, y, u, -.12f);
                for (float k : new float[]{.36f, .52f, .68f}) dot(c, p, x + k * u, y + .82f * u, .045f * u);
                break;
            case STORM:
                cloud(c, p, x, y, u, -.12f);
                pa.moveTo(x + .54f * u, y + .66f * u);
                pa.lineTo(x + .45f * u, y + .80f * u);
                pa.lineTo(x + .57f * u, y + .80f * u);
                pa.lineTo(x + .48f * u, y + .94f * u);
                c.drawPath(pa, p);
                break;
            case MOON: {
                Path a = new Path();
                a.addCircle(x + .5f * u, y + .52f * u, .32f * u, Path.Direction.CW);
                Path b = new Path();
                b.addCircle(x + .68f * u, y + .36f * u, .27f * u, Path.Direction.CW);
                a.op(b, Path.Op.DIFFERENCE);
                c.drawPath(a, p);
                break;
            }
            case WIFI:
                for (float r : new float[]{.16f, .34f, .52f})
                    arc(c, p, x + .5f * u, y + .84f * u, r * u, 225, 90);
                dot(c, p, x + .5f * u, y + .84f * u, .055f * u);
                break;
            case BT:
                pa.moveTo(x + .30f * u, y + .32f * u);
                pa.lineTo(x + .68f * u, y + .66f * u);
                pa.lineTo(x + .50f * u, y + .84f * u);
                pa.lineTo(x + .50f * u, y + .16f * u);
                pa.lineTo(x + .68f * u, y + .34f * u);
                pa.lineTo(x + .30f * u, y + .68f * u);
                c.drawPath(pa, p);
                break;
            case SOUND:
                pa.moveTo(x + .12f * u, y + .40f * u);
                pa.lineTo(x + .30f * u, y + .40f * u);
                pa.lineTo(x + .52f * u, y + .20f * u);
                pa.lineTo(x + .52f * u, y + .80f * u);
                pa.lineTo(x + .30f * u, y + .60f * u);
                pa.lineTo(x + .12f * u, y + .60f * u);
                pa.close();
                c.drawPath(pa, p);
                arc(c, p, x + .52f * u, y + .5f * u, .18f * u, -45, 90);
                arc(c, p, x + .52f * u, y + .5f * u, .34f * u, -45, 90);
                break;
            case DISPLAY:
                c.drawRoundRect(x + .10f * u, y + .18f * u, x + .90f * u, y + .68f * u, .06f * u, .06f * u, p);
                line(c, p, x + .5f * u, y + .68f * u, x + .5f * u, y + .82f * u);
                line(c, p, x + .32f * u, y + .84f * u, x + .68f * u, y + .84f * u);
                break;
            case GEAR: {
                float cx = x + .5f * u, cy = y + .5f * u;
                c.drawCircle(cx, cy, .13f * u, p);
                c.drawCircle(cx, cy, .29f * u, p);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 8; i++) {
                    c.save();
                    c.rotate(45 * i, cx, cy);
                    c.drawRoundRect(cx - .07f * u, cy - .45f * u, cx + .07f * u, cy - .30f * u, .03f * u, .03f * u, p);
                    c.restore();
                }
                break;
            }
            case HOME:
                pa.moveTo(x + .14f * u, y + .48f * u);
                pa.lineTo(x + .5f * u, y + .16f * u);
                pa.lineTo(x + .86f * u, y + .48f * u);
                pa.moveTo(x + .24f * u, y + .40f * u);
                pa.lineTo(x + .24f * u, y + .84f * u);
                pa.lineTo(x + .76f * u, y + .84f * u);
                pa.lineTo(x + .76f * u, y + .40f * u);
                pa.moveTo(x + .42f * u, y + .84f * u);
                pa.lineTo(x + .42f * u, y + .62f * u);
                pa.lineTo(x + .58f * u, y + .62f * u);
                pa.lineTo(x + .58f * u, y + .84f * u);
                c.drawPath(pa, p);
                break;
            case PLAY:
                p.setStyle(Paint.Style.FILL);
                pa.moveTo(x + .34f * u, y + .22f * u);
                pa.lineTo(x + .80f * u, y + .5f * u);
                pa.lineTo(x + .34f * u, y + .78f * u);
                pa.close();
                c.drawPath(pa, p);
                break;
            case GAUGE:
                // Hız göstergesi: yarım daire + ibre
                arc(c, p, x + .5f * u, y + .62f * u, .38f * u, 180, 180);
                line(c, p, x + .5f * u, y + .62f * u, x + .72f * u, y + .38f * u);
                dot(c, p, x + .5f * u, y + .62f * u, .06f * u);
                line(c, p, x + .14f * u, y + .78f * u, x + .86f * u, y + .78f * u);
                break;
            case TEMP:
                // Termometre
                pa.addRoundRect(x + .40f * u, y + .10f * u, x + .60f * u, y + .66f * u, .1f * u, .1f * u, Path.Direction.CW);
                c.drawPath(pa, p);
                c.drawCircle(x + .5f * u, y + .76f * u, .15f * u, p);
                line(c, p, x + .5f * u, y + .38f * u, x + .5f * u, y + .70f * u);
                break;
            case DISK:
                // Depolama: iki raf
                c.drawRoundRect(new RectF(x + .12f * u, y + .18f * u, x + .88f * u, y + .44f * u), .07f * u, .07f * u, p);
                c.drawRoundRect(new RectF(x + .12f * u, y + .56f * u, x + .88f * u, y + .82f * u), .07f * u, .07f * u, p);
                dot(c, p, x + .27f * u, y + .31f * u, .04f * u);
                dot(c, p, x + .27f * u, y + .69f * u, .04f * u);
                break;
            case WARN:
                // Uyarı üçgeni + ünlem
                pa.moveTo(x + .5f * u, y + .12f * u);
                pa.lineTo(x + .92f * u, y + .86f * u);
                pa.lineTo(x + .08f * u, y + .86f * u);
                pa.close();
                c.drawPath(pa, p);
                line(c, p, x + .5f * u, y + .40f * u, x + .5f * u, y + .60f * u);
                dot(c, p, x + .5f * u, y + .73f * u, .045f * u);
                break;
            case USER:
                // Kişi: baş + omuzlar
                c.drawCircle(x + .5f * u, y + .34f * u, .16f * u, p);
                arc(c, p, x + .5f * u, y + .92f * u, .32f * u, 200, 140);
                break;
            case CHEVRON:
                pa.moveTo(x + .38f * u, y + .22f * u);
                pa.lineTo(x + .66f * u, y + .5f * u);
                pa.lineTo(x + .38f * u, y + .78f * u);
                c.drawPath(pa, p);
                break;
            default:
                break;
        }
    }

    private static void cloud(Canvas c, Paint p, float x, float y, float u, float dy) {
        Path a = new Path();
        a.addCircle(x + .36f * u, y + (.58f + dy) * u, .17f * u, Path.Direction.CW);
        Path b = new Path();
        b.addCircle(x + .56f * u, y + (.46f + dy) * u, .23f * u, Path.Direction.CW);
        Path d = new Path();
        d.addCircle(x + .74f * u, y + (.60f + dy) * u, .15f * u, Path.Direction.CW);
        Path e = new Path();
        e.addRoundRect(new RectF(x + .19f * u, y + (.58f + dy) * u, x + .89f * u, y + (.75f + dy) * u),
                .085f * u, .085f * u, Path.Direction.CW);
        a.op(b, Path.Op.UNION);
        a.op(d, Path.Op.UNION);
        a.op(e, Path.Op.UNION);
        c.drawPath(a, p);
    }

    private static void arc(Canvas c, Paint p, float cx, float cy, float r, float start, float sweep) {
        c.drawArc(cx - r, cy - r, cx + r, cy + r, start, sweep, false, p);
    }

    private static void line(Canvas c, Paint p, float x1, float y1, float x2, float y2) {
        c.drawLine(x1, y1, x2, y2, p);
    }

    private static void dot(Canvas c, Paint p, float cx, float cy, float r) {
        Paint.Style s = p.getStyle();
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, r, p);
        p.setStyle(s);
    }

    /** Tek bir ikonu gösteren küçük görünüm. */
    static final class IconView extends View {
        private int type;
        private int color;
        private final Paint paint = new Paint();

        IconView(Context ctx, int type, int color) {
            super(ctx);
            this.type = type;
            this.color = color;
        }

        void set(int type, int color) {
            this.type = type;
            this.color = color;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight());
            Icons.draw(c, type, (getWidth() - s) / 2f, (getHeight() - s) / 2f, s, color, paint);
        }
    }
}
