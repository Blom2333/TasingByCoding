package com.blom2333.mixin.determinism;

import com.blom2333.determinism.ChunkReads;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.world.ThreadedAnvilChunkStorage;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.thread.ThreadExecutor;
import net.minecraft.world.chunk.Chunk;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Mixin(ThreadedAnvilChunkStorage.class)
abstract class MixinChunkStorage {
    @Shadow @Final private ThreadExecutor<Runnable> mainThreadExecutor;
    @Unique private final ChunkReads tbc$reads = new ChunkReads();
    @Unique private boolean tbc$bound;

    @ModifyVariable(method = "<init>", argsOnly = true, at = @At(value = "FIELD", ordinal = 0,
            target = "Lnet/minecraft/server/world/ThreadedAnvilChunkStorage;mainThreadExecutor:Lnet/minecraft/util/thread/ThreadExecutor;",
            shift = At.Shift.AFTER))
    private Executor tbc$ordered(Executor worker) {
        // Priority system constructors join their first jobs before anyone can pump the queue.
        return task -> {
            if (tbc$bound) mainThreadExecutor.send(task);
            else task.run();
        };
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void tbc$bind(CallbackInfo ci) { tbc$bound = true; }

    @Inject(method = "loadChunk", at = @At("HEAD"))
    private void tbc$prefetch(ChunkPos pos, CallbackInfoReturnable<CompletableFuture<?>> ci) {
        tbc$reads.prefetch((ThreadedAnvilChunkStorage) (Object) this, pos);
    }

    @Inject(method = "save(Lnet/minecraft/world/chunk/Chunk;)Z", at = @At("HEAD"))
    private void tbc$invalidate(Chunk chunk, CallbackInfoReturnable<Boolean> ci) {
        tbc$reads.invalidate(chunk.getPos());
    }

    @Redirect(method = "getUpdatedChunkTag", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/world/ThreadedAnvilChunkStorage;getNbt(Lnet/minecraft/util/math/ChunkPos;)Lnet/minecraft/nbt/CompoundTag;"))
    private CompoundTag tbc$take(ThreadedAnvilChunkStorage storage, ChunkPos pos) throws IOException {
        return tbc$reads.take(storage, pos);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void tbc$finish(CallbackInfo ci) { tbc$reads.finish(); }
}
