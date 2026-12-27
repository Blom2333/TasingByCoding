package com.blom2333.mixin.determinism;

import com.blom2333.determinism.LocalSession;
import com.blom2333.determinism.TickGate;
import net.minecraft.client.render.chunk.ChunkBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkBuilder.class)
abstract class MixinTerrainBuilder {
    @Shadow private volatile int bufferCount;
    @Unique private int tbc$capacity;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void tbc$capacity(CallbackInfo ci) { tbc$capacity = bufferCount; }

    // Vanilla isEmpty() misses workers which already took a buffer.
    @Inject(method = "upload()Z", at = @At("RETURN"))
    private void tbc$upload(CallbackInfoReturnable<Boolean> cir) {
        TickGate gate = LocalSession.gate();
        if (gate != null && (bufferCount < tbc$capacity || cir.getReturnValueZ())) gate.terrain.work();
    }

    @Inject(method = "send", at = @At("HEAD"))
    private void tbc$scheduled(CallbackInfo ci) {
        TickGate gate = LocalSession.gate();
        if (gate != null) gate.terrain.work();
    }
}
