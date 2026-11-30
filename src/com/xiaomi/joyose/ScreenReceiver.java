package com.xiaomi.joyose;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 顶层广播接收器：灭屏暂停轮询，亮屏恢复 */
final class ScreenReceiver extends BroadcastReceiver {

    private final GameWatchService service;

    ScreenReceiver(GameWatchService s) {
        this.service = s;
    }

    @Override
    public void onReceive(Context c, Intent i) {
        service.onScreenChanged(i.getAction());
    }
}
