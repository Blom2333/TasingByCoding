import java.util.Locale;
import java.util.Random;

/** Minecraft 1.16.1, Yarn build 21. Standalone CPU experiment, not mod code. */
public final class EndermanSearch {
    static final long MASK = (1L << 48) - 1, A = 25214903917L;
    static final long INV = 0xDFE05BCB1365L;
    static final int LIMIT = 100_000_000;

    // Index accepted states directly. No seed or state is written to a live RNG.
    static long anchor(int index, int bound, int value) {
        long bits = (long)(index >>> 17) * bound + value;
        if (bits >= (1L << 31) / bound * bound) throw new IllegalArgumentException();
        return (bits << 17) | (index & 131071);
    }

    static long seedFor(long state, long draws) {
        // Compose the inverse affine map by squaring. Overflow preserves the low 48 bits.
        long a = INV, b = -11 * INV;
        for (; draws > 0; draws >>>= 1) {
            if ((draws & 1) != 0) state = a * state + b;
            b *= a + 1;
            a *= a;
        }
        return (state ^ A) & MASK;
    }

    static final class Trace extends Random {
        long draws, state;
        Trace(long seed) {
            super(seed);
            state = (seed ^ A) & MASK;
        }
        @Override protected int next(int bits) {
            draws++;
            state = (state * A + 11) & MASK;
            int actual = super.next(bits);
            if (actual != (int)(state >>> (48 - bits))) throw new AssertionError();
            return actual;
        }
    }

    // First monster pack attempt, chunk (10,10), surface block Y=63, plains.
    static boolean spawn(Trace r, long prefix, long anchor, boolean log) {
        for (long i = 0; i < prefix; ++i) r.nextInt();
        int x = 160 + r.nextInt(16), z = 160 + r.nextInt(16);
        if (r.nextInt(65) != 64 || r.nextFloat() == 0) return false;
        x += r.nextInt(6) - r.nextInt(6);
        z += r.nextInt(6) - r.nextInt(6);
        int weight = r.nextInt(515);
        if (weight != 500 || r.state != anchor || r.draws != prefix + 9) return false;
        int pack = 1 + r.nextInt(4), sky = r.nextInt(32), light = r.nextInt(8);
        float yaw = r.nextFloat() * 360;
        if (pack != 1 || sky < 15 || light != 7 || Math.abs(yaw - 270) > 12) return false;
        if (x < 164 || x > 171 || z < 164 || z > 171) return false;
        if (log) System.out.printf(Locale.ROOT,
            "spawn=(%.1f,64,%.1f) weight=%d pack=%d sky=%d light=%d yaw=%.6f%n",
            x + .5, z + .5, weight, pack, sky, light, yaw);
        return true;
    }

    // A single stone layer: only dy=0 has a full cube immediately below.
    static boolean wander(Random r, boolean log) {
        r.nextFloat(); // WanderAroundFarGoal probability = 0
        boolean found = false;
        for (int i = 0; i < 10; i++) {
            int x = r.nextInt(21) - 10, y = r.nextInt(15) - 7, z = r.nextInt(21) - 10;
            if (log) System.out.printf("  offset=(%d,%d,%d)%n", x, y, z);
            if (y != 0) continue;
            r.nextInt(1); // TargetFinder.findGroundTarget still consumes this draw
            if (found || x != 6 || z != 0) return false;
            found = true; // require a single eligible sample
        }
        return found;
    }

    static boolean entity(Trace r, long anchor, boolean log) {
        r.nextLong(); r.nextLong(); // Entity UUID
        r.nextGaussian(); // follow range, require first pair accepted
        r.nextFloat(); // left handed
        if (r.draws != 9) return false;
        for (int tick = 1; tick <= 3; tick++) {
            int sound = r.nextInt(1000);
            int player = r.nextInt(10), mite = r.nextInt(10);
            int gate = r.nextInt(120);
            if (log) System.out.printf("tick=%d sound=%d player=%d mite=%d wander=%d draw=%d%n",
                tick, sound, player, mite, gate, r.draws);
            if (sound < tick - 1 || player == 0 || mite == 0) return false;
            if (tick < 3) {
                if (gate == 0) return false;
            } else if (gate != 0 || r.state != anchor || r.draws != 27 || !wander(r, log)) {
                return false;
            }
            if (r.nextFloat() < .02F) return false; // LookAtEntityGoal
            if (tick < 3 && r.nextFloat() < .02F) return false; // MOVE available
            if (r.nextInt(20) == 0) return false; // empty hands, mobGriefing=true
        }
        if (r.draws != 61) return false;
        // Projectile branch: no hurt sound or nextInt(10) before the attempt.
        double dx = (r.nextDouble() - .5) * 64;
        int dy = r.nextInt(64) - 32;
        double dz = (r.nextDouble() - .5) * 64;
        if (log) System.out.printf(Locale.ROOT, "teleport delta=(%.12f,%d,%.12f) draw=%d%n", dx, dy, dz, r.draws);
        return Math.abs(dx - 12) < .2 && Math.abs(dz + 8) < .2 && dy >= 0;
    }

    // X's nextDouble begins 35 draws after the wander gate. Compute that
    // affine jump once. The ignored 27 bits change dx by less than 2^-20.
    static final class XFilter {
        long multiplier = 1, offset = 0;
        XFilter() {
            for (int i = 0; i < 35; i++) {
                multiplier *= A;
                offset = offset * A + 11;
            }
        }
        boolean possible(long s) {
            long first = (s * multiplier + offset) & MASK;
            double lower = (first >>> 22) * 0x1.0p-20 - 32;
            return lower <= 12.2 && lower + 0x1.0p-20 >= 11.8;
        }
    }

    static void search(boolean world, long prefix) {
        XFilter filter = new XFilter();
        int replays = 0;
        long start = System.nanoTime();
        for (int i = 0; i < LIMIT; i++) {
            long s = world ? anchor(i, 515, 500) : anchor(i, 120, 0);
            // Reject unlikely suffixes before reversing the prefix.
            if (world) {
                if ((((s * A + 11) & MASK) >>> 46) != 0) continue;
            } else if (!filter.possible(s)) continue;
            replays++;
            long seed = seedFor(s, world ? 9 : 27);
            if (!(world ? spawn(new Trace(seed), 0, s, false) : entity(new Trace(seed), s, false))) continue;
            if (world) seed = seedFor(s, prefix + 9);
            System.out.printf(Locale.ROOT, "%s seed=%d anchor=%d candidates=%d replays=%d ms=%.2f%n",
                world ? "world" : "entity", seed, s, i + 1, replays, (System.nanoTime() - start) / 1e6);
            Trace replay = new Trace(seed);
            if (!(world ? spawn(replay, prefix, s, true) : entity(replay, s, true))) throw new AssertionError();
            return;
        }
        throw new IllegalStateException("Search limit reached; not a proof of impossibility");
    }

    public static void main(String[] args) {
        long prefix = args.length == 0 ? 0 : Long.parseLong(args[0]);
        if (prefix < 0 || prefix > Long.MAX_VALUE - 13) throw new IllegalArgumentException();
        search(true, prefix);
        search(false, 0);
    }
}
