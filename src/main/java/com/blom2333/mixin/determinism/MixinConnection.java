package com.blom2333.mixin.determinism;

import com.blom2333.determinism.LocalSession;
import net.minecraft.network.ClientConnection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientConnection.class)
abstract class MixinConnection {
    @Inject(method = "connectLocal", at = @At("RETURN"))
    private static void tbc$client(CallbackInfoReturnable<ClientConnection> ci) {
        LocalSession.connect(((ConnectionAccess) ci.getReturnValue()).tbc$channel());
    }
}
