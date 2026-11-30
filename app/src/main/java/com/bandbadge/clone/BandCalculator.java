package com.bandbadge.clone;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Turns a raw Snapshot into badge text. */
final class BandCalculator {

    enum Mno { TMO, VZW, ATT, OTHER }

    static final class Result {
        boolean inService;
        Mno mno = Mno.OTHER;
        String gen = "--";            // 5G, LTE, 3G, 2G, NO, SOS
        String tag = "";              // "", MB, UC, UW, +
        int tier;                     // 0 low, 1 mid, 2 ultra
        boolean nr;
        int band;
        String bandText = "";         // n41, B2, ""
        String bandClass = "";        // Low-band, Mid-band, mmWave
        int arfcn = Snapshot.NA;
        int rsrp = Snapshot.NA;
        int sinr = Snapshot.NA;
        String[] classic = {"--"};    // 5G UC -> {"5G","UC"}
    }

    private static Set<Integer> setOf(Integer... v) {
        return new HashSet<>(Arrays.asList(v));
    }

    private static final Set<Integer> NR_LOW = setOf(5, 8, 12, 13, 14, 18, 20, 26, 28, 29, 71);
    private static final Set<Integer> NR_MMWAVE = setOf(257, 258, 259, 260, 261);
    private static final Set<Integer> LTE_LOW = setOf(5, 8, 12, 13, 14, 17, 18, 19, 20, 26, 27, 28, 29, 71);

    private static final Set<String> TMO_PLMN = new HashSet<>(Arrays.asList(
            "310120", "310200", "310210", "310220", "310230", "310240", "310250", "310260",
            "310270", "310310", "310490", "310660", "310800", "311490", "311882", "312250", "312530"));
    private static final Set<String> VZW_PLMN = new HashSet<>(Arrays.asList(
            "310004", "310010", "310012", "310013", "310890", "310910", "311110", "311390", "311480"));
    private static final Set<String> ATT_PLMN = new HashSet<>(Arrays.asList(
            "310150", "310170", "310380", "310410", "310560", "310680", "310980", "311180", "313100"));

    // {band, firstEarfcn, lastEarfcn}
    private static final int[][] LTE_RANGES = {
            {1, 0, 599}, {2, 600, 1199}, {3, 1200, 1949}, {4, 1950, 2399}, {5, 2400, 2649},
            {7, 2750, 3449}, {8, 3450, 3799}, {12, 5010, 5179}, {13, 5180, 5279}, {14, 5280, 5379},
            {17, 5730, 5849}, {20, 6150, 6449}, {25, 8040, 8689}, {26, 8690, 9039}, {28, 9210, 9659},
            {30, 9770, 9869}, {38, 37750, 38249}, {40, 38650, 39649}, {41, 39650, 41589},
            {46, 46790, 54539}, {48, 55240, 56739}, {66, 66436, 67335}, {71, 68586, 68935}
    };

    private BandCalculator() {}

    static Mno detectMno(String numeric, String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (n.contains("t-mobile") || n.contains("tmobile") || n.contains("sprint") || n.contains("metro")) return Mno.TMO;
        if (n.contains("verizon") || n.contains("vzw")) return Mno.VZW;
        if (n.contains("at&t") || n.equals("att") || n.contains("firstnet") || n.contains("cricket")) return Mno.ATT;
        String p = numeric == null ? "" : numeric;
        if (TMO_PLMN.contains(p)) return Mno.TMO;
        if (VZW_PLMN.contains(p) || p.startsWith("31127") || p.startsWith("31128")) return Mno.VZW;
        if (ATT_PLMN.contains(p)) return Mno.ATT;
        return Mno.OTHER;
    }

    static int nrBandFromArfcn(int a) {
        if (a < 0 || a == Snapshot.NA) return 0;
        if (a >= 123400 && a <= 130400) return 71;
        if (a >= 173800 && a <= 178800) return 5;
        if (a >= 386000 && a <= 398000) return 2;      // n2 and n25 overlap; n2 assumed
        if (a >= 422000 && a <= 440000) return 66;
        if (a >= 499200 && a <= 537999) return 41;
        if (a >= 620000 && a <= 680000) return 77;     // n77 and n78 overlap; n77 assumed
        if (a >= 2016667 && a <= 2070832) return 258;
        if (a >= 2070833 && a <= 2084999) return 261;
        if (a >= 2229166 && a <= 2279165) return 260;
        return 0;
    }

    static int lteBandFromEarfcn(int e) {
        if (e < 0 || e == Snapshot.NA) return 0;
        for (int[] r : LTE_RANGES) {
            if (e >= r[1] && e <= r[2]) return r[0];
        }
        return 0;
    }

    /** 0 low (&lt;1 GHz), 1 mid, 2 mmWave */
    private static int nrClass(int band) {
        if (NR_MMWAVE.contains(band)) return 2;
        if (NR_LOW.contains(band)) return 0;
        return 1;
    }

    private static int lteClass(int band) {
        return LTE_LOW.contains(band) ? 0 : 1;
    }

    private static boolean isUltraBand(Mno mno, int band) {
        switch (mno) {
            case TMO: return band == 41 || band == 77 || band == 78;
            case VZW:
            case ATT: return band == 77 || band == 78;
            default:  return band == 41 || band == 77 || band == 78;
        }
    }

