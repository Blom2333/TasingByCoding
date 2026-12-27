package com.blom2333.test.mixin;

import com.blom2333.test.DeterminismTest;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldChunk.class)
abstract class ChunkTrace {
    @Inject(method = "loadToWorld", at = @At("HEAD"))
    private void tbc$trace(CallbackInfo ci) {
        WorldChunk chunk = (WorldChunk) (Object) this;
        DeterminismTest.loaded(chunk.getWorld().getRegistryKey().getValue().toString(), chunk.getPos().toLong());
    }
}
