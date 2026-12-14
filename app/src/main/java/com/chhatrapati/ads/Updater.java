package com.chhatrapati.ads;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.util.concurrent.Executors;

/**
 * Updates the app from inside: downloads the new APK and opens Android's installer on it, so the
 * user only taps "Update". Works because every build is signed with the same key (build-apk.yml).
 */
final class Updater {
    private Updater() {}

    static void start(Activity a, String apkUrl, int versionCode) {
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            // One time only: Android asks the user to allow this app to install its own updates.
            new AlertDialog.Builder(a)
                    .setMessage(L.t("To update itself, the app needs one permission. On the next screen, switch on \"Allow from this source\", then come back and tap Update again.",
                            "ऐप को खुद अपडेट होने के लिए एक अनुमति चाहिए। अगली स्क्रीन पर \"Allow from this source\" चालू करें, फिर वापस आकर दोबारा अपडेट दबाएँ।"))
                    .setPositiveButton(L.t("Continue", "आगे बढ़ें"), (d, w) -> a.startActivity(
                            new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()))))
                    .setNegativeButton(L.t("Later", "बाद में"), null)
                    .show();
            return;
        }
        String downloading = L.t("Downloading the update…", "अपडेट डाउनलोड हो रहा है…");
        AlertDialog box = new AlertDialog.Builder(a).setMessage(downloading).setCancelable(false).show();
        Executors.newSingleThreadExecutor().execute(() -> {
            File dir = new File(a.getCacheDir(), "share");
            dir.mkdirs();
            File apk = new File(dir, "ChhatrapatiAds-" + versionCode + ".apk");
            boolean ok = apk.exists() && apk.length() > 0;
            if (!ok) {
                File tmp = new File(apk.getPath() + ".part");
                try {
                    HttpURLConnection c = Net.open(apkUrl);
                    try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(tmp)) {
                        long total = c.getContentLengthLong(), got = 0;
                        int last = -1;
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                            got += n;
                            int pct = total > 0 ? (int) (got * 100 / total) : -1;
                            if (pct != last && pct >= 0) {
                                last = pct;
                                a.runOnUiThread(() -> box.setMessage(downloading + "  " + pct + "%"));
                            }
                        }
                    } finally {
                        c.disconnect();
                    }
                    ok = tmp.renameTo(apk);
                } catch (Exception e) {
                    tmp.delete();
                }
            }
            boolean done = ok;
            a.runOnUiThread(() -> {
                if (box.isShowing()) box.dismiss();
                if (!done) {
                    Saver.toast(a, L.t("Update couldn't download, check internet", "अपडेट डाउनलोड नहीं हो पाया, इंटरनेट चेक करें"));
                    return;
                }
                Intent install = new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(ShareProvider.uri(a, apk), "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                a.startActivity(install);
            });
        });
    }
}
