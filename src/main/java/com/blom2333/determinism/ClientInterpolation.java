package com.blom2333.determinism;

import net.minecraft.client.render.RenderTickCounter;

/** Presentation only. The local turn has already decided how many client ticks will run. */
public final class ClientInterpolation {
    private ClientInterpolation() {}

    public static int beginFrame(RenderTickCounter counter, long now, int claimed, boolean paused) {
        int ticks = Math.max(0, claimed);
        float previous = counter.tickDelta;
        // Keep vanilla's frame duration and timestamp, but discard its wall-clock tick count.
        counter.beginRenderTick(now);
        // Only a world tick moves the pair of positions used by the camera and entities.
        // Carry fractional overshoot across that boundary. While waiting, stop at the
        // current position instead of wrapping back to the previous one or extrapolating.
        float elapsed = Math.max(0.0F, counter.lastFrameDuration);
        counter.tickDelta = paused ? previous : Math.max(0.0F, Math.min(1.0F, previous + elapsed - ticks));
        return ticks;
    }
}
