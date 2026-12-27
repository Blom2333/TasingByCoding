package com.blom2333.mixin.determinism;

import com.blom2333.determinism.LocalSession;
import com.blom2333.determinism.TickGate;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Mouse.class)
abstract class MixinMouse {
    @Shadow @Final private MinecraftClient client;
    @Shadow private double cursorDeltaX;
    @Shadow private double cursorDeltaY;

    @Redirect(method = "onCursorPos", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Mouse;updateMouse()V"))
    private void tbc$cursor(Mouse mouse) {
        TickGate gate = LocalSession.gate();
        if (gate == null || !mouse.isCursorLocked() || client.player == null || client.currentScreen != null
                || client.getOverlay() != null || !client.isWindowFocused()) {
            mouse.updateMouse();
        } else if (gate.stalled()) {
            // Vanilla still records the absolute cursor position. Do not replay the
            // accumulated movement as a sudden turn when the server returns.
            cursorDeltaX = cursorDeltaY = 0;
        } else if (client.options.smoothCameraEnabled) {
            mouse.updateMouse();
        }
        // Normal locked cursor: vanilla has already accumulated the deltas.
        // The render loop consumes them even on frames without a client tick.
    }
}
