package com.blom2333.mixin.determinism;

import com.blom2333.determinism.LocalSession;
import com.blom2333.determinism.TickGate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

// Sodium v2's isTerrainRenderComplete only checks the build queue. A dequeued
// section may still be compiling or waiting for the next render-thread upload.
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBuilder", remap = false)
abstract class MixinSodiumTerrainBuilder {
    @Inject(method = "schedule(Lme/jellysquid/mods/sodium/client/render/chunk/tasks/ChunkRenderBuildTask;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("RETURN"), require = 0)
    private void tbc$scheduled(CallbackInfoReturnable<CompletableFuture<?>> cir) {
        TickGate gate = LocalSession.gate();
        if (gate != null) gate.terrain.scheduled(cir.getReturnValue());
    }

    @Inject(method = "performPendingUploads()Z", at = @At("RETURN"), require = 0)
    private void tbc$uploaded(CallbackInfoReturnable<Boolean> cir) {
        TickGate gate = LocalSession.gate();
        if (gate != null && cir.getReturnValueZ()) gate.terrain.work();
    }
}
