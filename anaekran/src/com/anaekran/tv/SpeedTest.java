package com.anaekran.tv;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * İnternet hız testi: Cloudflare'in hız testi sunucusu (speed.cloudflare.com) ile.
 * Sıra: gecikme (6 küçük istek, ortanca) → indirme (4 bağlantı, 10 sn) → yükleme (2 bağlantı, 8 sn).
 * İlk 1 sn ısınma sayılmaz (TCP hızlanması). Bir test yaklaşık 100–150 MB veri kullanır (100 Mbps hatta).
 */
final class SpeedTest {
    interface Listener {
        /** phase: "ping" | "down" | "up"; value: ms ya da Mbps (anlık). Arka plan iş parçacığından çağrılır. */
        void progress(String phase, double value);

        void done(double pingMs, double downMbps, double upMbps);

        void failed(String why);
    }

    private static final String BASE = "https://speed.cloudflare.com/";
    private final AtomicBoolean cancel = new AtomicBoolean();

    void cancel() {
        cancel.set(true);
    }

    void run(Listener l) {
        try {
            double ping = ping(l);
            if (cancel.get()) return;
            double down = transfer(l, true, 4, 10_000);
            if (cancel.get()) return;
            double up = transfer(l, false, 2, 8_000);
            if (cancel.get()) return;
            l.done(ping, down, up);
        } catch (Exception e) {
            l.failed(e.getMessage() != null ? e.getMessage() : e.toString());
        }
    }

    private double ping(Listener l) throws Exception {
        List<Long> t = new ArrayList<>();
        for (int i = 0; i < 6 && !cancel.get(); i++) {
            long s = System.nanoTime();
            HttpURLConnection c = open(BASE + "__down?bytes=0");
            int code = c.getResponseCode();
            readAll(c.getInputStream(), null);
            c.disconnect();
            if (code != 200) throw new Exception("sunucu " + code + " döndü");
            long ms = (System.nanoTime() - s) / 1_000_000;
            if (i > 0) t.add(ms); // ilki bağlantı kurulumu (TLS) içerdiği için sayılmaz
            l.progress("ping", ms);
        }
        if (t.isEmpty()) throw new Exception("gecikme ölçülemedi");
        Collections.sort(t);
        return t.get(t.size() / 2);
    }

    /** İndirme ya da yükleme: n paralel bağlantı, durationMs boyunca; ilk 1 sn hariç ortalama Mbps. */
    private double transfer(Listener l, boolean download, int n, long durationMs) throws Exception {
        AtomicLong bytes = new AtomicLong();
        AtomicLong warmBytes = new AtomicLong(-1);
        AtomicBoolean stop = new AtomicBoolean();
        final Exception[] err = {null};
        List<Thread> threads = new ArrayList<>();
        long start = System.currentTimeMillis();
        for (int i = 0; i < n; i++) {
            Thread th = new Thread(() -> {
                byte[] chunk = download ? null : new byte[256 * 1024];
                while (!stop.get() && !cancel.get()) {
                    try {
                        if (download) {
                            HttpURLConnection c = open(BASE + "__down?bytes=25000000");
                            readAll(c.getInputStream(), () -> stop.get() || cancel.get(), bytes);
                            c.disconnect();
                        } else {
                            HttpURLConnection c = open(BASE + "__up");
                            c.setDoOutput(true);
                            c.setRequestMethod("POST");
                            c.setRequestProperty("Content-Type", "application/octet-stream");
                            int total = 8 * 1024 * 1024;
                            c.setFixedLengthStreamingMode(total);
                            OutputStream o = c.getOutputStream();
                            int sent = 0;
                            while (sent < total && !stop.get() && !cancel.get()) {
                                int k = Math.min(chunk.length, total - sent);
                                o.write(chunk, 0, k);
                                sent += k;
                                bytes.addAndGet(k);
                            }
                            if (sent == total) {
                                o.close();
                                c.getResponseCode();
                            }
                            c.disconnect();
                        }
                    } catch (Exception e) {
                        if (!stop.get() && !cancel.get()) err[0] = e;
                        return;
                    }
                }
            }, download ? "hiz-indir" : "hiz-yukle");
            th.setDaemon(true);
            threads.add(th);
            th.start();
        }
        long warmAt = start + 1000;
        while (System.currentTimeMillis() - start < durationMs && !cancel.get()) {
            Thread.sleep(250);
            long now = System.currentTimeMillis();
            if (now >= warmAt && warmBytes.get() < 0) warmBytes.set(bytes.get());
            if (warmBytes.get() >= 0 && now > warmAt + 200)
                l.progress(download ? "down" : "up", (bytes.get() - warmBytes.get()) * 8.0 / ((now - warmAt) / 1000.0) / 1e6);
            if (err[0] != null && bytes.get() == 0) break;
        }
        stop.set(true);
        long end = System.currentTimeMillis();
        for (Thread th : threads) th.join(1500);
        if (bytes.get() == 0) throw new Exception(err[0] != null ? err[0].toString() : (download ? "indirme yapılamadı" : "yükleme yapılamadı"));
        long wb = Math.max(0, warmBytes.get());
        double secs = Math.max(0.5, (end - warmAt) / 1000.0);
        return (bytes.get() - wb) * 8.0 / secs / 1e6;
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(8000);
        c.setUseCaches(false);
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AnaEkran/1.0");
        return c;
    }

    interface Stop {
        boolean now();
    }

    private static void readAll(InputStream in, Stop stop) throws Exception {
        readAll(in, stop, null);
    }

    private static void readAll(InputStream in, Stop stop, AtomicLong counter) throws Exception {
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) {
            if (counter != null) counter.addAndGet(n);
            if (stop != null && stop.now()) break;
        }
        in.close();
    }
}
