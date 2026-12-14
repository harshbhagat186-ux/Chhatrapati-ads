package com.chhatrapati.ads;

import android.app.DownloadManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.media.MediaScannerConnection;
import android.os.Environment;
import android.provider.MediaStore;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Saves the original full-HD file straight into the phone gallery
 * (Pictures/Chhatrapati for photos, Movies/Chhatrapati for reels) via the system DownloadManager.
 */
final class Saver {
    static final String FOLDER = "Chhatrapati";
    private static final String PREFS = "saved";

    private Saver() {}

    static long save(Context ctx, Item item) {
        DownloadManager dm = (DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(item.url));
        r.setTitle(item.title);
        r.setDescription("Chhatrapati Bullion " + item.date);
        r.setMimeType(item.isVideo() ? "video/mp4" : mimeFor(item.file));
        r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        String dir = item.isVideo() ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES;
        r.setDestinationInExternalPublicDir(dir, FOLDER + "/" + item.date + "_" + item.file);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            //noinspection deprecation
            r.allowScanningByMediaScanner();
        }
        long id = dm.enqueue(r);
        prefs(ctx).edit().putBoolean(item.key(), true).apply();
        return id;
    }

    /** Copies a file that is already on the phone into the gallery: instant, no second download. */
    static void copyToGallery(Context ctx, Item item, File src) throws IOException {
        String name = item.date + "_" + item.file;
        String mime = item.isVideo() ? "video/mp4" : mimeFor(item.file);
        String dir = item.isVideo() ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentResolver cr = ctx.getContentResolver();
            Uri table = item.isVideo()
                    ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    : MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, dir + "/" + FOLDER);
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri uri = cr.insert(table, v);
            if (uri == null) throw new IOException("no media entry");
            try (InputStream in = new FileInputStream(src); OutputStream out = cr.openOutputStream(uri)) {
                if (out == null) throw new IOException("no output");
                copy(in, out);
            } catch (IOException e) {
                cr.delete(uri, null, null);
                throw e;
            }
            v.clear();
            v.put(MediaStore.MediaColumns.IS_PENDING, 0);
            cr.update(uri, v, null, null);
        } else {
            File folder = new File(Environment.getExternalStoragePublicDirectory(dir), FOLDER);
            folder.mkdirs();
            File dest = new File(folder, name);
            try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dest)) {
                copy(in, out);
            }
            MediaScannerConnection.scanFile(ctx, new String[]{dest.getPath()}, new String[]{mime}, null);
        }
        prefs(ctx).edit().putBoolean(item.key(), true).apply();
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
    }

    static boolean isSaved(Context ctx, Item item) {
        return prefs(ctx).getBoolean(item.key(), false);
    }

    static void toast(Context ctx, String msg) {
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show();
    }

    private static String mimeFor(String file) {
        String f = file.toLowerCase();
        if (f.endsWith(".jpg") || f.endsWith(".jpeg")) return "image/jpeg";
        if (f.endsWith(".webp")) return "image/webp";
        return "image/png";
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
