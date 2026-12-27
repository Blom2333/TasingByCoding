package com.blom2333.test;

import com.blom2333.determinism.DeterministicSources;
import com.blom2333.determinism.DeterminismControl;
import com.blom2333.determinism.RandomSite;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.Bootstrap;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.world.gen.ChunkRandom;
import net.minecraft.world.gen.GeneratorOptions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;
import java.util.Random;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class DeterminismTest implements PreLaunchEntrypoint {
    static final StringBuilder loads = new StringBuilder();

    public static void loaded(String dimension, long packed) {
        loads.append(' ').append(dimension).append('/').append(packed);
    }

    @Override
    public void onPreLaunch() {
        try {
            RandomSite.TITLE_SCREEN.reserve(0, 5188L);
            RandomSite.PARTICLE.reserve(0, 13L);
            RandomSite.MATH.reserve(0, 14L);
            RandomSite.WEIGHTED_SOUND_SET.reserve(0, 15L);
            RandomSite.SHUFFLE.reserve(0, 16L);
            RandomSite.WORLD.reserve(1, 42L);
            RandomSite.ITEM.reserve(0, 1234L);
            Properties targets = new Properties();
            targets.load(getClass().getResourceAsStream("/tbc-inputs.properties"));
            for (String id : targets.stringPropertyNames()) {
                String name = targets.getProperty(id);
                Class.forName(name, false, getClass().getClassLoader());
            }
            System.out.println("Transformed " + targets.size() + " input targets");
            Class<?>[] hooks = {net.minecraft.client.Mouse.class, net.minecraft.network.NetworkThreadUtils.class,
                    net.minecraft.client.world.ClientWorld.class, net.minecraft.client.MinecraftClient.class,
                    net.minecraft.server.integrated.IntegratedServer.class,
                    net.minecraft.server.network.ServerLoginNetworkHandler.class, net.minecraft.network.ClientConnection.class};
            for (Class<?> hook : hooks) System.out.println("Transformed " + hook.getName());
            TerrainWarmupTest.run();
            Bootstrap.initialize();
            checkReservations();
            DeterministicSources.install(new DeterminismControl() {
                @Override public long epochMillis(String side, long tick) {
                    return java.time.Instant.parse("2000-10-31T00:00:00Z").toEpochMilli();
                }
                @Override public long seed(RandomSite site, long instance, long suggested) {
                    return site == RandomSite.DEFAULT_OPTIONS ? 123L : suggested;
                }
            });
            check(GeneratorOptions.getDefaultOptions().getSeed() == new Random(123L).nextLong(), "menu seed");
            ClientSourcesTest.run();
            check("OOoooOOOoooo! Spooky!".equals(new net.minecraft.client.resource.SplashTextResourceSupplier(null).get()),
                    "Halloween splash");
            net.minecraft.world.border.WorldBorder border = new net.minecraft.world.border.WorldBorder();
            border.interpolateSize(100, 200, 500);
            DeterministicSources.advance();
            check(border.getTargetRemainingTime() == 450 && border.getSize() == 110, "border clock");
            boolean reference = Boolean.getBoolean("tbc.reference");
            List<String> trace = Fixture.run(reference);
            String prefix = Boolean.getBoolean("tbc.terrain") ? "terrain-" : "flat-";
            Path expected = Paths.get(prefix + "reference.txt");
            if (reference) {
                Files.write(expected, trace);
                System.exit(0);
            }
            List<String> baseline = Files.readAllLines(expected);
            check(trace.size() == baseline.size(), "trace length");
            for (int i = 0; i < baseline.size(); i++) {
                check(baseline.get(i).equals(trace.get(i)), "tick " + i + "\n" + baseline.get(i) + "\n" + trace.get(i));
            }
            Files.write(Paths.get(prefix + System.getProperty("java.specification.version") + ".txt"), trace);
            System.out.println("TBC DETERMINISM PASS");
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void checkReservations() {
        try {
            RandomSite.SHUFFLE.reserve(1, 123L);
            throw new AssertionError("accepted a second shared shuffle RNG");
        } catch (IllegalArgumentException expected) { }

        RandomSite chunks = RandomSite.CHUNK_RANDOM;
        long start = chunks.nextId();
        chunks.reserve(start + 1, -1L);
        ChunkRandom first = new ChunkRandom();
        ChunkRandom second = CompletableFuture.supplyAsync(ChunkRandom::new).join();
        check(chunks.idOf(first) == start && chunks.idOf(second) == start + 1, "cross-thread IDs");
        check(second.nextLong() == new Random(-1L).nextLong(), "cross-thread reservation");
        check(new ChunkRandom(42L).nextLong() == new Random(42L).nextLong()
                && chunks.nextId() == start + 2, "explicit chunk seed");

        StructurePlacementData data = new StructurePlacementData();
        RandomSite placement = RandomSite.STRUCTURE_PLACEMENT;
        long id = placement.nextId();
        placement.reserve(id, 67L);
        Random timed = data.getRandom(null);
        check(placement.lookup(id) == timed && timed.nextLong() == new Random(67L).nextLong(), "time seed");
        check(data.setRandom(first).getRandom(null) == first && placement.nextId() == id + 1, "provided RNG");
    }

    static void check(boolean success, String message) {
        if (!success) throw new AssertionError(message);
    }
}
