package com.blom2333.mixin.client;

import com.blom2333.gui.TasEditorScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.DisconnectedScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerWarningScreen;
import net.minecraft.text.TranslatableText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public class MixinMinecraftClient {
    @ModifyVariable(method = "openScreen", at = @At("HEAD"), argsOnly = true)
    private Screen replaceMultiplayerScreen(Screen screen) {
        // The title menu may show the online play warning before the server list.
        if (!(screen instanceof MultiplayerScreen) && !(screen instanceof MultiplayerWarningScreen)) {
            return screen;
        }
        Screen current = ((MinecraftClient) (Object) this).currentScreen;
        Screen parent = current instanceof TitleScreen ? current : new TitleScreen();
        return new DisconnectedScreen(parent, "menu.multiplayer",
                new TranslatableText("tbc.gui.multiplayer_unsupported"));
    }

    @Inject(method = "setOverlay", at = @At("RETURN"))
    private void resumeTasBrowser(CallbackInfo ci) {
        TasEditorScreen.openIfPending((MinecraftClient) (Object) this);
    }
}
