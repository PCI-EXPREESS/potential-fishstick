package com.bandbadge.clone;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.telephony.CellIdentityLte;
import android.telephony.CellIdentityNr;
import android.telephony.CellInfo;
import android.telephony.CellInfoLte;
import android.telephony.CellInfoNr;
import android.telephony.CellSignalStrengthLte;
import android.telephony.CellSignalStrengthNr;
import android.telephony.ServiceState;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyDisplayInfo;
import android.telephony.TelephonyManager;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Foreground service that watches the radio and keeps a text badge in the status bar.
 * Everything runs locally; the app has no INTERNET permission.
 */
public class MonitorService extends Service {

    private static final String CHANNEL = "badge";
    private static final int ID_MAIN = 1;
    private static final int ID_MNO = 2;
    private static final long POLL_MS = 8000;

    // Same-process handoff to the UI.
    static volatile MonitorService instance;
    static volatile Snapshot lastSnapshot;
    static volatile BandCalculator.Result lastResult;

    private TelephonyManager tm;
    private NotificationManager nm;
    private Prefs prefs;
    private Handler handler;
    private Cb callback;

    private boolean foregroundStarted;
    private boolean callbackRegistered;
    private boolean receiverRegistered;
    private boolean screenOn = true;

    private int dispNet;
    private int dispOverride;
    private int svcState = ServiceState.STATE_OUT_OF_SERVICE;
    private List<CellInfo> cells = new ArrayList<>();
    private String lastSig = "";

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = new Prefs(this);
        handler = new Handler(Looper.getMainLooper());
        nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Status bar badge", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);

