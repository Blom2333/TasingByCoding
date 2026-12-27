package com.blom2333.determinism;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.Random;
import java.util.TimeZone;
import java.util.UUID;

/** No Minecraft dependencies. Some callers run before Fabric's main entrypoint. */
public final class DeterministicSources {
    private static volatile long serverTick;
    private static volatile DeterminismControl plan = new DeterminismControl() {};
    private static final ThreadLocal<DeterministicSources> LOCAL = ThreadLocal.withInitial(() -> new DeterministicSources("client"));

    private final String side;
    private long tick;
    private int entityId;

    private DeterministicSources(String side) { this.side = side; }

    public static void install(DeterminismControl control) {
        plan = java.util.Objects.requireNonNull(control);
    }

    public static DeterminismControl control() { return plan; }
    public static void startServer() {
        serverTick = 0;
        LOCAL.set(new DeterministicSources("server"));
    }
    public static void endServer() { LOCAL.remove(); }
    public static long tick() { return LOCAL.get().tick; }
    public static void advance() {
        DeterministicSources state = LOCAL.get();
        state.tick++;
        if (state.side.equals("server")) serverTick = state.tick;
    }
    public static int nextEntityId() { return ++LOCAL.get().entityId; }

    // Called by the transformed NEW sites. A vanilla object still gets its own Random.
    public static Random createRandom(String key) { return RandomSite.named(key).create(); }

    // The no-arg ChunkRandom constructor must still invoke its own superclass.
    public static void initializeChunk(Random fresh) { RandomSite.CHUNK_RANDOM.initializeFresh(fresh); }

    private static final class MathSource {
        static final Random INSTANCE = RandomSite.MATH.create();
    }

    public static double random() { return MathSource.INSTANCE.nextDouble(); }

    // Netty's original ThreadLocalRandom.current() is itself per-thread. The IDs still
    // come from one global pool, so two different threads cannot claim the same index.
    private static final ThreadLocal<Random> ATTRIBUTES = ThreadLocal.withInitial(RandomSite.ATTRIBUTE_RANDOM::create);
    public static Random attributeRandom() { return ATTRIBUTES.get(); }

    private static final class LootUuidSource {
        static final Random INSTANCE = RandomSite.LOOT_UUID.create();
    }

    public static UUID attributeUuid() {
        Random random = LootUuidSource.INSTANCE;
        return new UUID((random.nextLong() & ~0xf000L) | 0x4000L,
                (random.nextLong() & 0x3fffffffffffffffL) | Long.MIN_VALUE);
    }

    // Keep-alive replies are processed directly on Netty, outside the server ThreadLocal.
    public static long serverMillis() { return plan.elapsedMillis("server", serverTick); }

    public static long millis() {
        DeterministicSources state = LOCAL.get();
        return plan.elapsedMillis(state.side, state.tick);
    }

    public static long epoch() {
        DeterministicSources state = LOCAL.get();
        return plan.epochMillis(state.side, state.tick);
    }

    public static LocalDate date() { return Instant.ofEpochMilli(epoch()).atZone(ZoneOffset.UTC).toLocalDate(); }

    public static Calendar calendar() {
        Calendar result = new GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        result.setTimeInMillis(epoch());
        return result;
    }
}