    private static String ultraTag(Mno mno) {
        switch (mno) {
            case TMO: return "UC";
            case VZW: return "UW";
            default:  return "+";
        }
    }

    static Result compute(Snapshot s) {
        Result r = new Result();
        r.mno = detectMno(s.operatorNumeric, s.operatorName);

        if (s.serviceState == 2) {                       // emergency only
            r.gen = "SOS";
            r.classic = new String[]{"SOS"};
            return r;
        }
        if (s.serviceState != 0) {                       // out of service / radio off
            r.gen = "NO";
            r.classic = new String[]{"NO", "SVC"};
            return r;
        }
        r.inService = true;
        if (s.generation == 0) {
            r.gen = "--";
            r.classic = new String[]{"--"};
            return r;
        }

        boolean nr = false;
        int band = 0;
        int arfcn = Snapshot.NA;
        if (s.generation == 5 && s.hasNrCell) {
            nr = true;
            band = s.nrBand;
            arfcn = s.nrArfcn;
            r.rsrp = s.nrRsrp;
            r.sinr = s.nrSinr;
            if (band == 0) band = nrBandFromArfcn(arfcn);
        } else if (s.hasLteCell && s.generation >= 4) {
            band = s.lteBand;
            arfcn = s.lteArfcn;
            r.rsrp = s.lteRsrp;
            r.sinr = s.lteSinr;
            if (band == 0) band = lteBandFromEarfcn(arfcn);
        }
        r.nr = nr;
        r.band = band;
        r.arfcn = arfcn;
        r.bandText = band > 0 ? (nr ? "n" : "B") + band : "";

        // 5G icon showing but no NR cell reported: only the LTE anchor is visible ("standby")
        boolean nrLegUnknown = s.generation == 5 && !nr;

        int cls = -1;
        if (band > 0) {
            if (nr) cls = nrClass(band);
            else if (s.generation >= 4) cls = lteClass(band);
        }

        boolean ultra = false;
        if (s.generation == 5) {
            ultra = s.nrAdvanced || (nr && (cls == 2 || isUltraBand(r.mno, band)));
        }

        r.gen = s.generation == 5 ? "5G" : s.generation == 4 ? "LTE" : s.generation == 3 ? "3G" : "2G";

        if (ultra) {
            r.tag = ultraTag(r.mno);
            r.tier = 2;
        } else if (!nrLegUnknown && cls == 1 && s.generation >= 4) {
            r.tag = "MB";
            r.tier = 1;
        }

        if (nrLegUnknown) r.bandClass = band > 0 ? "5G standby (LTE anchor)" : "5G standby";
        else if (cls == 0) r.bandClass = "Low-band";
        else if (cls == 1) r.bandClass = "Mid-band";
        else if (cls == 2) r.bandClass = "mmWave";

        if (r.tag.equals("+")) r.classic = new String[]{r.gen + "+"};
        else if (!r.tag.isEmpty()) r.classic = new String[]{r.gen, r.tag};
        else r.classic = new String[]{r.gen};
        return r;
    }

    static String mnoLabel(Result r, String operatorName, int format) {
        String full;
        switch (r.mno) {
            case TMO: full = "TMO"; break;
            case VZW: full = "VZW"; break;
            case ATT: full = "ATT"; break;
            default: {
                StringBuilder sb = new StringBuilder();
                if (operatorName != null) {
                    for (char ch : operatorName.toCharArray()) {
                        if (Character.isLetterOrDigit(ch)) {
                            sb.append(Character.toUpperCase(ch));
                            if (sb.length() == 3) break;
                        }
                    }
                }
                full = sb.toString();
            }
        }
        if (format == Prefs.MNO_LETTER && !full.isEmpty()) return full.substring(0, 1);
        return full;
    }

    /** Lines drawn inside the status bar icon (1 to 3). */
    static List<String> lines(Result r, int style, boolean combineMno, boolean aod, String mnoLabel) {
        List<String> out = new ArrayList<>();
        if (!r.inService) {
            out.addAll(Arrays.asList(r.classic));
            return out;
        }
        if (aod) {
            out.add(r.gen);
            return out;
        }
        switch (style) {
            case Prefs.STYLE_BAND:
                out.add(r.bandText.isEmpty() ? r.gen : r.bandText);
                break;
            case Prefs.STYLE_STACK:
                out.add(r.gen);
                if (!r.bandText.isEmpty()) out.add(r.bandText);
                break;
            default:
                out.addAll(Arrays.asList(r.classic));
        }
        if (combineMno && !mnoLabel.isEmpty()) out.add(0, mnoLabel);
        return out;
    }

    static String summary(Result r, Snapshot s) {
        if (!r.inService) return r.gen.equals("SOS") ? "Emergency calls only" : "No service";
        StringBuilder sb = new StringBuilder();
        if (s.operatorName != null && !s.operatorName.isEmpty()) sb.append(s.operatorName).append(" \u00b7 ");
        if (!r.bandText.isEmpty()) sb.append(r.bandText).append(" \u00b7 ");
        sb.append(String.join(" ", r.classic));
        return sb.toString();
    }
}
