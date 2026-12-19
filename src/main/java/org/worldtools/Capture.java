package org.worldtools;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.storage.TagValueOutput;

final class Capture {
    final ClientLevel level;
    private final WorldWriter writer;
    private final ExecutorService io = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("WorldTools writer").factory());
    private final Semaphore slots = new Semaphore(64);
    private final Map<ChunkPos, LevelChunk> loaded = new HashMap<>();
    private final Set<ChunkPos> seen = new HashSet<>();
    private final Map<UUID, WorldWriter.SavedEntity> entities = new HashMap<>();
    private final Motion motion = new Motion();
    final Performance performance = new Performance();
    private final EntityPolicy policy = new EntityPolicy();
    int tick;
    private int warnings;
    volatile Exception failure;

    Capture(Minecraft client) throws IOException {
        level = client.level;
        var player = client.player;
        if (level.getChunkSource().getChunkNow(player.chunkPosition().x(),player.chunkPosition().z()) == null)
            throw new IOException("Wait for terrain to load");
        writer = new WorldWriter(client.getLevelSource().getBaseDir(), player.blockPosition(), player.getYRot());
        // Include chunks already visible when F12 is pressed.
        ChunkPos.rangeClosed(player.chunkPosition(), client.options.getEffectiveRenderDistance() + 3)
                .forEach(pos -> load(level.getChunkSource().getChunkNow(pos.x(), pos.z())));
        scan(true);
    }

    void load(LevelChunk chunk) {
        if (chunk == null || chunk instanceof EmptyLevelChunk) return;
        seen.add(chunk.getPos());
        loaded.put(chunk.getPos(), chunk);
    }

    void unload(LevelChunk chunk) {
        if (loaded.remove(chunk.getPos(), chunk)) submit(chunk);
    }

    private void submit(LevelChunk chunk) {
        if (failure != null) return;
        slots.acquireUninterruptibly();
        try {
            var copy = ChunkSnapshot.copy(chunk);
            io.execute(() -> {
                try {
                    if (failure == null) writer.write(copy);
                } catch (Exception ex) {
                    failure = ex;
                } finally {
                    slots.release();
                }
            });
        } catch (Exception ex) {
            slots.release();
            failure = ex;
        }
    }

    void remember(Entity e) {
        if (e instanceof Player || e.isPassenger()) return;
        try {
            if (e instanceof ItemFrame frame) {
                var id = frame.getFramedMapId(frame.getItem());
                if (id != null) writer.maps.copy(id.id(),level.getMapData(id));
            }
            var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
            // Client leash packets may arrive before the holder, leaving a
            // partially resolved leash that vanilla cannot encode.
            Leashable leash = e instanceof Leashable l ? l : null;
            var data = leash == null ? null : leash.getLeashData();
            boolean unresolved = data != null && data.leashHolder == null && data.delayedLeashInfo == null;
            boolean saved;
            try {
                if (unresolved) leash.setLeashData(null);
                saved = e.save(output);
            } finally {
                if (unresolved) leash.setLeashData(data);
            }
            if (saved) {
                entities.put(e.getUUID(), new WorldWriter.SavedEntity(e.chunkPosition(), output.buildResult()));
                // Minecraft writes passengers recursively into the root's tag.
                for (var rider : e.getIndirectPassengers()) entities.remove(rider.getUUID());
            }
        } catch (RuntimeException ex) {
            warn(e, ex);
        }
    }

    private void warn(Entity entity, RuntimeException ex) {
        if (++warnings <= 5) WorldTools.LOG.warn("Could not capture {}", entity.getType(), ex);
    }

    void scan(boolean all) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null && (all || tick % 20 == 0))
            for (var info : connection.getOnlinePlayers()) policy.names.add(info.getProfile().name());
        for (var e : level.entitiesForRendering()) {
            if (e instanceof Player player) {
                policy.names.add(player.getGameProfile().name());
                continue;
            }
            if (e.isRemoved()) continue;
            // Refresh a fraction per tick so a tracking-range despawn cannot erase a build.
            if (all || Math.floorMod(e.getId(), 40) == tick % 40) remember(e);
            // Boundary scans refresh the static save, without inserting two extra
            // frames into every repetition of the song.
            if (all) continue;
            try {
                if (e instanceof Display.TextDisplay display) performance.sample(display, tick);
                motion.sample(e, tick);
            } catch (RuntimeException ex) {
                warn(e, ex);
            }
        }
        if (!all) performance.endTick(tick++);
    }

    String status() {
        return seen.size() + " chunks · " + entities.size() + " entities · " + tick/20 + "s"
                + " · " + performance.lineCount + " lyric changes · " + performance.soundCount + " sounds"
                + (motion.limited ? " · motion full" : "") + (performance.limited ? " · performance full" : "")
                + (warnings > 0 ? " · " + warnings + " warnings" : "");
    }

    CompletableFuture<Path> finish() {
        scan(true);
        for (var chunk : loaded.values()) submit(chunk);
        loaded.clear();
        var result = CompletableFuture.supplyAsync(() -> {
            try (writer) {
                if (failure != null) throw new IOException("Capture incomplete in " + writer.stage, failure);
                return writer.finish(entities, motion, performance, policy, level.dimension().identifier().toString(), warnings);
            } catch (IOException ex) {
                throw new CompletionException(ex);
            }
        }, io);
        io.shutdown();
        return result;
    }
}
