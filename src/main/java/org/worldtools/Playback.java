package org.worldtools;

import java.nio.file.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.LoggerFactory;

public final class Playback implements ModInitializer {
    private Motion.Clip clip;
    private int tick;

    @Override public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            tick = 0;
            clip = null;
            Path extras = server.getWorldPath(LevelResource.ROOT).resolve("worldtools");
            try {
                NoteModels.load(server.overworld(), extras);
            } catch (Exception ex) {
                LoggerFactory.getLogger("WorldTools").warn("Ignoring invalid note block index", ex);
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
            NoteModels.clear();
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (clip == null) return;
            var world = server.overworld();
            clip.tracks().forEach((id, track) -> {
                var entity = world.getEntity(id);
                if (entity != null && track.type.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString()))
                    track.at(tick).apply(entity);
            });
            tick++;
        });
    }
}
