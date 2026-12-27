package com.blom2333.determinism;

import net.minecraft.entity.Entity;
import net.minecraft.server.world.ChunkHolder;
import net.minecraft.util.registry.RegistryKey;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

public final class GameShuffle {
    private static final Random RANDOM = RandomSite.SHUFFLE.create();
    private GameShuffle() {}

    // Preserve the coordinate stream in WanderIndoorsTask. Canonicalize unordered inputs first.
    public static void shuffle(List<?> list, String site) {
        switch (site) {
            case "ServerChunkManager":
                list.sort(Comparator.comparingLong(value -> ((ChunkHolder) value).getPos().toLong()));
                break;
            case "EntitySelectorReader":
                list.sort(Comparator.comparingInt(value -> ((Entity) value).getEntityId()));
                break;
            case "ClientPlayNetworkHandler":
                list.sort(Comparator.comparing(value -> ((RegistryKey<?>) value).getValue()));
                break;
            default:
                break;
        }
        Collections.shuffle(list, RANDOM);
    }
}
