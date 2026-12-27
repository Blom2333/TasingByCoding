package com.blom2333.mixin.determinism;

import com.blom2333.determinism.LocalSession;
import com.blom2333.determinism.DeterministicSources;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerChunkManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

@Mixin(MinecraftServer.class)
abstract class MixinServer {
    @Shadow private long timeReference;

    @Inject(method = "createWorlds", at = @At("HEAD"))
    private void tbc$begin(CallbackInfo ci) { DeterministicSources.startServer(); }

    @Inject(method = "tick", at = @At("HEAD"))
    private void tbc$boundary(CallbackInfo ci) {
        MinecraftServer server = (MinecraftServer) (Object) this;
        DeterministicSources.advance();
        for (ServerWorld world : server.getWorlds()) {
            ServerChunkManager manager = world.getChunkManager();
            int left = DeterministicSources.control().chunkTasks(DeterministicSources.tick(), world.getRegistryKey().getValue().toString());
            if (left < 0) throw new IllegalArgumentException("negative chunk task budget");
            while (left-- > 0 && manager.executeQueuedTasks()) {
                // Includes ticket changes and light updates, even when no Runnable was queued.
            }
        }
    }

    // POI saves and unloading must not depend on spare wall time.
    @ModifyVariable(method = "tick", at = @At("HEAD"), argsOnly = true)
    private BooleanSupplier tbc$budget(BooleanSupplier original) { return () -> true; }

    @Inject(method = "method_16208", at = @At("HEAD"), cancellable = true)
    private void tbc$exchange(CallbackInfo ci) {
        MinecraftServer server = (MinecraftServer) (Object) this;
        if (!LocalSession.exchange(server, this::tbc$pace)) return;
        // All client sends have crossed Netty. Process the server mailbox before the next tick.
        server.runTasks(() -> server.getTaskCount() == 0);
        // Do not let a blocked client leave a backlog in the outer vanilla server loop.
        timeReference = Math.max(timeReference, Util.getMeasuringTimeMs() - 50L);
        ci.cancel();
    }

    @Unique private void tbc$pace() {
        // Space deliveries, including the first one after a slow chunk load.
        MinecraftServer server = (MinecraftServer) (Object) this;
        long remaining;
        while (server.isRunning() && LocalSession.gate() != null && !Thread.currentThread().isInterrupted()
                && (remaining = timeReference - Util.getMeasuringTimeMs()) > 0) {
            LockSupport.parkNanos(Math.min(remaining, 50) * 1_000_000L);
        }
        timeReference = LocalSession.rebase(timeReference, Util.getMeasuringTimeMs());
    }

    @Inject(method = "shutdown", at = @At("RETURN"))
    private void tbc$end(CallbackInfo ci) {
        LocalSession.disconnect();
        DeterministicSources.endServer();
    }
}
