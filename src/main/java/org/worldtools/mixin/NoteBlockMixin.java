package org.worldtools.mixin;

import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.redstone.Orientation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import org.worldtools.NoteModels;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class NoteBlockMixin {
    @Inject(method = "updateShape", at = @At("HEAD"), cancellable = true)
    private void worldtools$shape(LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir,
            BlockPos neighbor, BlockState other, RandomSource random, CallbackInfoReturnable<BlockState> result) {
        BlockState state = (BlockState)(Object)this;
        if (NoteModels.protectedAt(level,pos,state.getBlock())) result.setReturnValue(state);
    }

    @Inject(method = "handleNeighborChanged", at = @At("HEAD"), cancellable = true)
    private void worldtools$power(Level level, BlockPos pos, Block changed, Orientation orientation,
            boolean moved, CallbackInfo result) {
        if (NoteModels.protectedAt(level,pos,((BlockState)(Object)this).getBlock())) result.cancel();
    }

    @Inject(method = {"tick","randomTick"}, at = @At("HEAD"), cancellable = true)
    private void worldtools$growth(ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo result) {
        if (NoteModels.protectedAt(level,pos,((BlockState)(Object)this).getBlock())) result.cancel();
    }

    @Inject(method = "entityInside", at = @At("HEAD"), cancellable = true)
    private void worldtools$tripwire(Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects,
            boolean moved, CallbackInfo result) {
        if (NoteModels.protectedAt(level,pos,((BlockState)(Object)this).getBlock())) result.cancel();
    }
}
