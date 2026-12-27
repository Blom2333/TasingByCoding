package com.blom2333.mixin.determinism;

import com.blom2333.determinism.LocalSession;
import net.minecraft.server.integrated.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(IntegratedServer.class)
abstract class MixinIntegratedServer {
    // The loading screen waits for the first loop, not a simulation tick.
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void tbc$awaitLogin(CallbackInfo ci) {
        IntegratedServer server = (IntegratedServer) (Object) this;
        if (!server.isRemote() && LocalSession.gate() == null && server.getCurrentPlayerCount() == 0) ci.cancel();
    }

    @Inject(method = "stop", at = @At("HEAD"))
    private void tbc$release(CallbackInfo ci) { LocalSession.disconnect(); }
}
