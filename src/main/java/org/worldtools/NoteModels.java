package org.worldtools;

import it.unimi.dsi.fastutil.longs.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;

/** The pack selects models by instrument, power, connections, leaf distance and plant age. */
public final class NoteModels {
    static final String FILE = "note-blocks.bin";
    static final String PLANTS = "plants.dat";
    private static ServerLevel protectedLevel;
    private static final Map<Block,LongSet> locked = new IdentityHashMap<>();
    private static final Set<Block> TYPES = Set.of(
            Blocks.NOTE_BLOCK, Blocks.TRIPWIRE, Blocks.VINE, Blocks.CAVE_VINES, Blocks.WEEPING_VINES,
            Blocks.TWISTING_VINES, Blocks.SMALL_DRIPLEAF, Blocks.KELP, Blocks.CACTUS, Blocks.SUGAR_CANE,
            Blocks.OAK_SAPLING, Blocks.SPRUCE_SAPLING, Blocks.ACACIA_SAPLING, Blocks.BIRCH_SAPLING,
            Blocks.CHERRY_SAPLING, Blocks.DARK_OAK_SAPLING, Blocks.JUNGLE_SAPLING,
            Blocks.OAK_LEAVES, Blocks.SPRUCE_LEAVES, Blocks.ACACIA_LEAVES, Blocks.AZALEA_LEAVES,
            Blocks.CHERRY_LEAVES, Blocks.FLOWERING_AZALEA_LEAVES, Blocks.JUNGLE_LEAVES,
            Blocks.DARK_OAK_LEAVES, Blocks.PALE_OAK_LEAVES);
    private final Map<ChunkPos,Map<Block,LongArrayList>> positions = new HashMap<>();

    void index(SerializableChunkData chunk) {
        ChunkPos pos = chunk.chunkPos();
        positions.remove(pos);
        for (var section : chunk.sectionData()) {
            var blocks = section.chunkSection();
            if (blocks == null || !blocks.maybeHas(state -> TYPES.contains(state.getBlock()))) continue;
            for (int i = 0; i < 4096; i++) {
                int x = i & 15, y = i >> 8, z = (i >> 4) & 15;
                var block = blocks.getBlockState(x,y,z).getBlock();
                if (TYPES.contains(block)) {
                    positions.computeIfAbsent(pos, ignored -> new IdentityHashMap<>())
                            .computeIfAbsent(block, ignored -> new LongArrayList()).add(
                            BlockPos.asLong(pos.getBlockX(x), section.y()*16 + y, pos.getBlockZ(z)));
                }
            }
        }
    }

    void write(Path extras) throws IOException {
        var plants = new CompoundTag();
        for (Block block : TYPES) {
            var all = new LongArrayList();
            for (var group : positions.values()) if (group.containsKey(block)) all.addAll(group.get(block));
            if (all.isEmpty()) continue;
            if (block == Blocks.NOTE_BLOCK) {
                try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(extras.resolve(FILE))))) {
                    for (long pos : all) out.writeLong(pos);
                }
            } else plants.putLongArray(BuiltInRegistries.BLOCK.getKey(block).toString(),all.toLongArray());
        }
        if (!plants.isEmpty()) NbtIo.writeCompressed(plants,extras.resolve(PLANTS));
    }

    static void load(ServerLevel level, Path extras) throws IOException {
        clear();
        protectedLevel = level;
        Path file = extras.resolve(FILE);
        if (Files.isRegularFile(file)) {
            long size = Files.size(file);
            if (size % 8 != 0 || size > 32*1024*1024) throw new IOException("Invalid note block index");
            var entries = new LongOpenHashSet();
            try (var in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
                for (long i = 0; i < size; i += 8) entries.add(in.readLong());
            }
            locked.put(Blocks.NOTE_BLOCK, entries);
        }
        Path plants = extras.resolve(PLANTS);
        if (Files.isRegularFile(plants)) {
            var tag = NbtIo.readCompressed(plants,NbtAccounter.create(64L*1024*1024));
            for (Block block : TYPES) if (block != Blocks.NOTE_BLOCK)
                tag.getLongArray(BuiltInRegistries.BLOCK.getKey(block).toString())
                        .ifPresent(values -> locked.put(block,new LongOpenHashSet(values)));
        }
    }

    static void clear() {
        protectedLevel = null;
        locked.clear();
    }

    public static boolean protectedAt(LevelReader level, BlockPos pos, Block block) {
        if (level != protectedLevel || locked.isEmpty()) return false;
        var positions = locked.get(block);
        return positions != null && positions.contains(pos.asLong());
    }
}
