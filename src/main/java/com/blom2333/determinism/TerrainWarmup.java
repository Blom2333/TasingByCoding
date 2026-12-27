package com.blom2333.determinism;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/** Client-side state for a view-distance change. Only a mesh worker may decrement pending. */
public final class TerrainWarmup {
    private static final int QUIET_FRAMES = 3;
    private static final int MAX_DELIVERY_TURNS = 10;
    private static final long MAX_BUILD_MS = 15000;
    private Object world;
    private int distance;
    private boolean active;
    private boolean busy;
    private int deliveryTurns;
    private int quietFrames;
    private long buildStart = -1;
    private AtomicInteger pending;

    public void observe(Object world, int distance) {
        if (this.world != world || distance != this.distance) {
            boolean expanding = world != null && this.world == world && distance > this.distance;
            this.world = world;
            this.distance = distance;
            reset(expanding);
        }
    }

    public void receivedChunk(boolean slowTurn) {
        if (!active && slowTurn && world != null) reset(true);
    }

    private void reset(boolean start) {
        active = start;
        busy = false;
        deliveryTurns = quietFrames = 0;
        buildStart = -1;
        // Late completions from an old renderer must not affect the new one.
        pending = start ? new AtomicInteger() : null;
    }

    public boolean active() { return active; }
    public boolean building() { return buildStart >= 0; }
    public void work() { if (active) busy = true; }

    public void scheduled(CompletableFuture<?> job) {
        if (!active) return;
        busy = true;
        AtomicInteger batch = pending;
        batch.incrementAndGet();
        job.whenComplete((result, failure) -> batch.decrementAndGet());
    }

    /** True keeps the claimed turn open. Never wait on the render thread or hold up missing packets. */
    public boolean afterRender(long now, BooleanSupplier hasChunks, boolean rendererIdle) {
        if (!active) return false;
        if (!building()) {
            if (!hasChunks.getAsBoolean()) {
                if (++deliveryTurns >= MAX_DELIVERY_TURNS) reset(false);
                return false;
            }
            buildStart = now;
        }

        // An upload can expose another ring of visible sections on the following frame.
        quietFrames = rendererIdle && !busy && pending.get() == 0 ? quietFrames + 1 : 0;
        busy = false;
        if (quietFrames >= QUIET_FRAMES || now - buildStart >= MAX_BUILD_MS) {
            reset(false);
            return false;
        }
        return true;
    }

    public void interruptBuild() {
        if (building()) reset(false);
    }

    @FunctionalInterface
    public interface ChunkCache {
        boolean contains(int x, int z);
    }

    public static boolean covered(int distance, int cx, int cz, ChunkCache cache) {
        // IntegratedServer.tick requests one less than the client's render distance.
        int radius = Math.max(2, distance - 1);
        for (int x = cx - radius; x <= cx + radius; x++) {
            for (int z = cz - radius; z <= cz + radius; z++) {
                if (!cache.contains(x, z)) return false;
            }
        }
        return true;
    }
}
