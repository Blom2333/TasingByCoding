package com.blom2333.mixin.determinism;

import com.blom2333.determinism.LocalSession;
import net.minecraft.network.ClientConnection;
import net.minecraft.server.network.ServerLoginNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLoginNetworkHandler.class)
abstract class MixinLogin {
    @Inject(method = "onHello", at = @At("RETURN"))
    private void tbc$ready(CallbackInfo ci) {
        ClientConnection connection = ((ServerLoginNetworkHandler) (Object) this).getConnection();
        if (connection.isLocal()) LocalSession.login(((ConnectionAccess) connection).tbc$channel());
    }
}
