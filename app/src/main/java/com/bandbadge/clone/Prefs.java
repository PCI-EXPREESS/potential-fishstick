package com.bandbadge.clone;

import android.content.Context;
import android.content.SharedPreferences;

/** Tiny wrapper around SharedPreferences. Everything stays on the phone. */
final class Prefs {
    static final int STYLE_CLASSIC = 0;   // 5G UC / 5G UW / 5G+ / LTE
    static final int STYLE_BAND = 1;      // n41 / B2
    static final int STYLE_STACK = 2;     // 5G over n41

    static final int MNO_SHORT = 0;       // TMO / VZW / ATT
    static final int MNO_LETTER = 1;      // T / V / A

    private final SharedPreferences sp;

    Prefs(Context c) {
        sp = c.getSharedPreferences("bandbadge", Context.MODE_PRIVATE);
    }

    int style() { return sp.getInt("style", STYLE_CLASSIC); }
    void setStyle(int v) { sp.edit().putInt("style", v).apply(); }

    boolean combineMno() { return sp.getBoolean("combine", false); }
    void setCombineMno(boolean v) { sp.edit().putBoolean("combine", v).apply(); }

    int mnoFormat() { return sp.getInt("mnoFormat", MNO_SHORT); }
    void setMnoFormat(int v) { sp.edit().putInt("mnoFormat", v).apply(); }

    boolean aodSimple() { return sp.getBoolean("aod", false); }
    void setAodSimple(boolean v) { sp.edit().putBoolean("aod", v).apply(); }

    int palette() { return sp.getInt("palette", 0); }
    void setPalette(int v) { sp.edit().putInt("palette", v).apply(); }
}
