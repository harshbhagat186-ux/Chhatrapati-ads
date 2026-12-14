package com.chhatrapati.ads;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Downloads the full-HD file of an ad once into the app's share folder, and reuses it for playing,
 * sharing and saving. A file that is already downloading is not fetched a second time: later callers
 * just wait for the same download. Today's ads are fetched in the background when the app opens,
 * so Share is instant by the time the user taps it.
 */
final class Fetcher {
    interface Listener {
        /** percent is 0-100, or -1 when the size is unknown. Called on the main thread. */
        void onProgress(int percent);

        /** file is null when the download failed. Called on the main thread. */
        void onDone(File file);
    }

    private static Fetcher instance;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    // Two at a time: what the user tapped is never stuck behind a long background queue.
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Map<String, List<Listener>> running = new HashMap<>();
    private final Map<String, Integer> progress = new HashMap<>();

    static synchronized Fetcher get(Context ctx) {
        if (instance == null) instance = new Fetcher(ctx.getApplicationContext());
        return instance;
    }

    private Fetcher(Context app) {
        this.app = app;
    }

    /** The finished file, or null if it hasn't been downloaded yet. */
    File ready(Item item) {
        File f = ShareProvider.file(app, item);
        return f.exists() && f.length() > 0 ? f : null;
    }

    /** Starts (or joins) the download of item. listener may be null for a background fetch. */
    synchronized void fetch(Item item, Listener listener) {
        File done = ready(item);
        if (done != null) {
            if (listener != null) main.post(() -> listener.onDone(done));
            return;
        }
        String key = item.key();
        List<Listener> waiting = running.get(key);
        if (waiting != null) {
            if (listener != null) {
                waiting.add(listener);
                Integer p = progress.get(key);
                if (p != null) main.post(() -> listener.onProgress(p));
            }
            return;
        }
        waiting = new ArrayList<>();
        if (listener != null) waiting.add(listener);
        running.put(key, waiting);
        pool.execute(() -> {
            File f = ShareProvider.file(app, item);
            File result = null;
            try {
                download(item.url, f, key);
                result = f;
            } catch (Exception ignored) {
            }
            finish(key, result);
        });
    }

    /** Stops telling listener about progress (e.g. the screen was closed); the download carries on. */
    synchronized void forget(Listener listener) {
        for (List<Listener> l : running.values()) l.remove(listener);
    }

    private void finish(String key, File result) {
        List<Listener> waiting;
        synchronized (this) {
            waiting = running.remove(key);
            progress.remove(key);
        }
        if (waiting == null) return;
        main.post(() -> {
            for (Listener l : waiting) l.onDone(result);
        });
    }

    private void report(String key, int percent) {
        List<Listener> copy;
        synchronized (this) {
            Integer old = progress.get(key);
            if (old != null && old == percent) return;
            progress.put(key, percent);
            List<Listener> l = running.get(key);
            if (l == null || l.isEmpty()) return;
            copy = new ArrayList<>(l);
        }
        main.post(() -> {
            for (Listener l : copy) l.onProgress(percent);
        });
    }

    private void download(String url, File dest, String key) throws IOException {
        File tmp = new File(dest.getPath() + ".part");
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            HttpURLConnection c;
            try {
                c = Net.open(url);
            } catch (IOException e) {
                last = e;
                continue;
            }
            try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                long total = c.getContentLengthLong(), got = 0;
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    got += n;
                    report(key, total > 0 ? (int) (got * 100 / total) : -1);
                }
                if (total > 0 && got != total) throw new IOException("short read");
                out.getFD().sync();
            } catch (IOException e) {
                last = e;
                continue;
            } finally {
                c.disconnect();
            }
            if (!tmp.renameTo(dest)) throw new IOException("rename failed");
            return;
        }
        tmp.delete();
        throw last != null ? last : new IOException("download failed");
    }

    /** Deletes downloaded files older than maxDays from the app's caches. */
    static void trim(Context ctx, int maxDays) {
        long cutoff = System.currentTimeMillis() - maxDays * 86400000L;
        for (String sub : new String[]{"share", "img"}) {
            File[] files = new File(ctx.getCacheDir(), sub).listFiles();
            if (files == null) continue;
            for (File f : files) if (f.lastModified() < cutoff) f.delete();
        }
    }
}
