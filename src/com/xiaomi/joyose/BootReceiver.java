package com.xiaomi.joyose;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        try {
            Log.i("GameWatch", "boot received, starting service");
            Intent s = new Intent(c, GameWatchService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(s);
            else c.startService(s);
        } catch (Throwable t) {
            Log.w("GameWatch", "boot start failed", t);
        }
    }
}
