package org.worldtools;

import it.unimi.dsi.fastutil.shorts.ShortList;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.chunk.storage.SerializableChunkData.SectionData;
import net.minecraft.world.level.ChunkPos;

final class ChunkSnapshot {
    // Only copies leave the client thread. Keep every block property, including the
    // instrument, note and powered bits used by resource-pack models.
    static SerializableChunkData copy(LevelChunk chunk) {
        var level = chunk.getLevel();
        List<CompoundTag> tiles = new ArrayList<>();
        for (var tile : chunk.getBlockEntities().values()) {
            tiles.add(tile.saveWithFullMetadata(level.registryAccess()).copy());
        }
        return snapshot(level.palettedContainerFactory(), chunk.getPos(), chunk.getMinSectionY(),
                chunk.getSections(), tiles, level.getLevelData().getGameTime());
    }

    static SerializableChunkData snapshot(PalettedContainerFactory factory, ChunkPos pos, int bottom,
                                          LevelChunkSection[] source, List<CompoundTag> tiles, long time) {
        List<SectionData> sections = new ArrayList<>();
        for (int i = 0; i < source.length; i++) {
            int y = bottom + i;
            if (y < -4 || y > 19) {
                if (!source[i].hasOnlyAir()) throw new IllegalArgumentException("Outside overworld height at " + pos);
                continue;
            }
            sections.add(new SectionData(y, source[i].copy(), null, null));
        }
        // The destination rebuilds lighting and heightmaps. Partial client light
        // or height data marked complete would leave black seams and stale heights.
        return new SerializableChunkData(factory, pos, -4, time, 0, ChunkStatus.FULL, null, null,
                UpgradeData.EMPTY, Map.of(), new ChunkAccess.PackedTicks(List.of(), List.of()),
                new ShortList[24], false, sections, List.of(), tiles, new CompoundTag());
    }
}
