package com.chhatrapati.ads;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.VideoView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Full-screen view of one photo or reel of a day, with prev/next and save-to-gallery. */
public class ViewerActivity extends BaseActivity {
    private final List<Item> items = new ArrayList<>();
    private int pos;

    private FrameLayout stage;
    private TextView title;
    private TextView counter;
    private Button save;

    static void open(Context ctx, List<Item> dayItems, int position) {
        JSONArray arr = new JSONArray();
        try {
            for (Item it : dayItems) {
                arr.put(new JSONObject()
                        .put("type", it.type).put("title", it.title).put("file", it.file)
                        .put("url", it.url).put("thumb", it.thumb).put("date", it.date).put("num", it.num));
            }
        } catch (Exception ignored) {
        }
        ctx.startActivity(new Intent(ctx, ViewerActivity.class)
                .putExtra("items", arr.toString())
                .putExtra("pos", position));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            JSONArray arr = new JSONArray(getIntent().getStringExtra("items"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                items.add(new Item(o.getString("date"), o));
            }
        } catch (Exception e) {
            finish();
            return;
        }
        pos = state != null ? state.getInt("pos") : getIntent().getIntExtra("pos", 0);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(4), dp(4), dp(4), dp(4));
        Button close = textButton("✕");
        close.setOnClickListener(v -> finish());
        top.addView(close);
        title = new TextView(this);
        title.setTextColor(Color.WHITE);
        title.setTextSize(15);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        Button prev = textButton("‹");
        prev.setOnClickListener(v -> go(-1));
        counter = new TextView(this);
        counter.setTextColor(Color.LTGRAY);
        Button next = textButton("›");
        next.setOnClickListener(v -> go(1));
        top.addView(prev);
        top.addView(counter);
        top.addView(next);
        root.addView(top);

        stage = new FrameLayout(this);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));

        save = new Button(this, null, android.R.attr.borderlessButtonStyle);
        save.setAllCaps(false);
        save.setTextColor(Color.WHITE);
        save.setTextSize(16);
        save.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable g = new GradientDrawable();
        g.setColor(MainActivity.BRAND);
        g.setCornerRadius(dp(26));
        save.setBackground(g);
        save.setOnClickListener(v -> {
            List<Item> one = new ArrayList<>();
            one.add(items.get(pos));
            saveItems(one);
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, dp(52));
        sp.setMargins(dp(16), dp(10), dp(16), dp(8));
        root.addView(save, sp);

        Button share = new Button(this, null, android.R.attr.borderlessButtonStyle);
        share.setAllCaps(false);
        share.setTextColor(Color.WHITE);
        share.setTextSize(16);
        share.setTypeface(Typeface.DEFAULT_BOLD);
        share.setText(L.t("➦ Share on WhatsApp / others", "➦ WhatsApp / दूसरे ऐप पर शेयर करें"));
        GradientDrawable sg = new GradientDrawable();
        sg.setColor(MainActivity.SHARE);
        sg.setCornerRadius(dp(26));
        share.setBackground(sg);
        share.setOnClickListener(v -> shareItem(items.get(pos)));
        LinearLayout.LayoutParams shp = new LinearLayout.LayoutParams(-1, dp(52));
        shp.setMargins(dp(16), 0, dp(16), dp(16));
        root.addView(share, shp);

        setContentView(root);
        render();
    }

    private Button textButton(String t) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(t);
        b.setTextSize(22);
        b.setTextColor(Color.WHITE);
        b.setMinWidth(dp(48));
        b.setMinimumWidth(dp(48));
        return b;
    }

    private void go(int delta) {
        int n = pos + delta;
        if (n < 0 || n >= items.size()) return;
        pos = n;
        render();
    }

    private Fetcher.Listener watching;

    /**
     * Shows the small preview at once, then the full-HD file. The full file is downloaded once into the
     * share folder and played or shown from there, so Share and Save afterwards need no new download.
     */
    private void render() {
        Item it = items.get(pos);
        title.setText(it.label() + "  " + it.title);
        counter.setText((pos + 1) + "/" + items.size());
        onSavedStateChanged();
        stage.removeAllViews();
        if (watching != null) Fetcher.get(this).forget(watching);

        ImageView preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        stage.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        if (!it.thumb.isEmpty()) ImageLoader.get(this).load(it.thumb, preview, 540);

        LinearLayout wait = new LinearLayout(this);
        wait.setOrientation(LinearLayout.VERTICAL);
        wait.setGravity(Gravity.CENTER);
        wait.addView(new ProgressBar(this), new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView pct = new TextView(this);
        pct.setTextColor(Color.WHITE);
        pct.setShadowLayer(4, 0, 0, Color.BLACK);
        pct.setGravity(Gravity.CENTER);
        wait.addView(pct);
        stage.addView(wait, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        final int shownPos = pos;
        watching = new Fetcher.Listener() {
            @Override
            public void onProgress(int percent) {
                if (percent >= 0) pct.setText(percent + "%");
            }

            @Override
            public void onDone(java.io.File file) {
                if (shownPos != pos || isFinishing() || isDestroyed()) return;
                if (file == null) {
                    wait.setVisibility(View.GONE);
                    Saver.toast(ViewerActivity.this, L.t("Couldn't load, check internet", "लोड नहीं हो पाया, इंटरनेट चेक करें"));
                    return;
                }
                if (it.isVideo()) {
                    VideoView video = new VideoView(ViewerActivity.this);
                    MediaController mc = new MediaController(ViewerActivity.this);
                    mc.setAnchorView(video);
                    video.setMediaController(mc);
                    video.setOnPreparedListener(mp -> {
                        wait.setVisibility(View.GONE);
                        preview.setVisibility(View.GONE);
                        mp.setLooping(true);
                        video.start();
                    });
                    video.setOnErrorListener((mp, what, extra) -> {
                        wait.setVisibility(View.GONE);
                        Saver.toast(ViewerActivity.this, L.t("Video couldn't play", "वीडियो नहीं चल पाया"));
                        return true;
                    });
                    video.setVideoPath(file.getPath());
                    stage.addView(video, 0, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
                } else {
                    wait.setVisibility(View.GONE);
                    ImageLoader.get(ViewerActivity.this).loadFile(file, preview, 1080);
                }
            }
        };
        Fetcher.get(this).fetch(it, watching);
    }

    @Override
    protected void onDestroy() {
        if (watching != null) Fetcher.get(this).forget(watching);
        super.onDestroy();
    }

    @Override
    protected void onSavedStateChanged() {
        if (save == null || items.isEmpty()) return;
        Item it = items.get(pos);
        save.setText((Saver.isSaved(this, it) ? L.t("✓ Saved • Save again", "✓ सेव हुआ • फिर से सेव करें")
                : L.t("⬇ Save to gallery", "⬇ गैलरी में सेव करें"))
                + (it.isVideo() ? "  (1080×1920)" : "  (1080×1920)"));
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("pos", pos);
    }
}
