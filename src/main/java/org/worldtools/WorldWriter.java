package org.worldtools;

import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.chunk.storage.*;

final class WorldWriter implements AutoCloseable {
    static final String DIMENSION = "dimensions/minecraft/overworld";
    final Path stage;
    final Path destination;
    private final RegionFileStorage terrain;
    private final NoteModels notes = new NoteModels();
    final FrameMaps maps = new FrameMaps();
    private final Set<ChunkPos> written = new HashSet<>();
    private final BlockPos spawn;
    private final float yaw;
    private final String name;
    private boolean closed;

    WorldWriter(Path saves, BlockPos spawn, float yaw) throws IOException {
        this.spawn = spawn;
        this.yaw = yaw;
        name = "WorldTools " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss"))
                + " " + UUID.randomUUID().toString().substring(0, 6);
        destination = saves.resolve(name);
        stage = Files.createTempDirectory(Files.createDirectories(saves), ".worldtools-");
        terrain = storage(stage, "region");
    }

    static RegionFileStorage storage(Path root, String type) {
        return new RegionFileStorage(new RegionStorageInfo("worldtools", Level.OVERWORLD, type),
                root.resolve(DIMENSION).resolve(type), false);
    }

    void write(SerializableChunkData snapshot) throws IOException {
        terrain.write(snapshot.chunkPos(), snapshot.write());
        notes.index(snapshot);
        written.add(snapshot.chunkPos());
    }

    Path finish(Map<UUID, SavedEntity> entities, Motion motion, Performance performance, EntityPolicy policy,
                String dimension, int warnings) throws IOException {
        close();
        if (!written.contains(ChunkPos.containing(spawn))) throw new IOException("Missing spawn chunk");
        Map<ChunkPos, ListTag> groups = new HashMap<>();
        performance.consolidate(entities);
        int filtered = policy.clean(entities);
        Set<UUID> saved = new HashSet<>();
        int outside = 0;
        for (var entity : entities.values()) {
            if (!written.contains(entity.pos)) {
                outside++;
                continue;
            }
            groups.computeIfAbsent(entity.pos, ignored -> new ListTag()).add(entity.tag);
            EntityPolicy.collectIds(entity.tag, saved);
        }
        try (var store = storage(stage, "entities")) {
            for (var entry : groups.entrySet()) {
                ChunkPos pos = entry.getKey();
                var tag = NbtUtils.addCurrentDataVersion(new CompoundTag());
                tag.putIntArray("Position", new int[]{pos.x(), pos.z()});
                tag.put("Entities", entry.getValue());
                store.write(pos, tag);
            }
        }
        Path extras = Files.createDirectories(stage.resolve("worldtools"));
        motion.retain(saved);
        motion.write(extras);
        performance.write(extras,saved);
        maps.write(stage);
        notes.write(extras);
        Files.writeString(extras.resolve("capture.txt"), """
                Source dimension %s
                Spawn %s
                Chunks %d
                Root entities %d
                Outside captured chunks %d
                Capture warnings %d
                Motion limit reached %s
                Player decoration groups filtered %d
                Lyric changes %d
                Sound events %d
                Performance limit reached %s
                %s
                """.formatted(dimension, spawn.toShortString(), written.size(), entities.size()-outside,
                outside, warnings, motion.limited, filtered, performance.lineCount, performance.soundCount,
                performance.limited, maps.summary()));
        SaveMetadata.write(stage, name, spawn, yaw);
        return Files.move(stage, destination);
    }

    @Override public void close() throws IOException {
        if (!closed) {
            closed = true;
            terrain.close();
        }
    }

    record SavedEntity(ChunkPos pos, CompoundTag tag) {}
}
