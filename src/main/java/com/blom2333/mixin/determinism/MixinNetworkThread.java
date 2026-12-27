package com.blom2333.mixin.determinism;

import com.blom2333.determinism.LocalSession;
import com.blom2333.determinism.TickGate;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.NetworkThreadUtils;
import net.minecraft.util.thread.ThreadExecutor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(NetworkThreadUtils.class)
abstract class MixinNetworkThread {
    // Delay only clientbound packet work. Mouse, GUI and renderer tasks keep running every frame.
    @Redirect(method = "forceMainThread(Lnet/minecraft/network/Packet;Lnet/minecraft/network/listener/PacketListener;Lnet/minecraft/util/thread/ThreadExecutor;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/thread/ThreadExecutor;execute(Ljava/lang/Runnable;)V"))
    private static void tbc$queue(ThreadExecutor<?> executor, Runnable packet) {
        TickGate gate = LocalSession.gate();
        if (gate != null && executor instanceof MinecraftClient) {
            MinecraftClient client = (MinecraftClient) executor;
            gate.deferPacket(() -> client.send(packet));
        } else {
            executor.execute(packet);
        }
    }
}
