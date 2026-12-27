package com.anaekran.tv;

import android.content.Intent;
import android.service.dreams.DreamService;
import android.view.KeyEvent;

/**
 * Sistem ekran koruyucusu: Android, seçilen süre boyunca kumandaya dokunulmazsa bunu açar (hangi uygulama
 * öndeyse onun üstünde). Video oynatan uygulamalar ekranı uyanık tuttuğu için oynatma sırasında açılmaz.
 * Herhangi bir tuş kapatır; "Son izlenen" stilinde OK o içeriği açar.
 */
public class AnaDream extends DreamService {
    private SaverView view;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(true); // OK tuşunu kendimiz yakalayalım
        setFullscreen(true);
        setScreenBright(true);
        view = new SaverView(this, Ayar.style(this), Ayar.saverClock(this));
        setContentView(view);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        if (view != null) view.start();
        Uyku.idle = true;
        Uyku.onIdle(this); // boştayken kendiliğinden RAM boşaltma (ayarda açıksa, en fazla 3 saatte bir)
    }

    @Override
    public void onDreamingStopped() {
        super.onDreamingStopped();
        Uyku.idle = false;
        if (view != null) view.stop();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        // Ses tuşları koruyucuyu kapatmasın, ses yine değişsin
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE)
            return super.dispatchKeyEvent(e);
        if (e.getAction() != KeyEvent.ACTION_UP) return true;
        Intent ok = view != null ? view.okIntent() : null;
        if (ok != null && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER)) {
            try {
                startActivity(ok);
            } catch (Exception ignored) {}
        }
        finish();
        return true;
    }
}