        TelephonyManager base = getSystemService(TelephonyManager.class);
        int subId = SubscriptionManager.getDefaultDataSubscriptionId();
        tm = subId != SubscriptionManager.INVALID_SUBSCRIPTION_ID ? base.createForSubscriptionId(subId) : base;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!foregroundStarted) {
            try {
                startForeground(ID_MAIN, buildMain(Collections.singletonList("--"), "Starting\u2026"),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
                foregroundStarted = true;
            } catch (RuntimeException e) {
                stopSelf();
                return START_NOT_STICKY;
            }
            startMonitoring();
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        cleanup();
        if (instance == this) {
            instance = null;
            lastSnapshot = null;
            lastResult = null;
        }
        super.onDestroy();
    }

    /** Called by the UI (or the notification's Stop button). */
    void shutdown() {
        cleanup();
        stopForeground(STOP_FOREGROUND_REMOVE);
        nm.cancel(ID_MNO);
        if (instance == this) {
            instance = null;
            lastSnapshot = null;
            lastResult = null;
        }
        stopSelf();
    }

    /** Called by the UI after a setting changed. */
    void refreshNow() {
        lastSig = "";
        rebuild();
    }

    // ---------------------------------------------------------------- monitoring

    private void startMonitoring() {
        loadInitialState();

        callback = new Cb();
        try {
            tm.registerTelephonyCallback(getMainExecutor(), callback);
            callbackRegistered = true;
        } catch (SecurityException e) {
            shutdown();
            return;
        }

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screenReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        receiverRegistered = true;
        PowerManager pm = getSystemService(PowerManager.class);
        screenOn = pm == null || pm.isInteractive();

        handler.post(poll);
        rebuild();
    }

    private void cleanup() {
        if (handler != null) handler.removeCallbacksAndMessages(null);
        if (callbackRegistered && callback != null) {
            try {
                tm.unregisterTelephonyCallback(callback);
            } catch (RuntimeException ignored) {
            }
            callbackRegistered = false;
        }
        if (receiverRegistered) {
            try {
                unregisterReceiver(screenReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            receiverRegistered = false;
        }
    }

    private void loadInitialState() {
        try {
            dispNet = tm.getDataNetworkType();
        } catch (SecurityException ignored) {
        }
        try {
            ServiceState ss = tm.getServiceState();
            if (ss != null) svcState = ss.getState();
        } catch (SecurityException ignored) {
        }
        try {
            List<CellInfo> c = tm.getAllCellInfo();
            if (c != null) cells = c;
        } catch (SecurityException ignored) {
        }
    }

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            requestCells();
            handler.postDelayed(this, POLL_MS);
        }
    };

    private void requestCells() {
        try {
            tm.requestCellInfoUpdate(getMainExecutor(), new TelephonyManager.CellInfoCallback() {
                @Override
                public void onCellInfo(List<CellInfo> info) {
                    if (info != null) cells = info;
                    rebuild();
                }

                @Override
                public void onError(int errorCode, Throwable detail) {
                }
            });
        } catch (SecurityException | IllegalStateException ignored) {
        }
    }

    private final class Cb extends TelephonyCallback implements
            TelephonyCallback.DisplayInfoListener,
            TelephonyCallback.ServiceStateListener,
            TelephonyCallback.CellInfoListener {

        @Override
        public void onDisplayInfoChanged(TelephonyDisplayInfo info) {
            dispNet = info.getNetworkType();
            dispOverride = info.getOverrideNetworkType();
            rebuild();
        }

        @Override
        public void onServiceStateChanged(ServiceState state) {
            svcState = state.getState();
            rebuild();
        }

        @Override
        public void onCellInfoChanged(List<CellInfo> info) {
            if (info != null) cells = info;
            rebuild();
        }
    }

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            screenOn = Intent.ACTION_SCREEN_ON.equals(intent.getAction());
            Snapshot s = lastSnapshot;
            BandCalculator.Result r = lastResult;
            if (s != null && r != null) post(r, s);
        }
    };

    // ---------------------------------------------------------------- reading the radio

    private static int generationOf(int net, int override) {
        // override: 3 = NR NSA, 4 = NR NSA mmWave (old), 5 = NR advanced
        if (override == 3 || override == 4 || override == 5) return 5;
        switch (net) {
            case 20: return 5;                                   // NR (standalone)
            case 13: return 4;                                   // LTE
            case 3: case 5: case 6: case 8: case 9: case 10:     // UMTS / EVDO / HSPA
            case 12: case 14: case 15: case 17:
                return 3;
            case 1: case 2: case 4: case 7: case 11: case 16:    // GPRS / EDGE / CDMA / 1xRTT / iDEN / GSM
                return 2;
            default:
                return 0;
        }
    }

    private static boolean isPrimary(CellInfo ci) {
        return ci.isRegistered() || ci.getCellConnectionStatus() == CellInfo.CONNECTION_PRIMARY_SERVING;
    }

    private static boolean isServing(CellInfo ci) {
        return isPrimary(ci) || ci.getCellConnectionStatus() == CellInfo.CONNECTION_SECONDARY_SERVING;
    }

    private void rebuild() {
        Snapshot s = new Snapshot();
        s.serviceState = svcState;
        String name = tm.getNetworkOperatorName();
        String numeric = tm.getNetworkOperator();
        s.operatorName = name == null ? "" : name;
        s.operatorNumeric = numeric == null ? "" : numeric;
        s.nsa = dispOverride == 3 || dispOverride == 4 || dispOverride == 5;
        s.nrAdvanced = dispOverride == 4 || dispOverride == 5;
        s.generation = generationOf(dispNet, dispOverride);

        CellInfoNr bestNr = null;
        CellInfoLte bestLte = null;
        for (CellInfo ci : cells) {
            if (!isServing(ci)) continue;
            if (ci instanceof CellInfoNr) {
                if (bestNr == null || isPrimary(ci)) bestNr = (CellInfoNr) ci;
            } else if (ci instanceof CellInfoLte) {
                if (bestLte == null || isPrimary(ci)) bestLte = (CellInfoLte) ci;
            }
        }

        if (bestNr != null) {
            CellIdentityNr id = (CellIdentityNr) bestNr.getCellIdentity();
            CellSignalStrengthNr ss = (CellSignalStrengthNr) bestNr.getCellSignalStrength();
            int[] bands = id.getBands();
            s.hasNrCell = true;
            s.nrBand = bands != null && bands.length > 0 ? bands[0] : 0;
            s.nrArfcn = id.getNrarfcn();
            s.nrRsrp = ss.getSsRsrp();
            s.nrSinr = ss.getSsSinr();
        }
        if (bestLte != null) {
            CellIdentityLte id = bestLte.getCellIdentity();
            CellSignalStrengthLte ss = bestLte.getCellSignalStrength();
            int[] bands = id.getBands();
            s.hasLteCell = true;
            s.lteBand = bands != null && bands.length > 0 ? bands[0] : 0;
            s.lteArfcn = id.getEarfcn();
            s.lteRsrp = ss.getRsrp();
            s.lteSinr = ss.getRssnr();
        }

        BandCalculator.Result r = BandCalculator.compute(s);
        lastSnapshot = s;
        lastResult = r;
        post(r, s);
    }

    // ---------------------------------------------------------------- notifications

    private void post(BandCalculator.Result r, Snapshot s) {
        if (!foregroundStarted) return;
        boolean aod = prefs.aodSimple() && !screenOn;
        boolean combine = prefs.combineMno();
        String mno = BandCalculator.mnoLabel(r, s.operatorName, prefs.mnoFormat());
        List<String> lines = BandCalculator.lines(r, prefs.style(), combine, aod, mno);
        boolean separateMno = !combine && !aod && !mno.isEmpty();
        String text = BandCalculator.summary(r, s);

        String sig = TextUtils.join("|", lines) + "#" + separateMno + mno + "#" + text;
        if (sig.equals(lastSig)) return;
        lastSig = sig;

        nm.notify(ID_MAIN, buildMain(lines, text));
        if (separateMno) nm.notify(ID_MNO, buildMno(mno, s.operatorName));
        else nm.cancel(ID_MNO);
    }

    private Notification buildMain(List<String> lines, String text) {
        Bitmap bmp = BadgeRenderer.render(lines, 96);
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Action stop = new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                "Stop", PendingIntent.getBroadcast(this, 1, new Intent(this, StopReceiver.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build();

        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(Icon.createWithBitmap(bmp))
                .setContentTitle("BandBadge")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setContentIntent(openPi)
                .addAction(stop)
                .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                .build();
    }

    private Notification buildMno(String label, String operatorName) {
        Bitmap bmp = BadgeRenderer.render(Collections.singletonList(label), 96);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(Icon.createWithBitmap(bmp))
                .setContentTitle("BandBadge")
                .setContentText(operatorName == null || operatorName.isEmpty() ? label : operatorName)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_STATUS)
                .build();
    }

    /** Receives the notification's Stop button. */
    public static class StopReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            MonitorService svc = instance;
            if (svc != null) svc.shutdown();
        }
    }
}
