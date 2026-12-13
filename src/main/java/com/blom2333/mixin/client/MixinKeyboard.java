package com.blom2333.mixin.client;

import com.blom2333.TasingByCoding;
import net.minecraft.client.Keyboard;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Keyboard.class)
public class MixinKeyboard {
	@Inject(method = "onKey", at = @At("HEAD"), cancellable = true)
	private void init(long window, int key, int scancode, int i, int j, CallbackInfo ci) {
        if (key == 84 && i == 1 && Screen.hasControlDown() && Screen.hasShiftDown()) {
            TasingByCoding.LOGGER.info("open the tas screen");
            ci.cancel();
        }
	}
}