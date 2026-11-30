package com.bandbadge.clone;

/** Raw reading of the radio state at one moment. */
final class Snapshot {
    static final int NA = Integer.MAX_VALUE;

    int serviceState = 1;          // android.telephony.ServiceState.STATE_*
    int generation;                // 0 unknown, 2, 3, 4 (LTE), 5 (NR)
    boolean nsa;                   // carrier is showing a 5G NSA icon
    boolean nrAdvanced;            // carrier flags it as premium 5G (UC / UW / 5G+)
    String operatorName = "";
    String operatorNumeric = "";

    boolean hasNrCell;
    int nrBand;
    int nrArfcn = NA;
    int nrRsrp = NA;
    int nrSinr = NA;

    boolean hasLteCell;
    int lteBand;
    int lteArfcn = NA;
    int lteRsrp = NA;
    int lteSinr = NA;
}
