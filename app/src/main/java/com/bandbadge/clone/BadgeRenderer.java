package com.bandbadge.clone;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

import java.util.List;

/** Draws 1 to 3 short lines of white text on a transparent square (used as the status bar icon). */
final class BadgeRenderer {

    private BadgeRenderer() {}

    static Bitmap render(List<String> lines, int size) {
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        if (lines == null || lines.isEmpty()) return bmp;

        Canvas canvas = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setTextAlign(Paint.Align.CENTER);

        int n = lines.size();
        float maxW = size * 0.96f;
        float lineH = size / (float) n;
        float ts = n == 1 ? size * 0.70f : lineH * 0.92f;
        p.setTextSize(ts);

        for (String l : lines) {
            float w = p.measureText(l);
            if (w > maxW) {
                ts = ts * maxW / w;
                p.setTextSize(ts);
            }
        }

        Paint.FontMetrics fm = p.getFontMetrics();
        float textH = fm.descent - fm.ascent;
        if (textH > lineH) {
            ts = ts * lineH / textH;
            p.setTextSize(ts);
            fm = p.getFontMetrics();
        }

        for (int i = 0; i < n; i++) {
            float cy = lineH * i + lineH / 2f;
            float y = cy - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(lines.get(i), size / 2f, y, p);
        }
        return bmp;
    }
}
