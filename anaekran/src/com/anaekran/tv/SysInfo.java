package com.anaekran.tv;

import android.content.Context;
import android.os.Environment;
import android.os.PowerManager;
import android.os.StatFs;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Alt bar için CPU sıcaklığı ve depolama. */
final class SysInfo {
    private static final Pattern VALUE = Pattern.compile("mValue=([0-9.]+)");

    /**
     * SoC sıcaklığı (°C). Android bunu uygulamalara doğrudan vermiyor ve /sys/class/thermal okunamıyor;
     * kurulumda verilen DUMP izniyle sistemin sıcaklık servisinden okunur. Okunamazsa NaN.
     */
    static float cpuTemp() {
        Process pr = null;
        try {
            // -t 2: servis cevap vermezse dumpsys 2 sn'de vazgeçer; yine de en fazla 3 sn beklenir, sonra süreç kapatılır
            pr = new ProcessBuilder("dumpsys", "-t", "2", "thermalservice").redirectErrorStream(true).start();
            if (!pr.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) return Float.NaN;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(pr.getInputStream()))) {
                String ln;
                boolean hal = false;
                float live = Float.NaN, cached = Float.NaN;
                while ((ln = r.readLine()) != null) {
                    if (ln.contains("Current temperatures from HAL")) hal = true;
                    else if (ln.contains("Current cooling devices")) hal = false;
                    // Yalnızca işlemci sensörü (mType=0); birden çok varsa en sıcağı
                    if (!ln.contains("Temperature{") || !ln.contains("mType=0,")) continue;
                    Matcher m = VALUE.matcher(ln);
                    if (!m.find()) continue;
                    float v = Float.parseFloat(m.group(1));
                    if (hal) live = Float.isNaN(live) ? v : Math.max(live, v);
                    else cached = Float.isNaN(cached) ? v : Math.max(cached, v);
                }
                return Float.isNaN(live) ? cached : live;
            }
        } catch (Exception e) {
            return Float.NaN;
        } finally {
            if (pr != null) pr.destroyForcibly();
        }
    }

    /** Sıcaklık okunamazsa: Android'in ısınma durumu (0 normal … 3+ ciddi). */
    static int thermalStatus(Context c) {
        try {
            return c.getSystemService(PowerManager.class).getCurrentThermalStatus();
        } catch (Exception e) {
            return -1;
        }
    }

    /** {kullanılan, toplam} bayt — uygulamaların ve verilerin durduğu bölüm. */
    static long[] storage() {
        StatFs st = new StatFs(Environment.getDataDirectory().getPath());
        long total = st.getTotalBytes(), free = st.getAvailableBytes();
        return new long[]{total - free, total};
    }

    static String gb(long bytes) {
        return String.format(MainActivity.TR, "%.1f", bytes / 1e9);
    }
}
