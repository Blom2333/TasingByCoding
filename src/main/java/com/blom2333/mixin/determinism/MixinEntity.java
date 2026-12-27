package com.blom2333.mixin.determinism;

import com.blom2333.determinism.DeterministicSources;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.concurrent.atomic.AtomicInteger;

@Mixin(Entity.class)
abstract class MixinEntity {
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/atomic/AtomicInteger;incrementAndGet()I"))
    private int tbc$id(AtomicInteger counter, EntityType<?> type, World world) {
        return world instanceof ServerWorld ? DeterministicSources.nextEntityId() : counter.incrementAndGet();
    }
}
