package com.blom2333.determinism;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** One lock per site linearizes reservations and index allocation, never individual draws. */
final class RandomPool {
    private static final long ROOT = Long.getLong("tbc.seed", 0L);
    private final RandomSite site;
    private final long base;
    private long next;
    private final Map<Long, Long> pending = new HashMap<>();
    private final Map<Long, Entry> live = new HashMap<>();
    private final ReferenceQueue<Random> collected = new ReferenceQueue<>();

    RandomPool(RandomSite site) {
        this.site = site;
        long x = ROOT ^ 0xcbf29ce484222325L;
        for (int i = 0; i < site.key.length(); i++) x = (x ^ site.key.charAt(i)) * 0x100000001b3L;
        base = x;
    }

    synchronized long nextId() { return next; }

    synchronized void reserve(long index, long seed) {
        if (index < 0 || (site.singleton && index != 0)) {
            throw new IllegalArgumentException("Invalid instance " + site + "#" + index);
        }
        if (index < next || pending.putIfAbsent(index, seed) != null) {
            throw new IllegalStateException("Already allocated or reserved: " + site + "#" + index);
        }
    }

    synchronized Random create(Random fresh) {
        drain();
        if (site.singleton && next != 0) throw new IllegalStateException("Duplicate singleton " + site);
        long index = next++;
        Long reserved = pending.isEmpty() ? null : pending.remove(index);
        long seed = reserved != null ? reserved : DeterministicSources.control().seed(site, index, fallback(index));
        if (fresh == null) fresh = new Random(seed);
        else fresh.setSeed(seed);
        live.put(index, new Entry(fresh, index, collected));
        return fresh;
    }

    private long fallback(long index) {
        if (site == RandomSite.STRUCTURE_BLOCK || site == RandomSite.STRUCTURE_PLACEMENT) {
            return DeterministicSources.millis();
        }
        long x = base + 0x9e3779b97f4a7c15L * (index + 1);
        x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
        x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
        return x ^ (x >>> 31);
    }

    synchronized Random lookup(long index) {
        drain();
        Entry entry = live.get(index);
        return entry == null ? null : entry.get();
    }

    synchronized long idOf(Random instance) {
        if (instance == null) return -1;
        drain();
        for (Entry entry : live.values()) {
            if (entry.get() == instance) return entry.index;
        }
        return -1;
    }

    private void drain() {
        Entry entry;
        while ((entry = (Entry) collected.poll()) != null) live.remove(entry.index);
    }

    private static final class Entry extends WeakReference<Random> {
        final long index;
        Entry(Random value, long index, ReferenceQueue<Random> queue) {
            super(value, queue);
            this.index = index;
        }
    }
}
