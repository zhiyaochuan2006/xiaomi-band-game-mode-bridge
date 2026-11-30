package com.xiaomi.joyose;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.Toast;

/** 顶层点击处理类：避免匿名内部类（javac 21 + d8 8.2.2 有 InnerClasses 兼容问题） */
final class ClickAction implements View.OnClickListener {

    static final int OPEN_USAGE = 1;
    static final int START = 2;
    static final int STOP = 3;

    private final Activity activity;
    private final int what;

    ClickAction(Activity a, int what) {
        this.activity = a;
        this.what = what;
    }

    public void onClick(View v) {
        switch (what) {
            case OPEN_USAGE:
                try {
                    activity.startActivity(new Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS));
                } catch (Throwable t) {
                    Toast.makeText(activity, "打开设置失败: " + t, Toast.LENGTH_LONG).show();
                }
                break;
            case START:
                try {
                    activity.startForegroundService(new Intent(activity, GameWatchService.class));
                    Toast.makeText(activity, "已启动", Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    Toast.makeText(activity, "启动失败: " + t, Toast.LENGTH_LONG).show();
                }
                break;
            case STOP:
                try {
                    activity.stopService(new Intent(activity, GameWatchService.class));
                    Toast.makeText(activity, "已停止", Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    Toast.makeText(activity, "停止失败: " + t, Toast.LENGTH_LONG).show();
                }
                break;
            default:
                break;
        }
    }
}
