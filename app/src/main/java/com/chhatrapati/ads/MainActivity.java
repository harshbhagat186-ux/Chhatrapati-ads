package com.chhatrapati.ads;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.Executors;

public class MainActivity extends BaseActivity {
    static final int BRAND = Color.parseColor("#B3261E");
    static final int INK = Color.parseColor("#1A237E");
    static final int SHARE = Color.parseColor("#1E8E4E");

    private static final String INDEX_URL =
            "https://raw.githubusercontent.com/" + BuildConfig.REPO + "/main/index.json";

    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout list;
    private TextView status;
    private ProgressBar spinner;
    private TextView updateBanner;
    private Item.Index index;
    private final List<Runnable> savedRefreshers = new ArrayList<>();
    private ScrollView scroll;
    private boolean updateOffered;
    private String shownJson;
    private int daysShown;
    /** Days added to the screen at a time; more are added as the user scrolls down. */
    private static final int DAYS_PER_STEP = 3;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.addView(header());

        updateBanner = new TextView(this);
        updateBanner.setBackgroundColor(Color.parseColor("#FFF3C4"));
        updateBanner.setTextColor(INK);
        updateBanner.setPadding(dp(16), dp(10), dp(16), dp(10));
        updateBanner.setText(L.t("New version available: tap here to update",
                "नया वर्ज़न उपलब्ध है: अपडेट करने के लिए यहाँ टैप करें"));
        updateBanner.setVisibility(View.GONE);
        root.addView(updateBanner);

