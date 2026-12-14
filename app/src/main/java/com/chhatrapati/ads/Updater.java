package com.chhatrapati.ads;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

/**
 * Updates the app: opens the new APK's link, so the phone's browser downloads it and Android's
 * installer offers "Update". Every build is signed with the same key (build-apk.yml), so it installs
 * over the old app without uninstalling. The app itself asks for no install permission: Play Protect
 * treats sideloaded apps that install APKs as possibly harmful.
 */
final class Updater {
    private Updater() {}

    static void start(Activity a, String apkUrl, int versionCode) {
        Saver.toast(a, L.t("Downloading the update… then tap it and choose Update",
                "अपडेट डाउनलोड हो रहा है… फिर उस पर टैप करके Update दबाएँ"));
        a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)));
    }
}
