package com.blom2333.test;

import com.blom2333.determinism.TerrainWarmup;
import com.blom2333.determinism.TickGate;
import net.fabricmc.loader.api.FabricLoader;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;

import static com.blom2333.test.DeterminismTest.check;

final class TerrainWarmupTest {
    static void run() throws Exception {
        checkHook(net.minecraft.client.network.ClientPlayNetworkHandler.class, "tbc$received");
        checkHook(net.minecraft.client.render.chunk.ChunkBuilder.class, "tbc$upload");
        if (FabricLoader.getInstance().isModLoaded("sodium")) {
            Class<?> builder = Class.forName("me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuilder",
                    false, TerrainWarmupTest.class.getClassLoader());
            checkHook(builder, "tbc$scheduled");
            checkHook(builder, "tbc$uploaded");
            System.out.println("Terrain Sodium build and upload hooks passed");
        }

        TickGate gate = new TickGate(Runnable::run, Runnable::run);
        TerrainWarmup terrain = gate.terrain;
        Object world = new Object();
        terrain.observe(world, 9);
        gate.frame(0, true, false);
        check(!gate.loading(10), "normal rendering");
        terrain.observe(world, 16);
        check(gate.loading(20), "distance change");
        check(!terrain.afterRender(25, () -> false, true) && terrain.active(), "server must deliver more chunks");
        gate.offer(1);
        check(gate.claim() == 1, "new data");
        terrain.receivedChunk(false);
        CompletableFuture<Void> section = new CompletableFuture<>();
        terrain.scheduled(section);
        for (int frame = 0; frame < 20; frame++) {
            check(terrain.afterRender(50 + frame, () -> true, true), "empty queue but worker still active");
            check(gate.claim() == -1 && gate.stalled() && gate.loading(60), "extra tick or marker disappeared");
        }
        section.complete(null);
        check(terrain.afterRender(80, () -> true, true), "first quiet frame");
        terrain.work();
        check(terrain.afterRender(81, () -> true, true), "late upload");
        for (int i = 1; i <= 3; i++) {
            check(terrain.afterRender(81 + i, () -> true, true) == (i < 3), "settle frame " + i);
        }
        gate.complete();
        check(!terrain.active() && !terrain.building(), "ready");
        terrain.observe(world, 20);
        terrain.afterRender(100, () -> true, false);
        check(!terrain.afterRender(15100, () -> true, false), "renderer timeout");
        terrain.observe(world, 22);
        for (int turn = 0; turn < 10; turn++) terrain.afterRender(turn, () -> false, false);
        check(!terrain.active(), "unavailable data timeout");
        terrain.observe(world, 24);
        terrain.afterRender(0, () -> true, false);
        terrain.interruptBuild();
        check(!terrain.active(), "menu interrupts wait");
        terrain.observe(world, 25);
        terrain.observe(new Object(), 25);
        check(!terrain.active(), "world switch");
    }

    private static void checkHook(Class<?> type, String hook) {
        check(Arrays.stream(type.getDeclaredMethods()).anyMatch(m -> m.getName().contains(hook)), type + " " + hook);
    }
}
