package com.forestotzka.yurufu.slabee.devclient;

/**
 * B4 の測定中だけ値をためる入れ物。サーバーのスレッド（tick と Block Entity の tick）から書き、
 * クライアントのスレッドが測定の区切りで取り出す。
 */
public final class B4Probe {
    /** B4 の測定が有効なとき true（Mixin が何もしないで済むように） */
    public static volatile boolean enabled = false;
    /** いま測定区間の中なら true */
    static volatile boolean recording = false;

    private static final Object LOCK = new Object();
    private static long[] tickNanos = new long[1 << 14];
    private static long[] blockEntityNanos = new long[1 << 14];
    private static int[] blockEntityTickers = new int[1 << 14];
    private static int ticks = 0;
    private static long pendingBlockEntityNanos = 0;
    private static int pendingBlockEntityTickers = 0;
    private static long tickStart = 0;

    private B4Probe() {}

    static void onServerTickStart() {
        if (!recording) return;
        tickStart = System.nanoTime();
        pendingBlockEntityNanos = 0;
        pendingBlockEntityTickers = 0;
    }

    static void onServerTickEnd() {
        if (!recording || tickStart == 0) return;
        long elapsed = System.nanoTime() - tickStart;
        synchronized (LOCK) {
            if (ticks == tickNanos.length) {
                tickNanos = java.util.Arrays.copyOf(tickNanos, ticks * 2);
                blockEntityNanos = java.util.Arrays.copyOf(blockEntityNanos, ticks * 2);
                blockEntityTickers = java.util.Arrays.copyOf(blockEntityTickers, ticks * 2);
            }
            tickNanos[ticks] = elapsed;
            blockEntityNanos[ticks] = pendingBlockEntityNanos;
            blockEntityTickers[ticks] = pendingBlockEntityTickers;
            ticks++;
        }
    }

    /** 1回の tick の中で、ワールドごとに呼ばれる（Mixin から） */
    public static void onBlockEntityTick(long nanos, int tickers) {
        if (!recording) return;
        pendingBlockEntityNanos += nanos;
        pendingBlockEntityTickers += tickers;
    }

    static void start() {
        synchronized (LOCK) {
            ticks = 0;
        }
        tickStart = 0;
        recording = true;
    }

    record Sample(long[] tickNanos, long[] blockEntityNanos, int[] blockEntityTickers) {}

    static Sample stop() {
        recording = false;
        synchronized (LOCK) {
            return new Sample(java.util.Arrays.copyOf(tickNanos, ticks),
                    java.util.Arrays.copyOf(blockEntityNanos, ticks),
                    java.util.Arrays.copyOf(blockEntityTickers, ticks));
        }
    }
}
