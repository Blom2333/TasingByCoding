package com.blom2333.mixin.determinism;

import io.netty.channel.Channel;
import net.minecraft.network.ClientConnection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientConnection.class)
public interface ConnectionAccess {
    @Accessor("channel") Channel tbc$channel();
}
