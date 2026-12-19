package org.worldtools;

import java.nio.file.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.LoggerFactory;

public final class Playback implements ModInitializer {
    private Motion.Clip clip;
    private Performance performance;
    private int tick;

    @Override public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            tick = 0;
            clip = null;
            performance = null;
            Path extras = server.getWorldPath(LevelResource.ROOT).resolve("worldtools");
            try {
                NoteModels.load(server.overworld(), extras);
            } catch (Exception ex) {
                LoggerFactory.getLogger("WorldTools").warn("Ignoring invalid note block index", ex);
            }
            Path cues = extras.resolve(Performance.FILE);
            if (Files.isRegularFile(cues)) {
                try {
                    performance = Performance.read(cues);
                    LoggerFactory.getLogger("WorldTools").info("Loaded {} lyric changes and {} sound events",
                            performance.lineCount,performance.soundCount);
                } catch (Exception ex) {
                    LoggerFactory.getLogger("WorldTools").warn("Ignoring invalid WorldTools performance",ex);
                }
            }
            Path path = extras.resolve("motion.json");
            if (!Files.isRegularFile(path)) return;
            try {
                clip = Motion.read(path);
                LoggerFactory.getLogger("WorldTools").info("Loaded {} motion tracks", clip.tracks().size());
            } catch (Exception ex) {
                LoggerFactory.getLogger("WorldTools").warn("Ignoring unreadable WorldTools motion", ex);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            clip = null;
            performance = null;
            NoteModels.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if ((clip == null && performance == null) || !server.tickRateManager().runsNormally()) return;
            var world = server.overworld();
            if (performance != null) performance.replay(world,tick);
            if (clip != null) clip.tracks().forEach((id, track) -> {
                var entity = world.getEntity(id);
                if (entity != null && track.type.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString()))
                    track.at(tick).apply(entity);
            });
            tick++;
        });
    }
}
