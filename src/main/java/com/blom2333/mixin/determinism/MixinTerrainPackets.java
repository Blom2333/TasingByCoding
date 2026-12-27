package com.blom2333.mixin.determinism;

import com.blom2333.determinism.LocalSession;
import com.blom2333.determinism.TickGate;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.ChunkDataS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
abstract class MixinTerrainPackets {
    @Inject(method = "onChunkData", at = @At("RETURN"))
    private void tbc$received(ChunkDataS2CPacket packet, CallbackInfo ci) {
        TickGate gate = LocalSession.gate();
        if (gate != null && packet.isFullChunk()) gate.receivedChunk();
    }
}
