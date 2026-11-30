package com.bandbadge.clone;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.function.IntConsumer;

public class MainActivity extends Activity {

    private static final int BG = 0xFF0E1013;
    private static final int CARD = 0xFF181B20;
    private static final int SEG = 0xFF262A31;
    private static final int FG = 0xFFE8EAED;
    private static final int MUTED = 0xFF9AA0A6;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private static final String[] PALETTE_NAMES = {"Emerald Teal", "Magenta", "Signal Red", "Sky Blue"};
    private static final int[] PALETTE_COLORS = {0xFF1DE9B6, 0xFFE20074, 0xFFFF5252, 0xFF4FC3F7};
    private static final String[] STYLE_DESC = {
            "Carrier-style label such as 5G UC, 5G UW, 5G+ or LTE",
            "Just the band, such as n41 or B2",
            "Network type on top, band underneath"};
    private static final String[] DETAIL_LABELS = {"Carrier", "Network", "Band", "Channel", "Signal", "SINR", "Service"};

    private Prefs prefs;
    private int accent;
    private final Handler h = new Handler(Looper.getMainLooper());

    private LinearLayout liveView;
    private LinearLayout settingsView;
    private TextView tabLive;
    private TextView tabSettings;
    private TextView previewLabel;
    private TextView permHint;
    private TextView toggleBtn;
    private ImageView previewImg;
    private TextView[] detailValues;

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        accent = PALETTE_COLORS[Math.max(0, Math.min(prefs.palette(), PALETTE_COLORS.length - 1))];

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });

        TextView title = text("BandBadge", 26, FG, true);
        title.setPadding(dp(20), dp(16), dp(20), dp(8));
        root.addView(title);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(16), 0, dp(16), dp(8));
        tabLive = makeTab("Live", 0);
        tabSettings = makeTab("Settings", 1);
        tabs.addView(tabLive, tabParams());
        tabs.addView(tabSettings, tabParams());
        root.addView(tabs);

        liveView = buildLive();
        settingsView = buildSettings();
        FrameLayout holder = new FrameLayout(this);
        holder.addView(liveView, new FrameLayout.LayoutParams(MATCH, WRAP));
        holder.addView(settingsView, new FrameLayout.LayoutParams(MATCH, WRAP));
        ScrollView sv = new ScrollView(this);
        sv.addView(holder);
        root.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        setContentView(root);
        showTab(0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        h.post(tick);
    }

    @Override
    protected void onPause() {
        h.removeCallbacks(tick);
        super.onPause();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refreshLive();
            h.postDelayed(this, 1000);
        }
    };

    // ------------------------------------------------------------------ live tab

    private LinearLayout buildLive() {
        LinearLayout col = column();

        LinearLayout preview = card();
        preview.setGravity(Gravity.CENTER_HORIZONTAL);
        previewImg = new ImageView(this);
        previewImg.setBackground(rounded(0xFF000000, 18));
        previewImg.setPadding(dp(14), dp(14), dp(14), dp(14));
        preview.addView(previewImg, new LinearLayout.LayoutParams(dp(88), dp(88)));
        previewLabel = text("Not running", 20, FG, true);
        previewLabel.setGravity(Gravity.CENTER);
        add(preview, previewLabel, 12);
        TextView sub = text("Previewing status bar indicator", 13, MUTED, false);
        sub.setGravity(Gravity.CENTER);
        add(preview, sub, 2);
        add(col, preview, 8);

        toggleBtn = text("Start badge", 16, onAccent(), true);
        toggleBtn.setGravity(Gravity.CENTER);
        toggleBtn.setBackground(rounded(accent, 16));
        toggleBtn.setPadding(dp(16), dp(14), dp(16), dp(14));
        toggleBtn.setOnClickListener(v -> onToggle());
        add(col, toggleBtn, 12);

        permHint = text("", 13, MUTED, false);
        permHint.setVisibility(View.GONE);
        add(col, permHint, 8);

        LinearLayout details = card();
        detailValues = new TextView[DETAIL_LABELS.length];
        for (int i = 0; i < DETAIL_LABELS.length; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(6), 0, dp(6));
            TextView k = text(DETAIL_LABELS[i], 14, MUTED, false);
            TextView v = text("\u2014", 14, FG, true);
            v.setGravity(Gravity.END);
            detailValues[i] = v;
            row.addView(k, new LinearLayout.LayoutParams(0, WRAP, 1f));
            row.addView(v, new LinearLayout.LayoutParams(0, WRAP, 2f));
            details.addView(row);
        }
        add(col, details, 12);
        return col;
    }

    private void refreshLive() {
        MonitorService svc = MonitorService.instance;
        boolean running = svc != null;
        toggleBtn.setText(running ? "Stop badge" : "Start badge");

        StringBuilder hint = new StringBuilder();
        if (!hasPerms()) hint.append("Needs Phone and Location permission to read the band. ");
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && !nm.areNotificationsEnabled()) {
            hint.append("Notifications are off, so the status bar icon can't show.");
        }
        permHint.setText(hint.toString().trim());
        permHint.setVisibility(hint.length() == 0 ? View.GONE : View.VISIBLE);

        BandCalculator.Result r = MonitorService.lastResult;
        Snapshot s = MonitorService.lastSnapshot;
        if (!running || r == null || s == null) {
            previewImg.setImageBitmap(null);
            previewLabel.setText(running ? "Reading network\u2026" : "Not running");
            for (TextView t : detailValues) t.setText("\u2014");
            return;
        }

        List<String> lines = BandCalculator.lines(r, prefs.style(), prefs.combineMno(), false,
                BandCalculator.mnoLabel(r, s.operatorName, prefs.mnoFormat()));
        previewImg.setImageBitmap(BadgeRenderer.render(lines, 96));
        previewLabel.setText(String.join(" ", r.classic));

        String carrier = s.operatorName.isEmpty() ? "\u2014" : s.operatorName;
        if (!s.operatorNumeric.isEmpty()) carrier += " (" + s.operatorNumeric + ")";
        detailValues[0].setText(carrier);
        detailValues[1].setText(String.join(" ", r.classic) + (s.nsa ? " \u00b7 NSA" : ""));
        String band = r.bandText.isEmpty() ? "\u2014" : r.bandText;
        if (!r.bandClass.isEmpty()) band += " \u00b7 " + r.bandClass;
        detailValues[2].setText(band);
        detailValues[3].setText(r.arfcn == Snapshot.NA ? "\u2014" : (r.nr ? "NR-ARFCN " : "EARFCN ") + r.arfcn);
        detailValues[4].setText(r.rsrp == Snapshot.NA ? "\u2014" : r.rsrp + " dBm");
        detailValues[5].setText(r.sinr == Snapshot.NA ? "\u2014" : r.sinr + " dB");
        detailValues[6].setText(r.inService ? "In service" : (r.gen.equals("SOS") ? "Emergency only" : "Out of service"));
    }

    private boolean hasPerms() {
        return checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private void onToggle() {
        MonitorService svc = MonitorService.instance;
        if (svc != null) {
            svc.shutdown();
            refreshLive();
            return;
        }
        if (!hasPerms()) {
            String[] perms = Build.VERSION.SDK_INT >= 33
                    ? new String[]{Manifest.permission.READ_PHONE_STATE, Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.POST_NOTIFICATIONS}
                    : new String[]{Manifest.permission.READ_PHONE_STATE, Manifest.permission.ACCESS_FINE_LOCATION};
            requestPermissions(perms, 1);
            return;
        }
        try {
            startForegroundService(new Intent(this, MonitorService.class));
        } catch (RuntimeException e) {
            Toast.makeText(this, "Couldn't start: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
        h.postDelayed(this::refreshLive, 500);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (hasPerms()) onToggle();
        else Toast.makeText(this, "Phone and Location permission are needed to read the band.", Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------------ settings tab

    private LinearLayout buildSettings() {
        LinearLayout col = column();

        add(col, section("Status bar icon style"), 8);
        LinearLayout styleCard = card();
        final TextView styleDesc = text(STYLE_DESC[clamp(prefs.style(), 0, 2)], 13, MUTED, false);
        styleCard.addView(segmented(new String[]{"Classic", "Band", "Stacked"}, prefs.style(), i -> {
            prefs.setStyle(i);
            styleDesc.setText(STYLE_DESC[i]);
            applyChange();
        }));
        add(styleCard, styleDesc, 10);
        add(col, styleCard, 6);

        add(col, section("Carrier (MNO)"), 16);
        LinearLayout mnoCard = card();
        mnoCard.addView(switchRow("Combine MNO inside status icon",
                "Off keeps MNO separate so the badge stays uncramped",
                prefs.combineMno(), (b, on) -> {
                    prefs.setCombineMno(on);
                    applyChange();
                }));
        add(mnoCard, text("MNO label format", 14, MUTED, false), 14);
        add(mnoCard, segmented(new String[]{"Short (TMO / VZW / ATT)", "Letter (T / V / A)"},
                prefs.mnoFormat(), i -> {
                    prefs.setMnoFormat(i);
                    applyChange();
                }), 6);
        add(col, mnoCard, 6);

        add(col, section("Always-on display"), 16);
        LinearLayout aodCard = card();
        aodCard.addView(switchRow("AOD: 5G / LTE only",
                "On AOD show only 5G or LTE (hide UC, UW, MB and band)",
                prefs.aodSimple(), (b, on) -> {
                    prefs.setAodSimple(on);
                    applyChange();
                }));
        add(col, aodCard, 6);

        add(col, section("Appearance & colors"), 16);
        LinearLayout palCard = card();
        LinearLayout swatches = new LinearLayout(this);
        swatches.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < PALETTE_COLORS.length; i++) {
            final int idx = i;
            View dot = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(PALETTE_COLORS[i]);
            if (i == prefs.palette()) g.setStroke(dp(3), Color.WHITE);
            dot.setBackground(g);
            dot.setOnClickListener(v -> {
                prefs.setPalette(idx);
                recreate();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
            lp.setMargins(0, 0, dp(14), 0);
            swatches.addView(dot, lp);
        }
        palCard.addView(swatches);
        add(palCard, text(PALETTE_NAMES[clamp(prefs.palette(), 0, PALETTE_NAMES.length - 1)], 13, MUTED, false), 10);
        add(col, palCard, 6);

        TextView foot = text("No internet permission, no analytics, no ads. Settings never leave this phone.",
                12, MUTED, false);
        add(col, foot, 16);
        return col;
    }

    private void applyChange() {
        MonitorService svc = MonitorService.instance;
        if (svc != null) svc.refreshNow();
        refreshLive();
    }

    // ------------------------------------------------------------------ small UI helpers

    private TextView makeTab(String label, int index) {
        TextView t = text(label, 15, FG, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(10), dp(12), dp(10));
        t.setOnClickListener(v -> showTab(index));
        return t;
    }

    private LinearLayout.LayoutParams tabParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        return lp;
    }

    private void showTab(int i) {
        liveView.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
        settingsView.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
        paintTab(tabLive, i == 0);
        paintTab(tabSettings, i == 1);
    }

    private void paintTab(TextView t, boolean on) {
        t.setBackground(rounded(on ? accent : CARD, 20));
        t.setTextColor(on ? onAccent() : FG);
    }

    private LinearLayout segmented(String[] labels, int selected, IntConsumer onPick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] items = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = text(labels[i], 14, FG, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(8), dp(10), dp(8), dp(10));
            items[i] = t;
            t.setOnClickListener(v -> {
                for (int k = 0; k < items.length; k++) paintSeg(items[k], k == idx);
                onPick.accept(idx);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            row.addView(t, lp);
        }
        for (int k = 0; k < items.length; k++) paintSeg(items[k], k == selected);
        return row;
    }

    private void paintSeg(TextView t, boolean on) {
        t.setBackground(rounded(on ? accent : SEG, 12));
        t.setTextColor(on ? onAccent() : FG);
    }

    private LinearLayout switchRow(String title, String desc, boolean on,
                                   android.widget.CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout txt = column();
        txt.setPadding(0, 0, dp(12), 0);
        txt.addView(text(title, 16, FG, true));
        add(txt, text(desc, 13, MUTED, false), 2);
        Switch sw = new Switch(this);
        sw.setChecked(on);
        sw.setOnCheckedChangeListener(listener);
        row.addView(txt, new LinearLayout.LayoutParams(0, WRAP, 1f));
        row.addView(sw);
        return row;
    }

    private TextView section(String label) {
        TextView t = text(label, 13, accent, true);
        t.setAllCaps(true);
        t.setPadding(dp(4), 0, 0, 0);
        return t;
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(8), dp(16), dp(24));
        return c;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        c.setBackground(rounded(CARD, 20));
        return c;
    }

    private void add(LinearLayout parent, View child, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = dp(topDp);
        parent.addView(child, lp);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private int onAccent() {
        return Color.luminance(accent) > 0.4f ? 0xFF001410 : Color.WHITE;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }
}
