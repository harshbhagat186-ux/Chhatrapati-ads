package com.chhatrapati.ads;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.os.Build;
import android.util.TypedValue;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;

/** Shared save-to-gallery handling: storage permission on old Android, completion toasts. */
public abstract class BaseActivity extends Activity {
    private static final int REQ_STORAGE = 7;

    private final List<Item> pending = new ArrayList<>();
    private final Set<Long> ours = new HashSet<>();

    private final BroadcastReceiver done = new BroadcastReceiver() {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
            if (!ours.remove(id)) return;
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            boolean ok = false;
            try (Cursor c = dm.query(new DownloadManager.Query().setFilterById(id))) {
                if (c != null && c.moveToFirst()) {
                    int col = c.getColumnIndex(DownloadManager.COLUMN_STATUS);
                    ok = col >= 0 && c.getInt(col) == DownloadManager.STATUS_SUCCESSFUL;
                }
            }
            Saver.toast(BaseActivity.this, ok ? L.t("✓ Saved to gallery", "✓ गैलरी में सेव हो गया")
                    : L.t("Download failed, please try again", "डाउनलोड नहीं हो पाया, फिर से कोशिश करें"));
            onSavedStateChanged();
        }
    };

    @Override
    protected void onCreate(android.os.Bundle state) {
        L.load(this);
        super.onCreate(state);
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(done, f, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(done, f);
        }
    }

    @Override
    protected void onStop() {
        unregisterReceiver(done);
        super.onStop();
    }

    protected void saveItems(List<Item> items) {
        if (items.isEmpty()) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pending.clear();
            pending.addAll(items);
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
            return;
        }
        try {
            List<Item> local = new ArrayList<>();
            for (Item it : items) {
                // Already on the phone (viewed or shared before): copy it, no second download.
                if (Fetcher.get(this).ready(it) != null) local.add(it);
                else ours.add(Saver.save(this, it));
            }
            Saver.toast(this, items.size() == 1 ? L.t("Saving…", "सेव हो रहा है…")
                    : L.t("Saving " + items.size() + " files…", items.size() + " फाइलें सेव हो रही हैं…"));
            if (!local.isEmpty()) {
                Executors.newSingleThreadExecutor().execute(() -> {
                    boolean ok = true;
                    for (Item it : local) {
                        try {
                            Saver.copyToGallery(this, it, Fetcher.get(this).ready(it));
                        } catch (Exception e) {
                            ok = false;
                        }
                    }
                    boolean fine = ok;
                    runOnUiThread(() -> {
                        Saver.toast(this, fine ? L.t("✓ Saved to gallery", "✓ गैलरी में सेव हो गया")
                                : L.t("Could not save, please try again", "सेव नहीं हो पाया, फिर से कोशिश करें"));
                        onSavedStateChanged();
                    });
                });
            }
        } catch (Exception e) {
            Saver.toast(this, L.t("Could not save: ", "सेव नहीं हो पाया: ") + e.getMessage());
        }
        onSavedStateChanged();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code != REQ_STORAGE) return;
        List<Item> items = new ArrayList<>(pending);
        pending.clear();
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            saveItems(items);
        } else {
            Saver.toast(this, L.t("Allow Storage permission to save to the gallery", "गैलरी में सेव करने के लिए Storage की अनुमति दें"));
        }
    }

    /**
     * Opens the Android share sheet with the full-HD file. Files already on the phone (today's ads are
     * fetched in the background when the app opens) are shared at once; otherwise a progress box shows
     * the download, and the same download is reused for playing and saving.
     */
    protected void shareItem(Item item) {
        File ready = Fetcher.get(this).ready(item);
        if (ready != null) {
            openShareSheet(item, ready);
            return;
        }
        String preparing = L.t("Preparing to share…", "शेयर के लिए तैयार हो रहा है…");
        final boolean[] cancelled = {false};
        AlertDialog box = new AlertDialog.Builder(this)
                .setMessage(preparing)
                .create();
        Fetcher.Listener l = new Fetcher.Listener() {
            @Override
            public void onProgress(int percent) {
                if (box.isShowing()) box.setMessage(preparing + (percent >= 0 ? "  " + percent + "%" : ""));
            }

            @Override
            public void onDone(File file) {
                if (cancelled[0] || isFinishing() || isDestroyed()) return;
                if (box.isShowing()) box.dismiss();
                if (file == null) {
                    Saver.toast(BaseActivity.this, L.t("Couldn't share, check internet", "शेयर नहीं हो पाया, इंटरनेट चेक करें"));
                } else {
                    openShareSheet(item, file);
                }
            }
        };
        box.setOnCancelListener(d -> {
            cancelled[0] = true;
            Fetcher.get(this).forget(l);
        });
        box.setOnDismissListener(d -> Fetcher.get(this).forget(l));
        box.setButton(DialogInterface.BUTTON_NEGATIVE, L.t("Cancel", "रद्द करें"), (d, w) -> {
            cancelled[0] = true;
            Fetcher.get(this).forget(l);
        });
        box.show();
        Fetcher.get(this).fetch(item, l);
    }

    private void openShareSheet(Item item, File f) {
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType(item.isVideo() ? "video/mp4" : "image/jpeg")
                .putExtra(Intent.EXTRA_STREAM, ShareProvider.uri(this, f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, L.t("Share via", "शेयर करें")));
    }

    /** Called when the saved markers may have changed. */
    protected void onSavedStateChanged() {}

    protected int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
