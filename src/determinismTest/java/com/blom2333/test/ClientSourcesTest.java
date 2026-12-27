package com.blom2333.test;

import com.blom2333.determinism.DeterministicSources;
import com.blom2333.determinism.RandomSite;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleTextureSheet;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.sound.Sound;
import net.minecraft.client.sound.WeightedSoundSet;
import net.minecraft.util.Identifier;

import java.lang.reflect.Field;
import java.util.Random;

import static com.blom2333.test.DeterminismTest.check;

final class ClientSourcesTest {
    static void run() throws Exception {
        Field typo = TitleScreen.class.getDeclaredField("isMinceraft");
        typo.setAccessible(true);
        check(typo.getBoolean(new TitleScreen()), "title Easter egg");

        Particle particle = new Particle(null, 0, 0, 0, 0, 0, 0) {
            @Override public void buildGeometry(VertexConsumer vertices, Camera camera, float delta) {}
            @Override public ParticleTextureSheet getType() { throw new UnsupportedOperationException(); }
        };
        check(particle.getMaxAge() == (int) (4.0F / (new Random(13).nextFloat() * 0.9F + 0.1F)), "particle age");
        Random math = new Random(14);
        for (int i = 0; i < 5; i++) math.nextDouble();
        check(DeterministicSources.random() == math.nextDouble(), "particle Math.random");
        check(RandomSite.MATH.nextId() == 1, "one shared Math source");
        Field itemRandom = net.minecraft.item.Item.class.getDeclaredField("RANDOM");
        itemRandom.setAccessible(true);
        check(itemRandom.get(null) == RandomSite.ITEM.lookup(0), "original static field");
        check(RandomSite.ITEM.nextId() == 1, "one Item instance");

        WeightedSoundSet sounds = new WeightedSoundSet(new Identifier("tbc:test"), null);
        Sound a = new Sound("tbc:a", 1, 1, 1, Sound.RegistrationType.FILE, false, false, 16);
        Sound b = new Sound("tbc:b", 1, 1, 2, Sound.RegistrationType.FILE, false, false, 16);
        sounds.add(a);
        sounds.add(b);
        Random random = new Random(15);
        for (int i = 0; i < 64; i++) {
            check(sounds.getSound() == (random.nextInt(3) == 0 ? a : b), "weighted sound " + i);
        }
    }
}
