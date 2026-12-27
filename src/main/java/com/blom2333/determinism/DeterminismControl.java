package com.blom2333.determinism;

/**
 * Immutable input plan. Implementations must be pure and safe on resource workers.
 * A seed is the argument of Random(long), never a replacement for a sample.
 */
public interface DeterminismControl {
    /** Fallback for an unreserved instance. The index is local to the source, across all threads. */
    default long seed(RandomSite site, long instance, long suggested) { return suggested; }

    default long elapsedMillis(String side, long tick) { return tick * 50L; }

    default long epochMillis(String side, long tick) {
        return 946771200000L + elapsedMillis(side, tick); // 2000-01-02 UTC
    }

    /** Ties are broken by packed chunk position. */
    default long ticketPriority(long tick, long packedPos) { return packedPos; }

    /** Maximum queued work per dimension at the tick boundary. Synchronous loads still finish. */
    default int chunkTasks(long tick, String dimension) { return Integer.MAX_VALUE; }

    /** Number of client ticks following a server tick, from 0 to 10. */
    default int clientTicks(long serverTick) { return 1; }
}
