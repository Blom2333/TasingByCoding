package com.blom2333.test;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Lifecycle;
import com.blom2333.determinism.DeterministicSources;
import com.blom2333.determinism.GameShuffle;
import com.blom2333.determinism.RandomSite;
import com.blom2333.determinism.TerrainWarmup;
import net.minecraft.block.Blocks;
import net.minecraft.datafixer.Schemas;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.Packet;
import net.minecraft.network.packet.s2c.play.ChunkDataS2CPacket;
import net.minecraft.resource.*;
import net.minecraft.server.*;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.network.ServerPlayerInteractionManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.registry.RegistryTracker;
import net.minecraft.world.*;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.level.LevelInfo;
import net.minecraft.world.level.LevelProperties;
import net.minecraft.world.level.storage.LevelStorage;
import static com.blom2333.test.DeterminismTest.check;

import java.net.Proxy;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

final class Fixture extends MinecraftServer {
    private static final boolean TERRAIN = Boolean.getBoolean("tbc.terrain");
    private Fixture(RegistryTracker.Modifiable tracker, LevelStorage.Session session,
                    LevelProperties props, ServerResourceManager resources) {
        super(Thread.currentThread(), tracker, session, props, new ResourcePackManager<>(ResourcePackProfile::new),
                Proxy.NO_PROXY, Schemas.getFixer(), resources, null, null, null, WorldGenerationProgressLogger::new);
        setPlayerManager(new PlayerManager(this, tracker, field_24371, 1) {});
        getPlayerManager().setViewDistance(2);
        setWorldHeight(256);
        props.setInitialized(true);
        props.setSpawnPos(new BlockPos(0, TERRAIN ? 90 : 5, 0));
        if (TERRAIN) loadWorld();
        else createWorlds(new WorldGenerationProgressLogger(0));
    }

    static List<String> run(boolean spareTime) throws Exception {
        DeterminismTest.loads.setLength(0);
        Properties settings = new Properties();
        settings.setProperty("level-type", "flat");
        settings.setProperty("generator-settings", "{\"biome\":\"minecraft:plains\",\"layers\":[{\"block\":\"minecraft:bedrock\",\"height\":1},{\"block\":\"minecraft:dirt\",\"height\":2},{\"block\":\"minecraft:grass_block\",\"height\":1}],\"structures\":{\"structures\":{}}}");
        settings.setProperty("level-seed", "424242");
        settings.setProperty("generate-structures", "false");
        if (TERRAIN) {
            settings.remove("generator-settings");
            settings.setProperty("level-type", "default");
        }
        LevelInfo info = new LevelInfo("fixture", GameMode.ADVENTURE, false, Difficulty.PEACEFUL, true,
                new GameRules(), DataPackSettings.SAFE_MODE);
        LevelProperties props = new LevelProperties(info, GeneratorOptions.fromProperties(settings), Lifecycle.stable());
        LevelStorage store = LevelStorage.create(Files.createTempDirectory(Paths.get("."), "world-"));
        try (LevelStorage.Session session = store.createSession("fixture");
             ServerResourceManager resources = ServerResourceManager.reload(
                     Collections.singletonList(new DefaultResourcePack("minecraft")),
                     CommandManager.RegistrationEnvironment.INTEGRATED, 2, Runnable::run, Runnable::run).join()) {
            resources.loadRegistryTags();
            Fixture fixture = new Fixture(RegistryTracker.create(), session, props, resources);
            try {
                List<String> trace = fixture.exercise(spareTime);
                fixture.lan = true;
                TransportTest.run(fixture);
                return trace;
            } finally {
                for (ServerWorld world : fixture.getWorlds()) world.close();
                DeterministicSources.endServer();
            }
        }
    }

    private int packets;

    private static void vector(StringBuilder row, Vec3d v) {
        row.append(' ').append(Double.doubleToRawLongBits(v.x)).append(' ')
                .append(Double.doubleToRawLongBits(v.y)).append(' ').append(Double.doubleToRawLongBits(v.z));
    }

