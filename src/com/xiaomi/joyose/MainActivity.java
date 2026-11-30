package com.xiaomi.joyose;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {

    private TextView status;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        float d = getResources().getDisplayMetrics().density;
        int p = (int) (20 * d);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(p, p, p, p);

        TextView title = new TextView(this);
        title.setText("手环游戏模式联动");
        title.setTextSize(22);
        root.addView(title);

        TextView desc = new TextView(this);
        desc.setTextSize(13);
        desc.setText("\n作用：检测王者荣耀进入 / 退出前台，自动开关小米手环的游戏模式。\n\n"
                + "本应用同时充当 com.xiaomi.joyose（版本号占位），"
                + "小米运动健康据此启用游戏模式能力，命令仍由官方 App 自己发给手环。\n\n"
                + "使用步骤：\n"
                + "1) 点下面第 1 个按钮，给本应用打开「使用情况访问权限」\n"
                + "2) 点「启动联动」\n"
                + "3) 系统设置 → 应用管理 → 本应用 → 允许自启动 / 允许后台活动\n");
        root.addView(desc);

        Button perm = new Button(this);
        perm.setText("1. 授予使用情况访问权限");
        perm.setOnClickListener(new ClickAction(this, ClickAction.OPEN_USAGE));
        root.addView(perm);

        Button start = new Button(this);
        start.setText("2. 启动联动");
        start.setOnClickListener(new ClickAction(this, ClickAction.START));
        root.addView(start);

        Button stop = new Button(this);
        stop.setText("停止联动");
        stop.setOnClickListener(new ClickAction(this, ClickAction.STOP));
        root.addView(stop);

        status = new TextView(this);
        status.setTextSize(13);
        root.addView(status);

        setContentView(root);

        // 打开 App 即自动启动联动服务
        try {
            startForegroundService(new android.content.Intent(this, GameWatchService.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    void refresh() {
        if (status == null) return;
        boolean granted = GameWatchService.hasUsagePermission(this);
        status.setText("\n使用情况权限：" + (granted ? "已授予" : "未授予")
                + "\n联动服务：" + (GameWatchService.RUNNING ? "运行中" : "未运行")
                + "\n当前前台包名：" + (GameWatchService.lastTop == null ? "-" : GameWatchService.lastTop)
                + "\n监听目标：com.tencent.tmgp.sgame");
    }
}