        spinner = new ProgressBar(this);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(36), dp(36));
        sp.gravity = Gravity.CENTER_HORIZONTAL;
        sp.topMargin = dp(12);
        root.addView(spinner, sp);

        status = new TextView(this);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(24), dp(8), dp(24), dp(8));
        status.setTextColor(Color.DKGRAY);
        status.setVisibility(View.GONE);
        root.addView(status);

        scroll = new ScrollView(this);
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> addMoreDaysIfNeeded());
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(10), dp(4), dp(10), dp(24));
        // After each layout, fill the screen (and a screen more) with days if the list is still short.
        list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> list.post(this::addMoreDaysIfNeeded));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);

        String cached = prefs().getString("index", null);
        if (cached != null) {
            try {
                show(Item.Index.parse(cached));
                shownJson = cached;
            } catch (Exception ignored) {
            }
        }
        refresh();
        Executors.newSingleThreadExecutor().execute(() -> Fetcher.trim(this, 10));
        Reminder.schedule(this);
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 8);
        }
    }

    private View header() {
        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(BRAND);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(10), dp(8), dp(10));

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        bar.addView(logo, new LinearLayout.LayoutParams(dp(44), dp(44)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(12), 0, 0, 0);
        TextView t = new TextView(this);
        t.setText("Chhatrapati Bullion");
        t.setTextColor(Color.WHITE);
        t.setTextSize(19);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        TextView s = new TextView(this);
        s.setText(L.t("Daily ads • Full HD • Share", "रोज़ के ऐड • Full HD • शेयर"));
        s.setTextColor(Color.parseColor("#FFE9A8"));
        s.setTextSize(13);
        titles.addView(t);
        titles.addView(s);
        bar.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));

        Button lang = new Button(this, null, android.R.attr.borderlessButtonStyle);
        lang.setText(L.isHindi() ? "English" : "हिंदी");
        lang.setAllCaps(false);
        lang.setTextColor(Color.WHITE);
        lang.setTextSize(14);
        GradientDrawable lb = new GradientDrawable();
        lb.setStroke(dp(1), Color.WHITE);
        lb.setCornerRadius(dp(16));
        lang.setBackground(lb);
        lang.setPadding(dp(10), 0, dp(10), 0);
        lang.setMinHeight(dp(32));
        lang.setMinimumHeight(dp(32));
        lang.setOnClickListener(v -> {
            L.toggle(this);
            recreate();
        });
        bar.addView(lang, new LinearLayout.LayoutParams(-2, dp(32)));

        Button refresh = new Button(this, null, android.R.attr.borderlessButtonStyle);
        refresh.setText("⟳");
        refresh.setTextSize(24);
        refresh.setTextColor(Color.WHITE);
        refresh.setOnClickListener(v -> refresh());
        bar.addView(refresh, new LinearLayout.LayoutParams(dp(56), dp(48)));
        return bar;
    }

    private void refresh() {
        spinner.setVisibility(View.VISIBLE);
        status.setVisibility(View.GONE);
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                String json = Net.getText(INDEX_URL + "?t=" + System.currentTimeMillis() / 60000);
                Item.Index idx = Item.Index.parse(json);
                prefs().edit().putString("index", json).apply();
                main.post(() -> {
                    spinner.setVisibility(View.GONE);
                    // Same list as on screen: keep it (no flicker, no reloading of pictures).
                    if (index == null || !json.equals(shownJson)) {
                        shownJson = json;
                        show(idx);
                    }
                    prefetchNewestDay();
                });
            } catch (Exception e) {
                main.post(() -> {
                    spinner.setVisibility(View.GONE);
                    status.setText(index == null
                            ? L.t("Couldn't load the list. Check internet and tap ⟳.", "लिस्ट लोड नहीं हो पाई। इंटरनेट चेक करें और ⟳ दबाएँ।")
                            : L.t("No internet, showing the saved list.", "इंटरनेट नहीं है, पुरानी लिस्ट दिख रही है।"));
                    status.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    private void show(Item.Index idx) {
        index = idx;
        list.removeAllViews();
        savedRefreshers.clear();
        if (idx.days.isEmpty()) {
            status.setText(L.t("No batches yet.", "अभी कोई बैच नहीं है।"));
            status.setVisibility(View.VISIBLE);
        }
        // Only the newest few days are built now; older ones are added while scrolling down.
        daysShown = 0;
        addDays(DAYS_PER_STEP);

        int mine = 0;
        try {
            mine = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Exception ignored) {
        }
        if (idx.appVersionCode > mine && !idx.appApkUrl.isEmpty()) {
            updateBanner.setVisibility(View.VISIBLE);
            updateBanner.setOnClickListener(v -> Updater.start(this, idx.appApkUrl, idx.appVersionCode));
            if (!updateOffered) {
                updateOffered = true;
                new android.app.AlertDialog.Builder(this)
                        .setTitle(L.t("New version available", "नया वर्ज़न उपलब्ध है"))
                        .setMessage(L.t("Update the app now? Your ads and settings stay as they are.",
                                "ऐप अभी अपडेट करें? आपके ऐड और सेटिंग वैसे ही रहेंगे।"))
                        .setPositiveButton(L.t("Update", "अपडेट करें"), (d, w) -> Updater.start(this, idx.appApkUrl, idx.appVersionCode))
                        .setNegativeButton(L.t("Later", "बाद में"), null)
                        .show();
            }
        } else {
            updateBanner.setVisibility(View.GONE);
        }
    }

    private void addDays(int n) {
        if (index == null) return;
        int end = Math.min(index.days.size(), daysShown + n);
        for (; daysShown < end; daysShown++) list.addView(dayCard(index.days.get(daysShown)));
    }

    private void addMoreDaysIfNeeded() {
        if (index == null || daysShown >= index.days.size() || list.getHeight() == 0) return;
        int screen = getResources().getDisplayMetrics().heightPixels;
        if (scroll.getScrollY() + scroll.getHeight() + screen > list.getHeight()) {
            addDays(DAYS_PER_STEP);
        }
    }

    /** Fetches the newest day's full-HD files in the background so Share opens at once. */
    private void prefetchNewestDay() {
        if (index == null || index.days.isEmpty()) return;
        List<Item> items = new ArrayList<>(index.days.get(0).items);
        // Reels first: they are the slow ones to share.
        items.sort((a, b) -> Boolean.compare(!a.isVideo(), !b.isVideo()));
        for (Item it : items) Fetcher.get(this).fetch(it, null);
    }

    private View dayCard(Item.Day day) {
        List<Item> photos = new ArrayList<>();
        List<Item> videos = new ArrayList<>();
        for (Item it : day.items) (it.isVideo() ? videos : photos).add(it);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(14));
        card.setBackground(bg);
        card.setElevation(dp(2));
        card.setClipToOutline(true);
        card.setPadding(0, 0, 0, dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        card.setLayoutParams(lp);

        // Date heading strip
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackgroundColor(BRAND);
        head.setPadding(dp(14), dp(10), dp(10), dp(10));
        LinearLayout dates = new LinearLayout(this);
        dates.setOrientation(LinearLayout.VERTICAL);
        TextView date = new TextView(this);
        date.setText("📅  " + prettyDate(day.date));
        date.setTextSize(17);
        date.setTypeface(Typeface.DEFAULT_BOLD);
        date.setTextColor(Color.WHITE);
        TextView count = new TextView(this);
        count.setText(photos.size() + L.t(" posters · ", " पोस्टर · ") + videos.size() + L.t(" reels", " रील"));
        count.setTextColor(Color.parseColor("#FFE9A8"));
        count.setTextSize(13);
        dates.addView(date);
        dates.addView(count);
        head.addView(dates, new LinearLayout.LayoutParams(0, -2, 1f));
        Button all = pillButton(L.t("⬇ Save all", "⬇ सब सेव करें"));
        GradientDrawable ab = new GradientDrawable();
        ab.setColor(Color.WHITE);
        ab.setCornerRadius(dp(20));
        all.setBackground(ab);
        all.setTextColor(BRAND);
        all.setOnClickListener(v -> saveItems(day.items));
        head.addView(all);
        card.addView(head);

        if (!photos.isEmpty()) {
            card.addView(sectionLabel(L.t("Posters", "पोस्टर") + " (" + photos.size() + ")  ›"));
            card.addView(row(day, photos, 1920f / 1080f));
        }
        if (!videos.isEmpty()) {
            card.addView(sectionLabel(L.t("Reels", "रील") + " (" + videos.size() + ")  ›"));
            card.addView(row(day, videos, 1920f / 1080f));
        }
        return card;
    }

    /** One sideways-scrolling row of tiles; about 2.3 tiles fit so the next one peeks in. */
    private View row(Item.Day day, List<Item> items, float ratio) {
        int tileWidth = Math.round((getResources().getDisplayMetrics().widthPixels - dp(20)) / 2.3f);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(this);
        strip.setPadding(dp(8), 0, dp(8), 0);
        for (Item it : items) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(tileWidth, -2);
            p.setMargins(dp(4), dp(4), dp(4), dp(4));
            strip.addView(tile(day, it, ratio, tileWidth), p);
        }
        scroll.addView(strip);
        return scroll;
    }

    private View tile(Item.Day day, Item item, float ratio, int width) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView label = new TextView(this);
        label.setText(item.label());
        label.setTextColor(INK);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextSize(13);
        label.setSingleLine(true);
        label.setPadding(dp(2), 0, 0, dp(4));
        box.addView(label);

        AspectFrame frame = new AspectFrame(this, ratio);
        GradientDrawable ph = new GradientDrawable();
        ph.setColor(Color.parseColor("#F6E7C8"));
        ph.setCornerRadius(dp(8));
        frame.setBackground(ph);
        frame.setClipToOutline(true);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(img, new FrameLayout.LayoutParams(-1, -1));
        if (!item.thumb.isEmpty()) ImageLoader.get(this).load(item.thumb, img, width);
        if (item.isVideo()) {
            TextView play = new TextView(this);
            play.setText("▶");
            play.setTextSize(26);
            play.setTextColor(Color.WHITE);
            play.setGravity(Gravity.CENTER);
            GradientDrawable c = new GradientDrawable();
            c.setShape(GradientDrawable.OVAL);
            c.setColor(Color.parseColor("#99000000"));
            play.setBackground(c);
            frame.addView(play, new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER));
        }
        frame.setOnClickListener(v -> ViewerActivity.open(this, day.items, day.items.indexOf(item)));
        box.addView(frame);

        TextView name = new TextView(this);
        name.setText(item.title);
        name.setTextColor(Color.GRAY);
        name.setTextSize(12);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(dp(2), dp(4), 0, 0);
        box.addView(name);

        Button save = pillButton("");
        Runnable mark = () -> save.setText(Saver.isSaved(this, item) ? L.t("✓ Saved", "✓ सेव हुआ") : L.t("⬇ Save", "⬇ सेव करें"));
        mark.run();
        savedRefreshers.add(mark);
        save.setOnClickListener(v -> {
            List<Item> one = new ArrayList<>();
            one.add(item);
            saveItems(one);
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(40));
        sp.topMargin = dp(6);
        box.addView(save, sp);

        Button share = pillButton(L.t("➦ Share", "➦ शेयर करें"));
        ((GradientDrawable) share.getBackground()).setColor(SHARE);
        share.setOnClickListener(v -> shareItem(item));
        LinearLayout.LayoutParams shp = new LinearLayout.LayoutParams(-1, dp(40));
        shp.topMargin = dp(6);
        box.addView(share, shp);
        return box;
    }

    private Button pillButton(String text) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setPadding(dp(14), 0, dp(14), 0);
        b.setMinHeight(dp(36));
        b.setMinimumHeight(dp(36));
        GradientDrawable g = new GradientDrawable();
        g.setColor(BRAND);
        g.setCornerRadius(dp(20));
        b.setBackground(g);
        return b;
    }

    private TextView sectionLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(BRAND);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(14), dp(12), 0, dp(4));
        return t;
    }

    static String prettyDate(String ymd) {
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            in.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
            Date d = in.parse(ymd);
            String today = in.format(new Date());
            SimpleDateFormat out = new SimpleDateFormat("d MMM yyyy, EEEE", L.isHindi() ? new Locale("hi", "IN") : Locale.ENGLISH);
            out.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
            return (ymd.equals(today) ? L.t("Today • ", "आज • ") : "") + out.format(d);
        } catch (Exception e) {
            return ymd;
        }
    }

    /** e.g. "27 Oct" */
    static String shortDate(String ymd) {
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            SimpleDateFormat out = new SimpleDateFormat("d MMM", L.isHindi() ? new Locale("hi", "IN") : Locale.ENGLISH);
            return out.format(in.parse(ymd));
        } catch (Exception e) {
            return ymd;
        }
    }

    @Override
    protected void onSavedStateChanged() {
        for (Runnable r : savedRefreshers) r.run();
    }

    @Override
    protected void onResume() {
        super.onResume();
        onSavedStateChanged();
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("main", MODE_PRIVATE);
    }

}
