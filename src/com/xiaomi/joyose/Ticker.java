package com.xiaomi.joyose;

/** 顶层轮询任务：避免内部类 / 匿名类 */
final class Ticker implements Runnable {

    private final GameWatchService service;

    Ticker(GameWatchService s) {
        this.service = s;
    }

    public void run() {
        service.tickOnce();
    }
}
