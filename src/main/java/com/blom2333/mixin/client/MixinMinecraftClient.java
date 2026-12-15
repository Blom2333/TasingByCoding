package com.blom2333.mixin.client;

import com.blom2333.client.ui.TasBrowserScreen;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public class MixinMinecraftClient {
    @Inject(method = "setOverlay", at = @At("RETURN"))
    private void resumeTasBrowser(CallbackInfo ci) {
        TasBrowserScreen.openIfPending((MinecraftClient) (Object) this);
    }
}
