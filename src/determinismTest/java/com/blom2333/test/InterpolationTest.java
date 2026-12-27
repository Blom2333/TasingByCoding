package com.blom2333.test;

import com.blom2333.determinism.ClientInterpolation;
import com.blom2333.determinism.TickGate;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.entity.Entity;

import static com.blom2333.test.DeterminismTest.check;

final class InterpolationTest {
    static void run(Entity target) {
        for (int fps : new int[]{30, 60, 120, 144, 240}) {
            int oldReversals = motion(target, fps, false);
            int reversals = motion(target, fps, true);
            System.out.println("Camera " + fps + " FPS, reverse steps: " + oldReversals + " -> " + reversals);
            check(oldReversals > 0 && reversals == 0, "camera regression at " + fps);
        }

        RenderTickCounter counter = new RenderTickCounter(20, 0);
        counter.tickDelta = 0.9F;
        frame(counter, 10, -1, false, 1);
        frame(counter, 80, 0, false, 1);
        frame(counter, 85, 1, false, 0.1F);
        frame(counter, 500, 1, true, 0.1F);
        frame(counter, 505, -1, false, 0.2F);
        frame(counter, 510, 1, false, 0);
        frame(counter, 630, 2, false, 0.4F);
        frame(counter, 640, 10, false, 0);
        check(counter.lastFrameDuration == 0.2F, "vanilla frame duration");
        check(counter.beginRenderTick(700) == 1, "return to vanilla clock");
    }

    private static void frame(RenderTickCounter counter, long now, int claim, boolean paused, float expected) {
        int ticks = ClientInterpolation.beginFrame(counter, now, claim, paused);
        check(ticks == Math.max(0, claim), "changed logical tick count");
        check(Math.abs(counter.tickDelta - expected) < 1e-5, "interpolation at " + now);
    }

    // The same unspawned entity moves one block per turn. Offset the 20 TPS deliveries
    // from the vanilla render clock so that the two boundaries fall on different frames.
    private static int motion(Entity target, int fps, boolean corrected) {
        RenderTickCounter counter = new RenderTickCounter(20, 0);
        TickGate gate = new TickGate(Runnable::run, Runnable::run);
        Camera camera = new Camera();
        target.prevX = 0;
        target.setPos(0, 0, 0);
        double lastX = 0;
        int reversals = 0, ticks = 0;
        for (int frame = 1; frame <= fps * 3; frame++) {
            long now = frame * 1000L / fps;
            if (now >= 18 + ticks * 50L) gate.offer(1);
            int claim = gate.claim();
            if (corrected) ClientInterpolation.beginFrame(counter, now, claim, false);
            else counter.beginRenderTick(now);
            if (claim == 1) {
                target.prevX = target.getX();
                target.setPos(++ticks, 0, 0);
                gate.complete();
            }
            camera.update(target.world, target, false, false, counter.tickDelta);
            double x = camera.getPos().x;
            if (x < lastX) reversals++;
            if (corrected && now > 500) {
                check(Math.abs(x - lastX - counter.lastFrameDuration) < 1e-5, "uneven motion at " + fps);
            }
            lastX = x;
        }
        check(ticks == 60, "lost turns at " + fps);
        return reversals;
    }
}
