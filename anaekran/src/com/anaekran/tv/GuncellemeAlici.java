package com.anaekran.tv;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Güncelleme kurulurken Android'in haberleri: onay gerekli, iptal, hata. Dışa kapalı; yalnızca kendi kurulumumuzdan gelir. */
public class GuncellemeAlici extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        Guncelleme.sonuc(c, i.getExtras());
    }
}
