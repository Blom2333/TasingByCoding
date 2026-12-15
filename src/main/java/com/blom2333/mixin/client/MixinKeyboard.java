package com.blom2333.mixin.client;

import com.blom2333.client.ui.TasBrowserScreen;
import net.minecraft.client.Keyboard;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Keyboard.class)
public class MixinKeyboard {
    @Inject(method = "onKey", at = @At("HEAD"), cancellable = true)
    private void openTasBrowser(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
        if (key == GLFW.GLFW_KEY_T && action == GLFW.GLFW_PRESS && Screen.hasControlDown() && Screen.hasShiftDown()) {
            TasBrowserScreen.open(MinecraftClient.getInstance());
            ci.cancel();
        }
    }
}
