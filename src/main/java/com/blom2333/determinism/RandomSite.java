package com.blom2333.determinism;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Addresses are (site, zero-based construction index) for the lifetime of this JVM.
 * The stable key, not the enum ordinal or the calling thread, determines the fallback seed.
 */
public enum RandomSite {
    MATH("Math.random", true),
    SHUFFLE("Collections.shuffle", true),
    LOOT_UUID("SetAttributesLootFunction.uuid", true),
    ATTRIBUTE_RANDOM("EntityAttributeModifier.threadLocal"),

    DISPENSER("DispenserBlockEntity", true),
    ENCHANTING_TABLE("EnchantingTableBlockEntity", true),
    FONT_STORAGE("FontStorage", true),
    SPELL_PARTICLE("SpellParticle", true),
    SPLASH_TEXT("SplashTextResourceSupplier", true),
    ZOMBIE_FIX("EntityZombieVillagerTypeFix", true),
    SENSOR("Sensor", true),
    ITEM("Item", true),
    ITEM_SCATTERER("ItemScatterer", true),
    MATH_HELPER("MathHelper", true),

    WORLD("World"),
    ENTITY("Entity"),
    SERVER("MinecraftServer"),
    SERVER_SEED("MinecraftServer.createWorlds"),
    PLAYER_SPAWN("ServerPlayerEntity"),
    CHUNK_GENERATOR("ChunkGenerator"),
    CHUNK_RANDOM("ChunkRandom"),
    DEFAULT_OPTIONS("GeneratorOptions.getDefaultOptions"),
    FALLBACK_GENERATOR("GeneratorOptions.getChunkGenerator"),
    GENERATOR_PROPERTIES("GeneratorOptions.fromProperties"),
    STRUCTURE_BLOCK("StructureBlockBlockEntity"),
    STRUCTURE_PLACEMENT("StructurePlacementData"),
    END_GATEWAY("EndGatewayBlockEntity"),
    DRAGON_FIGHT("EnderDragonFight"),
    DRAGON_SPAWN("EnderDragonSpawnState$3"),
    FISHING_BOBBER("FishingBobberEntity"),
    LOOT_CONTEXT("LootContext$Builder"),
    ENCHANTMENT_HANDLER("EnchantmentScreenHandler"),
    SPREAD_PLAYERS("SpreadPlayersCommand"),
    WEIGHTED_LIST("WeightedList"),
    RAID("Raid"),
    EXPLOSION("Explosion"),
    WANDERING_TRADER("WanderingTraderManager"),

    TITLE_SCREEN("TitleScreen"),
    TEXT_RENDERER("TextRenderer"),
    HUD("InGameHud"),
    TEAM_TELEPORT("TeamTeleportSpectatorMenu$TeleportToSpecificTeamCommand"),
    ENCHANTING_PHRASES("EnchantingPhrases"),
    ENCHANTMENT_SCREEN("EnchantmentScreen"),
    CLIENT_PLAY_HANDLER("ClientPlayNetworkHandler"),
    PARTICLE("Particle"),
    PARTICLE_MANAGER("ParticleManager"),
    BLOCK_RENDER_MANAGER("BlockRenderManager"),
    ENDERMAN_RENDERER("EndermanEntityRenderer"),
    ITEM_ENTITY_RENDERER("ItemEntityRenderer"),
    GAME_RENDERER("GameRenderer"),
    MUSIC_TRACKER("MusicTracker"),
    WEIGHTED_SOUND_SET("WeightedSoundSet"),
    CLIENT_DISPLAY("ClientWorld.doRandomBlockDisplayTicks");

    private static final Map<String, RandomSite> BY_KEY = new HashMap<>();
    static {
        for (RandomSite site : values()) {
            if (BY_KEY.put(site.key, site) != null) throw new IllegalStateException(site.key);
        }
    }

    public final String key;
    public final boolean singleton;
    private final RandomPool pool;

    RandomSite(String key) { this(key, false); }

    RandomSite(String key, boolean singleton) {
        this.key = key;
        this.singleton = singleton;
        this.pool = new RandomPool(this);
    }

    public static RandomSite named(String key) {
        RandomSite site = BY_KEY.get(key);
        if (site == null) throw new IllegalArgumentException("Unknown random source: " + key);
        return site;
    }

    /** Reserve once, before construction. A reservation wins over the fallback control. */
    public void reserve(long index, long seed) { pool.reserve(index, seed); }
    public long nextId() { return pool.nextId(); }
    /** Diagnostic lookup only. Returns null for an unconstructed or collected instance. */
    public Random lookup(long index) { return pool.lookup(index); }
    /** Returns -1 for an object that does not belong to this site. */
    public long idOf(Random instance) { return pool.idOf(instance); }

    Random create() { return pool.create(null); }

    /** For a freshly constructed subclass whose constructor belongs to Minecraft or another mod. */
    public void initializeFresh(Random instance) {
        pool.create(java.util.Objects.requireNonNull(instance));
    }
}
