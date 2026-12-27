package com.blom2333.mixin.determinism;

import com.blom2333.determinism.RandomSite;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Random;

@Mixin(ClientWorld.class)
abstract class MixinClientWorld {
    // Sodium redirects Random() to its own factory. Seed the fresh result before its first draw.
    @ModifyVariable(method = "doRandomBlockDisplayTicks", at = @At("STORE"), ordinal = 0, allow = 1)
    private Random tbc$seedDisplayRandom(Random random) {
        RandomSite.CLIENT_DISPLAY.initializeFresh(random);
        return random;
    }
}
