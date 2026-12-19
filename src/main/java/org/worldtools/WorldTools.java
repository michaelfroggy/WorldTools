package org.worldtools;

import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import com.mojang.blaze3d.platform.InputConstants;
import org.slf4j.*;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;

public final class WorldTools implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("WorldTools");
    private static Capture active;
    private CompletableFuture<?> saving = CompletableFuture.completedFuture(null);
    private int ticks;

    public static void sound(Identifier id, SoundSource source, double x, double y, double z,
                             float volume, float pitch, long seed) {
        if (active != null) active.performance.sound(active.tick,
                new Performance.Cue(id,source,x,y,z,volume,pitch,seed,false));
    }

    public static void entitySound(ClientboundSoundEntityPacket p) {
        if (active == null) return;
        var entity = active.level.getEntity(p.getId());
        if (entity != null && !(entity instanceof net.minecraft.world.entity.player.Player))
            sound(p.getSound().value().location(),p.getSource(),entity.getX(),entity.getY(),entity.getZ(),
                    p.getVolume(),p.getPitch(),p.getSeed());
    }

    public static void stopSound(ClientboundStopSoundPacket p) {
        if (active != null) active.performance.stop(active.tick,p.getName(),p.getSource());
    }

    @Override public void onInitializeClient() {
        var key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.worldtools.capture", InputConstants.KEY_F12,
                KeyMapping.Category.MULTIPLAYER));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.consumeClick()) toggle(client);
            if (active == null) return;
            if (client.level != active.level || active.failure != null) {
                stop(client);
                return;
            }
            if (client.isPaused()) return;
            active.scan(false);
            if (++ticks % 20 == 0 && client.player != null)
                client.player.sendOverlayMessage(Component.literal("● WorldTools  " + active.status()));
        });
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
            if (active != null && active.level == level) active.load(chunk);
        });
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            if (active != null && active.level == level) active.unload(chunk);
        });
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (active != null && active.level == level) active.remember(entity);
        });
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> {
            if (active != null && active.level != level) stop(client);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> stop(client));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            stop(client);
            saving.join();
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
                dispatcher.register(literal("worldtools")
                        .then(literal("capture").executes(ctx -> { toggle(Minecraft.getInstance()); return 1; }))
                        .then(literal("status").executes(ctx -> {
                            tell(Minecraft.getInstance(), active != null ? active.status() :
                                    saving.isDone() ? "Idle" : "Saving…");
                            return 1;
                        }))));
    }

    private void toggle(Minecraft client) {
        if (active != null) {
            stop(client);
        } else if (!saving.isDone()) {
            tell(client, "Still saving the last capture.");
        } else if (client.player != null && client.level != null) {
            try {
                active = new Capture(client);
                tell(client, "Recording this area. Use the capture key again to save.");
            } catch (Exception ex) {
                LOG.error("Start failed", ex);
                tell(client, "Cannot start capture. " + ex.getMessage());
            }
        }
    }

    private void stop(Minecraft client) {
        if (active == null) return;
        var capture = active;
        active = null;
        tell(client, "Saving " + capture.status());
        saving = capture.finish().handle((path, error) -> {
            if (error != null) LOG.error("WorldTools save failed", error);
            else LOG.info("Saved {}", path);
            String message = error == null ? "Saved " + path.getFileName() : "Save failed. See latest.log for details.";
            client.execute(() -> tell(client, message));
            return null;
        });
    }

    private static void tell(Minecraft client, String text) {
        if (client.player != null) client.player.sendSystemMessage(Component.literal("[WorldTools] " + text));
    }
}