    private List<String> exercise(boolean spareTime) {
        ServerWorld world = getOverworld();
        ServerPlayerInteractionManager interaction = new ServerPlayerInteractionManager(world);
        ServerPlayerEntity p = new ServerPlayerEntity(this, world,
                new GameProfile(new UUID(1, 2), "Tester"), interaction);
        Set<Long> delivered = new HashSet<>();
        new ServerPlayNetworkHandler(this, new ClientConnection(NetworkSide.SERVERBOUND), p) {
            @Override public void sendPacket(Packet<?> packet) {
                packets++;
                if (packet instanceof ChunkDataS2CPacket) {
                    ChunkDataS2CPacket chunk = (ChunkDataS2CPacket) packet;
                    if (chunk.isFullChunk()) delivered.add(ChunkPos.toLong(chunk.getX(), chunk.getZ()));
                }
            }
        };
        interaction.setGameModeIfNotPresent(GameMode.ADVENTURE);
        getPlayerManager().getPlayerList().add(p);
        world.onPlayerConnected(p);
        BlockPos pos = new BlockPos(1, 6, 1);
        world.setBlockState(pos, Blocks.STONE.getDefaultState());
        p.inventory.setStack(0, new ItemStack(Items.DIAMOND, 12));
        List<String> trace = new ArrayList<>();
        // Normal terrain has consumed world RNG during spawn generation by this point.
        if (!TERRAIN) check(world.random.nextLong() == new Random(42).nextLong(), "world constructor seed");
        check(RandomSite.WORLD.lookup(1) == world.random && RandomSite.WORLD.idOf(world.random) == 1, "world ID");
        long next = RandomSite.ENTITY.nextId();
        RandomSite.ENTITY.reserve(next + 1, 0L);
        try {
            RandomSite.ENTITY.reserve(next + 1, 12L);
            throw new AssertionError("accepted duplicate reservation");
        } catch (IllegalStateException expected) { }
        ItemEntity drop = new ItemEntity(world, 1, 7, 1, new ItemStack(Items.STONE));
        ItemEntity reserved = new ItemEntity(world, 1, 7, 1, new ItemStack(Items.STONE));
        check(reserved.getUuid().equals(net.minecraft.util.math.MathHelper.randomUuid(new Random(0))), "reserved UUID");
        Random firstEntity = RandomSite.ENTITY.lookup(next);
        Random secondEntity = RandomSite.ENTITY.lookup(next + 1);
        check(firstEntity != null && secondEntity != null && firstEntity != secondEntity, "distinct entity RNGs");
        try {
            RandomSite.ENTITY.reserve(next, 1L);
            throw new AssertionError("accepted late reservation");
        } catch (IllegalStateException expected) { }
        check(world.spawnEntity(drop), "spawn");
        Random expectedShuffle = new Random(16);
        List<Integer> first = Arrays.asList(1, 2, 3, 4);
        List<Integer> expectedFirst = new ArrayList<>(first);
        GameShuffle.shuffle(first, "WanderIndoorsTask");
        Collections.shuffle(expectedFirst, expectedShuffle);
        check(first.equals(expectedFirst), "first shuffle");
        for (int i = 0; i < 32; i++) {
            List<net.minecraft.entity.Entity> list = Arrays.asList(drop, p);
            net.minecraft.command.EntitySelectorReader.RANDOM.accept(Vec3d.ZERO, list);
            check(list.get(0) == (expectedShuffle.nextInt(2) == 0 ? drop : p), "selector shuffle " + i);
        }
        net.minecraft.util.ItemScatterer.spawn(world, 1, 8, 1, new ItemStack(Items.GOLD_INGOT, 60));
        for (int n = 0; n < 16; n++) {
            if (n == 4) world.getChunk(TERRAIN ? 16 : 8, 0);
            if (n == 8) world.setBlockState(pos, Blocks.GOLD_BLOCK.getDefaultState());
            tick(() -> spareTime);
            StringBuilder row = new StringBuilder();
            row.append(getTicks()).append(" ").append(world.getTime()).append(" ").append(world.random.nextLong())
                    .append(" ").append(world.getChunkManager().getTotalChunksLoadedCount()).append(" ").append(packets);
            for (net.minecraft.entity.Entity entity : world.iterateEntities()) {
                row.append(" ").append(entity.getEntityId()).append(" ").append(entity.getUuid());
                vector(row, entity.getPos());
                vector(row, entity.getVelocity());
                if (entity instanceof ItemEntity) row.append(" ").append(((ItemEntity) entity).getStack().getCount());
            }
            if (n == 0) check(DeterminismTest.loads.length() > 0, "missing chunk trace");
            row.append(DeterminismTest.loads);
            DeterminismTest.loads.setLength(0);
            trace.add(row.toString());
        }
        InterpolationTest.run(reserved);
        System.out.println("Fixture ticks=" + trace.size() + " packets=" + packets + " chunks="
                + world.getChunkManager().getTotalChunksLoadedCount() + " hash=" + Integer.toHexString(trace.hashCode()));
        ChunkPos center = new ChunkPos(p.getBlockPos());
        TerrainWarmup.ChunkCache cache = (x, z) -> delivered.contains(ChunkPos.toLong(x, z));
        int distance = TERRAIN ? 16 : 6;
        check(TerrainWarmup.covered(3, center.x, center.z, cache), "starting distance");
        check(!TerrainWarmup.covered(distance, center.x, center.z, cache), "missing ring must not hold server");
        getPlayerManager().setViewDistance(distance - 1);
        int turns = 0;
        while (turns < 10 && !TerrainWarmup.covered(distance, center.x, center.z, cache)) {
            tick(() -> spareTime);
            turns++;
        }
        check(TerrainWarmup.covered(distance, center.x, center.z, cache), "expanded chunk coverage");
        System.out.println("Terrain expansion: " + delivered.size() + " chunks, additional turns=" + turns);
        return trace;
    }

    @Override protected boolean setupServer() { return true; }
    @Override public int getOpPermissionLevel() { return 2; }
    @Override public int getFunctionPermissionLevel() { return 2; }
    @Override public boolean shouldBroadcastRconToOps() { return false; }
    @Override public boolean shouldBroadcastConsoleToOps() { return false; }
    @Override public Optional<String> getModdedStatusMessage() { return Optional.empty(); }
    @Override public boolean isDedicated() { return false; }
    @Override public boolean isUsingNativeTransport() { return false; }
    @Override public boolean areCommandBlocksEnabled() { return false; }
    private boolean lan;
    @Override public boolean isRemote() { return lan; }
    void finishTurn() { method_16208(); }
    @Override public boolean openToLan(GameMode mode, boolean cheats, int port) { return false; }
    @Override public boolean isHost(GameProfile profile) { return true; }
}
