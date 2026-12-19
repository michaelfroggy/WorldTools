package org.worldtools.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.worldtools.WorldTools;

// TAIL runs after vanilla has dispatched the packet to the client thread.
@Mixin(ClientPacketListener.class)
abstract class SoundCaptureMixin {
    @Inject(method="handleSoundEvent", at=@At("TAIL"))
    private void worldtools$point(ClientboundSoundPacket p, CallbackInfo ci) {
        WorldTools.sound(p.getSound().value().location(),p.getSource(),p.getX(),p.getY(),p.getZ(),
                p.getVolume(),p.getPitch(),p.getSeed());
    }

    @Inject(method="handleSoundEntityEvent", at=@At("TAIL"))
    private void worldtools$entity(ClientboundSoundEntityPacket p, CallbackInfo ci) {
        WorldTools.entitySound(p);
    }

    @Inject(method="handleStopSoundEvent", at=@At("TAIL"))
    private void worldtools$stop(ClientboundStopSoundPacket p, CallbackInfo ci) {
        WorldTools.stopSound(p);
    }
}
