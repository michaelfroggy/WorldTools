package org.worldtools;

import it.unimi.dsi.fastutil.longs.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;

/** Note blocks can be resource-pack model IDs. Only protect positions enumerated in this save. */
public final class NoteModels {
    static final String FILE = "note-blocks.bin";
    private static ServerLevel protectedLevel;
    private static LongSet locked = LongSets.EMPTY_SET;
    private final Map<ChunkPos,LongArrayList> positions = new HashMap<>();

    void index(SerializableChunkData chunk) {
        ChunkPos pos = chunk.chunkPos();
        positions.remove(pos);
        for (var section : chunk.sectionData()) {
            var blocks = section.chunkSection();
            if (blocks == null || !blocks.maybeHas(state -> state.is(Blocks.NOTE_BLOCK))) continue;
            for (int i = 0; i < 4096; i++) {
                int x = i & 15, y = i >> 8, z = (i >> 4) & 15;
                if (blocks.getBlockState(x,y,z).is(Blocks.NOTE_BLOCK)) {
                    positions.computeIfAbsent(pos, ignored -> new LongArrayList()).add(
                            BlockPos.asLong(pos.getBlockX(x), section.y()*16 + y, pos.getBlockZ(z)));
                }
            }
        }
    }

    void write(Path extras) throws IOException {
        if (positions.isEmpty()) return;
        try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(extras.resolve(FILE))))) {
            for (var list : positions.values()) for (long pos : list) out.writeLong(pos);
        }
    }

    static void load(ServerLevel level, Path extras) throws IOException {
        clear();
        Path file = extras.resolve(FILE);
        if (!Files.isRegularFile(file)) return;
        long size = Files.size(file);
        if (size % 8 != 0 || size > 32*1024*1024) throw new IOException("Invalid note block index");
        var entries = new LongOpenHashSet();
        try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            for (long i = 0; i < size; i += 8) entries.add(in.readLong());
        }
        locked = entries;
        protectedLevel = level;
    }

    static void clear() {
        protectedLevel = null;
        locked = LongSets.EMPTY_SET;
    }

    public static boolean protectedAt(LevelReader level, BlockPos pos) {
        return level == protectedLevel && locked.contains(pos.asLong());
    }
}
