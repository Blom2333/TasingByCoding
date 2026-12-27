package com.blom2333.mixin.determinism;

import com.blom2333.determinism.DeterminismControl;
import com.blom2333.determinism.DeterministicSources;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.server.world.ChunkTicketManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Comparator;
import java.util.Set;
import java.util.function.Consumer;

@Mixin(ChunkTicketManager.class)
abstract class MixinTickets {
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Ljava/util/Set;forEach(Ljava/util/function/Consumer;)V"))
    private void tbc$order(Set<ChunkHolder> holders, Consumer<ChunkHolder> action) {
        DeterminismControl plan = DeterministicSources.control();
        long tick = DeterministicSources.tick();
        Comparator<ChunkHolder> order = Comparator.comparingLong(h -> plan.ticketPriority(tick, h.getPos().toLong()));
        holders.stream().sorted(order.thenComparingLong(h -> h.getPos().toLong())).forEachOrdered(action);
    }
}
