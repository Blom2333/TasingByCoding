package com.blom2333.determinism;

import java.util.ArrayDeque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** A barrier crosses both local event loops in send order, once in each direction. */
public final class TickGate {
    private final Executor client;
    private final Executor server;
    private volatile Turn current;
    private volatile boolean closed;
    private final ArrayDeque<Runnable> packets = new ArrayDeque<>();
    public final TerrainWarmup terrain = new TerrainWarmup();

    // Presentation only, accessed by the client thread. Never decides if a turn is ready.
    private static final long STALL_MS = 80;
    private long lastTurn = Long.MIN_VALUE;
    private boolean missedFrame;
    private boolean stalled;
    private boolean paused;

    public TickGate(Executor client, Executor server) {
        this.client = client;
        this.server = server;
    }

    public void offer(int ticks) {
        if (ticks < 0 || ticks > 10) throw new IllegalArgumentException("clientTicks must be 0..10");
        Turn turn = new Turn(ticks);
        current = turn;
        server.execute(() -> client.execute(() -> turn.ready = true));
    }

    public int claim() {
        Turn turn = current;
        if (closed || turn == null || !turn.ready || turn.claimed) return -1;
        turn.claimed = true;
        publishPackets();
        return turn.ticks;
    }

    /** Enqueue a submission to the client's executor, never the packet handler itself. */
    public synchronized void deferPacket(Runnable submit) {
        if (closed) submit.run();
        else packets.addLast(submit);
    }

    private synchronized void publishPackets() {
        while (!packets.isEmpty()) packets.removeFirst().run();
    }

    public void frame(long now, boolean claimed, boolean paused) {
        boolean reset = paused || this.paused || lastTurn == Long.MIN_VALUE;
        this.paused = paused;
        boolean late = !reset && now - lastTurn >= STALL_MS;
        missedFrame = claimed && late;
        stalled = !claimed && late;
        if (reset || claimed) lastTurn = now;
    }

    public boolean stalled() { return stalled || terrain.building(); }

    public void receivedChunk() { terrain.receivedChunk(missedFrame); }

    public boolean loading(long now) {
        return !paused && !closed && lastTurn != Long.MIN_VALUE
                && (terrain.active() || missedFrame || now - lastTurn >= STALL_MS);
    }

    public void complete() {
        Turn turn = current;
        if (closed || turn == null || !turn.claimed) return;
        client.execute(() -> server.execute(turn.done::countDown));
    }

    public void await(BooleanSupplier connected) {
        Turn turn = current;
        try {
            while (!closed && connected.getAsBoolean()) {
                if (turn.done.await(100, TimeUnit.MILLISECONDS)) return;
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        close();
    }

    public void close() {
        closed = true;
        publishPackets();
        Turn turn = current;
        if (turn != null) turn.done.countDown();
    }

    private static final class Turn {
        final CountDownLatch done = new CountDownLatch(1);
        final int ticks;
        volatile boolean ready;
        boolean claimed;
        Turn(int ticks) { this.ticks = ticks; }
    }
}
