package com.xiaomi.joyose;

import android.app.AppOpsManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Process;
import android.util.Log;

public class GameWatchService extends Service {

    public static final String GAME = "com.tencent.tmgp.sgame";
    public static final String ACTION = "com.xiaomi.joyose.forground_game";
    public static final String TARGET = "com.mi.health";

    private static final String TAG = "GameWatch";
    private static final String CHANNEL = "gm";

    /** 亮屏时的检测间隔：3 秒一次，灭屏完全不检测 */
    private static final long POLL_MS = 3000L;
    /** 只看最近 2 分钟的事件，减少开销 */
    private static final long EVENT_WINDOW_MS = 120000L;

    public static volatile boolean RUNNING = false;
    public static volatile String lastTop = null;

    private Handler handler;
    private ScreenReceiver screenReceiver;
    private boolean screenOn = true;
    private boolean inGame = false;
    private boolean on = false;
    private long enterAt = 0L;
    private long leaveAt = 0L;

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        startForegroundCompat();

        screenReceiver = new ScreenReceiver(this);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        try {
            registerReceiver(screenReceiver, f);
        } catch (Throwable t) {
            Log.w(TAG, "register screen receiver failed", t);
        }

        RUNNING = true;
        Log.i(TAG, "service started");
        handler.post(new Ticker(this));
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        RUNNING = false;
        if (handler != null) handler.removeCallbacksAndMessages(null);
        try {
            if (screenReceiver != null) unregisterReceiver(screenReceiver);
        } catch (Throwable ignored) {
        }
        Log.i(TAG, "service destroyed");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    private void startForegroundCompat() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            NotificationChannel ch = new NotificationChannel(CHANNEL, "游戏联动", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        b.setContentTitle("手环游戏模式联动")
                .setContentText("亮屏时监听游戏，灭屏自动休眠")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setOngoing(true);
        startForeground(1, b.build());
    }

    void onScreenChanged(String action) {
        if (Intent.ACTION_SCREEN_ON.equals(action)) {
            screenOn = true;
            Log.i(TAG, "screen on, resume polling");
            if (handler != null) {
                handler.removeCallbacksAndMessages(null);
                handler.post(new Ticker(this));
            }
        } else if (Intent.ACTION_SCREEN_OFF.equals(action)) {
            screenOn = false;
            Log.i(TAG, "screen off, pause polling");
            // 灭屏前做一次收尾检查：如果游戏已经不在前台，把游戏模式关掉
            try {
                tickOnce();
            } catch (Throwable ignored) {
            }
            if (handler != null) handler.removeCallbacksAndMessages(null);
        }
    }

    void tickOnce() {
        try {
            check();
        } catch (Throwable t) {
            Log.w(TAG, "check error", t);
        }
        if (screenOn && handler != null) {
            handler.postDelayed(new Ticker(this), POLL_MS);
        }
    }

    private void check() {
        long now = System.currentTimeMillis();
        String top = currentTop(this);
        lastTop = top;
        if (top == null) return;

        if (GAME.equals(top)) {
            leaveAt = 0L;
            if (!inGame) {
                inGame = true;
                enterAt = now;
                Log.i(TAG, "enter game");
            }
            if (inGame && !on && enterAt > 0L && now - enterAt >= 3000L) {
                send(true);
            }
        } else {
            enterAt = 0L;
            if (inGame) {
                inGame = false;
                leaveAt = now;
                Log.i(TAG, "leave game");
            }
            if (!inGame && on && leaveAt > 0L && now - leaveAt >= 5000L) {
                send(false);
            }
            // 灭屏状态下如果还挂着游戏模式，直接关掉
            if (!screenOn && on) {
                send(false);
            }
        }
    }

    private void send(boolean foreground) {
        try {
            Intent i = new Intent(ACTION);
            i.setPackage(TARGET);
            i.putExtra("isForeground", foreground);
            i.putExtra("game_name", GAME);
            i.putExtra("isRegister", false);
            sendBroadcast(i);
            on = foreground;
            Log.i(TAG, "broadcast isForeground=" + foreground);
        } catch (Throwable t) {
            Log.w(TAG, "send failed", t);
        }
    }

    static boolean hasUsagePermission(Context c) {
        try {
            AppOpsManager ops = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
            int mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) {
            return false;
        }
    }

    static String currentTop(Context c) {
        if (!hasUsagePermission(c)) return null;
        try {
            UsageStatsManager usm = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            UsageEvents ev = usm.queryEvents(now - EVENT_WINDOW_MS, now);
            if (ev == null) return null;
            UsageEvents.Event e = new UsageEvents.Event();
            String top = null;
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                int type = e.getEventType();
                String pkg = e.getPackageName();
                if (type == 1) {
                    top = pkg;
                } else if (type == 2) {
                    if (pkg != null && pkg.equals(top)) top = null;
                }
            }
            return top;
        } catch (Throwable t) {
            Log.w(TAG, "query events failed", t);
            return null;
        }
    }
}
