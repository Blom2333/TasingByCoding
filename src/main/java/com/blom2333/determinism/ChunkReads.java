package com.blom2333.determinism;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.storage.VersionedChunkStorage;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.*;

/** Only raw reads may overlap. Publication, upgrades and invalidation belong to the server. */
public final class ChunkReads {
    private static final Executor IO = Executors.newFixedThreadPool(2, task -> {
        Thread thread = new Thread(task, "TBC chunk prefetch");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<ChunkPos, CompletableFuture<CompoundTag>> pending = new HashMap<>();

    public void prefetch(VersionedChunkStorage storage, ChunkPos pos) {
        if (pending.size() >= 256) return;
        pending.computeIfAbsent(pos, key -> CompletableFuture.supplyAsync(() -> {
            try {
                return storage.getNbt(key);
            } catch (IOException ex) {
                throw new CompletionException(ex);
            }
        }, IO));
    }

    public CompoundTag take(VersionedChunkStorage storage, ChunkPos pos) throws IOException {
        CompletableFuture<CompoundTag> read = pending.remove(pos);
        if (read == null) return storage.getNbt(pos);
        try {
            return read.join();
        } catch (CompletionException ex) {
            if (ex.getCause() instanceof IOException) throw (IOException) ex.getCause();
            throw ex;
        }
    }

    // StorageIoWorker can leave a read unresolved if closed while it is being submitted.
    public void invalidate(ChunkPos pos) {
        CompletableFuture<?> read = pending.remove(pos);
        if (read != null) read.handle((value, error) -> null).join();
    }

    public void finish() {
        pending.values().forEach(read -> read.handle((value, error) -> null).join());
        pending.clear();
    }
}
