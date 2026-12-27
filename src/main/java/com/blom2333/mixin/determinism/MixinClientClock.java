package com.blom2333.mixin.determinism;

import com.blom2333.determinism.ClientInterpolation;
import com.blom2333.determinism.LocalSession;
import com.blom2333.determinism.DeterministicSources;
import com.blom2333.determinism.TickGate;
import com.blom2333.determinism.TerrainWarmup;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Util;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.thread.ReentrantThreadExecutor;
import net.minecraft.world.chunk.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
abstract class MixinClientClock extends ReentrantThreadExecutor<Runnable> {
    @Shadow private boolean paused;
    @Shadow private float pausedTickDelta;
    @Unique private TickGate tbc$turn;
    @Unique private boolean tbc$hold;

    private MixinClientClock() { super("Client"); }

    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/RenderTickCounter;beginRenderTick(J)I"))
    private int tbc$step(RenderTickCounter counter, long now) {
        TickGate gate = LocalSession.gate();
        int count = gate == null ? -1 : gate.claim();
        // During terrain warmup the same turn stays claimed across several real frames.
        if (count >= 0) tbc$turn = gate;
        else if (tbc$turn != gate) tbc$turn = null;
        tbc$hold = false;
        if (gate == null) return counter.beginRenderTick(now);
        gate.frame(now, count >= 0, paused);
        MinecraftClient client = (MinecraftClient) (Object) this;
        gate.terrain.observe(client.world, client.options.viewDistance);
        // Apply the accumulated look delta before targeting and movement packets.
        if (count > 0 && !paused && !client.options.smoothCameraEnabled) client.mouse.updateMouse();
        int ticks = ClientInterpolation.beginFrame(counter, now, count, paused);
        // 1.16.1 copies pausedTickDelta back into the counter when entering pause.
        if (!paused) pausedTickDelta = counter.tickDelta;
        return ticks;
    }

    // After the world/HUD, so the recording marker also works with F1.
    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/toast/ToastManager;draw(Lnet/minecraft/client/util/math/MatrixStack;)V"))
    private void tbc$loading(boolean tick, CallbackInfo ci) {
        TickGate gate = LocalSession.gate();
        MinecraftClient client = (MinecraftClient) (Object) this;
        if (!tick || gate == null || paused || client.world == null || client.player == null
                || client.currentScreen != null || client.getOverlay() != null) return;
        long now = Util.getMeasuringTimeMs();
        if (gate == tbc$turn && gate.terrain.active()) {
            boolean idle = client.worldRenderer.isTerrainRenderComplete() && !client.world.getLightingProvider().hasUpdates();
            tbc$hold = gate.terrain.afterRender(now, () -> tbc$hasChunks(client), idle);
        }
        if (!gate.loading(now)) return;
        MatrixStack matrices = new MatrixStack();
        String label = I18n.translate("tbc.loading");
        int x = client.getWindow().getScaledWidth() / 2;
        int y = client.getWindow().getScaledHeight() / 2;
        int width = client.textRenderer.getWidth(label);
        DrawableHelper.fill(matrices, x - width / 2 - 7, y - 9, x + (width + 1) / 2 + 7, y + 9, 0xDD101010);
        client.textRenderer.drawWithShadow(matrices, label, x - width / 2.0F, y - 4, 0xFFFFFF);
    }

    @Unique private static boolean tbc$hasChunks(MinecraftClient client) {
        // ClientWorld.isChunkLoaded always returns true in 1.16.1.
        int cx = MathHelper.floor(client.player.getX()) >> 4;
        int cz = MathHelper.floor(client.player.getZ()) >> 4;
        return TerrainWarmup.covered(client.options.viewDistance, cx, cz,
                (x, z) -> client.world.getChunkManager().getChunk(x, z, ChunkStatus.FULL, false) != null);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void tbc$advance(CallbackInfo ci) {
        DeterministicSources.advance();
    }

    // Acknowledge once, after the last warmup frame or immediately on a menu/overlay.
    @Inject(method = "render", at = @At("RETURN"))
    private void tbc$complete(boolean tick, CallbackInfo ci) {
        if (tick && tbc$turn != null && !tbc$hold) {
            tbc$turn.terrain.interruptBuild();
            tbc$turn.complete();
            tbc$turn = null;
        }
    }

    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screen/Screen;)V", at = @At("HEAD"))
    private void tbc$stop(CallbackInfo ci) { LocalSession.disconnect(); }
}
